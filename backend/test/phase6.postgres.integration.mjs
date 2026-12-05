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
import { HealthSyncClock, HealthSyncRepository } from '../dist/modules/health-sync/health-sync.port.js';
import { nanos } from '../dist/modules/health-sync/health-sync.input.js';
import { OTP_PROVIDER } from '../dist/infrastructure/providers/provider.tokens.js';
import { configureApplication } from '../dist/app.setup.js';

dotenv.config({path:['.env','../.env'],quiet:true});
const connectionString=process.env.PHASE6_TEST_DATABASE_URL??process.env.DATABASE_URL;
if(!connectionString)throw new Error('Phase 6 requires PostgreSQL; connection string is never logged.');
const schema=`phase6_test_${randomUUID().replaceAll('-','')}`;assert.match(schema,/^phase6_test_[a-f0-9]{32}$/);
const f=JSON.parse(await readFile(new URL('./fixtures/phase6-contract.json',import.meta.url),'utf8')),all=Object.keys(f.payloads);
let timestamp=Date.parse('2026-12-05T12:00:00Z');const clock={now:()=>new Date(timestamp)};
const password='Phase6Synthetic!234',deliveries=new Map(),logs=[],beforeRows={},afterRows={};
const crypto=new AuthCrypto(new ConfigService({JWT_ACCESS_SECRET:randomBytes(48).toString('hex'),JWT_REFRESH_SECRET:randomBytes(48).toString('hex')}));
let app,db,module,base,auth,a,b;
async function active(){const email=`phase6-${randomUUID()}@example.test`;const {challenge:c}=await auth.register({email,fullName:'Synthetic Phase Six',password,confirmPassword:password});await auth.verifyOtp(c.challengeId,deliveries.get(c.challengeId).code);const session=await auth.login({email,password});return {token:session.accessToken,principal:await auth.authenticate(session.accessToken)};}
async function request(path,owner=a,method='GET',input,key){const r=await fetch(`${base}/api/v1/health-sync/${path}`,{method,headers:{'Content-Type':'application/json',...(owner?{Authorization:`Bearer ${owner.token}`} : {}),...(key?{'Idempotency-Key':key}:{})},...(input===undefined?{}:{body:JSON.stringify(input)})});return {status:r.status,headers:r.headers,body:await r.json()};}
const post=(path,input,owner=a,key=randomUUID())=>request(path,owner,'POST',input,key);
function ok(r,status=200){assert.equal(r.status,status,JSON.stringify(r.body));assert.equal(r.headers.get('cache-control'),'no-store');return r.body.data;}
function error(r,status,code){assert.equal(r.status,status,JSON.stringify(r.body));assert.equal(r.body.error.code,code);assert.equal(r.body.error.details,null);assert.equal(r.headers.get('cache-control'),'no-store');return r;}
const config=(scope=all)=>({installationId:randomUUID(),allowedDataTypes:scope,consentPolicyVersion:f.policy});
async function connect(owner=a,scope=all){return ok(await post('connections',config(scope),owner),201);}
async function fresh(scope=all){const owner=await active();return {owner,c:await connect(owner,scope)};}
const upsert=(type='WEIGHT',sourceRecordId=randomUUID(),extra={})=>({changeId:randomUUID(),operation:'UPSERT',sourceRecordId,sourceApp:f.sourceApp,sourceDeviceType:null,sourceModifiedAt:f.sourceModifiedAt,payload:structuredClone(f.payloads[type]),...extra});
const del=id=>({changeId:randomUUID(),operation:'DELETE',sourceRecordId:id});
const envelope=(type,sequence,entries,snapshotId=null,connectionVersion=1)=>({recordType:type,connectionVersion,sequence,snapshotId,changes:entries});
const batch=(c,owner,body,key=randomUUID())=>post(`connections/${c.id}/batches`,body,owner,key);
const state=async(c,owner)=>ok(await request(`connections/${c.id}/status`,owner));
const list=(c,owner,type='WEIGHT',extra={})=>request(`records?${new URLSearchParams({connectionId:c.id,recordType:type,...extra})}`,owner);
const start=(c,owner,type='WEIGHT',extra={},key=randomUUID())=>post(`connections/${c.id}/reconciliations`,{recordType:type,connectionVersion:c.version,from:f.from,to:f.to,...extra},owner,key);
const complete=(c,owner,s,seq,count,action='COMPLETE',key=randomUUID())=>post(`connections/${c.id}/reconciliations/${s.snapshotId}/complete`,{connectionVersion:c.version,expectedNextSequence:seq,action,observedRecordCount:count},owner,key);

before(async()=>{
 const setup=new pg.Client({connectionString,connectionTimeoutMillis:5000});await setup.connect();
 try{
  await setup.query(`CREATE SCHEMA "${schema}"`);await setup.query(`SET search_path TO "${schema}"`);
  for(const entry of (await readdir(new URL('../prisma/migrations/',import.meta.url),{withFileTypes:true})).filter(e=>e.isDirectory()).sort((a,b)=>a.name.localeCompare(b.name))){
   if(entry.name==='20261205020000_phase6_health_connect'){
    const userId=randomUUID();await setup.query('INSERT INTO users(id,"fullName",status,"updatedAt") VALUES($1,$2,$3,now())',[userId,'Synthetic Legacy','ACTIVE']);
    await setup.query('INSERT INTO health_sync_records(id,"userId","clientSyncId","dataType","sourceRecordId","eventTime","payloadHash") VALUES($1,$2,$3,$4,$5,$6,$7)',[randomUUID(),userId,'old-client','legacy-type','old-source','2026-11-01T00:00:00.123456Z','old-hash']);
    await setup.query('INSERT INTO body_metrics(id,"userId","weightKg","heightCm","bmi","measuredAt","sourceType","updatedAt") VALUES($1,$2,$3,$4,$5,$6,$7,$6)',[randomUUID(),userId,'68.51','172.12','23.13','2026-11-01T00:00:00.654321Z','USER_INPUT']);
    for(const table of ['users','health_sync_records','body_metrics'])beforeRows[table]=(await setup.query(`SELECT to_jsonb(t) AS row FROM ${table} t ORDER BY id`)).rows;
   }
   await setup.query(await readFile(new URL(`../prisma/migrations/${entry.name}/migration.sql`,import.meta.url),'utf8'));
  }
  for(const table of Object.keys(beforeRows))afterRows[table]=(await setup.query(`SELECT to_jsonb(t) AS row FROM ${table} t ORDER BY id`)).rows;
 }finally{await setup.end();}
 db=new PrismaClient({adapter:new PrismaPg({connectionString,max:5},{schema})});
 module=await Test.createTestingModule({imports:[AppModule]}).overrideProvider(PrismaService).useValue(db).overrideProvider(AuthCrypto).useValue(crypto).overrideProvider(HealthSyncClock).useValue(clock)
  .overrideProvider(OTP_PROVIDER).useValue({async deliver(r){deliveries.set(r.challengeId,r);return {accepted:true,provider:'test-only'};}}).compile();
 app=module.createNestApplication({logger:false});configureApplication(app,{error(value){logs.push(value);}});await app.listen(0,'127.0.0.1');base=await app.getUrl();auth=module.get(AuthApplicationService);module.get(ConfigService).set('REGISTRATION_VERIFICATION_MODE','required');a=await active();b=await active();
},{timeout:30000});
after(async()=>{await app?.close();await db?.$disconnect();console.log(`Isolated Phase 6 synthetic schema retained: ${schema}`);});

test('additive migration preserves legacy rows, precision, ownership, status and microsecond timestamps',()=>assert.deepEqual(afterRows,beforeRows));
test('connections require live auth, explicit nonempty scope, policy and UUID retry header',async()=>{
 error(await request('connections',null),401,'AUTH_TOKEN_INVALID');
 for(const body of [config([]),{...config(),consentPolicyVersion:'unapproved'},{...config(),userId:b.principal.userId},config(['UNKNOWN'])])error(await post('connections',body),400,'VALIDATION_FAILED');
 error(await request('connections',a,'POST',config()),400,'VALIDATION_FAILED');
 const r=await request('connections');ok(r);assert.deepEqual(r.body,{data:[],meta:{page:1,pageSize:20,total:0}});
});
test('connection retries, concurrent creation, owner scoping and one-active-device constraint',async()=>{
 const body=config(),key=randomUUID(),race=await Promise.all(Array.from({length:5},()=>post('connections',body,a,key))),rows=race.map(r=>ok(r,201));assert.equal(new Set(rows.map(r=>r.id)).size,1);assert.deepEqual(Object.keys(rows[0]).sort(),Object.keys(f.connection.data).sort());
 assert.notEqual(ok(await post('connections',body,b,key),201).id,rows[0].id);
 error(await post('connections',{...body,installationId:randomUUID()},a,key),409,'IDEMPOTENCY_CONFLICT');error(await post('connections',config()),409,'VERSION_CONFLICT');
 assert.equal(await db.healthSyncConsentEvent.count({where:{connectionId:rows[0].id}}),1);assert.equal((await state(rows[0],a)).streams.length,6);
});
for(const type of all)test(`${type}: complete source payload, nanoseconds and units round-trip without manual projection`,async()=>{
 const {owner,c}=await fresh([type]),change=upsert(type),r=ok(await batch(c,owner,envelope(type,1,[change])));assert.equal(r.counts.applied,1);
 const id=r.results[0].resourceId,row=ok(await request(`records/${id}`,owner));assert.deepEqual(row.payload,change.payload);assert.equal(row.sourceModifiedAt,f.sourceModifiedAt);assert.equal(row.sourceApp,f.sourceApp);assert.equal(row.sourceType,'HEALTH_CONNECT');assert.equal(row.sourceDeviceType,null);assert.equal(row.version,1);assert.equal(row.userId,undefined);assert.equal(row.payloadDigest,undefined);
 const records=await list(c,owner,type);ok(records);assert.equal(records.body.meta.total,1);assert.equal(records.body.data[0].payload,undefined);assert.equal(records.body.data[0].samples,undefined);assert.equal(records.body.data[0].stages,undefined);
 for(const delegate of ['bodyMetric','vitalSign','workoutSession'])assert.equal(await db[delegate].count({where:{userId:owner.principal.userId}}),0);
 const stored=await db.healthSyncImportedRecord.findUnique({where:{id}});assert.equal(stored.sourceModifiedNs.toFixed(0),nanos(f.sourceModifiedAt).toString());
});
test('owned connection/snapshot/record reads and writes cannot be accessed through foreign IDs',async()=>{
 const {owner,c}=await fresh(),entry=upsert(),r=ok(await batch(c,owner,envelope('WEIGHT',1,[entry]))),s=ok(await start(c,owner),201);
 for(const path of [`connections/${c.id}/status`,`records/${r.results[0].resourceId}`,`records?connectionId=${c.id}&recordType=WEIGHT`])error(await request(path,b),404,'RESOURCE_NOT_FOUND');
 error(await request(`connections/${c.id}`,b,'PATCH',{expectedVersion:1,status:'DISCONNECTED'}),404,'RESOURCE_NOT_FOUND');error(await batch(c,b,envelope('WEIGHT',2,[])),404,'RESOURCE_NOT_FOUND');error(await complete(c,b,s,2,0),404,'RESOURCE_NOT_FOUND');
 assert.equal((await state(c,owner)).connection.status,'ACTIVE');
});
test('lost ACK and parallel identical batches replay the immutable receipt without version increments',async()=>{
 const {owner,c}=await fresh(),key=randomUUID(),change=upsert('WEIGHT',randomUUID(),{payload:{...f.payloads.WEIGHT,time:'2026-12-01T03:00:00Z'}}),body=envelope('WEIGHT',1,[change]);
 const rs=await Promise.all(Array.from({length:6},()=>batch(c,owner,body,key))),first=ok(rs[0]);for(const r of rs)assert.deepEqual(ok(r),first);assert.deepEqual(Object.keys(first).sort(),Object.keys(f.receipt.data).sort());assert.deepEqual(Object.keys(first.results[0]).sort(),Object.keys(f.receipt.data.results[0]).sort());
 const same=structuredClone(body);same.changes[0].payload.time='2026-12-01T03:00:00.000000000Z';assert.deepEqual(ok(await batch(c,owner,same,key)),first);
 error(await batch(c,owner,{...body,sequence:2},key),409,'IDEMPOTENCY_CONFLICT');error(await batch(c,owner,body),409,'VERSION_CONFLICT');error(await batch(c,owner,envelope('WEIGHT',3,[])),409,'VERSION_CONFLICT');
 const duplicate=ok(await batch(c,owner,envelope('WEIGHT',2,[{...change,changeId:randomUUID()}])));assert.equal(duplicate.counts.unchanged,1);assert.equal(ok(await request(`records/${first.results[0].resourceId}`,owner)).version,1);
 const status=await state(c,owner),stream=status.streams.find(s=>s.recordType==='WEIGHT');assert.equal(stream.nextSequence,3);assert.equal(stream.lastCompletedSnapshotAt,null);assert.equal(stream.lastAcknowledgedBatchAt,new Date(timestamp).toISOString());assert.equal(stream.coverageState,'NEVER_SYNCED');
});
test('same sequence with different keys has one winner; source IDs are scoped by connection and type',async()=>{
 const {owner,c}=await fresh(),entry=upsert(),race=await Promise.all([batch(c,owner,envelope('WEIGHT',1,[entry])),batch(c,owner,envelope('WEIGHT',1,[upsert()]))]);assert.deepEqual(race.map(r=>r.status).sort(),[200,409]);
 ok(await batch(c,owner,envelope('HEIGHT',1,[upsert('HEIGHT',entry.sourceRecordId)])));
 const other=await fresh();ok(await batch(other.c,other.owner,envelope('WEIGHT',1,[entry])));
});
test('mixed rejection is visible, unknown fields are rejected, empty checkpoint does not imply completed read',async()=>{
 const {owner,c}=await fresh(),valid=upsert(),invalid=upsert('WEIGHT',randomUUID(),{payload:{...f.payloads.WEIGHT,weightKg:-1}}),skip={changeId:randomUUID(),operation:'SKIP',sourceRecordId:'large',reason:'RECORD_TOO_LARGE'};
 const receipt=ok(await batch(c,owner,envelope('WEIGHT',1,[valid,invalid,skip])));assert.equal(receipt.counts.applied,1);assert.equal(receipt.counts.rejected,2);for(const row of receipt.results.slice(1)){assert.equal(row.errorCode,'HEALTH_SYNC_REJECTED');assert.equal(row.resourceId,null);}
 assert.equal((await state(c,owner)).streams.find(s=>s.recordType==='WEIGHT').coverageState,'PARTIAL');
 error(await batch(c,owner,{...envelope('WEIGHT',2,[]),userId:owner.principal.userId}),400,'VALIDATION_FAILED');ok(await batch(c,owner,envelope('WEIGHT',2,[])));
 const bad=upsert();bad.payload.private='private-payload-marker';const r=ok(await batch(c,owner,envelope('WEIGHT',3,[bad])));assert.equal(r.counts.rejected,1);assert.equal((await list(c,owner)).body.meta.total,1);
});
test('source revisions reject stale/conflicting payloads and edits preserve identity and prior creation time',async()=>{
 const {owner,c}=await fresh(),one=upsert(),r=ok(await batch(c,owner,envelope('WEIGHT',1,[one]))),id=r.results[0].resourceId,first=ok(await request(`records/${id}`,owner));
 const newer={...one,changeId:randomUUID(),sourceModifiedAt:'2026-12-02T00:00:00.000000001Z',payload:{...one.payload,weightKg:69.1234}};
 assert.equal(ok(await batch(c,owner,envelope('WEIGHT',2,[newer]))).counts.applied,1);assert.equal(ok(await batch(c,owner,envelope('WEIGHT',3,[one]))).counts.stale,1);
 assert.equal(ok(await batch(c,owner,envelope('WEIGHT',4,[{...newer,payload:{...newer.payload,weightKg:70}}]))).counts.rejected,1);
 assert.equal(ok(await batch(c,owner,envelope('WEIGHT',5,[{...newer,sourceApp:'different.source'}]))).counts.rejected,1);
 const current=ok(await request(`records/${id}`,owner));assert.equal(current.version,2);assert.equal(current.createdAt,first.createdAt);assert.equal(current.weightKg,69.1234);
});
test('source deletions, unknown tombstones and late receipt replay cannot resurrect records',async()=>{
 const {owner,c}=await fresh(),entry=upsert(),key=randomUUID(),body=envelope('WEIGHT',1,[entry]),receipt=ok(await batch(c,owner,body,key)),id=receipt.results[0].resourceId;
 assert.equal(ok(await batch(c,owner,envelope('WEIGHT',2,[del(entry.sourceRecordId)]))).counts.deleted,1);error(await request(`records/${id}`,owner),404,'RESOURCE_NOT_FOUND');
 assert.deepEqual(ok(await batch(c,owner,body,key)),receipt);assert.equal((await list(c,owner)).body.meta.total,0);
 assert.equal(ok(await batch(c,owner,envelope('WEIGHT',3,[entry]))).counts.stale,1);
 const unknown='never-imported';assert.equal(ok(await batch(c,owner,envelope('WEIGHT',4,[del(unknown),del(entry.sourceRecordId)]))).counts.alreadyDeleted,2);
 assert.equal(ok(await batch(c,owner,envelope('WEIGHT',5,[upsert('WEIGHT',unknown)]))).counts.stale,1);
 const s=ok(await start(c,owner),201),newer={...entry,sourceModifiedAt:'2026-12-02T00:00:00Z'};
 assert.equal(ok(await batch(c,owner,envelope('WEIGHT',6,[newer,upsert('WEIGHT',unknown)],s.snapshotId))).counts.applied,2);ok(await complete(c,owner,s,7,2));assert.equal((await list(c,owner)).body.meta.total,2);
});
test('complete snapshot marks absence only in comparable start-time window; receipts remain stable after finalization',async()=>{
 const {owner,c}=await fresh(),seen=upsert(),absent=upsert(),outside=upsert('WEIGHT',randomUUID(),{payload:{...f.payloads.WEIGHT,time:'2026-11-01T00:00:00Z'}});
 ok(await batch(c,owner,envelope('WEIGHT',1,[seen,absent,outside])));const key=randomUUID(),s=ok(await start(c,owner,'WEIGHT',{},key),201);assert.deepEqual(ok(await start(c,owner,'WEIGHT',{},key),201),s);error(await start(c,owner),409,'VERSION_CONFLICT');
 error(await batch(c,owner,envelope('WEIGHT',2,[])),409,'VERSION_CONFLICT');error(await batch(c,owner,envelope('WEIGHT',2,[del(absent.sourceRecordId)],s.snapshotId)),400,'VALIDATION_FAILED');
 const body=envelope('WEIGHT',2,[seen],s.snapshotId),batchKey=randomUUID(),r=ok(await batch(c,owner,body,batchKey));assert.equal(r.counts.unchanged,1);
 error(await complete(c,owner,s,2,1),409,'VERSION_CONFLICT');error(await complete(c,owner,s,3,0),422,'HEALTH_SYNC_REJECTED');assert.equal((await list(c,owner)).body.meta.total,3);
 const finalKey=randomUUID(),done=ok(await complete(c,owner,s,3,1,'COMPLETE',finalKey));assert.equal(done.absentCount,1);assert.deepEqual(ok(await complete(c,owner,s,3,1,'COMPLETE',finalKey)),done);assert.deepEqual(ok(await batch(c,owner,body,batchKey)),r);assert.deepEqual(ok(await start(c,owner,'WEIGHT',{},key),201),s);
 const rows=(await list(c,owner)).body.data;assert.deepEqual(new Set(rows.map(r=>r.sourceRecordId)),new Set([seen.sourceRecordId,outside.sourceRecordId]));
 const stream=(await state(c,owner)).streams.find(s=>s.recordType==='WEIGHT');assert.equal(stream.coverageState,'COMPLETE_WITHIN_WINDOW');assert.equal(stream.verifiedFrom,'2026-12-01T00:00:00.000000000Z');
 // A fresh observation can restore an absence tombstone without fabricating a source revision.
 assert.equal(ok(await batch(c,owner,envelope('WEIGHT',3,[absent]))).counts.applied,1);
});
test('snapshot rejects partial reads, invalid windows and wrong ownership; ABORT retains applied partial data',async()=>{
 const {owner,c}=await fresh(),original=upsert();ok(await batch(c,owner,envelope('WEIGHT',1,[original])));
 for(const extra of [{from:'2026-10-01T00:00:00Z'},{to:'2026-12-06T00:00:00Z'},{from:f.to}])error(await start(c,owner,'WEIGHT',extra),422,'HEALTH_SYNC_REJECTED');
 const s=ok(await start(c,owner),201),partial=upsert(),skip={changeId:randomUUID(),operation:'SKIP',sourceRecordId:'unread',reason:'SOURCE_READ_FAILED'};ok(await batch(c,owner,envelope('WEIGHT',2,[partial,skip],s.snapshotId)));error(await complete(c,owner,s,3,1),422,'HEALTH_SYNC_REJECTED');
 assert.equal(ok(await complete(c,owner,s,3,1,'ABORT')).absentCount,0);assert.equal((await list(c,owner)).body.meta.total,2);assert.equal((await state(c,owner)).streams.find(s=>s.recordType==='WEIGHT').coverageState,'PARTIAL');
});
test('successful empty snapshot differs from never-synced and scopes do not mix record types',async()=>{
 const {owner,c}=await fresh();ok(await batch(c,owner,envelope('HEIGHT',1,[upsert('HEIGHT')])));const s=ok(await start(c,owner),201);const done=ok(await complete(c,owner,s,1,0));assert.equal(done.absentCount,0);
 const status=await state(c,owner);assert.equal(status.streams.find(s=>s.recordType==='WEIGHT').coverageState,'COMPLETE_WITHIN_WINDOW');assert.equal(status.streams.find(s=>s.recordType==='HEIGHT').lastCompletedSnapshotAt,null);assert.equal((await list(c,owner,'HEIGHT')).body.meta.total,1);
});
test('consent CAS and disconnect fence queued work, abort open snapshot and retain historical records',async()=>{
 const {owner,c}=await fresh(),entry=upsert(),key=randomUUID(),body=envelope('WEIGHT',1,[entry]);ok(await batch(c,owner,body,key));const s=ok(await start(c,owner),201);
 const changed=ok(await request(`connections/${c.id}`,owner,'PATCH',{expectedVersion:1,allowedDataTypes:['HEIGHT']}));assert.equal(changed.version,2);
 error(await batch(c,owner,body,key),403,'HEALTH_CONNECT_CONSENT_REQUIRED');error(await batch(c,owner,envelope('HEIGHT',1,[],null,1)),409,'VERSION_CONFLICT');assert.equal((await db.healthSyncReconciliation.findUnique({where:{id:s.snapshotId}})).state,'ABORTED');
 const disconnected=ok(await request(`connections/${c.id}`,owner,'PATCH',{expectedVersion:2,status:'DISCONNECTED'}));assert.equal(disconnected.version,3);assert.equal((await list(c,owner)).body.meta.total,1);
 error(await request(`connections/${c.id}`,owner,'PATCH',{expectedVersion:2,status:'ACTIVE',allowedDataTypes:['WEIGHT']}),409,'VERSION_CONFLICT');error(await request(`connections/${c.id}`,owner,'PATCH',{expectedVersion:3,status:'ACTIVE'}),400,'VALIDATION_FAILED');
 const connected=ok(await request(`connections/${c.id}`,owner,'PATCH',{expectedVersion:3,status:'ACTIVE',allowedDataTypes:['WEIGHT']}));assert.equal(connected.version,4);const stream=(await state(c,owner)).streams.find(s=>s.recordType==='WEIGHT');assert.equal(stream.nextSequence,2);assert.equal(stream.coverageState,'REBASE_REQUIRED');assert.equal(await db.healthSyncConsentEvent.count({where:{connectionId:c.id}}),4);
});
test('new installation after disconnect keeps identity namespace and historical connections separate',async()=>{
 const {owner,c}=await fresh(),entry=upsert();ok(await batch(c,owner,envelope('WEIGHT',1,[entry])));ok(await request(`connections/${c.id}`,owner,'PATCH',{expectedVersion:1,status:'DISCONNECTED'}));const next=await connect(owner);ok(await batch(next,owner,envelope('WEIGHT',1,[entry])));const r=await request('connections?pageSize=1',owner);ok(r);assert.equal(r.body.meta.total,2);assert.equal(r.body.data.length,1);assert.equal((await list(c,owner)).body.meta.total,1);assert.equal((await list(next,owner)).body.meta.total,1);
});
test('nanosecond filters are inclusive/exclusive, paginated and reject repeated/unknown/missing query fields',async()=>{
 const {owner,c}=await fresh(),time='2026-12-01T03:00:00.123456789Z',entries=[upsert('WEIGHT','a'),upsert('WEIGHT','b',{payload:{...f.payloads.WEIGHT,time:'2026-12-01T03:00:00.123456790Z'}})];ok(await batch(c,owner,envelope('WEIGHT',1,entries)));
 const r=await list(c,owner,'WEIGHT',{from:time,to:'2026-12-01T03:00:00.123456790Z'});ok(r);assert.equal(r.body.meta.total,1);assert.equal(r.body.data[0].sourceRecordId,'a');assert.equal((await list(c,owner,'WEIGHT',{pageSize:'1',page:'2'})).body.data[0].sourceRecordId,'a');
 for(const suffix of ['&page=1&page=2','&private=private-query-marker','&from=2026-12-01T03:00:00Z&to=2026-12-01T03:00:00Z'])error(await request(`records?connectionId=${c.id}&recordType=WEIGHT${suffix}`,owner),400,'VALIDATION_FAILED');error(await request('records',owner),400,'VALIDATION_FAILED');
});
test('database constraints enforce same owner/type parent, one active connection and valid metadata',async()=>{
 const {owner,c}=await fresh(),streams=await db.healthSyncStream.findMany({where:{connectionId:c.id}}),stream=streams.find(s=>s.recordType==='WEIGHT');
 await assert.rejects(db.healthSyncStream.update({where:{id:stream.id},data:{nextSequence:0n}}));await assert.rejects(db.healthSyncStream.update({where:{id:stream.id},data:{userId:b.principal.userId}}));
 const current=await db.healthSyncConnection.findUnique({where:{id:c.id}});await assert.rejects(db.healthSyncConnection.create({data:{...current,id:randomUUID(),creationKey:randomUUID()}}));
 ok(await batch(c,owner,envelope('WEIGHT',1,[upsert()])));const row=await db.healthSyncImportedRecord.findFirst({where:{connectionId:c.id}});for(const data of [{version:0},{payloadDigest:'invalid'},{userId:b.principal.userId},{recordType:'HEIGHT'},{deletedAt:new Date(),deleteReason:null}])await assert.rejects(db.healthSyncImportedRecord.update({where:{id:row.id},data}));
});
test('source calendar extremes persist without year zero, fractional loss or pre-epoch sign errors',async()=>{
 const {owner,c}=await fresh(['WEIGHT']),saved=timestamp;timestamp=Date.parse('9999-12-31T23:59:59.999Z');
 try{const times=['0001-01-01T00:00:00.000000001Z','1969-12-31T23:59:59.999999999Z','9999-12-31T23:59:59.998999999Z'];const entries=times.map(time=>upsert('WEIGHT',randomUUID(),{sourceModifiedAt:time,payload:{time,weightKg:0.000001}})),receipt=ok(await batch(c,owner,envelope('WEIGHT',1,entries)));assert.equal(receipt.counts.applied,3);for(const [i,row]of receipt.results.entries()){const d=ok(await request(`records/${row.resourceId}`,owner));assert.equal(d.time,times[i]);assert.equal(d.sourceModifiedAt,times[i]);const persisted=await db.healthSyncImportedRecord.findUnique({where:{id:row.resourceId}});assert.equal(persisted.eventStartNs.toFixed(0),nanos(times[i]).toString());}}finally{timestamp=saved;}
});
test('interval snapshots use start-time membership, retain overlapping intervals outside that window and reject out-of-window input',async()=>{
 const {owner,c}=await fresh(['STEPS']),overlap=upsert('STEPS','outside-start',{payload:{startTime:'2026-11-30T23:00:00Z',endTime:'2026-12-01T02:00:00Z',count:50}}),inside=upsert('STEPS','inside-start');ok(await batch(c,owner,envelope('STEPS',1,[overlap,inside])));
 const s=ok(await start(c,owner,'STEPS'),201),r=ok(await batch(c,owner,envelope('STEPS',2,[overlap],s.snapshotId)));assert.equal(r.counts.rejected,1);error(await complete(c,owner,s,3,0),422,'HEALTH_SYNC_REJECTED');ok(await complete(c,owner,s,3,0,'ABORT'));
 const empty=ok(await start(c,owner,'STEPS'),201);assert.equal(ok(await complete(c,owner,empty,3,0)).absentCount,1);const rows=(await list(c,owner,'STEPS')).body.data;assert.deepEqual(rows.map(r=>r.sourceRecordId),['outside-start']);
});
test('unexpected database errors roll back every record, sequence and receipt; lost ACK commits exactly once',async()=>{
 const {owner,c}=await fresh(),repo=module.get(HealthSyncRepository),real=repo.in.bind(repo),key=randomUUID(),body=envelope('WEIGHT',1,[upsert(),upsert()]);
 repo.in=scope=>{const scoped=real(scope);return {...scoped,async saveBatch(...args){await scoped.saveBatch(...args);throw new Error('private-transaction-marker');}};};
 try{error(await batch(c,owner,body,key),503,'DATABASE_UNAVAILABLE');}finally{repo.in=real;}
 assert.equal(await db.healthSyncImportedRecord.count({where:{connectionId:c.id}}),0);assert.equal(await db.healthSyncBatch.count({where:{connectionId:c.id}}),0);assert.equal((await state(c,owner)).streams.find(s=>s.recordType==='WEIGHT').nextSequence,1);
 const authorized=auth.runAuthorized.bind(auth);auth.runAuthorized=async(...args)=>{await authorized(...args);throw new Error('private-lost-ack-marker');};try{error(await batch(c,owner,body,key),503,'DATABASE_UNAVAILABLE');}finally{auth.runAuthorized=authorized;}
 assert.equal(ok(await batch(c,owner,body,key)).counts.applied,2);assert.equal(await db.healthSyncBatch.count({where:{connectionId:c.id}}),1);assert.equal(await db.healthSyncImportedRecord.count({where:{connectionId:c.id}}),2);
});
test('snapshot finalization rollback cannot leave absence tombstones or false completed coverage',async()=>{
 const {owner,c}=await fresh();ok(await batch(c,owner,envelope('WEIGHT',1,[upsert()])));const s=ok(await start(c,owner),201),repo=module.get(HealthSyncRepository),real=repo.in.bind(repo),key=randomUUID();
 repo.in=scope=>{const scoped=real(scope);return {...scoped,async markAbsent(...args){await scoped.markAbsent(...args);throw new Error('private-absence-marker');}};};try{error(await complete(c,owner,s,2,0,'COMPLETE',key),503,'DATABASE_UNAVAILABLE');}finally{repo.in=real;}
 assert.equal((await list(c,owner)).body.meta.total,1);assert.equal((await state(c,owner)).streams.find(s=>s.recordType==='WEIGHT').openSnapshot.snapshotId,s.snapshotId);assert.equal(ok(await complete(c,owner,s,2,0,'COMPLETE',key)).absentCount,1);
});
test('HTTP parser and per-record caps reject safely, keep private logs and do not advance sequence',async()=>{
 const {owner,c}=await fresh();
 const malformed=await fetch(`${base}/api/v1/health-sync/connections/${c.id}/batches`,{method:'POST',headers:{'Content-Type':'application/json',Authorization:`Bearer ${owner.token}`},body:'{"private-json-marker":'});assert.equal(malformed.status,400);assert.equal(malformed.headers.get('cache-control'),'no-store');
 error(await batch(c,owner,envelope('WEIGHT',1,[upsert('WEIGHT','huge',{payload:{private:'private-size-marker'.repeat(70000)}})])),413,'REQUEST_TOO_LARGE');
 // Within the 1 MiB parser cap but over the 512 KiB source-record cap.
 const huge=upsert('HEART_RATE');huge.payload.samples=Array.from({length:11000},()=>({time:'2026-12-01T03:00:00.123456789Z',bpm:72}));const r=ok(await batch(c,owner,envelope('HEART_RATE',1,[huge])));assert.equal(r.counts.rejected,1);
 await request('private-path-marker?x=private-query-marker',owner);assert.ok(logs.some(l=>l.path==='/api/v1/health-sync/:id'));
 const uppercase=await fetch(`${base}/API/V1/HEALTH-SYNC/private-path-marker?x=private-query-marker`);assert.equal(uppercase.status,404);assert.equal(uppercase.headers.get('cache-control'),'no-store');assert.ok(logs.some(l=>l.path==='/API/V1/HEALTH-SYNC/:id'));
 const serialized=JSON.stringify(logs);for(const secret of ['private-','synthetic-001',f.sourceApp,f.sourceModifiedAt])assert.ok(!serialized.includes(secret),JSON.stringify(logs.filter(l=>JSON.stringify(l).includes(secret))));assert.equal((await state(c,owner)).streams.find(s=>s.recordType==='WEIGHT').nextSequence,1);
});
test('per-account throttle counts retries, returns Retry-After and leaves state unchanged; reads remain available',async()=>{
 const {owner,c}=await fresh(),key=randomUUID(),body=envelope('WEIGHT',1,[]);for(let i=0;i<59;i++)ok(await batch(c,owner,body,key));const r=error(await batch(c,owner,body,key),429,'HEALTH_SYNC_RATE_LIMITED');assert.equal(r.headers.get('retry-after'),'60');assert.equal((await state(c,owner)).streams.find(s=>s.recordType==='WEIGHT').nextSequence,2);timestamp+=60000;ok(await batch(c,owner,body,key));
});
test('session revocation after guard is rechecked inside transaction and consumes no sequence or receipt',async()=>{
 const {owner,c}=await fresh(),real=auth.runAuthorized.bind(auth);let release,reached;const gate=new Promise(r=>release=r),entered=new Promise(r=>reached=r);auth.runAuthorized=async(...args)=>{reached();await gate;return real(...args);};
 try{const pending=batch(c,owner,envelope('WEIGHT',1,[upsert()]));await entered;await auth.logout(owner.principal,'ALL');release();error(await pending,401,'AUTH_TOKEN_INVALID');assert.equal(await db.healthSyncBatch.count({where:{connectionId:c.id}}),0);assert.equal(await db.healthSyncImportedRecord.count({where:{connectionId:c.id}}),0);}finally{release();auth.runAuthorized=real;}
});
