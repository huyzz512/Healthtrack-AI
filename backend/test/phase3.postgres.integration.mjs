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
import { BodyMetricsRepository } from '../dist/modules/body-metrics/body-metrics.port.js';
import { VitalSignsRepository } from '../dist/modules/vital-signs/vital-signs.port.js';
import { BodyMetricsApplicationService } from '../dist/modules/body-metrics/body-metrics.service.js';
import { MeasurementClock } from '../dist/common/measurements/measurement.js';
import { OTP_PROVIDER } from '../dist/infrastructure/providers/provider.tokens.js';
import { configureApplication } from '../dist/app.setup.js';

dotenv.config({ path: ['.env','../.env'], quiet:true });
const connectionString=process.env.PHASE3_TEST_DATABASE_URL ?? process.env.DATABASE_URL;
if(!connectionString) throw new Error('DATABASE_URL or PHASE3_TEST_DATABASE_URL required; no connection string is logged.');
const schema=`phase3_test_${randomUUID().replaceAll('-','')}`;
assert.match(schema,/^phase3_test_[a-f0-9]{32}$/);
const now=new Date('2026-11-30T00:00:00.000Z'), clock={now:()=>now};
const body={heightCm:170,weightKg:65,measuredAt:'2026-11-01T00:00:00Z'};
const vital={heartRateBpm:70,measuredAt:body.measuredAt};
const cases=[['body-metrics','bodyMetric',body,BodyMetricsRepository],['vital-signs','vitalSign',vital,VitalSignsRepository]];
const password='Phase3Synthetic!234', deliveries=new Map(), logs=[];
const crypto=new AuthCrypto(new ConfigService({JWT_ACCESS_SECRET:randomBytes(48).toString('hex'),JWT_REFRESH_SECRET:randomBytes(48).toString('hex')}));
let app,db,module,auth,base,a,b,legacyOwner;
const beforeRows={},afterRows={};
async function active() {
  const email=`phase3-${randomUUID()}@example.test`;
  const {challenge}=await auth.register({email,fullName:'Synthetic Phase Three',password,confirmPassword:password});
  await auth.verifyOtp(challenge.challengeId,deliveries.get(challenge.challengeId).code);
  const session=await auth.login({email,password});
  return {token:session.accessToken,principal:await auth.authenticate(session.accessToken)};
}
async function request(path,owner=a,method='GET',input,key) {
  const response=await fetch(`${base}/api/v1/${path}`,{method,headers:{'Content-Type':'application/json',...(owner?{Authorization:`Bearer ${owner.token}`} : {}),...(key?{'Idempotency-Key':key}:{})},...(input===undefined?{}:{body:JSON.stringify(input)})});
  return {status:response.status,headers:response.headers,body:response.status===204?null:await response.json()};
}
const post=(path,input,owner=a,key=randomUUID())=>request(path,owner,'POST',input,key);
function ok(response,status=201) {assert.equal(response.status,status,JSON.stringify(response.body));return response.body?.data;}

before(async()=>{
  const setup=new pg.Client({connectionString,connectionTimeoutMillis:5000});
  await setup.connect();
  try {
    await setup.query(`CREATE SCHEMA "${schema}"`);
    await setup.query(`SET search_path TO "${schema}"`);
    for(const entry of (await readdir(new URL('../prisma/migrations/',import.meta.url),{withFileTypes:true})).filter(e=>e.isDirectory()).sort((a,b)=>a.name.localeCompare(b.name))) {
      if(entry.name==='20261130120000_phase3_measurement_metadata') {
        legacyOwner=randomUUID();
        await setup.query('INSERT INTO users (id,"fullName",status,"updatedAt") VALUES ($1,$2,$3,now())',[legacyOwner,'Synthetic Legacy','ACTIVE']);
        for(const source of ['USER_INPUT','HEALTH_CONNECT','IMPORTED','SYSTEM_GENERATED']) {
          // Partial historical rows and sub-millisecond timestamps must survive.
          await setup.query('INSERT INTO body_metrics (id,"userId","heightCm","weightKg",bmi,"measuredAt","sourceType","sourceApp","sourceDevice","sourceRecordId","updatedAt") VALUES ($1,$2,NULL,65.12,NULL,$3,$4,$5,$6,$7,$3)',[randomUUID(),legacyOwner,'2026-11-01T00:00:00.123456Z',source,'Synthetic App','Synthetic Device',`legacy-${source}`]);
          await setup.query('INSERT INTO vital_signs (id,"userId","heartRateBpm","bodyTemperatureCelsius","measuredAt","sourceType","sourceRecordId","updatedAt") VALUES ($1,$2,NULL,36.55,$3,$4,$5,$3)',[randomUUID(),legacyOwner,'2026-11-01T00:00:00.123456Z',source,`legacy-${source}`]);
        }
        for(const table of ['body_metrics','vital_signs']) beforeRows[table]=(await setup.query(`SELECT to_jsonb(t) AS row FROM ${table} t ORDER BY id`)).rows;
      }
      await setup.query(await readFile(new URL(`../prisma/migrations/${entry.name}/migration.sql`,import.meta.url),'utf8'));
    }
    for(const table of ['body_metrics','vital_signs']) afterRows[table]=(await setup.query(`SELECT to_jsonb(t) - ARRAY['version','deletedAt','idempotencyKey','creationDigest']::text[] AS row FROM ${table} t ORDER BY id`)).rows;
  } finally {await setup.end();}
  db=new PrismaClient({adapter:new PrismaPg({connectionString,max:5},{schema})});
  module=await Test.createTestingModule({imports:[AppModule]})
    .overrideProvider(PrismaService).useValue(db)
    .overrideProvider(AuthCrypto).useValue(crypto)
    .overrideProvider(MeasurementClock).useValue(clock)
    .overrideProvider(OTP_PROVIDER).useValue({async deliver(r){deliveries.set(r.challengeId,r);return {accepted:true,provider:'test-only'};}})
    .compile();
  app=module.createNestApplication({logger:false});
  configureApplication(app,{error(value){logs.push(value);}});
  await app.listen(0,'127.0.0.1');base=await app.getUrl();auth=module.get(AuthApplicationService); module.get(ConfigService).set('REGISTRATION_VERIFICATION_MODE','required');
  a=await active();b=await active();
},{timeout:30000});
after(async()=>{await app?.close();await db?.$disconnect();console.log(`Isolated Phase 3 synthetic schema retained: ${schema}`);});

test('additive migration preserves every legacy value, null, provenance and microsecond timestamp',async()=>{
  assert.deepEqual(afterRows,beforeRows);
  for(const delegate of ['bodyMetric','vitalSign']) {
    const rows=await db[delegate].findMany({where:{userId:legacyOwner}});
    assert.equal(rows.length,4);assert.ok(rows.every(r=>r.version===1 && r.deletedAt===null && r.idempotencyKey===null && r.creationDigest===null));
  }
});
test('database enforces metadata pairs, positive versions and existing source uniqueness',async()=>{
  for(const delegate of ['bodyMetric','vitalSign']) {
    const seed={userId:legacyOwner,measuredAt:new Date(body.measuredAt),sourceType:'USER_INPUT'};
    for(const extra of [{version:0},{idempotencyKey:randomUUID()},{creationDigest:'a'.repeat(64)},{idempotencyKey:randomUUID(),creationDigest:'invalid'},{sourceType:'IMPORTED',idempotencyKey:randomUUID(),creationDigest:'a'.repeat(64)}]) {
      await assert.rejects(db[delegate].create({data:{...seed,...extra}}));
    }
    await assert.rejects(db[delegate].create({data:{...seed,sourceType:'HEALTH_CONNECT',sourceRecordId:'legacy-HEALTH_CONNECT'}}),e=>e.code==='P2002');
  }
});

for(const [path,delegate,input,token] of cases) {
  test(`${path}: authenticated empty history, private envelopes and canonical number/time serialization`,async()=>{
    const empty=await request(path);ok(empty,200);assert.deepEqual(empty.body,{data:[],meta:{page:1,pageSize:20,total:0}});
    assert.equal(empty.headers.get('cache-control'),'no-store');
    const anonymous=await request(path,null);assert.equal(anonymous.status,401);assert.equal(anonymous.headers.get('cache-control'),'no-store');
    const d=ok(await post(path,input));assert.equal(d.version,1);assert.equal(d.sourceType,'USER_INPUT');assert.equal(d.measuredAt,'2026-11-01T00:00:00.000Z');
    for(const field of ['userId','creationDigest','idempotencyKey','deletedAt','values']) assert.equal(d[field],undefined);
    if(delegate==='bodyMetric'){assert.equal(d.bmi,22.49);assert.equal(typeof d.weightKg,'number');}
    else {assert.equal(d.heartRateBpm,70);assert.equal(d.oxygenSaturationPercent,null);}
  });
  test(`${path}: all operations isolate another owner and reject client-owned metadata`,async()=>{
    const d=ok(await post(path,input));
    for(const [method,patch] of [['GET',undefined],['PATCH',{expectedVersion:1,measuredAt:input.measuredAt}],['DELETE',{expectedVersion:1}]]) {
      const r=await request(`${path}/${d.id}`,b,method,patch);assert.equal(r.status,404);assert.equal(r.body.error.code,'RESOURCE_NOT_FOUND');
    }
    for(const extra of [{userId:b.principal.userId},{sourceType:'HEALTH_CONNECT'},{version:7},{sourceRecordId:'fake'},{creationDigest:'a'.repeat(64)}]) assert.equal((await post(path,{...input,...extra})).status,400);
    assert.equal((await request(`${path}/${d.id}`)).body.data.version,1);
  });
  test(`${path}: simultaneous identical retries create once; key is scoped to the owner`,async()=>{
    const key=randomUUID(),responses=await Promise.all(Array.from({length:6},()=>post(path,input,a,key)));
    responses.forEach(r=>ok(r));assert.equal(new Set(responses.map(r=>r.body.data.id)).size,1);
    assert.equal(await db[delegate].count({where:{userId:a.principal.userId,idempotencyKey:key}}),1);
    const conflict=await post(path,{...input,measuredAt:'2026-11-02T00:00:00Z'},a,key);
    assert.equal(conflict.status,409);assert.equal(conflict.body.error.code,'IDEMPOTENCY_CONFLICT');
    assert.notEqual(ok(await post(path,input,b,key)).id,responses[0].body.data.id);
  });
  test(`${path}: version CAS has one concurrent winner and original retry returns edited state`,async()=>{
    const key=randomUUID(),d=ok(await post(path,input,a,key));
    const results=await Promise.all(['2026-11-03T00:00:00Z','2026-11-04T00:00:00Z'].map(measuredAt=>request(`${path}/${d.id}`,a,'PATCH',{expectedVersion:1,measuredAt})));
    assert.deepEqual(results.map(r=>r.status).sort(),[200,409]);
    assert.equal(results.find(r=>r.status===409).body.error.code,'VERSION_CONFLICT');
    const winner=results.find(r=>r.status===200).body.data;assert.equal(winner.version,2);
    assert.deepEqual(ok(await post(path,{...input,measuredAt:'2026-11-01T00:00:00.000Z'},a,key)),winner);
  });
  test(`${path}: soft deletion is versioned, repeatable and cannot be resurrected by retries`,async()=>{
    const key=randomUUID(),d=ok(await post(path,input,a,key));
    assert.equal((await request(`${path}/${d.id}`,a,'DELETE',{expectedVersion:2})).status,409);
    assert.equal((await request(`${path}/${d.id}`,a,'DELETE',{expectedVersion:1})).status,204);
    assert.equal((await request(`${path}/${d.id}`,a,'DELETE',{expectedVersion:1})).status,204);
    assert.equal((await request(`${path}/${d.id}`)).status,404);
    assert.equal((await request(`${path}/${d.id}`,a,'PATCH',{expectedVersion:2,measuredAt:input.measuredAt})).status,404);
    const replay=await post(path,input,a,key);assert.equal(replay.status,410);assert.equal(replay.body.error.code,'RESOURCE_DELETED');
    const stored=await db[delegate].findUnique({where:{id:d.id}});assert.equal(stored.version,2);assert.ok(stored.deletedAt);assert.equal(stored.sourceType,'USER_INPUT');
    assert.ok(!(await request(path)).body.data.some(r=>r.id===d.id));
  });
  test(`${path}: edit/delete race commits exactly one mutation`,async()=>{
    const d=ok(await post(path,input));
    const responses=await Promise.all([request(`${path}/${d.id}`,a,'PATCH',{expectedVersion:1,measuredAt:'2026-11-03T00:00:00Z'}),request(`${path}/${d.id}`,a,'DELETE',{expectedVersion:1})]);
    assert.equal(responses.filter(r=>r.status<300).length,1);assert.ok(responses.some(r=>[404,409].includes(r.status)));
    assert.equal((await db[delegate].findUnique({where:{id:d.id}})).version,2);
  });
  test(`${path}: all non-manual sources remain readable and immutable`,async()=>{
    for(const sourceType of ['HEALTH_CONNECT','IMPORTED','SYSTEM_GENERATED']) {
      const r=await db[delegate].create({data:{userId:a.principal.userId,measuredAt:new Date(input.measuredAt),sourceType,sourceApp:'Synthetic App',sourceDevice:'Synthetic Device',sourceRecordId:randomUUID(),...(delegate==='bodyMetric'?{weightKg:65.12}:{bodyTemperatureCelsius:36.55})}});
      const data=ok(await request(`${path}/${r.id}`),200);assert.equal(data.sourceType,sourceType);assert.equal(data.sourceApp,'Synthetic App');
      if(delegate==='bodyMetric'){assert.equal(data.heightCm,null);assert.equal(data.bmi,null);}
      else {assert.equal(data.heartRateBpm,null);assert.equal(data.bodyTemperatureCelsius,36.55);}
      for(const method of ['PATCH','DELETE']) {const result=await request(`${path}/${r.id}`,a,method,{expectedVersion:1,...(method==='PATCH'?{measuredAt:input.measuredAt}:{})});assert.equal(result.status,403);assert.equal(result.body.error.code,'FORBIDDEN_RESOURCE');}
      assert.equal((await db[delegate].findUnique({where:{id:r.id}})).version,1);
    }
  });
  test(`${path}: transaction failure rolls back insert/update; same key recovers`,async()=>{
    const repo=module.get(token),realCreate=repo.create.bind(repo),key=randomUUID();
    repo.create=async(...args)=>{await realCreate(...args);throw new Error('private-rollback-marker');};
    try {assert.equal((await post(path,input,a,key)).status,503);}finally{repo.create=realCreate;}
    assert.equal(await db[delegate].count({where:{userId:a.principal.userId,idempotencyKey:key}}),0);
    const d=ok(await post(path,input,a,key)),realUpdate=repo.update.bind(repo);
    repo.update=async(...args)=>{await realUpdate(...args);throw new Error('private-rollback-marker');};
    try {assert.equal((await request(`${path}/${d.id}`,a,'PATCH',{expectedVersion:1,measuredAt:'2026-11-06T00:00:00Z'})).status,503);}finally{repo.update=realUpdate;}
    const unchanged=ok(await request(`${path}/${d.id}`),200);assert.equal(unchanged.version,1);assert.equal(unchanged.measuredAt,d.measuredAt);
  });
  test(`${path}: lost commit acknowledgement retries without duplicate insertion`,async()=>{
    const real=auth.runAuthorized.bind(auth),key=randomUUID();let fail=true;
    auth.runAuthorized=async(...args)=>{const result=await real(...args);if(fail){fail=false;throw new Error('synthetic-lost-ack');}return result;};
    try {assert.equal((await post(path,input,a,key)).status,503);}finally{auth.runAuthorized=real;}
    ok(await post(path,input,a,key));assert.equal(await db[delegate].count({where:{userId:a.principal.userId,idempotencyKey:key}}),1);
  });
}

test('same idempotency key is independent between the two measurement collections',async()=>{
  const key=randomUUID();ok(await post('body-metrics',body,a,key));ok(await post('vital-signs',vital,a,key));
});
test('body dimension edits persist recomputed BMI with exact midpoint rounding',async()=>{
  const d=ok(await post('body-metrics',{...body,heightCm:200,weightKg:40.02}));assert.equal(d.bmi,10.01);
  const edited=ok(await request(`body-metrics/${d.id}`,a,'PATCH',{expectedVersion:1,weightKg:70}),200);
  assert.equal(edited.bmi,17.5);assert.equal(edited.heightCm,200);assert.equal(edited.version,2);
});
test('vital PATCH enforces the merged BP pair and prevents clearing the last reading',async()=>{
  const d=ok(await post('vital-signs',{...vital,systolicMmHg:120,diastolicMmHg:80}));
  assert.equal((await request(`vital-signs/${d.id}`,a,'PATCH',{expectedVersion:1,systolicMmHg:70})).status,422);
  assert.equal((await request(`vital-signs/${d.id}`,a,'PATCH',{expectedVersion:1,systolicMmHg:null})).status,422);
  const cleared=ok(await request(`vital-signs/${d.id}`,a,'PATCH',{expectedVersion:1,systolicMmHg:null,diastolicMmHg:null}),200);
  assert.equal(cleared.heartRateBpm,70);assert.equal(cleared.systolicMmHg,null);
  assert.equal((await request(`vital-signs/${d.id}`,a,'PATCH',{expectedVersion:2,heartRateBpm:null})).status,422);
});
test('history uses half-open UTC intervals, stable tie order, pagination and source filters',async()=>{
  const ids=['00000000-0000-0000-0000-000000000111','00000000-0000-0000-0000-000000000222'];
  for(const id of ids)await db.bodyMetric.create({data:{id,userId:a.principal.userId,weightKg:70,sourceType:'IMPORTED',measuredAt:new Date('2026-11-10T00:00:00Z')}});
  await db.bodyMetric.create({data:{userId:a.principal.userId,weightKg:70,sourceType:'IMPORTED',measuredAt:new Date('2026-11-11T00:00:00Z')}});
  const query='body-metrics?from=2026-11-10T00:00:00Z&to=2026-11-11T00:00:00Z&sourceType=IMPORTED&pageSize=1';
  const first=await request(query),second=await request(`${query}&page=2`);ok(first,200);ok(second,200);
  assert.deepEqual(first.body.meta,{page:1,pageSize:1,total:2});assert.equal(first.body.data[0].id,ids[1]);assert.equal(second.body.data[0].id,ids[0]);
  assert.equal((await request(`${query}&page=3`)).body.data.length,0);
});
test('vital metric filters select actual values and retain other values in the same row',async()=>{
  const values={heartRateBpm:80,systolicMmHg:120,diastolicMmHg:80,bodyTemperatureCelsius:36.55,respiratoryRatePerMin:12.25,oxygenSaturationPercent:99.5};
  const row=await db.vitalSign.create({data:{userId:b.principal.userId,sourceType:'IMPORTED',measuredAt:new Date('2026-11-15T00:00:00Z'),...values}});
  await db.vitalSign.create({data:{userId:b.principal.userId,sourceType:'IMPORTED',measuredAt:row.measuredAt,systolicMmHg:120}});
  for(const metric of ['HEART_RATE','BLOOD_PRESSURE','BODY_TEMPERATURE','RESPIRATORY_RATE','OXYGEN_SATURATION']) {
    const r=await request(`vital-signs?sourceType=IMPORTED&metric=${metric}`,b);ok(r,200);assert.equal(r.body.meta.total,1);assert.equal(r.body.data[0].id,row.id);
    for(const [key,value]of Object.entries(values))assert.equal(r.body.data[0][key],value);
  }
});
test('HTTP validation rejects time, units, precision, unknown/duplicate queries and invalid mutation bodies',async()=>{
  for(const [path,,input]of cases) {
    for(const measuredAt of ['2026-02-29T00:00:00Z','2026-11-01T00:00:00+00:00','2026-11-01T00:00:00.1234Z']) assert.equal((await post(path,{...input,measuredAt})).status,400);
    assert.equal((await post(path,{...input,measuredAt:new Date(+now+1).toISOString()})).status,422);
    assert.equal((await request(path,a,'POST',input)).status,400);
    for(const query of ['page=0','pageSize=101','page=1&page=2','from=2026-11-01','sourceType=OTHER','unexpected=private-query-marker'])assert.equal((await request(`${path}?${query}`)).status,400);
    const d=ok(await post(path,input));
    for(const patch of [{expectedVersion:1},{expectedVersion:'1',measuredAt:input.measuredAt},{expectedVersion:1,sourceType:'USER_INPUT'}])assert.equal((await request(`${path}/${d.id}`,a,'PATCH',patch)).status,400);
    assert.equal((await request(`${path}/${d.id}`,a,'DELETE')).status,400);
  }
  assert.equal((await post('body-metrics',{...body,heightCm:'170'})).status,400);
  assert.equal((await post('body-metrics',{...body,heightCm:170.001})).status,422);
  assert.equal((await post('vital-signs',{...vital,bodyTemperatureFahrenheit:98.6})).status,400);
  assert.equal((await post('vital-signs',{...vital,heartRateBpm:70.1})).status,422);
});
test('malformed/oversized JSON and sensitive invalid paths stay private in errors and logs',async()=>{
  for(const [path,,input]of cases) {
    const malformed=await fetch(`${base}/api/v1/${path}`,{method:'POST',headers:{'Content-Type':'application/json',Authorization:`Bearer ${a.token}`},body:'{"private-parse-marker":'});
    assert.equal(malformed.status,400);assert.equal(malformed.headers.get('cache-control'),'no-store');assert.ok(!JSON.stringify(await malformed.json()).includes('private-parse-marker'));
    const huge=await post(path,{...input,notes:'private-size-marker'.repeat(10000)});assert.equal(huge.status,413);assert.equal(huge.body.error.code,'REQUEST_TOO_LARGE');assert.equal(huge.headers.get('cache-control'),'no-store');
    const invalid=await request(`${path}/private-reading-marker?query=private-query-marker`);assert.equal(invalid.status,400);assert.equal(invalid.body.error.details,null);
    assert.ok(logs.some(l=>l.path===`/api/v1/${path}/:id`));
  }
  assert.ok(!JSON.stringify(logs).includes('private-'));assert.ok(!JSON.stringify(logs).includes('Synthetic Device'));
});
test('session revoked after HTTP guard is rechecked before the authorized mutation',async()=>{
  const owner=await active(),real=auth.runAuthorized.bind(auth),key=randomUUID();let release,reached;
  const gate=new Promise(resolve=>{release=resolve;}),entered=new Promise(resolve=>{reached=resolve;});
  auth.runAuthorized=async(...args)=>{reached();await gate;return real(...args);};
  try {
    const pending=post('body-metrics',body,owner,key);await entered;
    await auth.logout(owner.principal,'ALL');release();assert.equal((await pending).status,401);
    await assert.rejects(module.get(BodyMetricsApplicationService).list(owner.principal,{}),e=>e.response.code==='AUTH_TOKEN_INVALID');
    assert.equal(await db.bodyMetric.count({where:{userId:owner.principal.userId}}),0);
  } finally {release();auth.runAuthorized=real;}
});
