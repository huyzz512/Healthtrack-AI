import assert from 'node:assert/strict';
import { after, before, test } from 'node:test';
import { randomBytes, randomUUID } from 'node:crypto';
import { readFile, readdir } from 'node:fs/promises';
import dotenv from 'dotenv';
import pg from 'pg';
import { PrismaPg } from '@prisma/adapter-pg';
import { Test } from '@nestjs/testing';
import { ConfigService } from '@nestjs/config';
import { PrismaClient } from '../dist/generated/prisma/client.js';
import { PrismaService } from '../dist/infrastructure/database/prisma.service.js';
import { AppModule } from '../dist/app.module.js';
import { AuthApplicationService } from '../dist/modules/auth/auth.service.js';
import { AuthCrypto } from '../dist/modules/auth/auth.crypto.js';
import { HealthProfileApplicationService } from '../dist/modules/health-profile/health-profile.service.js';
import { HealthProfileRepository } from '../dist/modules/health-profile/health-profile.port.js';
import { MedicalRecordsApplicationService } from '../dist/modules/medical-records/medical-records.service.js';
import { MedicalRecordsRepository, MedicalUploadLock, MAX_FILE_BYTES } from '../dist/modules/medical-records/medical-records.port.js';
import { PgMedicalUploadLock } from '../dist/modules/medical-records/pg-medical-upload.lock.js';
import { FILE_STORAGE, OTP_PROVIDER } from '../dist/infrastructure/providers/provider.tokens.js';
import { configureApplication } from '../dist/app.setup.js';

dotenv.config({ path: ['.env', '../.env'], quiet: true });
const connectionString = process.env.PHASE2_TEST_DATABASE_URL ?? process.env.DATABASE_URL;
if (!connectionString) throw new Error('DATABASE_URL or PHASE2_TEST_DATABASE_URL is required; no connection string is logged.');
const schema = `phase2_test_${randomUUID().replaceAll('-', '')}`;
assert.match(schema, /^phase2_test_[a-f0-9]{32}$/);
const lockName = `phase2-lock-${schema}`;
const lockUrl = new URL(connectionString); lockUrl.searchParams.set('application_name', lockName);
let app, db, module, base, auth, records, profiles, repo, profileRepo, a, b, legacyOwner;
const deliveries = new Map(), objects = new Map(), logs = [], writes = [];
let storageFails = false, nextWrite;
const storage = {
  async putPrivateObject(request) {
    writes.push({ key: request.key, bytes: Buffer.from(request.body), type: request.contentType });
    if (nextWrite) { const action = nextWrite; nextWrite = undefined; return action(request); }
    if (storageFails) throw new Error('synthetic-private-storage-error');
    objects.set(request.key, { body: Buffer.from(request.body), contentType: request.contentType }); return {};
  },
  async getPrivateObject(key) { if (storageFails || !objects.has(key)) throw new Error('synthetic-private-storage-error'); return objects.get(key); },
  async deletePrivateObject() { throw new Error('Online object deletion is forbidden by this candidate policy.'); },
  async isAvailable() { return !storageFails; },
};
const crypto = new AuthCrypto(new ConfigService({ JWT_ACCESS_SECRET: randomBytes(48).toString('hex'), JWT_REFRESH_SECRET: randomBytes(48).toString('hex') }));
const password = 'Phase2Testing!234';
const meta = { title: 'Synthetic document', type: 'LAB_RESULT', documentDate: '2026-11-01' };
const pdf = Buffer.from('%PDF-1.7\nSynthetic test data only\n%%EOF');
const file = () => ({ originalname: 'example.pdf', mimetype: 'application/pdf', buffer: Buffer.from(pdf), size: pdf.length });
const hasCode = code => error => error?.response?.code === code;

async function active() {
  const email = `phase2-${randomUUID()}@example.test`;
  const { challenge } = await auth.register({ email, fullName: 'Synthetic Person', password, confirmPassword: password });
  await auth.verifyOtp(challenge.challengeId, deliveries.get(challenge.challengeId).code);
  const session = await auth.login({ email, password });
  return { token: session.accessToken, principal: await auth.authenticate(session.accessToken) };
}
async function json(path, owner = a, method = 'GET', body) {
  const response = await fetch(`${base}/api/v1/${path}`, { method, headers: { 'Content-Type': 'application/json', ...(owner ? { Authorization: `Bearer ${owner.token}` } : {}) }, ...(body === undefined ? {} : { body: JSON.stringify(body) }) });
  return { status: response.status, headers: response.headers, body: response.status === 204 ? null : await response.json() };
}
async function upload(owner = a, input = meta, bytes = pdf, name = 'example.pdf', mime = 'application/pdf', key = randomUUID(), extra) {
  const form = new FormData();
  for (const [field,value] of Object.entries(input)) form.append(field, value);
  if (bytes !== undefined) form.append('file', new Blob([bytes], { type: mime }), name);
  extra?.(form);
  const response = await fetch(`${base}/api/v1/medical-records`, { method: 'POST', headers: { ...(owner ? { Authorization: `Bearer ${owner.token}` } : {}), 'Idempotency-Key': key }, body: form });
  return { status: response.status, headers: response.headers, body: await response.json(), key };
}

before(async () => {
  // Only a fresh schema and synthetic records are changed. No public-schema
  // migration history or user data is reset, modified or deleted.
  const setup = new pg.Client({ connectionString, connectionTimeoutMillis: 5000 });
  await setup.connect();
  try {
    await setup.query(`CREATE SCHEMA "${schema}"`);
    await setup.query(`SET search_path TO "${schema}"`);
    const migrations = (await readdir(new URL('../prisma/migrations/', import.meta.url), { withFileTypes: true })).filter(e => e.isDirectory()).sort((a,b) => a.name.localeCompare(b.name));
    for (const entry of migrations) {
      if (entry.name === '20261130090000_phase2_profiles_documents') {
        legacyOwner = randomUUID();
        await setup.query('INSERT INTO users (id, "fullName", status, "updatedAt") VALUES ($1, $2, $3, now())', [legacyOwner, 'Legacy Synthetic', 'ACTIVE']);
        await setup.query('INSERT INTO health_profiles (id, "userId", allergies, "medicalHistory", "currentMedications", notes, "updatedAt") VALUES ($1,$2,$3,$4,$5,$6,now())', [randomUUID(), legacyOwner, [' Allergy one ', 'Allergy two'], ['History one'], ['Medicine one'], 'Legacy note']);
      }
      await setup.query(await readFile(new URL(`../prisma/migrations/${entry.name}/migration.sql`, import.meta.url), 'utf8'));
    }
  } finally { await setup.end(); }
  db = new PrismaClient({ adapter: new PrismaPg({ connectionString, max: 5 }, { schema }) });
  const locks = new PgMedicalUploadLock(new ConfigService({ DATABASE_URL: lockUrl.toString() }));
  module = await Test.createTestingModule({ imports: [AppModule] })
    .overrideProvider(PrismaService).useValue(db)
    .overrideProvider(AuthCrypto).useValue(crypto)
    .overrideProvider(MedicalUploadLock).useValue(locks)
    .overrideProvider(FILE_STORAGE).useValue(storage)
    .overrideProvider(OTP_PROVIDER).useValue({ async deliver(request) { deliveries.set(request.challengeId, request); return { accepted: true, provider: 'test-only' }; } })
    .compile();
  app = module.createNestApplication({ logger: false });
  configureApplication(app, { error(value) { logs.push(value); } });
  await app.listen(0, '127.0.0.1'); base = await app.getUrl();
  auth = module.get(AuthApplicationService);
  module.get(ConfigService).set('REGISTRATION_VERIFICATION_MODE', 'required'); records = module.get(MedicalRecordsApplicationService);
  profiles = module.get(HealthProfileApplicationService); repo = module.get(MedicalRecordsRepository); profileRepo = module.get(HealthProfileRepository);
  a = await active(); b = await active();
}, { timeout: 30000 });

after(async () => {
  await app?.close(); await db?.$disconnect();
  console.log(`Isolated Phase 2 synthetic schema retained: ${schema}`);
});

test('migration retains legacy arrays and backfills ordered structured entries', async () => {
  const p = await db.healthProfile.findUnique({ where: { userId: legacyOwner }, include: { entries: true } });
  assert.deepEqual(p.allergies, [' Allergy one ', 'Allergy two']); assert.equal(p.version, 1);
  assert.equal(p.entries.length, 4); assert.equal(p.notes, 'Legacy note');
  assert.deepEqual(p.entries.filter(e => e.kind === 'ALLERGY').sort((x,y) => x.position-y.position).map(e => e.name), ['Allergy one', 'Allergy two']);
  assert.ok(p.entries.every(e => e.notes === null && e.startDate === null && e.endDate === null));
});
test('profile GET is private, empty, owner scoped and does not create a row', async () => {
  const r = await json('health-profile'); assert.equal(r.status, 200);
  assert.equal(r.headers.get('cache-control'), 'no-store'); assert.equal(r.body.data.version, 0);
  assert.equal(await db.healthProfile.count({ where: { userId: a.principal.userId } }), 0);
  assert.equal((await json('health-profile', null)).status, 401);
});
test('concurrent first profile edits have one winner and never overwrite another account', async () => {
  const responses = await Promise.all([
    json('health-profile', a, 'PATCH', { expectedVersion: 0, allergies: [{ name: 'One', notes: null }] }),
    json('health-profile', a, 'PATCH', { expectedVersion: 0, allergies: [{ name: 'Two' }] }),
  ]);
  assert.deepEqual(responses.map(r=>r.status).sort(), [200,409]);
  assert.equal(responses.find(r=>r.status===409).body.error.code, 'VERSION_CONFLICT');
  assert.equal((await json('health-profile', b)).body.data.version, 0);
});
test('profile entries, dates and explicit clearing survive real database round trips', async () => {
  const r = await json('health-profile', a, 'PATCH', { expectedVersion: 1, birthDate: '2000-02-29', bloodType: 'AB-', sex: 'OTHER', currentMedications: [{ name: ' Example ', notes: 'Synthetic note', startDate: '2026-01-01', endDate: '2026-02-01' }] });
  assert.equal(r.status, 200); assert.equal(r.body.data.version, 2);
  assert.equal(r.body.data.birthDate, '2000-02-29'); assert.equal(r.body.data.currentMedications[0].name, 'Example');
  const clear = await json('health-profile', a, 'PATCH', { expectedVersion: 2, allergies: [], notes: null });
  assert.equal(clear.status, 200); assert.deepEqual(clear.body.data.allergies, []);
  assert.equal(clear.body.data.currentMedications.length, 1);
});
test('invalid profile dates, nested extra fields and forbidden owner fields do not change version', async () => {
  for (const patch of [{ birthDate: '2026-02-29' }, { currentMedications: [{ name: 'Example', startDate: '2026-02-02', endDate: '2026-02-01' }] }, { allergies: [{ name: 'Example', verified: true }] }, { userId: b.principal.userId, notes: 'Attempt' }]) {
    assert.equal((await json('health-profile', a, 'PATCH', { expectedVersion: 3, ...patch })).status, 400);
  }
  assert.equal((await json('health-profile')).body.data.version, 3);
});
test('profile transaction rollback preserves previous scalars, entries and version', async () => {
  const real = profileRepo.update.bind(profileRepo);
  profileRepo.update = async (...args) => { await real(...args); throw new Error('synthetic-profile-write-failure'); };
  try { assert.equal((await json('health-profile', a, 'PATCH', { expectedVersion: 3, notes: 'Must roll back', currentMedications: [] })).status, 503); }
  finally { profileRepo.update = real; }
  const current = (await json('health-profile')).body.data;
  assert.equal(current.version, 3); assert.equal(current.notes, null); assert.equal(current.currentMedications.length, 1);
});
test('profile-specific JSON cap accepts over 100 KiB while malformed/oversized bodies remain sanitized', async () => {
  const entries = Array.from({ length: 50 }, (_,i) => ({ name: `Entry ${i}`, notes: 'x'.repeat(1000) }));
  const r = await json('health-profile', b, 'PATCH', { expectedVersion: 0, allergies: entries, medicalHistory: entries, currentMedications: entries });
  assert.equal(r.status, 200);
  const huge = await json('health-profile', b, 'PATCH', { expectedVersion: 1, notes: 'private-body-marker'.repeat(20000) });
  assert.equal(huge.status, 413); assert.equal(huge.body.error.code, 'REQUEST_TOO_LARGE'); assert.equal(huge.headers.get('cache-control'), 'no-store');
  const malformed = await fetch(`${base}/api/v1/health-profile`, { method: 'PATCH', headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${b.token}` }, body: '{"notes":"private-parse-marker"' });
  assert.equal(malformed.status, 400); assert.ok(!JSON.stringify(await malformed.json()).includes('private-parse-marker'));
});
test('multipart upload publishes metadata only after storage succeeds and binary download is unwrapped', async () => {
  const r = await upload(); assert.equal(r.status, 201); assert.equal(r.headers.get('cache-control'), 'no-store');
  const d = r.body.data; assert.equal(d.sizeBytes, pdf.length); assert.equal(d.storageKey, undefined); assert.equal(d.userId, undefined);
  const response = await fetch(`${base}/api/v1/medical-records/${d.id}/content`, { headers: { Authorization: `Bearer ${a.token}` } });
  assert.equal(response.status, 200); assert.equal(response.headers.get('content-type'), 'application/pdf');
  assert.equal(response.headers.get('x-content-type-options'), 'nosniff'); assert.equal(response.headers.get('cache-control'), 'no-store');
  assert.match(response.headers.get('content-disposition'), /^attachment;/); assert.equal(Number(response.headers.get('content-length')), pdf.length);
  assert.deepEqual(Buffer.from(await response.arrayBuffer()), pdf);
});
test('PNG and both JPEG extensions round-trip with canonical MIME and safe Unicode filenames', async () => {
  const png=Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+a6WQAAAAASUVORK5CYII=','base64');
  const jpeg=Buffer.from([255,216,255,224,0,2,255,217]);
  for(const [bytes,name,mime] of [[png,'ảnh sức khỏe.png','image/png'],[jpeg,'example.jpg','image/jpeg'],[jpeg,'example.jpeg','image/jpeg']]) {
    const r=await upload(a,meta,bytes,name,mime);assert.equal(r.status,201);assert.equal(r.body.data.originalName,name);
    const response=await fetch(`${base}/api/v1/medical-records/${r.body.data.id}/content`,{headers:{Authorization:`Bearer ${a.token}`}});
    assert.equal(response.headers.get('content-type'),mime);assert.deepEqual(Buffer.from(await response.arrayBuffer()),bytes);
    assert.ok(!response.headers.get('content-disposition').includes('\n'));
  }
});
test('list response has flat pagination, literal title search, type/date filters and owner isolation', async () => {
  await upload(a, { ...meta, title: 'Literal %_ title' }); await upload(b, { ...meta, title: 'Foreign %_ title' });
  const r = await json('medical-records?q=%25_&type=LAB_RESULT&dateFrom=2026-11-01&dateTo=2026-11-01&pageSize=1');
  assert.equal(r.status, 200); assert.ok(Array.isArray(r.body.data));
  assert.deepEqual(r.body.meta, { page: 1, pageSize: 1, total: 1 }); assert.equal(r.body.data[0].title, 'Literal %_ title');
  assert.equal((await json('medical-records?q=does-not-exist')).body.meta.total, 0);
});
test('every document operation denies another owner before storage access', async () => {
  const d = (await upload()).body.data;
  const before = writes.length;
  for (const [path,method,body] of [[`medical-records/${d.id}`,'GET'],[`medical-records/${d.id}/content`,'GET'],[`medical-records/${d.id}`,'PATCH',{title:'Foreign edit'}],[`medical-records/${d.id}`,'DELETE']]) {
    const r = await json(path,b,method,body); assert.equal(r.status,404); assert.equal(r.body.error.code,'RESOURCE_NOT_FOUND');
  }
  assert.equal(writes.length,before); assert.equal((await json(`medical-records/${d.id}`)).body.data.title,meta.title);
});
test('same-key upload replays the same resource, changed input conflicts, and keys are owner scoped', async () => {
  const key = randomUUID(), first = await upload(a,meta,pdf,'example.pdf','application/pdf',key), count = writes.length;
  const replay = await upload(a,meta,pdf,'example.pdf','application/pdf',key);
  assert.equal(replay.status,201); assert.equal(replay.body.data.id,first.body.data.id); assert.equal(writes.length,count);
  const conflict = await upload(a,{...meta,title:'Different'},pdf,'example.pdf','application/pdf',key);
  assert.equal(conflict.status,409); assert.equal(conflict.body.error.code,'IDEMPOTENCY_CONFLICT');
  assert.equal((await upload(b,meta,pdf,'example.pdf','application/pdf',key)).status,201);
});
test('metadata edits never rewrite original bytes; soft deletion prevents read/download/replay resurrection', async () => {
  const r = await upload(), id = r.body.data.id, count = writes.length;
  assert.equal((await json(`medical-records/${id}`,a,'PATCH',{title:'Updated',documentDate:null})).status,200);
  assert.equal(writes.length,count);
  assert.equal((await json(`medical-records/${id}`,a,'DELETE')).status,204);
  assert.equal((await json(`medical-records/${id}`,a,'DELETE')).status,204);
  assert.equal((await json(`medical-records/${id}`)).status,404); assert.equal((await json(`medical-records/${id}/content`)).status,404);
  const replay=await upload(a,meta,pdf,'example.pdf','application/pdf',r.key); assert.equal(replay.status,410);
  assert.equal(replay.body.error.code,'RESOURCE_DELETED'); assert.equal(writes.length,count);
});
test('unsupported/mismatched files, empty files, extra parts and bad IDs never publish records', async () => {
  const count = await db.medicalDocument.count();
  assert.equal((await upload(a,meta,Buffer.from('not-pdf'))).body.error.code,'FILE_TYPE_UNSUPPORTED');
  assert.equal((await upload(a,meta,pdf,'example.png','image/png')).status,422);
  assert.equal((await upload(a,meta,Buffer.alloc(0))).status,400);
  assert.equal((await upload(a,meta,pdf,'example.pdf','application/pdf',randomUUID(), form=>form.append('file',new Blob([pdf],{type:'application/pdf'}),'extra.pdf'))).status,400);
  assert.equal((await upload(a,meta,pdf,'example.pdf','application/pdf',randomUUID(), form=>form.append('title','duplicate'))).status,400);
  assert.equal((await upload(a,meta,pdf,'example.pdf','application/pdf','invalid-key')).status,400);
  assert.equal((await json('medical-records/not-uuid')).status,400);
  assert.equal(await db.medicalDocument.count(),count);
});
test('exact decimal 10 MB is accepted and one byte over is rejected by multipart parsing', async () => {
  const exact = Buffer.alloc(MAX_FILE_BYTES,32); pdf.copy(exact); Buffer.from('\n%%EOF').copy(exact,exact.length-6);
  assert.equal((await upload(a,meta,exact)).status,201);
  const large=await upload(a,meta,Buffer.concat([exact,Buffer.from('x')]));
  assert.equal(large.status,413); assert.equal(large.body.error.code,'FILE_TOO_LARGE');
}, { timeout: 15000 });
test('storage failure leaves a recoverable intent and retry publishes one document', async () => {
  const key=randomUUID(), count=await db.medicalDocument.count(); storageFails=true;
  try { const r=await upload(a,meta,pdf,'example.pdf','application/pdf',key); assert.equal(r.status,503); assert.equal(r.body.error.code,'FILE_STORAGE_UNAVAILABLE'); }
  finally { storageFails=false; }
  assert.equal(await db.medicalDocument.count(),count);
  const op=await db.medicalUploadOperation.findUnique({where:{userId_idempotencyKey:{userId:a.principal.userId,idempotencyKey:key}}}); assert.equal(op.state,'UNCERTAIN');
  assert.equal((await upload(a,meta,pdf,'example.pdf','application/pdf',key)).status,201);
  assert.equal(await db.medicalDocument.count(),count+1);
});
test('metadata transaction failure does not publish a partial record and retry reuses its private key', async () => {
  const key=randomUUID(), count=await db.medicalDocument.count(), real=repo.complete.bind(repo);
  repo.complete=async(...args)=>{await real(...args);throw new Error('synthetic-metadata-failure');};
  try { assert.equal((await upload(a,meta,pdf,'example.pdf','application/pdf',key)).status,503); } finally { repo.complete=real; }
  assert.equal(await db.medicalDocument.count(),count);
  const objectKey=writes.at(-1).key;
  assert.equal((await upload(a,meta,pdf,'example.pdf','application/pdf',key)).status,201); assert.equal(writes.at(-1).key,objectKey);
  assert.equal(await db.medicalDocument.count(),count+1);
});
test('lost commit acknowledgement is resolved by replay without deleting or duplicating the committed object', async () => {
  const key=randomUUID(), realComplete=repo.complete.bind(repo), realRun=auth.runAuthorized.bind(auth);
  let lose=false;
  repo.complete=async(...args)=>{const result=await realComplete(...args);lose=true;return result;};
  auth.runAuthorized=async(...args)=>{const result=await realRun(...args);if(lose){lose=false;throw new Error('synthetic-lost-commit-ack');}return result;};
  try { assert.equal((await upload(a,meta,pdf,'example.pdf','application/pdf',key)).status,503); }
  finally { repo.complete=realComplete;auth.runAuthorized=realRun; }
  const count=writes.length, op=await db.medicalUploadOperation.findUnique({where:{userId_idempotencyKey:{userId:a.principal.userId,idempotencyKey:key}}}); assert.equal(op.state,'COMPLETED');
  const replay=await upload(a,meta,pdf,'example.pdf','application/pdf',key); assert.equal(replay.status,201); assert.equal(replay.body.data.id,op.documentId); assert.equal(writes.length,count);
});
test('concurrent identical upload rejects in-progress retry and transfer capacity is bounded', async () => {
  const owner=await active(), key=randomUUID(); let started, release;
  const ready=new Promise(resolve=>{started=resolve;}); const gate=new Promise(resolve=>{release=resolve;});
  nextWrite=async request=>{started();await gate;objects.set(request.key,{body:Buffer.from(request.body),contentType:request.contentType});return {};};
  const pending=upload(owner,meta,pdf,'example.pdf','application/pdf',key); await ready;
  try { const retry=await upload(owner,meta,pdf,'example.pdf','application/pdf',key); assert.equal(retry.status,409);assert.equal(retry.body.error.code,'UPLOAD_IN_PROGRESS'); }
  finally {release();}
  assert.equal((await pending).status,201);
  let done1,done2,start1,start2;
  const gates=[new Promise(r=>{done1=r;}),new Promise(r=>{done2=r;})];const signals=[new Promise(r=>{start1=r;}),new Promise(r=>{start2=r;})];
  nextWrite=async request=>{start1();await gates[0];objects.set(request.key,{body:Buffer.from(request.body),contentType:request.contentType});return {};};
  const first=upload(owner);await signals[0];
  nextWrite=async request=>{start2();await gates[1];objects.set(request.key,{body:Buffer.from(request.body),contentType:request.contentType});return {};};
  const second=upload(owner);await signals[1];
  try {const limited=await upload(owner);assert.equal(limited.status,429);assert.equal(limited.body.error.code,'FILE_TRANSFER_LIMITED');assert.equal(limited.headers.get('retry-after'),'5');}
  finally {done1();done2();}
  assert.equal((await first).status,201);assert.equal((await second).status,201);
});
test('a lost writer lock and late storage completion cannot overwrite different content or resurrect deleted metadata', async () => {
  const owner=await active(), key=randomUUID(); let started,release;
  const ready=new Promise(r=>{started=r;}), gate=new Promise(r=>{release=r;});
  nextWrite=async request=>{started();await gate;objects.set(request.key,{body:Buffer.from(request.body),contentType:request.contentType});return {};};
  const pending=records.upload(owner.principal,key,meta,file()); const rejected=assert.rejects(pending,hasCode('UPLOAD_IN_PROGRESS')); await ready;
  const fault=new pg.Client({connectionString});await fault.connect();
  try {
    const holders=await fault.query("SELECT DISTINCT a.pid FROM pg_stat_activity a JOIN pg_locks l ON l.pid=a.pid WHERE a.application_name=$1 AND l.locktype='advisory' AND l.granted",[lockName]);
    assert.equal(holders.rows.length,1);
    await fault.query('SELECT pg_terminate_backend($1)',[holders.rows[0].pid]);
  } finally {await fault.end();}
  const recovered=await records.upload(owner.principal,key,meta,file());
  await records.remove(owner.principal,recovered.id);
  release();await rejected;
  const recent=writes.slice(-2);assert.equal(recent[0].key,recent[1].key);assert.deepEqual(recent[0].bytes,recent[1].bytes);
  await assert.rejects(records.get(owner.principal,recovered.id),hasCode('RESOURCE_NOT_FOUND'));
  await assert.rejects(records.upload(owner.principal,key,meta,file()),hasCode('RESOURCE_DELETED'));
});
test('revocation during a storage write prevents metadata publication and new session can recover the same upload', async () => {
  const owner=await active(), key=randomUUID(); let started,release;
  const ready=new Promise(r=>{started=r;}),gate=new Promise(r=>{release=r;});
  nextWrite=async request=>{started();await gate;objects.set(request.key,{body:Buffer.from(request.body),contentType:request.contentType});return {};};
  const pending=records.upload(owner.principal,key,meta,file()),rejected=assert.rejects(pending,hasCode('AUTH_TOKEN_INVALID'));await ready;
  await auth.logout(owner.principal,'ALL');release();await rejected;
  const account=await db.user.findUnique({where:{id:owner.principal.userId}}),session=await auth.login({email:account.email,password});
  const principal=await auth.authenticate(session.accessToken);assert.ok((await records.upload(principal,key,meta,file())).id);
});
test('private errors and logs contain neither health values, filenames, document IDs nor provider details', async () => {
  const r=await upload(a,{...meta,title:'sensitive-title-marker'},pdf,'sensitive-filename-marker.pdf');
  const denied=await json(`medical-records/${r.body.data.id}`,b);
  await json('medical-records/private-path-marker',b);
  const extra=await json('health-profile',a,'PATCH',{expectedVersion:3,'private-field-marker':'private-value-marker'});
  assert.ok(!JSON.stringify(extra.body).includes('private-field-marker'));
  const text=JSON.stringify({logs,error:denied.body});
  for(const marker of ['sensitive-title-marker','sensitive-filename-marker','synthetic-private-storage-error','synthetic-metadata-failure','private-body-marker','private-parse-marker','private-path-marker','private-field-marker','private-value-marker',r.body.data.id]) assert.ok(!text.includes(marker));
});
test('migration preflight refuses unrepresentable legacy values without truncation or partial schema changes', async()=>{
  const preflightSchema=`${schema}_preflight`,userId=randomUUID();
  const setup=new pg.Client({connectionString});await setup.connect();
  try {
    await setup.query(`CREATE SCHEMA "${preflightSchema}"`);await setup.query(`SET search_path TO "${preflightSchema}"`);
    const dirs=(await readdir(new URL('../prisma/migrations/',import.meta.url),{withFileTypes:true})).filter(e=>e.isDirectory()).sort((a,b)=>a.name.localeCompare(b.name));
    for(const entry of dirs.filter(e=>e.name<'20261130090000_phase2_profiles_documents')) await setup.query(await readFile(new URL(`../prisma/migrations/${entry.name}/migration.sql`,import.meta.url),'utf8'));
    await setup.query('INSERT INTO users (id,"fullName","updatedAt") VALUES ($1,$2,now())',[userId,'Synthetic preflight']);
    await setup.query('INSERT INTO health_profiles (id,"userId",allergies,"updatedAt") VALUES ($1,$2,$3,now())',[randomUUID(),userId,['x'.repeat(151)]]);
    const migration=await readFile(new URL('../prisma/migrations/20261130090000_phase2_profiles_documents/migration.sql',import.meta.url),'utf8');
    await assert.rejects(setup.query(migration),error=>error.code==='P0001'&&!error.message.includes('x'.repeat(151)));
    await setup.query('ROLLBACK');
    const values=await setup.query('SELECT char_length(allergies[1]) AS size FROM health_profiles');assert.equal(values.rows[0].size,151);
    const columns=await setup.query('SELECT count(*)::int AS count FROM information_schema.columns WHERE table_schema=$1 AND table_name=$2 AND column_name=$3',[preflightSchema,'health_profiles','version']);assert.equal(columns.rows[0].count,0);
  } finally {await setup.end();}
  console.log(`Synthetic preflight schema retained: ${preflightSchema}`);
});
