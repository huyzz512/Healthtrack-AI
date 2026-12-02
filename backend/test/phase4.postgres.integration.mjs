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
import { RemindersRepository, ReminderClock } from '../dist/modules/reminders/reminders.port.js';
import { OTP_PROVIDER, NOTIFICATION_PROVIDER } from '../dist/infrastructure/providers/provider.tokens.js';
import { configureApplication } from '../dist/app.setup.js';

dotenv.config({path:['.env','../.env'],quiet:true});
const connectionString=process.env.PHASE4_TEST_DATABASE_URL??process.env.DATABASE_URL;
if(!connectionString)throw new Error('DATABASE_URL or PHASE4_TEST_DATABASE_URL required; no connection string is logged.');
const schema=`phase4_test_${randomUUID().replaceAll('-','')}`;assert.match(schema,/^phase4_test_[a-f0-9]{32}$/);
let timestamp=Date.parse('2026-11-29T00:00:00Z');const clock={now:()=>new Date(timestamp)};
const advance=ms=>{timestamp+=ms;};
const days=[1,2,3,4,5,6,7];
const water={type:'WATER',title:'Synthetic water',timezone:'UTC',startDate:'2026-01-01',targetAmountMl:2000,schedule:{kind:'WATER_INTERVAL',weekdays:days,startTime:'08:00',endTime:'20:00',intervalMinutes:120}};
const sleep={type:'SLEEP',title:'Synthetic bedtime',timezone:'UTC',startDate:'2026-01-01',schedule:{kind:'SLEEP_DAILY',weekdays:days,bedtime:'22:00',wakeTime:'06:00',remindBeforeMinutes:30}};
const medication={type:'MEDICATION',title:'Synthetic medication',timezone:'UTC',startDate:'2026-01-01',schedule:{kind:'MEDICATION_TIMES',weekdays:days,times:['20:00','08:00']},medication:{medicationName:'Synthetic medicine',dosage:'Prescribed text only',instructions:'Synthetic instructions'}};
const appointment=()=>({type:'APPOINTMENT',title:'Synthetic appointment',timezone:'UTC',schedule:{kind:'APPOINTMENT_ONCE',remindBeforeMinutes:0},appointment:{scheduledAt:clock.now().toISOString(),healthcareProvider:'Synthetic provider',location:'Synthetic location'}});
const intake={amountMl:250,consumedAt:'2026-11-01T00:00:00Z'},password='Phase4Synthetic!234',deliveries=new Map(),logs=[];
const crypto=new AuthCrypto(new ConfigService({JWT_ACCESS_SECRET:randomBytes(48).toString('hex'),JWT_REFRESH_SECRET:randomBytes(48).toString('hex')}));
let app,db,module,base,auth,repo,a,b,legacyOwner,notificationCalls=0;
const original={},migrated={};
const additions={reminders:['version','deletedAt','idempotencyKey','creationDigest','scheduleContractVersion'],reminder_occurrences:['reminderVersion','actedAt','actionDigest'],water_intake_logs:['version','deletedAt','idempotencyKey','creationDigest','updatedAt'],medication_schedules:[],appointments:[]};
async function active(){const email=`phase4-${randomUUID()}@example.test`;const {challenge}=await auth.register({email,fullName:'Synthetic Phase Four',password,confirmPassword:password});await auth.verifyOtp(challenge.challengeId,deliveries.get(challenge.challengeId).code);const session=await auth.login({email,password});return {token:session.accessToken,principal:await auth.authenticate(session.accessToken)};}
async function request(path,owner=a,method='GET',input,key){const response=await fetch(`${base}/api/v1/${path}`,{method,headers:{'Content-Type':'application/json',...(owner?{Authorization:`Bearer ${owner.token}`} : {}),...(key?{'Idempotency-Key':key}:{})},...(input===undefined?{}:{body:JSON.stringify(input)})});return {status:response.status,headers:response.headers,body:response.status===204?null:await response.json()};}
const post=(path,input,owner=a,key=randomUUID())=>request(path,owner,'POST',input,key);
function ok(r,status=201){assert.equal(r.status,status,JSON.stringify(r.body));return r.body?.data;}
const report=(id,scheduledAt,reminderVersion=1,status='COMPLETED',owner=a)=>request(`reminders/${id}/occurrences`,owner,'POST',{reminderVersion,scheduledAt,status,actedAt:clock.now().toISOString()});

before(async()=>{
  const setup=new pg.Client({connectionString,connectionTimeoutMillis:5000});await setup.connect();
  try{
    await setup.query(`CREATE SCHEMA "${schema}"`);await setup.query(`SET search_path TO "${schema}"`);
    for(const entry of (await readdir(new URL('../prisma/migrations/',import.meta.url),{withFileTypes:true})).filter(e=>e.isDirectory()).sort((a,b)=>a.name.localeCompare(b.name))){
      if(entry.name==='20261130150000_phase4_reminder_revisions_water'){
        legacyOwner=randomUUID();await setup.query('INSERT INTO users(id,"fullName",status,"updatedAt") VALUES($1,$2,$3,now())',[legacyOwner,'Synthetic Legacy','ACTIVE']);
        for(const type of ['WATER','SLEEP','MEDICATION','APPOINTMENT'])for(const status of ['ACTIVE','PAUSED','ARCHIVED']){
          const id=randomUUID(),instant='2026-11-01T00:00:00.123456Z';
          await setup.query('INSERT INTO reminders(id,"userId",type,title,notes,timezone,schedule,status,"startDate","endDate","targetAmountMl","createdAt","updatedAt") VALUES($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$12)',[id,legacyOwner,type,'Synthetic legacy','Original notes','Legacy/Unknown',JSON.stringify({legacy:true,type,status,values:[1,null,'raw']}),status,'2026-01-01','2026-12-31',type==='WATER'?2100:null,instant]);
          if(type==='MEDICATION')await setup.query('INSERT INTO medication_schedules(id,"userId","reminderId","medicationName",dosage,instructions,"createdAt","updatedAt") VALUES($1,$2,$3,$4,$5,$6,$7,$7)',[randomUUID(),legacyOwner,id,'Synthetic original medicine','Original dose','Original instructions',instant]);
          if(type==='APPOINTMENT')await setup.query('INSERT INTO appointments(id,"userId","reminderId",title,"healthcareProvider",location,"scheduledAt",notes,"createdAt","updatedAt") VALUES($1,$2,$3,$4,$5,$6,$7,$8,$7,$7)',[randomUUID(),legacyOwner,id,'Original appointment','Original provider','Original location',instant,'Original appointment notes']);
          for(const outcome of ['SCHEDULED','COMPLETED','SKIPPED','MISSED'])await setup.query('INSERT INTO reminder_occurrences(id,"userId","reminderId","scheduledAt",status,"completedAt","createdAt") VALUES($1,$2,$3,$4,$5,$6,$7)',[randomUUID(),legacyOwner,id,`2026-11-0${['SCHEDULED','COMPLETED','SKIPPED','MISSED'].indexOf(outcome)+1}T08:00:00.123456Z`,outcome,outcome==='COMPLETED'?instant:null,instant]);
        }
        await setup.query('INSERT INTO water_intake_logs(id,"userId","amountMl","consumedAt","createdAt") VALUES($1,$2,$3,$4,$4)',[randomUUID(),legacyOwner,321,'2026-11-01T00:00:00.123456Z']);
        for(const table of Object.keys(additions))original[table]=(await setup.query(`SELECT to_jsonb(t) AS row FROM ${table} t ORDER BY id`)).rows;
      }
      await setup.query(await readFile(new URL(`../prisma/migrations/${entry.name}/migration.sql`,import.meta.url),'utf8'));
    }
    for(const [table,columns]of Object.entries(additions))migrated[table]=(await setup.query(`SELECT to_jsonb(t) - $1::text[] AS row FROM ${table} t ORDER BY id`,[columns])).rows;
    const backfill=await setup.query('SELECT count(*)::int AS n FROM water_intake_logs WHERE "updatedAt"<>"createdAt"');assert.equal(backfill.rows[0].n,0);
  }finally{await setup.end();}
  db=new PrismaClient({adapter:new PrismaPg({connectionString,max:5},{schema})});
  module=await Test.createTestingModule({imports:[AppModule]}).overrideProvider(PrismaService).useValue(db).overrideProvider(AuthCrypto).useValue(crypto).overrideProvider(ReminderClock).useValue(clock)
    .overrideProvider(OTP_PROVIDER).useValue({async deliver(r){deliveries.set(r.challengeId,r);return {accepted:true,provider:'test-only'};}})
    .overrideProvider(NOTIFICATION_PROVIDER).useValue({async deliver(){notificationCalls++;throw new Error('synthetic-notifications-unavailable');}}).compile();
  app=module.createNestApplication({logger:false});configureApplication(app,{error(value){logs.push(value);}});await app.listen(0,'127.0.0.1');base=await app.getUrl();auth=module.get(AuthApplicationService); module.get(ConfigService).set('REGISTRATION_VERIFICATION_MODE','required');repo=module.get(RemindersRepository);a=await active();b=await active();
},{timeout:30000});
after(async()=>{await app?.close();await db?.$disconnect();console.log(`Isolated Phase 4 synthetic schema retained: ${schema}`);});

test('migration preserves every original column/null/status/JSON/child/microsecond timestamp',async()=>{
  assert.deepEqual(migrated,original);assert.equal(await db.reminderScheduleRevision.count({where:{reminder:{userId:legacyOwner}}}),0);
  const reminders=await db.reminder.findMany({where:{userId:legacyOwner}});assert.equal(reminders.length,12);assert.ok(reminders.every(r=>r.version===1&&r.deletedAt===null&&r.idempotencyKey===null&&r.creationDigest===null&&r.scheduleContractVersion===null));
  const outcomes=await db.reminderOccurrence.findMany({where:{userId:legacyOwner}});assert.equal(outcomes.length,48);assert.ok(outcomes.every(r=>r.reminderVersion===null&&r.actedAt===null&&r.actionDigest===null));
});
test('all collections are private, authenticated and empty for a new owner',async()=>{
  for(const path of ['reminders','reminder-occurrences','water-intakes']){const r=await request(path);ok(r,200);assert.deepEqual(r.body,{data:[],meta:{page:1,pageSize:20,total:0}});assert.equal(r.headers.get('cache-control'),'no-store');const anonymous=await request(path,null);assert.equal(anonymous.status,401);assert.equal(anonymous.headers.get('cache-control'),'no-store');}
  const summary=ok(await request('water-intakes/summary?date=2026-11-01&timezone=UTC'),200);assert.equal(summary.totalAmountMl,0);assert.equal(summary.entryCount,0);assert.equal(summary.targetAmountMl,null);
});
test('all four reminder types persist without notification-provider availability; 150-char title works',async()=>{
  for(const cfg of [water,sleep,medication,appointment()]){const d=ok(await post('reminders',{...cfg,title:'x'.repeat(150)}));assert.equal(d.version,1);assert.equal(d.requiresReview,false);assert.equal(d.title.length,150);assert.equal(d.type,cfg.type);assert.ok(d.schedule);
    const revisions=await db.reminderScheduleRevision.findMany({where:{reminderId:d.id}});assert.equal(revisions.length,1);assert.equal(revisions[0].version,1);assert.equal(revisions[0].effectiveTo,null);for(const key of ['title','notes','dosage','instructions','location'])assert.equal(revisions[0].schedule[key],undefined);
    if(cfg.type==='MEDICATION'){assert.equal(d.medication.dosage,cfg.medication.dosage);assert.equal((await db.medicationSchedule.findUnique({where:{reminderId:d.id}})).userId,a.principal.userId);}
    if(cfg.type==='APPOINTMENT'){const child=await db.appointment.findUnique({where:{reminderId:d.id}});assert.equal(child.title,d.title);assert.equal(child.userId,a.principal.userId);}
    for(const key of ['userId','creationDigest','idempotencyKey','scheduleContractVersion','deletedAt','revisions'])assert.equal(d[key],undefined);
  }assert.equal(notificationCalls,0);
});
test('reminder, outcome and water operations isolate ownership and reject client metadata',async()=>{
  const d=ok(await post('reminders',water));for(const [method,body]of [['GET',undefined],['PATCH',{expectedVersion:1,title:'Foreign'}],['DELETE',{expectedVersion:1}]])assert.equal((await request(`reminders/${d.id}`,b,method,body)).status,404);
  assert.equal((await report(d.id,'2026-11-29T08:00:00Z',1,'COMPLETED',b)).status,404);
  assert.equal((await request(`water-intakes/summary?date=2026-11-01&timezone=UTC&reminderId=${d.id}`,b)).status,404);
  for(const extra of [{userId:b.principal.userId},{notificationPermission:false},{version:4},{deviceToken:'private-device-marker'}])assert.equal((await post('reminders',{...water,...extra})).status,400);
  const w=ok(await post('water-intakes',intake));for(const [method,body]of [['GET',undefined],['PATCH',{expectedVersion:1,amountMl:1}],['DELETE',{expectedVersion:1}]])assert.equal((await request(`water-intakes/${w.id}`,b,method,body)).status,404);
  assert.equal((await request(`reminder-occurrences?reminderId=${d.id}`,b)).body.meta.total,0);
});
test('simultaneous reminder retries create one parent/child/revision; keys are owner/collection scoped',async()=>{
  const key=randomUUID(),responses=await Promise.all(Array.from({length:6},()=>post('reminders',medication,a,key)));responses.forEach(r=>ok(r));const id=responses[0].body.data.id;assert.ok(responses.every(r=>r.body.data.id===id));assert.equal(await db.medicationSchedule.count({where:{reminderId:id}}),1);assert.equal(await db.reminderScheduleRevision.count({where:{reminderId:id}}),1);
  assert.equal((await post('reminders',{...medication,title:'Different original'},a,key)).body.error.code,'IDEMPOTENCY_CONFLICT');assert.notEqual(ok(await post('reminders',medication,b,key)).id,id);ok(await post('water-intakes',intake,a,key));
});
test('CAS edit has one winner and updates child plus minimal effective revision atomically',async()=>{
  const key=randomUUID(),d=ok(await post('reminders',medication,a,key));advance(1000);
  const candidates=['One','Two'].map(name=>request(`reminders/${d.id}`,a,'PATCH',{expectedVersion:1,title:name,medication:{medicationName:name,dosage:'Unchanged prescription'}}));const results=await Promise.all(candidates);assert.deepEqual(results.map(r=>r.status).sort(),[200,409]);const winner=results.find(r=>r.status===200).body.data;
  assert.equal(winner.medication.medicationName,winner.title);assert.equal(winner.version,2);assert.deepEqual(ok(await post('reminders',medication,a,key)),winner);
  const revisions=await db.reminderScheduleRevision.findMany({where:{reminderId:d.id},orderBy:{version:'asc'}});assert.equal(revisions.length,2);assert.equal(+revisions[0].effectiveTo,+revisions[1].effectiveFrom);assert.equal(revisions[1].effectiveTo,null);
  assert.equal((await request(`reminders/${d.id}`,a,'PATCH',{expectedVersion:2,medication:{dosage:'Incomplete replacement'}})).status,400);
  assert.equal((await request(`reminders/${d.id}`,a,'PATCH',{expectedVersion:2,type:'WATER'})).status,400);
});
test('appointment allows lead=0/server-now, replays after due, and permits historical notes edits',async()=>{
  const cfg=appointment(),key=randomUUID(),d=ok(await post('reminders',cfg,a,key));advance(2000);
  assert.equal((await post('reminders',cfg)).status,422);assert.equal(ok(await post('reminders',cfg,a,key)).id,d.id);
  const edited=ok(await request(`reminders/${d.id}`,a,'PATCH',{expectedVersion:1,title:'Updated visit',notes:'Updated notes'}),200);const child=await db.appointment.findUnique({where:{reminderId:d.id}});assert.equal(child.title,edited.title);assert.equal(child.notes,edited.notes);assert.equal(child.scheduledAt.toISOString(),cfg.appointment.scheduledAt);
  ok(await request(`reminders/${d.id}`,a,'PATCH',{expectedVersion:2,status:'PAUSED'}),200);assert.equal((await request(`reminders/${d.id}`,a,'PATCH',{expectedVersion:3,status:'ACTIVE'})).status,422);
  assert.equal((await request(`reminders/${d.id}`,a,'PATCH',{expectedVersion:3,appointment:{location:'Incomplete'}})).status,400);
});
test('soft deletion closes revision, repeats safely and cannot be undone by create replay',async()=>{
  const key=randomUUID(),d=ok(await post('reminders',water,a,key));advance(1000);assert.equal((await request(`reminders/${d.id}`,a,'DELETE',{expectedVersion:2})).status,409);assert.equal((await request(`reminders/${d.id}`,a,'DELETE',{expectedVersion:1})).status,204);assert.equal((await request(`reminders/${d.id}`,a,'DELETE',{expectedVersion:1})).status,204);
  assert.equal((await request(`reminders/${d.id}`)).status,404);assert.equal((await post('reminders',water,a,key)).status,410);assert.equal((await db.reminder.findUnique({where:{id:d.id}})).version,2);assert.equal(await db.reminderScheduleRevision.count({where:{reminderId:d.id,effectiveTo:null}}),0);
});
test('edit/delete race commits only one change and one consistent revision state',async()=>{
  const d=ok(await post('reminders',water));advance(1000);const results=await Promise.all([request(`reminders/${d.id}`,a,'PATCH',{expectedVersion:1,title:'Race winner'}),request(`reminders/${d.id}`,a,'DELETE',{expectedVersion:1})]);assert.equal(results.filter(r=>r.status<300).length,1);assert.ok(results.some(r=>[404,409].includes(r.status)));const row=await db.reminder.findUnique({where:{id:d.id}});assert.equal(row.version,2);assert.equal(await db.reminderScheduleRevision.count({where:{reminderId:d.id,effectiveTo:null}}),row.deletedAt?0:1);
});
test('delayed old-version outcome survives timezone edit while stale future slot is rejected',async()=>{
  const d=ok(await post('reminders',water));timestamp=Date.parse('2026-11-29T09:00:00Z');ok(await request(`reminders/${d.id}`,a,'PATCH',{expectedVersion:1,timezone:'Asia/Ho_Chi_Minh'}),200);timestamp=Date.parse('2026-11-29T12:00:00Z');
  const late=ok(await report(d.id,'2026-11-29T08:00:00Z'));assert.equal(late.reminderVersion,1);assert.equal(late.completedAt,late.actedAt);
  assert.equal((await report(d.id,'2026-11-29T10:00:00Z')).status,422);ok(await report(d.id,'2026-11-29T11:00:00Z',2));
  assert.equal(await db.waterIntakeLog.count({where:{userId:a.principal.userId,consumedAt:{gte:new Date('2026-11-29T00:00:00Z')}}}),0);
});
test('pause/deletion accept a prior eligible task but forbid later task reports',async()=>{
  // Use a later UTC day to keep revision time monotonic across this suite.
  timestamp=Date.parse('2026-11-30T00:00:00Z');
  for(const remove of [false,true]){const d=ok(await post('reminders',water));timestamp=Date.parse('2026-11-30T09:00:00Z');if(remove)assert.equal((await request(`reminders/${d.id}`,a,'DELETE',{expectedVersion:1})).status,204);else ok(await request(`reminders/${d.id}`,a,'PATCH',{expectedVersion:1,status:'PAUSED'}),200);
    timestamp=Date.parse('2026-11-30T12:00:00Z');ok(await report(d.id,'2026-11-30T08:00:00Z'));assert.equal((await report(d.id,'2026-11-30T10:00:00Z')).status,422);assert.equal((await report(d.id,'2026-11-30T10:00:00Z',2)).status,422);
    timestamp=Date.parse('2026-11-30T00:00:00Z');
  }timestamp=Date.parse('2026-11-30T12:00:00Z');
});
test('concurrent identical outcomes insert once; changed terminal report conflicts without inference',async()=>{
  const cfg=appointment(),d=ok(await post('reminders',cfg));advance(1000);const due=cfg.appointment.scheduledAt,input={reminderVersion:1,scheduledAt:due,status:'SKIPPED',actedAt:clock.now().toISOString()};const results=await Promise.all(Array.from({length:6},()=>request(`reminders/${d.id}/occurrences`,a,'POST',input)));results.forEach(r=>ok(r));assert.equal(new Set(results.map(r=>r.body.data.id)).size,1);assert.equal(results[0].body.data.completedAt,null);
  const conflict=await request(`reminders/${d.id}/occurrences`,a,'POST',{...input,status:'COMPLETED'});assert.equal(conflict.status,409);assert.equal(conflict.body.error.code,'IDEMPOTENCY_CONFLICT');assert.equal(await db.reminderOccurrence.count({where:{reminderId:d.id}}),1);
  const untouched=ok(await post('reminders',sleep));assert.equal(await db.reminderOccurrence.count({where:{reminderId:untouched.id}}),0);
});
test('outcomes reject non-slots, early/future actions and inactive/unknown revisions',async()=>{
  const d=ok(await post('reminders',appointment()));advance(1000);const due=+new Date(d.appointment.scheduledAt);const input={reminderVersion:1,scheduledAt:new Date(due).toISOString(),actedAt:clock.now().toISOString(),status:'MISSED'};
  for(const patch of [{reminderVersion:2},{scheduledAt:new Date(due-1).toISOString()},{actedAt:new Date(due-1).toISOString()},{actedAt:new Date(timestamp+1).toISOString()}])assert.equal((await request(`reminders/${d.id}/occurrences`,a,'POST',{...input,...patch})).status,422);
  assert.equal((await request(`reminders/${d.id}/occurrences`,a,'POST',{...input,status:'SCHEDULED'})).status,400);
  ok(await request(`reminders/${d.id}/occurrences`,a,'POST',input));
});
test('water retry/CAS/delete never duplicate totals or resurrect a deleted log',async()=>{
  const key=randomUUID(),input={amountMl:400,consumedAt:'2026-11-23T00:00:00Z'},results=await Promise.all(Array.from({length:6},()=>post('water-intakes',input,a,key)));results.forEach(r=>ok(r));const id=results[0].body.data.id;assert.ok(results.every(r=>r.body.data.id===id));assert.equal((await post('water-intakes',{...input,amountMl:401},a,key)).status,409);
  const edits=await Promise.all([500,600].map(amountMl=>request(`water-intakes/${id}`,a,'PATCH',{expectedVersion:1,amountMl})));assert.deepEqual(edits.map(r=>r.status).sort(),[200,409]);const winner=edits.find(r=>r.status===200).body.data;assert.deepEqual(ok(await post('water-intakes',input,a,key)),winner);
  assert.equal(ok(await request('water-intakes/summary?date=2026-11-23&timezone=UTC'),200).totalAmountMl,winner.amountMl);assert.equal((await request(`water-intakes/${id}`,a,'DELETE',{expectedVersion:2})).status,204);assert.equal((await request(`water-intakes/${id}`,a,'DELETE',{expectedVersion:1})).status,204);assert.equal((await post('water-intakes',input,a,key)).status,410);assert.equal(ok(await request('water-intakes/summary?date=2026-11-23&timezone=UTC'),200).totalAmountMl,0);
});
test('daily totals retain both repeated hours and exact 23/25-hour day boundaries',async()=>{
  for(const [date,before,start,first,second,end,total]of [
    ['2026-03-08','2026-03-08T04:59:59.999Z','2026-03-08T05:00:00Z','2026-03-08T07:30:00Z','2026-03-09T03:59:59.999Z','2026-03-09T04:00:00Z',100],
    ['2026-11-01','2026-11-01T03:59:59.999Z','2026-11-01T04:00:00Z','2026-11-01T05:30:00Z','2026-11-01T06:30:00Z','2026-11-02T05:00:00Z',100],
  ]){for(const [consumedAt,amountMl]of [[before,1],[start,10],[first,30],[second,60],[end,2]])ok(await post('water-intakes',{amountMl,consumedAt},b));const r=ok(await request(`water-intakes/summary?date=${date}&timezone=America%2FNew_York`,b),200);assert.equal(r.totalAmountMl,total);assert.equal(r.entryCount,3);}
});
test('midnight folds/gaps and a skipped whole calendar day are handled without manufacturing data',async()=>{
  for(const consumedAt of ['2026-11-01T04:30:00Z','2026-11-01T05:30:00Z'])ok(await post('water-intakes',{amountMl:17,consumedAt}));const folded=ok(await request('water-intakes/summary?date=2026-11-01&timezone=America%2FHavana'),200);assert.equal(folded.totalAmountMl,34);assert.equal(folded.entryCount,2); // The existing UTC 00Z intake is on the preceding Havana date.
  ok(await post('water-intakes',{amountMl:19,consumedAt:'2018-11-04T03:00:00Z'}));assert.equal(ok(await request('water-intakes/summary?date=2018-11-04&timezone=America%2FSao_Paulo'),200).totalAmountMl,19);
  const skipped=await request('water-intakes/summary?date=2011-12-30&timezone=Pacific%2FApia');assert.equal(skipped.status,422);assert.equal(skipped.body.error.code,'WATER_INTAKE_INVALID');
  for(const date of ['0001-01-01','9999-12-31'])assert.equal(ok(await request(`water-intakes/summary?date=${date}&timezone=UTC`),200).totalAmountMl,0);
});
test('summary uses a selected current target, never sums configurations; batching preserves Int totals',async()=>{
  const first=ok(await post('reminders',water));ok(await post('reminders',{...water,targetAmountMl:3000}));const r=ok(await request(`water-intakes/summary?date=2026-11-01&timezone=UTC&reminderId=${first.id}`),200);assert.equal(r.targetAmountMl,2000);assert.equal(r.targetVersion,1);
  ok(await request(`reminders/${first.id}`,a,'PATCH',{expectedVersion:1,targetAmountMl:2500}),200);assert.equal(ok(await request(`water-intakes/summary?date=2026-11-01&timezone=UTC&reminderId=${first.id}`),200).targetAmountMl,2500);
  assert.equal((await request(`water-intakes/summary?date=2026-11-01&timezone=Asia%2FTokyo&reminderId=${first.id}`)).status,400);
  await db.waterIntakeLog.createMany({data:Array.from({length:1001},()=>({userId:a.principal.userId,amountMl:1,consumedAt:new Date('2026-11-20T12:00:00Z')}))});assert.equal(ok(await request('water-intakes/summary?date=2026-11-20&timezone=UTC'),200).totalAmountMl,1001);
  await db.waterIntakeLog.createMany({data:Array.from({length:3},()=>({userId:a.principal.userId,amountMl:2147483647,consumedAt:new Date('2026-11-21T12:00:00Z')}))});assert.equal(ok(await request('water-intakes/summary?date=2026-11-21&timezone=UTC'),200).totalAmountMl,6442450941);
});
test('lists filter/paginate stable owned configuration, outcome and intake event ranges',async()=>{
  const configs=await request('reminders?type=MEDICATION&pageSize=1');ok(configs,200);assert.equal(configs.body.data.length,1);assert.ok(configs.body.data.every(r=>r.type==='MEDICATION'));assert.ok(configs.body.meta.total>=1);
  const events=await request('reminder-occurrences?status=SKIPPED&type=APPOINTMENT&pageSize=1');ok(events,200);assert.equal(events.body.data[0].status,'SKIPPED');assert.equal(events.body.meta.pageSize,1);
  const logs=await request('water-intakes?from=2026-11-21T00:00:00Z&to=2026-11-22T00:00:00Z&pageSize=1&page=2');ok(logs,200);assert.equal(logs.body.meta.total,3);assert.equal(logs.body.data.length,1);assert.equal(logs.body.data[0].amountMl,2147483647);
});
test('legacy schedule requires explicit full review; historical outcomes remain read-only',async()=>{
  const owner=await active();const r=await db.reminder.create({data:{userId:owner.principal.userId,type:'WATER',title:'Unreviewed',timezone:'Legacy/Unknown',schedule:{legacy:true},status:'ACTIVE'}});const legacy=ok(await request(`reminders/${r.id}`,owner),200);assert.equal(legacy.requiresReview,true);assert.equal(legacy.schedule,null);
  assert.equal((await request(`reminders/${r.id}`,owner,'PATCH',{expectedVersion:1,title:'Partial'})).status,403);const {type,...full}=water;const reviewed=ok(await request(`reminders/${r.id}`,owner,'PATCH',{expectedVersion:1,...full}),200);assert.equal(reviewed.requiresReview,false);assert.equal(reviewed.version,2);assert.equal(await db.reminderScheduleRevision.count({where:{reminderId:r.id}}),1);
  const scheduledAt=clock.now();await db.reminderOccurrence.create({data:{reminderId:r.id,userId:owner.principal.userId,scheduledAt,status:'SCHEDULED'}});assert.equal((await report(r.id,scheduledAt.toISOString(),2,'MISSED',owner)).body.error.code,'VERSION_CONFLICT');
});
test('metadata/revision/FK checks reject invalid combinations while legacy remains intact',async()=>{
  const id=ok(await post('reminders',water)).id;
  for(const delegate of ['reminder','waterIntakeLog']){const seed=delegate==='reminder'?{userId:a.principal.userId,type:'WATER',title:'Invalid metadata',timezone:'UTC',schedule:{}}:{userId:a.principal.userId,amountMl:1,consumedAt:clock.now()};for(const extra of [{version:0},{idempotencyKey:randomUUID()},{creationDigest:'a'.repeat(64)}])await assert.rejects(db[delegate].create({data:{...seed,...extra}}));}
  const revision=await db.reminderScheduleRevision.findUnique({where:{reminderId_version:{reminderId:id,version:1}}});const {reminderId,version,type,status,timezone,schedule,startDate,endDate,effectiveFrom}=revision;
  await assert.rejects(db.reminderScheduleRevision.create({data:{reminderId,version:2,type,status,timezone,schedule,startDate,endDate,effectiveFrom}}));
  await assert.rejects(db.reminderOccurrence.create({data:{reminderId:id,userId:a.principal.userId,scheduledAt:clock.now(),status:'COMPLETED',reminderVersion:1,actedAt:clock.now(),actionDigest:'a'.repeat(64),completedAt:null}}));
  await assert.rejects(db.reminderOccurrence.create({data:{reminderId:id,userId:a.principal.userId,scheduledAt:clock.now(),status:'MISSED',reminderVersion:99,actedAt:clock.now(),actionDigest:'a'.repeat(64)}}));
});
test('rollback preserves parent, child, revisions and retry key after failures; lost ACK recovers once',async()=>{
  const realCreate=repo.createReminder.bind(repo),key=randomUUID();repo.createReminder=async(...args)=>{await realCreate(...args);throw new Error('private-transaction-marker');};try{assert.equal((await post('reminders',medication,a,key)).status,503);}finally{repo.createReminder=realCreate;}assert.equal(await db.reminder.count({where:{userId:a.principal.userId,idempotencyKey:key}}),0);const d=ok(await post('reminders',medication,a,key));
  const realUpdate=repo.updateReminder.bind(repo);repo.updateReminder=async(...args)=>{await realUpdate(...args);throw new Error('private-transaction-marker');};try{assert.equal((await request(`reminders/${d.id}`,a,'PATCH',{expectedVersion:1,title:'Must rollback',medication:{medicationName:'Must rollback'}})).status,503);}finally{repo.updateReminder=realUpdate;}const same=ok(await request(`reminders/${d.id}`),200);assert.equal(same.version,1);assert.equal(same.medication.medicationName,medication.medication.medicationName);assert.equal(await db.reminderScheduleRevision.count({where:{reminderId:d.id}}),1);
  const real=auth.runAuthorized.bind(auth),waterKey=randomUUID();auth.runAuthorized=async(...args)=>{await real(...args);throw new Error('private-lost-ack-marker');};try{assert.equal((await post('water-intakes',intake,a,waterKey)).status,503);}finally{auth.runAuthorized=real;}ok(await post('water-intakes',intake,a,waterKey));assert.equal(await db.waterIntakeLog.count({where:{userId:a.principal.userId,idempotencyKey:waterKey}}),1);
});
test('cross-owner legacy child is neither disclosed nor overwritten to make the request pass',async()=>{
  const owner=await active(),d=ok(await post('reminders',medication,owner));await db.medicationSchedule.update({where:{reminderId:d.id},data:{userId:b.principal.userId,medicationName:'private-foreign-medicine-marker'}});
  const get=await request(`reminders/${d.id}`,owner);assert.equal(get.status,503);assert.ok(!JSON.stringify(get.body).includes('private-foreign-medicine-marker'));
  assert.equal((await request(`reminders/${d.id}`,owner,'PATCH',{expectedVersion:1,medication:{medicationName:'Attempt'}})).status,503);assert.equal((await db.medicationSchedule.findUnique({where:{reminderId:d.id}})).userId,b.principal.userId);assert.equal((await db.reminder.findUnique({where:{id:d.id}})).version,1);
});
test('strict HTTP validation/parser caps remain private; notification provider was never called',async()=>{
  for(const query of ['page=0','page=1&page=2','unknown=private-query-marker'])assert.equal((await request(`reminders?${query}`)).status,400);
  for(const input of [{...water,targetAmountMl:0},{...water,schedule:{...water.schedule,endTime:'07:00'}},{...water,timezone:'EST'}])assert.equal((await post('reminders',input)).status,422);
  for(const amountMl of [0,-1,1.5,2147483648])assert.equal((await post('water-intakes',{...intake,amountMl})).status,422);assert.equal((await post('water-intakes',{...intake,amountMl:'250'})).status,400);assert.equal((await post('water-intakes',{...intake,consumedAt:new Date(timestamp+1).toISOString()})).status,422);
  for(const path of ['reminders','water-intakes']){const huge=await post(path,{...water,notes:'private-size-marker'.repeat(10000)});assert.equal(huge.status,413);assert.equal(huge.headers.get('cache-control'),'no-store');const bad=await fetch(`${base}/api/v1/${path}`,{method:'POST',headers:{'Content-Type':'application/json',Authorization:`Bearer ${a.token}`},body:'{"private-json-marker":'});assert.equal(bad.status,400);assert.equal(bad.headers.get('cache-control'),'no-store');await request(`${path}/private-path-marker?x=private-query-marker`);assert.ok(logs.some(l=>l.path===`/api/v1/${path}/:id`));}
  assert.equal(notificationCalls,0);assert.ok(!JSON.stringify(logs).includes('private-'));assert.ok(!JSON.stringify(logs).includes('Prescribed text'));assert.ok(!JSON.stringify(logs).includes('Synthetic location'));
});
test('session revoked after HTTP guard is rechecked before any configuration write',async()=>{
  const owner=await active(),real=auth.runAuthorized.bind(auth),key=randomUUID();let release,reached;const gate=new Promise(resolve=>{release=resolve;}),entered=new Promise(resolve=>{reached=resolve;});auth.runAuthorized=async(...args)=>{reached();await gate;return real(...args);};
  try{const pending=post('reminders',water,owner,key);await entered;await auth.logout(owner.principal,'ALL');release();const r=await pending;assert.equal(r.status,401);assert.equal(r.body.error.code,'AUTH_TOKEN_INVALID');assert.equal(await db.reminder.count({where:{userId:owner.principal.userId}}),0);}finally{release();auth.runAuthorized=real;}
});
