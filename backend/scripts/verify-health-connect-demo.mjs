import assert from 'node:assert/strict';
import { readFile, writeFile } from 'node:fs/promises';
import { createHash } from 'node:crypto';
import dotenv from 'dotenv';
import pg from 'pg';

// Read-only, narrowly scoped acceptance check for the explicitly authorized phone demo.
// Does not seed PostgreSQL, expose accounts/credentials, or call a paid AI provider.
dotenv.config({ path: ['.env', '../.env'], quiet: true });
const manifest = JSON.parse(await readFile(new URL('../../docs/development/fixtures/health-connect-demo-2026-12-08.json', import.meta.url), 'utf8'));
const baselinePath = new URL('../../tmp/health-connect-demo-baseline.json', import.meta.url);
const mode = process.argv[2] ?? '--check';
assert.ok(['--check', '--capture', '--compare', '--progress'].includes(mode));
assert.equal(manifest.synthetic, true);
assert.equal(manifest.sourceApp, 'androidx.health.connect.client.devtool');
assert.equal(manifest.records.length, 36);

const normalizeTime = value => new Date(value).toISOString().replace('.000Z', '.000000000Z');
const key = (type, payload) => `${type}:${normalizeTime(payload.time ?? payload.startTime)}`;
const sourcePayload = record => record.observedPayload ?? record.expectedPayload;
const stable = value => Array.isArray(value) ? value.map(stable) : value && typeof value === 'object'
  ? Object.fromEntries(Object.keys(value).sort().map(name => [name, stable(value[name])])) : value;
const hash = value => createHash('sha256').update(JSON.stringify(stable(value))).digest('hex');
const client = new pg.Client({ connectionString: process.env.DATABASE_URL, connectionTimeoutMillis: 5000 });
await client.connect();
try {
  const query = await client.query(`
    SELECT r.id, r."sourceRecordId", r."recordType", r.payload, r.version,
           r."sourceModifiedNs"::text, r."connectionId", c."allowedDataTypes",
           s."coverageState"
    FROM health_sync_imported_records r
    JOIN health_sync_connections c ON c.id=r."connectionId"
    JOIN health_sync_streams s ON s.id=r."streamId"
    WHERE r."sourceApp"=$1 AND r."deletedAt" IS NULL AND c.status='ACTIVE'
      AND r."eventStartNs">=$2::numeric AND r."eventStartNs"<$3::numeric`,
    [manifest.sourceApp, String(BigInt(Date.parse('2026-11-30T00:00:00+07:00')) * 1000000n),
      String(BigInt(Date.parse('2026-12-09T00:00:00+07:00')) * 1000000n)]);
  const expectedKeys = new Set(manifest.records.map(record => key(record.recordType, sourcePayload(record))));
  const rows = query.rows.filter(row => expectedKeys.has(key(row.recordType, row.payload)));
  const counts = Object.fromEntries([...new Set(manifest.records.map(record => record.recordType))].map(type => [type, rows.filter(row => row.recordType === type).length]));
  if (mode === '--progress') {
    console.log(JSON.stringify({ dataset: manifest.datasetId, observed: rows.length, expected: 36, byType: counts }));
  } else {
    assert.equal(rows.length, 36, 'The phone dataset has missing or duplicate imported records');
    assert.equal(new Set(rows.map(row => row.connectionId)).size, 1, 'Dataset must belong to one active connection');
    let samples = 0;
    for (const fixture of manifest.records) {
      const matches = rows.filter(row => key(row.recordType, row.payload) === key(fixture.recordType, sourcePayload(fixture)));
      assert.equal(matches.length, 1, `Missing/duplicate fixture ${fixture.key}`);
      const row = matches[0];
      assert.equal(row.coverageState, 'COMPLETE_WITHIN_WINDOW', `Partial stream ${fixture.recordType}`);
      assert.ok(row.allowedDataTypes.includes(fixture.recordType));
      if (fixture.observedPayload) assert.deepEqual(row.payload, fixture.observedPayload, `Source observation ${fixture.key}`);
      for (const [field, value] of Object.entries(fixture.expectedPayload)) {
        if (fixture.observedPayload && ['time', 'startTime', 'endTime'].includes(field)) continue;
        assert.deepEqual(row.payload[field], value, `Fixture ${fixture.key}: ${field} mismatch`);
      }
      if (fixture.expectedPayload.startTime) {
        const recipeDuration = Date.parse(fixture.expectedPayload.endTime) - Date.parse(fixture.expectedPayload.startTime);
        assert.equal(Date.parse(row.payload.endTime) - Date.parse(row.payload.startTime), recipeDuration, `Duration ${fixture.key}`);
      }
      if (fixture.recordType === 'HEART_RATE') {
        assert.equal(row.payload.samples.length, fixture.sampleExpectation.count, fixture.key);
        row.payload.samples.forEach((sample, index) => {
          const expectedTime = new Date(Date.parse(row.payload.startTime) + index * fixture.sampleExpectation.spacingSeconds * 1000).toISOString().replace(/\.(\d{3})Z$/, (_, milliseconds) => `.${milliseconds}000000Z`);
          assert.equal(sample.time, expectedTime, `${fixture.key} sample time`);
          assert.ok(Number.isInteger(sample.bpm) && sample.bpm >= fixture.sampleExpectation.bpmMinimum && sample.bpm <= fixture.sampleExpectation.bpmMaximum, `${fixture.key} sample value`);
        });
        samples += row.payload.samples.length;
      }
    }
    // Only hashes of source identities/payloads are persisted for repeat-sync comparison.
    const snapshot = rows.map(row => ({ identity: hash([row.connectionId, row.id, row.sourceRecordId]),
      version: row.version, payloadDigest: hash(row.payload), sourceVersionDigest: hash(row.sourceModifiedNs) }))
      .sort((a, b) => a.identity.localeCompare(b.identity));
    if (mode === '--capture') await writeFile(baselinePath, JSON.stringify(snapshot, null, 2) + '\n');
    if (mode === '--compare') assert.deepEqual(snapshot, JSON.parse(await readFile(baselinePath, 'utf8')), 'Repeat sync changed identities, payloads or source versions');
    console.log(JSON.stringify({ dataset: manifest.datasetId, result: 'PASS', records: rows.length,
      heartSamples: samples, byType: counts, coverage: 'COMPLETE_WITHIN_WINDOW', repeatUnchanged: mode === '--compare' }));
  }
} finally {
  await client.end();
}
