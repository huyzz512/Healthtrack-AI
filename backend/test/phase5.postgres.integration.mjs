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
import { JournalClock } from '../dist/common/journals/journal.js';
import { NutritionRepository } from '../dist/modules/nutrition/nutrition.port.js';
import { MoodRepository } from '../dist/modules/mood/mood.port.js';
import { OTP_PROVIDER } from '../dist/infrastructure/providers/provider.tokens.js';
import { configureApplication } from '../dist/app.setup.js';

dotenv.config({path:['.env','../.env'],quiet:true});
const connectionString=process.env.PHASE5_TEST_DATABASE_URL??process.env.DATABASE_URL;
if(!connectionString)throw new Error('DATABASE_URL or PHASE5_TEST_DATABASE_URL required; no connection string is logged.');
const schema=`phase5_test_${randomUUID().replaceAll('-','')}`;assert.match(schema,/^phase5_test_[a-f0-9]{32}$/);
let timestamp=Date.parse('2026-11-30T12:00:00Z');const clock={now:()=>new Date(timestamp)};
const food={foodName:'Synthetic food',portion:1.5,portionUnit:'SERVING',caloriesKcal:210.25,mealType:'LUNCH',consumedAt:'2026-11-30T05:00:00.000Z'};
const mood={mood:'HAPPY',note:'Synthetic note',recordedAt:food.consumedAt};
const password='Phase5Synthetic!234',deliveries=new Map(),logs=[];
const crypto=new AuthCrypto(new ConfigService({JWT_ACCESS_SECRET:randomBytes(48).toString('hex'),JWT_REFRESH_SECRET:randomBytes(48).toString('hex')}));
let app,db,module,base,auth,a,b,legacyOwner;const original={},migrated={};
async function active(){const email=`phase5-${randomUUID()}@example.test`;const {challenge:c}=await auth.register({email,fullName:'Synthetic Phase Five',password,confirmPassword:password});await auth.verifyOtp(c.challengeId,deliveries.get(c.challengeId).code);const session=await auth.login({email,password});return {token:session.accessToken,principal:await auth.authenticate(session.accessToken)};}
async function request(path,owner=a,method='GET',input,key){const r=await fetch(`${base}/api/v1/${path}`,{method,headers:{'Content-Type':'application/json',...(owner?{Authorization:`Bearer ${owner.token}`} : {}),...(key?{'Idempotency-Key':key}:{})},...(input===undefined?{}:{body:JSON.stringify(input)})});return {status:r.status,headers:r.headers,body:r.status===204?null:await r.json()};}
const post=(path,input,owner=a,key=randomUUID())=>request(path,owner,'POST',input,key);
function ok(r,status=201){assert.equal(r.status,status,JSON.stringify(r.body));return r.body?.data;}
const summary=(owner,date='2026-11-30',timezone='UTC')=>request(`food-entries/summary?${new URLSearchParams({date,timezone})}`,owner);
const trends=(owner,startDate='2026-11-30',endDate=startDate,timezone='UTC')=>request(`mood-entries/trends?${new URLSearchParams({startDate,endDate,timezone})}`,owner);

before(async()=>{
 const setup=new pg.Client({connectionString,connectionTimeoutMillis:5000});await setup.connect();
 try{
  await setup.query(`CREATE SCHEMA "${schema}"`);await setup.query(`SET search_path TO "${schema}"`);
  for(const entry of (await readdir(new URL('../prisma/migrations/',import.meta.url),{withFileTypes:true})).filter(e=>e.isDirectory()).sort((a,b)=>a.name.localeCompare(b.name))){
   if(entry.name==='20261130180000_phase5_nutrition_mood_metadata'){
    legacyOwner=randomUUID();await setup.query('INSERT INTO users(id,"fullName",status,"updatedAt") VALUES($1,$2,$3,now())',[legacyOwner,'Synthetic Legacy','ACTIVE']);
    for(const [i,meal]of ['BREAKFAST','LUNCH','DINNER','SNACK'].entries())await setup.query('INSERT INTO food_entries(id,"userId","foodName",portion,"portionUnit","caloriesKcal","mealType","consumedAt","createdAt","updatedAt") VALUES($1,$2,$3,$4,$5,$6,$7,$8,$8,$8)',[randomUUID(),legacyOwner,'Original food',i===0?-1:'99999999.99','legacy bowl',i===0?-2:i===1?0:'99999999.99',meal,'2026-11-01T00:00:00.123456Z']);
    for(const [i,state]of ['HAPPY','NORMAL','SAD','STRESSED','ANXIOUS'].entries())await setup.query('INSERT INTO mood_entries(id,"userId",mood,note,"recordedAt","createdAt","updatedAt") VALUES($1,$2,$3,$4,$5,$5,$5)',[randomUUID(),legacyOwner,state,i===0?null:'Original note '.repeat(100),'2026-11-01T00:00:00.654321Z']);
    for(const table of ['food_entries','mood_entries'])original[table]=(await setup.query(`SELECT to_jsonb(t) AS row FROM ${table} t ORDER BY id`)).rows;
   }
   await setup.query(await readFile(new URL(`../prisma/migrations/${entry.name}/migration.sql`,import.meta.url),'utf8'));
  }
  for(const table of ['food_entries','mood_entries'])migrated[table]=(await setup.query(`SELECT to_jsonb(t) - $1::text[] AS row FROM ${table} t ORDER BY id`,[['version','deletedAt','idempotencyKey','creationDigest']])).rows;
 }finally{await setup.end();}
 db=new PrismaClient({adapter:new PrismaPg({connectionString,max:5},{schema})});
 module=await Test.createTestingModule({imports:[AppModule]}).overrideProvider(PrismaService).useValue(db).overrideProvider(AuthCrypto).useValue(crypto).overrideProvider(JournalClock).useValue(clock)
  .overrideProvider(OTP_PROVIDER).useValue({async deliver(r){deliveries.set(r.challengeId,r);return {accepted:true,provider:'test-only'};}}).compile();
 app=module.createNestApplication({logger:false});configureApplication(app,{error(value){logs.push(value);}});await app.listen(0,'127.0.0.1');base=await app.getUrl();auth=module.get(AuthApplicationService); module.get(ConfigService).set('REGISTRATION_VERIFICATION_MODE','required');a=await active();b=await active();
},{timeout:30000});
after(async()=>{await app?.close();await db?.$disconnect();console.log(`Isolated Phase 5 synthetic schema retained: ${schema}`);});

test('additive migration preserves every original decimal, enum, note, owner and microsecond timestamp',async()=>{
 assert.deepEqual(migrated,original);
 for(const [delegate,count]of [['foodEntry',4],['moodEntry',5]]){const rows=await db[delegate].findMany({where:{userId:legacyOwner}});assert.equal(rows.length,count);assert.ok(rows.every(r=>r.version===1&&r.deletedAt===null&&r.idempotencyKey===null&&r.creationDigest===null));}
});
test('both collections are private/authenticated with empty lists and explicit empty summaries',async()=>{
 for(const path of ['food-entries','mood-entries']){const r=await request(path);ok(r,200);assert.deepEqual(r.body,{data:[],meta:{page:1,pageSize:20,total:0}});assert.equal(r.headers.get('cache-control'),'no-store');const anon=await request(path,null);assert.equal(anon.status,401);assert.equal(anon.headers.get('cache-control'),'no-store');}
 const s=ok(await summary(a),200);assert.equal(s.totalCaloriesKcal,0);assert.equal(s.entryCount,0);assert.equal(s.meals.length,4);
 const t=ok(await trends(a),200);assert.equal(t.days[0].latestMood,null);assert.equal(t.days[0].counts.NORMAL,0);
});
test('all meal/mood enums persist with total kcal and captured offline event time',async()=>{
 for(const mealType of ['BREAKFAST','LUNCH','DINNER','SNACK']){const d=ok(await post('food-entries',{...food,mealType,foodName:'🙂'.repeat(150)}));assert.equal(d.version,1);assert.equal(d.portion,1.5);assert.equal(d.caloriesKcal,210.25);assert.equal([...d.foodName].length,150);assert.equal(d.consumedAt,food.consumedAt);assert.equal(d.userId,undefined);assert.equal(d.creationDigest,undefined);}
 for(const state of ['HAPPY','NORMAL','SAD','STRESSED','ANXIOUS']){const d=ok(await post('mood-entries',{...mood,mood:state,note:null}));assert.equal(d.recordedAt,mood.recordedAt);assert.equal(d.note,null);assert.notEqual(d.createdAt,d.recordedAt);}
});
for(const [path,input,delegate]of [['food-entries',food,'foodEntry'],['mood-entries',mood,'moodEntry']]){
 test(`${path}: simultaneous retry creates once, keys are owner scoped, conflicts preserve original input`,async()=>{
  const key=randomUUID(),results=await Promise.all(Array.from({length:6},()=>post(path,input,a,key)));const ids=results.map(r=>ok(r).id);assert.equal(new Set(ids).size,1);assert.equal(await db[delegate].count({where:{userId:a.principal.userId,idempotencyKey:key}}),1);
  assert.notEqual(ok(await post(path,input,b,key)).id,ids[0]);const change=path==='food-entries'?{foodName:'Changed'}:{note:'Changed'};
  assert.equal((await post(path,{...input,...change},a,key)).body.error.code,'IDEMPOTENCY_CONFLICT');
  const patched=ok(await request(`${path}/${ids[0]}`,a,'PATCH',{expectedVersion:1,...change}),200);assert.equal(patched.version,2);assert.deepEqual(ok(await post(path,input,a,key)),patched);
 });
 test(`${path}: foreign get/patch/delete cannot disclose or modify a row`,async()=>{
  const d=ok(await post(path,input));for(const [method,body]of [['GET',undefined],['PATCH',{expectedVersion:1,...(path==='food-entries'?{portion:2}:{mood:'SAD'})}],['DELETE',{expectedVersion:1}]])assert.equal((await request(`${path}/${d.id}`,b,method,body)).status,404);
  assert.equal(ok(await request(`${path}/${d.id}`),200).version,1);
 });
 test(`${path}: update/delete CAS permits one winner and deleted replay remains identified`,async()=>{
  const key=randomUUID(),d=ok(await post(path,input,a,key));
  const patch={expectedVersion:1,...(path==='food-entries'?{portion:3}:{mood:'ANXIOUS'})};
  const race=await Promise.all([request(`${path}/${d.id}`,a,'PATCH',patch),request(`${path}/${d.id}`,a,'DELETE',{expectedVersion:1})]);assert.equal(race.filter(r=>[200,204].includes(r.status)).length,1);assert.ok(race.some(r=>[404,409].includes(r.status)));
  const row=await db[delegate].findUnique({where:{id:d.id}});if(!row.deletedAt)assert.equal((await request(`${path}/${d.id}`,a,'DELETE',{expectedVersion:2})).status,204);
  assert.equal((await request(`${path}/${d.id}`,a,'DELETE',{expectedVersion:1})).status,204);assert.equal((await request(`${path}/${d.id}`)).status,404);assert.equal((await post(path,input,a,key)).body.error.code,'RESOURCE_DELETED');
 });
}
test('same UUID key is independent across food and mood collections',async()=>{const key=randomUUID();ok(await post('food-entries',food,a,key));ok(await post('mood-entries',mood,a,key));});
test('exact summaries include zero-calorie entries, all meals, and update after edits/deletes',async()=>{
 const owner=await active();const first=ok(await post('food-entries',{...food,portion:50,caloriesKcal:0.1,mealType:'BREAKFAST'},owner));const second=ok(await post('food-entries',{...food,caloriesKcal:0.2},owner));ok(await post('food-entries',{...food,caloriesKcal:0},owner));
 let s=ok(await summary(owner),200);assert.equal(s.totalCaloriesKcal,0.3);assert.equal(s.entryCount,3);assert.deepEqual(s.meals.map(x=>x.entryCount),[1,2,0,0]);
 ok(await request(`food-entries/${first.id}`,owner,'PATCH',{expectedVersion:1,portion:2}),200);assert.equal(ok(await summary(owner),200).totalCaloriesKcal,0.3);
 ok(await request(`food-entries/${first.id}`,owner,'PATCH',{expectedVersion:2,caloriesKcal:0.4,mealType:'DINNER'}),200);assert.equal(ok(await summary(owner),200).totalCaloriesKcal,0.6);
 assert.equal((await request(`food-entries/${second.id}`,owner,'DELETE',{expectedVersion:1})).status,204);s=ok(await summary(owner),200);assert.equal(s.totalCaloriesKcal,0.4);assert.equal(s.entryCount,2);
});
test('aggregates and day lists scan more than 1000 rows without truncation and preserve stable pagination',async()=>{
 const owner=await active(),userId=owner.principal.userId;
 await db.foodEntry.createMany({data:Array.from({length:1001},(_,i)=>({userId,...food,consumedAt:new Date(food.consumedAt),foodName:`Synthetic ${i}`,caloriesKcal:i<3?'99999999.99':'0.01'}))});
 const s=ok(await summary(owner),200);assert.equal(s.entryCount,1001);assert.equal(s.totalCaloriesKcal,300000009.95);
 const r=await request('food-entries?date=2026-11-30&timezone=UTC&page=11&pageSize=100',owner);ok(r,200);assert.equal(r.body.meta.total,1001);assert.equal(r.body.data.length,1);
 const expected=await db.foodEntry.findMany({where:{userId},orderBy:[{consumedAt:'desc'},{id:'desc'}],skip:1000,take:1});assert.equal(r.body.data[0].id,expected[0].id);
 await db.moodEntry.createMany({data:Array.from({length:1001},()=>({userId,mood:'STRESSED',note:'private-batch-marker',recordedAt:new Date(mood.recordedAt)}))});const t=ok(await trends(owner),200);assert.equal(t.entryCount,1001);assert.equal(t.days[0].counts.STRESSED,1001);assert.ok(!JSON.stringify(t).includes('private-batch-marker'));
});
test('local-date selection handles 23/25-hour days, midnight fold/gap and whole-day skip',async()=>{
 const owner=await active();
 for(const [date,timezone,instants,expected]of [
  ['2026-03-08','America/New_York',['2026-03-08T04:59:59.999Z','2026-03-08T05:00:00Z','2026-03-09T03:59:59.999Z','2026-03-09T04:00:00Z'],2],
  ['2026-11-01','America/New_York',['2026-11-01T03:59:59.999Z','2026-11-01T04:00:00Z','2026-11-02T04:59:59.999Z','2026-11-02T05:00:00Z'],2],
  ['2020-11-01','America/Havana',['2020-11-01T04:30:00Z','2020-11-01T05:30:00Z'],2],
  ['2018-11-04','America/Sao_Paulo',['2018-11-04T02:59:59.999Z','2018-11-04T03:00:00Z','2018-11-05T01:59:59.999Z','2018-11-05T02:00:00Z'],2],
 ]){
  for(const time of instants){ok(await post('food-entries',{...food,caloriesKcal:1,consumedAt:time},owner));ok(await post('mood-entries',{...mood,recordedAt:time},owner));}
  assert.equal(ok(await summary(owner,date,timezone),200).entryCount,expected);assert.equal(ok(await trends(owner,date,date,timezone),200).entryCount,expected);
  const list=await request(`food-entries?${new URLSearchParams({date,timezone})}`,owner);ok(list,200);assert.equal(list.body.meta.total,expected);
 }
 assert.equal((await summary(owner,'2011-12-30','Pacific/Apia')).body.error.code,'NUTRITION_ENTRY_INVALID');assert.equal((await trends(owner,'2011-12-29','2011-12-31','Pacific/Apia')).body.error.code,'MOOD_ENTRY_INVALID');
});
test('calendar extremes avoid PostgreSQL year zero and preserve year 9999',async()=>{
 const owner=await active(),saved=timestamp;timestamp=Date.parse('9999-12-31T23:59:59.999Z');
 try{for(const date of ['0001-01-01','9999-12-31']){ok(await post('food-entries',{...food,consumedAt:`${date}T12:00:00Z`},owner));ok(await post('mood-entries',{...mood,recordedAt:`${date}T12:00:00Z`},owner));assert.equal(ok(await summary(owner,date),200).entryCount,1);assert.equal(ok(await trends(owner,date),200).entryCount,1);}}finally{timestamp=saved;}
});
test('mood editing preserves original time, note omission/clear and latest tie break; deletion changes counts',async()=>{
 const owner=await active(),one=ok(await post('mood-entries',mood,owner)),two=ok(await post('mood-entries',{...mood,mood:'SAD'},owner));
 let t=ok(await trends(owner,'2026-11-29','2026-11-30'),200);assert.equal(t.days[0].latestMood,null);const latest=[one,two].sort((a,b)=>b.id.localeCompare(a.id))[0];assert.equal(t.days[1].latestMood,latest.mood);
 const changed=ok(await request(`mood-entries/${one.id}`,owner,'PATCH',{expectedVersion:1,mood:'ANXIOUS'}),200);assert.equal(changed.note,mood.note);assert.equal(changed.recordedAt,mood.recordedAt);
 assert.equal(ok(await request(`mood-entries/${one.id}`,owner,'PATCH',{expectedVersion:2,note:null}),200).note,null);assert.equal((await request(`mood-entries/${one.id}`,owner,'PATCH',{expectedVersion:3,recordedAt:food.consumedAt})).status,400);
 assert.equal((await request(`mood-entries/${two.id}`,owner,'DELETE',{expectedVersion:1})).status,204);t=ok(await trends(owner),200);assert.equal(t.entryCount,1);assert.equal(t.days[0].counts.ANXIOUS,1);
});
test('UTC/category filters use inclusive from/exclusive to and reject mixed or repeated query values',async()=>{
 const owner=await active();ok(await post('food-entries',food,owner));ok(await post('mood-entries',mood,owner));
 for(const [path,field,value]of [['food-entries','mealType','LUNCH'],['mood-entries','mood','HAPPY']]){
  const q=new URLSearchParams({from:food.consumedAt,to:'2026-11-30T06:00:00Z',[field]:value});assert.equal((await request(`${path}?${q}`,owner)).body.meta.total,1);
  assert.equal((await request(`${path}?to=${food.consumedAt}`,owner)).body.meta.total,0);
  for(const query of ['page=0','page=1&page=2','date=2026-11-30','date=2026-11-30&timezone=UTC&from=2026-11-01T00:00:00Z','from=2026-11-30T00:00:00Z&to=2026-11-30T00:00:00Z','unknown=private-query-marker'])assert.equal((await request(`${path}?${query}`,owner)).status,400);
 }
});
test('legacy units/long notes stay readable, require explicit correction and retain exact original timestamps',async()=>{
 const owner=await active(),userId=owner.principal.userId;const f=await db.foodEntry.create({data:{userId,...food,consumedAt:new Date(food.consumedAt),portionUnit:'legacy bowl'}});const m=await db.moodEntry.create({data:{userId,...mood,note:'x'.repeat(1001),recordedAt:new Date(mood.recordedAt)}});
 assert.equal(ok(await request(`food-entries/${f.id}`,owner),200).portionUnit,'legacy bowl');assert.equal(ok(await summary(owner),200).totalCaloriesKcal,210.25);
 assert.equal((await request(`food-entries/${f.id}`,owner,'PATCH',{expectedVersion:1,foodName:'New'})).status,422);ok(await request(`food-entries/${f.id}`,owner,'PATCH',{expectedVersion:1,portionUnit:'SERVING'}),200);
 assert.equal(ok(await request(`mood-entries/${m.id}`,owner),200).note.length,1001);assert.equal((await request(`mood-entries/${m.id}`,owner,'PATCH',{expectedVersion:1,mood:'SAD'})).status,400);ok(await request(`mood-entries/${m.id}`,owner,'PATCH',{expectedVersion:1,note:null}),200);
 await db.foodEntry.update({where:{id:f.id},data:{caloriesKcal:-1}});const bad=await summary(owner);assert.equal(bad.status,503);assert.equal(bad.body.error.details,null);assert.equal((await db.foodEntry.findUnique({where:{id:f.id}})).caloriesKcal.toString(),'-1');
});
test('database checks reject orphan retry metadata and nonpositive versions',async()=>{
 for(const [delegate,input]of [['foodEntry',{...food,consumedAt:new Date(food.consumedAt)}],['moodEntry',{...mood,recordedAt:new Date(mood.recordedAt)}]])for(const extra of [{version:0},{idempotencyKey:randomUUID()},{creationDigest:'a'.repeat(64)},{idempotencyKey:randomUUID(),creationDigest:'z'.repeat(64)}])await assert.rejects(db[delegate].create({data:{userId:a.principal.userId,...input,...extra}}));
});
test('editing content preserves legacy microsecond event times unless food time is explicitly corrected',async()=>{
 const owner=await active(),client=new pg.Client({connectionString});await client.connect();
 try{
  await client.query(`SET search_path TO "${schema}"`);
  const f=ok(await post('food-entries',food,owner)),m=ok(await post('mood-entries',mood,owner));
  for(const [table,field,id]of [['food_entries','consumedAt',f.id],['mood_entries','recordedAt',m.id]])await client.query(`UPDATE ${table} SET "${field}"=$1 WHERE id=$2`,['2026-11-30T05:00:00.123456Z',id]);
  ok(await request(`food-entries/${f.id}`,owner,'PATCH',{expectedVersion:1,portion:2}),200);ok(await request(`mood-entries/${m.id}`,owner,'PATCH',{expectedVersion:1,note:null}),200);
  for(const [table,field,id]of [['food_entries','consumedAt',f.id],['mood_entries','recordedAt',m.id]])assert.equal((await client.query(`SELECT "${field}"=$1::timestamptz AS same FROM ${table} WHERE id=$2`,['2026-11-30T05:00:00.123456Z',id])).rows[0].same,true);
  ok(await request(`food-entries/${f.id}`,owner,'PATCH',{expectedVersion:2,consumedAt:'2026-11-30T06:00:00Z'}),200);assert.equal((await db.foodEntry.findUnique({where:{id:f.id}})).consumedAt.toISOString(),'2026-11-30T06:00:00.000Z');
 }finally{await client.end();}
});
test('transaction failures roll back create/edit and lost acknowledgement replays one committed row',async()=>{
 for(const [token,path,input,delegate]of [[NutritionRepository,'food-entries',food,'foodEntry'],[MoodRepository,'mood-entries',mood,'moodEntry']]){
  const repo=module.get(token),create=repo.create.bind(repo),key=randomUUID();repo.create=async(...args)=>{await create(...args);throw new Error('private-transaction-marker');};try{assert.equal((await post(path,input,a,key)).status,503);}finally{repo.create=create;}assert.equal(await db[delegate].count({where:{userId:a.principal.userId,idempotencyKey:key}}),0);
  const d=ok(await post(path,input,a,key)),update=repo.update.bind(repo);repo.update=async(...args)=>{await update(...args);throw new Error('private-update-marker');};try{assert.equal((await request(`${path}/${d.id}`,a,'PATCH',{expectedVersion:1,...(path==='food-entries'?{caloriesKcal:2}:{note:null})})).status,503);}finally{repo.update=update;}assert.equal(ok(await request(`${path}/${d.id}`),200).version,1);
  const real=auth.runAuthorized.bind(auth),lostKey=randomUUID();auth.runAuthorized=async(...args)=>{await real(...args);throw new Error('private-lost-ack-marker');};try{assert.equal((await post(path,input,a,lostKey)).status,503);}finally{auth.runAuthorized=real;}ok(await post(path,input,a,lostKey));assert.equal(await db[delegate].count({where:{userId:a.principal.userId,idempotencyKey:lostKey}}),1);
 }
});
test('HTTP validation, size/parser failures and path/query redaction keep journals private',async()=>{
 for(const [path,input]of [['food-entries',food],['mood-entries',mood]]){
  assert.equal((await request(path,a,'POST',input)).status,400);assert.equal((await post(path,{...input,userId:b.principal.userId})).status,400);
  const bad=await fetch(`${base}/api/v1/${path}`,{method:'POST',headers:{'Content-Type':'application/json',Authorization:`Bearer ${a.token}`},body:'{"private-json-marker":'});assert.equal(bad.status,400);assert.equal(bad.headers.get('cache-control'),'no-store');
  const huge=await post(path,{...input,note:'private-size-marker'.repeat(10000)});assert.equal(huge.status,413);assert.equal(huge.headers.get('cache-control'),'no-store');
  await request(`${path}/private-path-marker?x=private-query-marker`);assert.ok(logs.some(l=>l.path===`/api/v1/${path}/:id`));
 }
 for(const input of [{...food,portion:0},{...food,caloriesKcal:-1},{...food,portionUnit:'kg'},{...food,consumedAt:'9999-12-31T00:00:00Z'}])assert.equal((await post('food-entries',input)).status,422);
 for(const input of [{...food,caloriesKcal:'1'},{...food,portion:1.001},{...food,mealType:'UNKNOWN'}])assert.equal((await post('food-entries',input)).status,400);
 assert.equal((await post('mood-entries',{...mood,mood:'UNKNOWN'})).status,400);assert.equal((await post('mood-entries',{...mood,recordedAt:'9999-12-31T00:00:00Z'})).status,422);
 assert.ok(!JSON.stringify(logs).includes('private-'));assert.ok(!JSON.stringify(logs).includes('Synthetic food'));assert.ok(!JSON.stringify(logs).includes('Synthetic note'));
});
test('live session revocation after guard prevents journal write and consumes no retry key',async()=>{
 const owner=await active(),real=auth.runAuthorized.bind(auth),key=randomUUID();let release,reached;const gate=new Promise(r=>{release=r;}),entered=new Promise(r=>{reached=r;});auth.runAuthorized=async(...args)=>{reached();await gate;return real(...args);};
 try{const pending=post('mood-entries',mood,owner,key);await entered;await auth.logout(owner.principal,'ALL');release();const r=await pending;assert.equal(r.status,401);assert.equal(r.body.error.code,'AUTH_TOKEN_INVALID');assert.equal(await db.moodEntry.count({where:{userId:owner.principal.userId}}),0);}finally{release();auth.runAuthorized=real;}
});
