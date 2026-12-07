import 'reflect-metadata';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { randomUUID, createHash } from 'node:crypto';
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import { performance } from 'node:perf_hooks';
import dotenv from 'dotenv';
import pg from 'pg';
import { ConfigService } from '@nestjs/config';
import { S3FileStorage } from '../dist/infrastructure/providers/storage/s3-file.storage.js';
import { validateEnvironment } from '../dist/config/environment.js';

// Synthetic schemas only. No DROP, --clean, overwrite, production backup or purge.
const schema = process.argv[2];
assert.match(schema ?? '', /^phase11_test_[a-f0-9]{32}$/);
dotenv.config({ path: ['.env', '../.env'], quiet: true });
const url = new URL(process.env.PHASE11_TEST_DATABASE_URL ?? process.env.DATABASE_URL);
assert.ok(['localhost', '127.0.0.1'].includes(url.hostname));
assert.ok(!url.port || url.port === '5432');
const container = 'healthtrack-ai-postgres-1', target = `phase11_restore_${randomUUID().replaceAll('-', '')}`;
const archive = `/tmp/${target}.dump`, user = decodeURIComponent(url.username), database = decodeURIComponent(url.pathname.slice(1));
function docker(args) {
  const result = spawnSync('docker', args, { encoding: 'utf8', timeout: 60000, windowsHide: true });
  if (result.status !== 0) throw new Error('RECOVERY_DOCKER_COMMAND_FAILED');
  return result.stdout.trim();
}
async function snapshot(connection) {
  const client = new pg.Client({ connectionString: connection }); await client.connect();
  try {
    const tables = (await client.query('SELECT tablename FROM pg_tables WHERE schemaname=$1 ORDER BY tablename', [schema])).rows;
    assert.ok(tables.length >= 46); const result = {};
    for (const { tablename } of tables) {
      assert.match(tablename, /^[a-zA-Z_][a-zA-Z0-9_]*$/);
      result[tablename] = (await client.query(`SELECT count(*)::text AS n,md5(coalesce(string_agg(md5(to_jsonb(r)::text),'' ORDER BY md5(to_jsonb(r)::text)),'')) AS h FROM "${schema}"."${tablename}" r`)).rows[0];
    }
    return result;
  } finally { await client.end(); }
}
try {
  const started = performance.now(), before = await snapshot(url.toString());
  assert.equal(docker(['inspect', '--format', '{{.Config.Image}}', container]), 'postgres:18.7-alpine');
  docker(['exec', container, 'pg_dump', '-U', user, '-d', database, '--schema', schema, '--format=custom', '--file', archive]);
  docker(['exec', container, 'createdb', '-U', user, target]);
  docker(['exec', container, 'pg_restore', '-U', user, '-d', target, '--no-owner', '--no-privileges', '--exit-on-error', archive]);
  const restored = new URL(url); restored.pathname = `/${target}`;
  assert.deepEqual(await snapshot(restored.toString()), before);
  assert.deepEqual(await snapshot(url.toString()), before);
  const result = { sourceSchema: schema, restoredDatabase: target, tables: Object.keys(before).length, databaseRestoreMs: +(performance.now() - started).toFixed(2) };
  const settings = validateEnvironment(process.env);
  assert.ok(['localhost', '127.0.0.1'].includes(settings.MINIO_ENDPOINT));
  const storage = new S3FileStorage(new ConfigService(settings));
  const client = new pg.Client({ connectionString: restored.toString() }); await client.connect();
  let report;
  try { report = (await client.query(`SELECT "storageKey","sha256","byteCount" FROM "${schema}".reports WHERE status='READY' AND "contractVersion"=1 LIMIT 1`)).rows[0]; }
  finally { await client.end(); }
  assert.ok(report); const source = await storage.getPrivateObject(report.storageKey, { maxBytes: 10000000 });
  const dir = new URL(`../../tmp/phase11/${target}/`, import.meta.url); await mkdir(dir, { recursive: true });
  await writeFile(new URL('synthetic-report.pdf', dir), source.body);
  const bytes = await readFile(new URL('synthetic-report.pdf', dir));
  const key = `phase11-recovery/${target}/report.pdf`;
  await storage.putPrivateObject({ key, body: bytes, contentType: 'application/pdf' });
  const copy = await storage.getPrivateObject(key, { maxBytes: 10000000 });
  assert.equal(copy.body.length, report.byteCount); assert.equal(createHash('sha256').update(copy.body).digest('hex'), report.sha256);
  const endpoint = `${settings.MINIO_USE_SSL ? 'https' : 'http'}://${settings.MINIO_ENDPOINT}:${settings.MINIO_PORT}`;
  const anonymous = await fetch(`${endpoint}/${encodeURIComponent(settings.MINIO_BUCKET)}/${key}`, { signal: AbortSignal.timeout(5000) });
  assert.ok([401, 403].includes(anonymous.status));
  result.storage = { syntheticCopyRestored: true, checksumVerified: true, anonymousStatus: anonymous.status };
  await writeFile(new URL('../../tmp/phase11/recovery.json', import.meta.url), JSON.stringify(result, null, 2));
  console.log(JSON.stringify(result));
} catch {
  console.error('SYNTHETIC_RECOVERY_FAILED; artifacts retained; credentials and database errors suppressed.'); process.exitCode = 1;
}
