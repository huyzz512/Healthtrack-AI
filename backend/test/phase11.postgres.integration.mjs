import assert from 'node:assert/strict';
import { before, after, test } from 'node:test';
import { randomBytes, randomUUID } from 'node:crypto';
import { readFile, readdir, mkdir, writeFile } from 'node:fs/promises';
import { performance } from 'node:perf_hooks';
import dotenv from 'dotenv';
import pg from 'pg';
import { PrismaPg } from '@prisma/adapter-pg';
import { Test } from '@nestjs/testing';
import { ConfigService } from '@nestjs/config';
import { AppModule } from '../dist/app.module.js';
import { configureApplication } from '../dist/app.setup.js';
import { PrismaClient } from '../dist/generated/prisma/client.js';
import { PrismaService } from '../dist/infrastructure/database/prisma.service.js';
import { AuthCrypto } from '../dist/modules/auth/auth.crypto.js';
import { AuthApplicationService } from '../dist/modules/auth/auth.service.js';
import { AuthClock } from '../dist/modules/auth/auth.port.js';
import { MeasurementClock } from '../dist/common/measurements/measurement.js';
import { AnalyticsClock } from '../dist/modules/analytics/analytics.port.js';
import { AlertClock, AlertRepository } from '../dist/modules/smart-alerts/alerts.port.js';
import { AlertsApplicationService } from '../dist/modules/smart-alerts/alerts.service.js';
import { AlertsWorker } from '../dist/modules/smart-alerts/alerts.worker.js';
import { ReportsClock } from '../dist/modules/reports/reports.port.js';
import { ReportsWorker } from '../dist/modules/reports/reports.worker.js';
import { AiMaintenance } from '../dist/modules/ai-assistant/ai.maintenance.js';
import { AI_PROVIDER, PDF_RENDERER } from '../dist/infrastructure/providers/provider.tokens.js';
import { PdfKitRenderer, PdfFontAssets } from '../dist/infrastructure/providers/pdf/pdfkit.renderer.js';

dotenv.config({ path: ['.env', '../.env'], quiet: true });
const connectionString = process.env.PHASE11_TEST_DATABASE_URL ?? process.env.DATABASE_URL;
if (!connectionString) throw new Error('Database required; connection values are never logged.');
const schema = `phase11_test_${randomUUID().replaceAll('-', '')}`;
assert.match(schema, /^phase11_test_[a-f0-9]{32}$/);
let time = Date.parse('2026-12-07T12:00:00Z');
const clock = { now: () => new Date(time) }, logs = [];
let app, module, db, auth, base, document, publicBefore, aiCalls = 0;
const evidence = { schema, workload: { accounts: 2, vitalsPerAccount: 10000 }, measurements: {} };
async function sql(query, args = []) {
  const client = new pg.Client({ connectionString }); await client.connect();
  try { await client.query(`SET search_path TO "${schema}"`); return await client.query(query, args); }
  finally { await client.end(); }
}
async function fingerprint() {
  const client = new pg.Client({ connectionString }); await client.connect();
  try {
    const tables = (await client.query("SELECT tablename FROM pg_tables WHERE schemaname='public' ORDER BY tablename")).rows;
    const result = {};
    for (const { tablename } of tables) {
      assert.match(tablename, /^[a-zA-Z_][a-zA-Z0-9_]*$/);
      result[tablename] = (await client.query(`SELECT count(*)::text AS n, md5(coalesce(string_agg(md5(to_jsonb(r)::text),'' ORDER BY md5(to_jsonb(r)::text)),'')) AS h FROM public."${tablename}" r`)).rows[0];
    }
    return result;
  } finally { await client.end(); }
}
async function request(path, owner, method = 'GET', body, key) {
  const response = await fetch(`${base}/api/v1/${path}`, {
    method, headers: { 'Content-Type': 'application/json', ...(owner ? { Authorization: `Bearer ${owner.token}` } : {}), ...(key ? { 'Idempotency-Key': key } : {}) },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    signal: AbortSignal.timeout(15000),
  });
  return { status: response.status, headers: response.headers,
    body: response.status === 204 ? null : response.headers.get('content-type')?.startsWith('application/pdf') ? Buffer.from(await response.arrayBuffer()) : await response.json() };
}
function ok(response, status = 200) { assert.equal(response.status, status); assert.equal(response.headers.get('cache-control'), 'no-store'); return response.body?.data; }
async function active() {
  const email = `phase11-${randomUUID()}@example.test`, password = 'Phase11Synthetic!234';
  await auth.register({ email, password, confirmPassword: password, fullName: 'Synthetic Phase Eleven' });
  const login = ok(await request('auth/login', null, 'POST', { email, password }));
  return { token: login.accessToken, principal: await auth.authenticate(login.accessToken) };
}
before(async () => {
  publicBefore = await fingerprint();
  const client = new pg.Client({ connectionString }); await client.connect();
  try {
    await client.query(`CREATE SCHEMA "${schema}"`); await client.query(`SET search_path TO "${schema}"`);
    const entries = (await readdir(new URL('../prisma/migrations/', import.meta.url), { withFileTypes: true })).filter(e => e.isDirectory()).sort((a, b) => a.name.localeCompare(b.name));
    for (const entry of entries) await client.query(await readFile(new URL(`../prisma/migrations/${entry.name}/migration.sql`, import.meta.url), 'utf8'));
  } finally { await client.end(); }
  db = new PrismaClient({ adapter: new PrismaPg({ connectionString, max: 5 }, { schema }) }); await db.$connect();
  const crypto = new AuthCrypto(new ConfigService({ JWT_ACCESS_SECRET: randomBytes(48).toString('hex'), JWT_REFRESH_SECRET: randomBytes(48).toString('hex') }));
  let builder = Test.createTestingModule({ imports: [AppModule] }).overrideProvider(PrismaService).useValue(db).overrideProvider(AuthCrypto).useValue(crypto)
    .overrideProvider(AI_PROVIDER).useValue({ async complete() { aiCalls++; throw new Error('No paid calls permitted'); } })
    .overrideProvider(PDF_RENDERER).useValue(new PdfKitRenderer(new PdfFontAssets()));
  for (const token of [AuthClock, MeasurementClock, AnalyticsClock, AlertClock, ReportsClock]) builder = builder.overrideProvider(token).useValue(clock);
  module = await builder.compile();
  const config = module.get(ConfigService), url = new URL(connectionString); url.searchParams.set('schema', schema);
  config.set('DATABASE_URL', url.toString()); config.set('REGISTRATION_VERIFICATION_MODE', 'optional'); config.set('PDF_PROVIDER', 'pdfkit');
  for (const token of [AlertsWorker, ReportsWorker, AiMaintenance]) module.get(token).onApplicationBootstrap = () => {};
  auth = module.get(AuthApplicationService); app = module.createNestApplication({ logger: false });
  document = configureApplication(app, { error(value) { logs.push(value); } }); await app.listen(0, '127.0.0.1'); base = await app.getUrl();
}, { timeout: 60000 });
after(async () => {
  await app?.close(); await db?.$disconnect(); assert.equal(aiCalls, 0);
  assert.deepEqual(await fingerprint(), publicBefore);
  evidence.publicTablesPreserved = Object.keys(publicBefore).length;
  const output = new URL('../../tmp/phase11/', import.meta.url); await mkdir(output, { recursive: true });
  await writeFile(new URL('performance.json', output), JSON.stringify(evidence, null, 2));
  console.log(`Phase 11 isolated schema retained: ${schema}; public tables unchanged; no provider calls.`);
});

test('every OpenAPI bearer operation rejects anonymous requests before business work', async () => {
  let checked = 0;
  for (const [path, methods] of Object.entries(document.paths)) for (const [method, operation] of Object.entries(methods)) {
    if (!operation.security?.some(security => security.bearer)) continue;
    const result = await request(path.replace('/api/v1/', '').replace(/\{[^}]+\}/g, randomUUID()), null, method.toUpperCase(), ['post', 'patch', 'put'].includes(method) ? {} : undefined);
    assert.equal(result.status, 401, `${method} ${path}`); assert.equal(result.body.error.code, 'AUTH_TOKEN_INVALID'); checked++;
  }
  assert.ok(checked > 90); evidence.privateOperationsChecked = checked;
});

test('unmatched public and private paths cannot echo sensitive suffixes into logs or errors', async () => {
  for (const prefix of ['unknown', 'auth/unknown', 'ai', 'smart-alerts']) {
    const marker = `sensitive-marker-${randomUUID()}`;
    const result = await request(`${prefix}/${marker}/missing?token=${marker}`);
    assert.equal(result.status, 404); assert.ok(!JSON.stringify(result.body).includes(marker)); assert.ok(!JSON.stringify(logs).includes(marker));
  }
});

test('login → manual vital → alert → analytics → private PDF preserves ownership and logout revokes access', async () => {
  const owner = await active(), foreign = await active(), policyVersion = 'personal-threshold-info-v1';
  const rule = ok(await request('smart-alert-rules', owner, 'POST', { metric: 'heartRateBpm', lower: null, upper: 100, policyVersion, notificationsEnabled: true }, randomUUID()), 201);
  ok(await request(`smart-alert-rules/${rule.id}`, owner, 'PATCH', { expectedVersion: 1, enabled: true, policyVersion }, randomUUID()));
  time += 1000;
  const vital = ok(await request('vital-signs', owner, 'POST', { heartRateBpm: 110, measuredAt: clock.now().toISOString() }, randomUUID()), 201);
  const repository = module.get(AlertRepository), service = module.get(AlertsApplicationService);
  const abandoned = await repository.claim(clock.now()); assert.ok(abandoned);
  time += 31000;
  // Fresh worker object uses the persisted lease, as after a process restart.
  const restarted = new AlertsWorker(repository, service, clock);
  await Promise.all([restarted.runOnce(), module.get(AlertsWorker).runOnce()]);
  await service.evaluate(abandoned);
  const alerts = ok(await request('smart-alerts', owner)); assert.equal(alerts.length, 1); assert.equal(alerts[0].evidence.sourceId, vital.id);
  const query = { startDate: '2026-12-07', endDate: '2026-12-07', timezone: 'UTC', sections: ['VITAL_SIGNS'], vitalsSource: { sourceType: 'USER_INPUT' } };
  const analytics = ok(await request('analytics/query', owner, 'POST', query)); assert.equal(analytics.sections[0].observationCount, 1);
  const report = ok(await request('reports', owner, 'POST', { ...query, includeAiSummary: false }, randomUUID()), 202);
  await module.get(ReportsWorker).runOnce();
  assert.equal(ok(await request(`reports/${report.id}`, owner)).status, 'READY');
  const content = await request(`reports/${report.id}/content`, owner); assert.equal(content.status, 200); assert.equal(content.body.subarray(0, 5).toString(), '%PDF-');
  for (const path of [`vital-signs/${vital.id}`, `smart-alerts/${alerts[0].id}`, `reports/${report.id}`, `reports/${report.id}/content`]) {
    const denied = await request(path, foreign); assert.equal(denied.status, 404); assert.equal(denied.headers.get('cache-control'), 'no-store');
  }
  ok(await request('auth/logout', owner, 'POST', { scope: 'ALL' }), 204);
  for (const path of ['vital-signs', 'smart-alerts', `reports/${report.id}/content`]) assert.equal((await request(path, owner)).status, 401);
});

test('20k synthetic rows: history pagination, exact analytics, dashboard and query plans', { timeout: 120000 }, async () => {
  const owner = await active(), foreign = await active();
  for (const account of [owner, foreign]) await sql(`INSERT INTO vital_signs(id,"userId","heartRateBpm","measuredAt","sourceType","updatedAt") SELECT gen_random_uuid(),$1::uuid,80,'2026-12-06T00:00:00Z'::timestamptz + n * interval '1 second','USER_INPUT',now() FROM generate_series(1,10000) n`, [account.principal.userId]);
  await sql('ANALYZE vital_signs');
  const measure = async (name, action, count = 10) => {
    const samples = [];
    for (let i = 0; i < count; i++) { const start = performance.now(); await action(); samples.push(performance.now() - start); }
    samples.sort((a, b) => a - b);
    evidence.measurements[name] = { samples: count, p50Ms: +samples[Math.floor(count * .5)].toFixed(2), p95Ms: +samples[Math.ceil(count * .95) - 1].toFixed(2), maxMs: +samples.at(-1).toFixed(2) };
  };
  for (const page of [1, 100]) await measure(`historyPage${page}`, async () => {
    const response = await request(`vital-signs?page=${page}&pageSize=100`, owner); const rows = ok(response);
    assert.equal(response.body.meta.total, 10000); assert.equal(rows.length, 100); assert.ok(rows.every(row => row.heartRateBpm === 80));
  });
  const query = { startDate: '2026-12-06', endDate: '2026-12-06', timezone: 'UTC', sections: ['VITAL_SIGNS'], vitalsSource: { sourceType: 'USER_INPUT' } };
  await measure('analytics10k', async () => { const result = ok(await request('analytics/query', owner, 'POST', query)); assert.equal(result.sections[0].observationCount, 10000); assert.equal(result.sections[0].series.find(s => s.metric === 'heartRateBpm').summary.value, 80); }, 5);
  await measure('dashboard10k', async () => { const result = ok(await request('dashboard?date=2026-12-06&timezone=UTC', owner)); assert.equal(result.sections.find(s => s.section === 'VITAL_SIGNS').observationCount, 10000); }, 5);
  await measure('fiveConcurrentHistoryRequests', () => Promise.all(Array.from({ length: 5 }, async () => ok(await request('vital-signs?pageSize=100', owner)))), 5);
  const plan = (await sql('EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) SELECT id FROM vital_signs WHERE "userId"=$1 AND "deletedAt" IS NULL ORDER BY "measuredAt" DESC,id DESC LIMIT 100', [owner.principal.userId])).rows[0]['QUERY PLAN'][0];
  evidence.historyPlan = { executionMs: plan['Execution Time'], plan: plan.Plan };
  evidence.rssMb = +(process.memoryUsage().rss / 1024 / 1024).toFixed(1);
});
