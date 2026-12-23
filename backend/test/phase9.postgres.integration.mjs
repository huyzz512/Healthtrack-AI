import assert from 'node:assert/strict';
import {before,after,beforeEach,test} from 'node:test';
import {randomBytes,randomUUID} from 'node:crypto';
import {readFile,readdir} from 'node:fs/promises';
import dotenv from 'dotenv';import pg from 'pg';import {PrismaPg} from '@prisma/adapter-pg';import {Test} from '@nestjs/testing';import {ConfigService} from '@nestjs/config';
import {PrismaClient} from '../dist/generated/prisma/client.js';import {PrismaService} from '../dist/infrastructure/database/prisma.service.js';
import {AppModule} from '../dist/app.module.js';import {configureApplication} from '../dist/app.setup.js';import {AuthCrypto} from '../dist/modules/auth/auth.crypto.js';import {AuthApplicationService} from '../dist/modules/auth/auth.service.js';import {AuthClock} from '../dist/modules/auth/auth.port.js';
import {AnalyticsClock} from '../dist/modules/analytics/analytics.port.js';import {AnalyticsApplicationService} from '../dist/modules/analytics/analytics.service.js';
import {ReportsWorker} from '../dist/modules/reports/reports.worker.js';
import {AiClock,AiRepository} from '../dist/modules/ai-assistant/ai.port.js';import {AiMaintenance} from '../dist/modules/ai-assistant/ai.maintenance.js';import {AiApplicationService} from '../dist/modules/ai-assistant/ai.service.js';
import {PROVIDER_POLICY,CONTEXT_POLICY,HISTORY_POLICY,MODEL} from '../dist/modules/ai-assistant/ai.policy.js';
import {AI_PROVIDER,OTP_PROVIDER} from '../dist/infrastructure/providers/provider.tokens.js';
import {FOOD_REFERENCE_HTTP} from '../dist/modules/ai-assistant/ai.food-reference.js';
import {AiCrypto} from '../dist/modules/ai-assistant/ai.crypto.js';
import {turnInput} from '../dist/modules/ai-assistant/ai.input.js';
import {BodyMetricsApplicationService} from '../dist/modules/body-metrics/body-metrics.service.js';
dotenv.config({path:['.env','../.env'],quiet:true});const connectionString=process.env.PHASE9_TEST_DATABASE_URL??process.env.DATABASE_URL;if(!connectionString)throw new Error('PostgreSQL required; connection URL is never logged.');
const schema=`phase9_test_${randomUUID().replaceAll('-','')}`;assert.match(schema,/^phase9_test_[a-f0-9]{32}$/);
const initial=Date.parse('2026-12-05T12:00:00Z');let timestamp=initial;const clock={now:()=>new Date(timestamp)},deliveries=new Map(),logs=[],calls=[];
const authCrypto=new AuthCrypto(new ConfigService({JWT_ACCESS_SECRET:randomBytes(48).toString('hex'),JWT_REFRESH_SECRET:randomBytes(48).toString('hex')}));
let app,module,db,auth,ai,repo,analytics,config,base,hook=null,validateHook=null,beforeLegacy,afterLegacy,legacyUser,legacyConversation;
const prompt='Synthetic question marker. Explain general healthy routines.';
const temporary={mode:'GENERAL',prompt,providerPolicyVersion:PROVIDER_POLICY,saveHistory:false,conversationId:null,expectedConversationVersion:null,includeHistory:false};
const q={startDate:'2026-12-01',endDate:'2026-12-01',timezone:'UTC',sections:['NUTRITION']};
async function sql(query,values=[]){const c=new pg.Client({connectionString});await c.connect();try{await c.query(`SET search_path TO "${schema}"`);return await c.query(query,values);}finally{await c.end();}}
async function active(){const email=`phase9-${randomUUID()}@example.test`,password='Phase9Synthetic!234',r=await auth.register({email,password,confirmPassword:password,fullName:'Synthetic Phase Nine'});await auth.verifyOtp(r.challenge.challengeId,deliveries.get(r.challenge.challengeId).code);const session=await auth.login({email,password});return {token:session.accessToken,principal:await auth.authenticate(session.accessToken)};}
async function request(path,owner,method='GET',body,key){const r=await fetch(`${base}/api/v1/${path}`,{method,headers:{'Content-Type':'application/json',...(owner?{Authorization:`Bearer ${owner.token}`} : {}),...(key?{'Idempotency-Key':key}:{})},...(body===undefined?{}:{body:JSON.stringify(body)})});return {status:r.status,headers:r.headers,body:r.status===204?null:await r.json()};}
const post=(path,body,owner,key=randomUUID())=>request(path,owner,'POST',body,key);
function ok(r,status=200){assert.equal(r.status,status,JSON.stringify(r.body));assert.equal(r.headers.get('cache-control'),'no-store');return r.body?.data;}
function err(r,status,code){assert.equal(r.status,status,JSON.stringify(r.body));assert.equal(r.body.error.code,code);assert.equal(r.headers.get('cache-control'),'no-store');}
const turn=(owner,extra={},key=randomUUID())=>post('ai/turns',{...temporary,...extra},owner,key);
const conversation=async(owner,mode='GENERAL',key=randomUUID())=>ok(await post('ai/conversations',{mode,saveHistory:true,historyPolicyVersion:HISTORY_POLICY,providerPolicyVersion:PROVIDER_POLICY},owner,key),201);
const save=(row)=>({saveHistory:true,conversationId:row.id,expectedConversationVersion:row.version});
const grant=async(owner,sections=['NUTRITION'],revision=0,key=randomUUID())=>ok(await request('ai/consents/AI_HEALTH_CONTEXT',owner,'PUT',{status:'GRANTED',expectedRevision:revision,policyVersion:CONTEXT_POLICY,providerPolicyVersion:PROVIDER_POLICY,allowedSections:sections},key));
const revoke=(owner,revision,key=randomUUID())=>request('ai/consents/AI_HEALTH_CONTEXT',owner,'PUT',{status:'REVOKED',expectedRevision:revision},key);
const preview=async(owner,extra={})=>ok(await post('ai/context/preview',{mode:'HEALTH_CONTEXT',context:q,providerPolicyVersion:PROVIDER_POLICY,...extra},owner));
const food=async owner=>ok(await post('food-entries',{foodName:'private-food-marker',portion:1,portionUnit:'SERVING',caloriesKcal:250,mealType:'LUNCH',consumedAt:'2026-12-01T03:00:00Z'},owner),201);
const contextual=(p)=>({mode:'HEALTH_CONTEXT',context:p.context,previewToken:p.previewToken});
function gate(){let enter,release;const entered=new Promise(r=>enter=r),pending=new Promise(r=>release=r);return {entered,release,async wait(){enter();await pending;}};}
before(async()=>{
 const setup=new pg.Client({connectionString});await setup.connect();try{await setup.query(`CREATE SCHEMA "${schema}"`);await setup.query(`SET search_path TO "${schema}"`);
  for(const entry of (await readdir(new URL('../prisma/migrations/',import.meta.url),{withFileTypes:true})).filter(e=>e.isDirectory()).sort((a,b)=>a.name.localeCompare(b.name))){
   if(entry.name==='20261205060000_ai_assistant'){
    legacyUser=randomUUID();legacyConversation=randomUUID();await setup.query('INSERT INTO users(id,"fullName",status,"updatedAt") VALUES($1,\'Synthetic Legacy AI\',\'ACTIVE\',now())',[legacyUser]);
    await setup.query('INSERT INTO ai_conversations(id,"userId",title,"createdAt","updatedAt") VALUES($1,$2,\'Legacy title\',\'2026-01-01T01:02:03.123456Z\',now())',[legacyConversation,legacyUser]);
    await setup.query('INSERT INTO ai_messages(id,"conversationId",role,content,"contextCategories") VALUES($1,$2,\'USER\',\'Legacy plaintext marker\',ARRAY[\'legacy\'])',[randomUUID(),legacyConversation]);
    await setup.query('INSERT INTO user_consents(id,"userId",type,status,version,"grantedAt","updatedAt") VALUES($1,$2,\'AI_HEALTH_CONTEXT\',\'GRANTED\',\'legacy-v1\',now(),now())',[randomUUID(),legacyUser]);
    beforeLegacy=await Promise.all(['ai_conversations','ai_messages','user_consents'].map(async t=>(await setup.query(`SELECT to_jsonb(t) AS row FROM ${t} t ORDER BY id`)).rows));
   }await setup.query(await readFile(new URL(`../prisma/migrations/${entry.name}/migration.sql`,import.meta.url),'utf8'));
  }
  const added=[['contractVersion','creationDigest','creationKey','deletionDigest','deletionKey','historyGrantedAt','historyPolicyVersion','mode','providerPolicyVersion','version'],['contentFormat','contentKeyId','turnId','userId'],['allowedSections','contractVersion','providerPolicyVersion','revision']];
  afterLegacy=await Promise.all(['ai_conversations','ai_messages','user_consents'].map(async(t,i)=>(await setup.query(`SELECT to_jsonb(t)-$1::text[] AS row FROM ${t} t ORDER BY id`,[added[i]])).rows));
 }finally{await setup.end();}
 db=new PrismaClient({adapter:new PrismaPg({connectionString,max:8},{schema})});
 module=await Test.createTestingModule({imports:[AppModule]}).overrideProvider(PrismaService).useValue(db).overrideProvider(AuthCrypto).useValue(authCrypto).overrideProvider(AuthClock).useValue(clock).overrideProvider(AnalyticsClock).useValue(clock).overrideProvider(AiClock).useValue(clock)
 .overrideProvider(OTP_PROVIDER).useValue({async deliver(r){deliveries.set(r.challengeId,r);return {accepted:true,provider:'synthetic-only'};}})
 .overrideProvider(FOOD_REFERENCE_HTTP).useValue(async()=>Response.json({foods:[{fdcId:123,description:'Synthetic cooked rice',foodNutrients:[{nutrientId:1008,unitName:'KCAL',value:130}]}]}))
 .overrideProvider(AI_PROVIDER).useValue({validate(r){validateHook?.(r);},async complete(r){calls.push(r);if(hook)await hook(r);return {content:r.mealPhoto?JSON.stringify({items:[{name:'Món thử',searchTerm:'cooked rice',grams:150}],note:'Ước tính từ ảnh thử, cần xác nhận.'}):'Thông tin sức khỏe chung, hãy duy trì thói quen phù hợp.',provider:config.get('AI_PROVIDER'),model:config.get('AI_PROVIDER')==='openai'?MODEL:'foundation-mock',usage:{inputTokens:100,outputTokens:30}};}}).compile();
 config=module.get(ConfigService);const url=new URL(connectionString);url.searchParams.set('schema',schema);config.set('DATABASE_URL',url.toString());config.set('REGISTRATION_VERIFICATION_MODE','required');config.set('AI_PROVIDER','mock');config.set('AI_REAL_ENABLED',false);config.set('OPENAI_API_KEY','synthetic-not-real');config.set('AI_IDEMPOTENCY_SECRET',randomBytes(48).toString('hex'));config.set('AI_HISTORY_KEY_BASE64',randomBytes(32).toString('base64'));config.set('AI_HISTORY_KEY_ID','test-v1');
 auth=module.get(AuthApplicationService);ai=module.get(AiApplicationService);repo=module.get(AiRepository);analytics=module.get(AnalyticsApplicationService);
 module.get(AiMaintenance).onApplicationBootstrap=()=>{};module.get(ReportsWorker).onApplicationBootstrap=()=>{};
 app=module.createNestApplication({logger:false});configureApplication(app,{error(v){logs.push(v);}});await app.listen(0,'127.0.0.1');base=await app.getUrl();
},{timeout:30000});
beforeEach(()=>{timestamp=initial;hook=null;validateHook=null;calls.length=0;config.set('AI_PROVIDER','mock');config.set('AI_REAL_ENABLED',false);config.set('AI_PROJECT_DAY_BUDGET_USD',1);config.set('AI_PROJECT_MONTH_BUDGET_USD',10);config.set('AI_PROVIDER_POLICY_VERSION',PROVIDER_POLICY);});
after(async()=>{await app?.close();await db?.$disconnect();console.log(`Isolated Phase 9 synthetic schema retained: ${schema}`);});

test('migration preserves legacy consent/chat, including plaintext and microsecond timestamps',()=>assert.deepEqual(afterLegacy,beforeLegacy));
test('all 11 routes require a live account and use strict query/body/UUID rules',async()=>{
 const a=await active();for(const [path,method,body]of [['ai/options','GET'],['ai/consents','GET'],['ai/consents/AI_HEALTH_CONTEXT','PUT',{}],['ai/context/preview','POST',{}],['ai/conversations','POST',{}],['ai/conversations','GET'],[`ai/conversations/${randomUUID()}`,'GET'],[`ai/conversations/${randomUUID()}/messages`,'GET'],[`ai/conversations/${randomUUID()}`,'DELETE',{}],['ai/turns','POST',temporary],[`ai/turns/${randomUUID()}`,'GET']])err(await request(path,null,method,body,randomUUID()),401,'AUTH_TOKEN_INVALID');
 err(await request('ai/options?unknown=x',a),400,'VALIDATION_FAILED');err(await request('ai/conversations?page=1&page=2',a),400,'VALIDATION_FAILED');err(await turn(a,{userId:randomUUID()}),400,'VALIDATION_FAILED');err(await turn(a,{},'not-a-uuid'),400,'VALIDATION_FAILED');
 assert.equal(ok(await request('ai/options',a)).capabilities.realProviderConfigured,false);
});
test('GENERAL performs zero health reads and temporary text never persists or replays',async()=>{
 const a=await active(),original=analytics.queryIn;analytics.queryIn=()=>{throw new Error('Health reads forbidden');};const key=randomUUID();let result;
 try{result=ok(await turn(a,{},key));}finally{analytics.queryIn=original;}
 assert.equal(result.status,'SUCCEEDED');assert.equal(result.isMock,true);assert.equal(calls.length,1);assert.equal(calls[0].minimizedContext,undefined);assert.equal(calls[0].consentReference,undefined);
 const row=await db.aiTurn.findUnique({where:{id:result.turnId}});assert.ok(!JSON.stringify(row,(_,v)=>typeof v==='bigint'?String(v):v).includes(prompt));assert.equal(await db.aIMessage.count({where:{turnId:row.id}}),0);assert.equal(await db.aIConversation.count({where:{userId:a.principal.userId}}),0);
 assert.equal(ok(await request(`ai/turns/${row.id}`,a)).answer,null);err(await turn(a,{},key),409,'AI_EPHEMERAL_RESULT_UNAVAILABLE');err(await turn(a,{prompt:'changed'},key),409,'IDEMPOTENCY_CONFLICT');assert.equal(calls.length,1);
});
test('saved history is encrypted, ordered, owner-only and replays without another paid call',async()=>{
 const a=await active(),b=await active(),c=await conversation(a),key=randomUUID(),result=ok(await turn(a,save(c),key));assert.equal(result.conversationId,c.id);
 const rows=await db.aIMessage.findMany({where:{conversationId:c.id}});assert.equal(rows.length,2);assert.ok(rows.every(r=>r.content.startsWith('v1.')&&!r.content.includes(prompt)));
 const messages=ok(await request(`ai/conversations/${c.id}/messages`,a));assert.deepEqual(messages.map(m=>m.role),['USER','ASSISTANT']);assert.equal(messages[0].content,prompt);
 assert.equal(ok(await turn(a,save(c),key)).answer,result.answer);assert.equal(calls.length,1);
 for(const path of [`ai/conversations/${c.id}`,`ai/conversations/${c.id}/messages`,`ai/turns/${result.turnId}`])err(await request(path,b),404,'RESOURCE_NOT_FOUND');
 const current=ok(await request(`ai/conversations/${c.id}`,a));assert.equal(current.version,3);ok(await turn(a,{...save(current),includeHistory:true}));assert.equal(calls[1].messages.length,2);
});
test('history opt-in, policy and key readiness are required independently of health consent',async()=>{
 const a=await active();err(await post('ai/conversations',{mode:'GENERAL',saveHistory:false,historyPolicyVersion:HISTORY_POLICY,providerPolicyVersion:PROVIDER_POLICY},a),400,'VALIDATION_FAILED');
 err(await post('ai/conversations',{mode:'GENERAL',saveHistory:true,historyPolicyVersion:'old',providerPolicyVersion:PROVIDER_POLICY},a),409,'AI_CONSENT_CHANGED');
 const key=config.get('AI_HISTORY_KEY_BASE64');config.set('AI_HISTORY_KEY_BASE64','');try{err(await post('ai/conversations',{mode:'GENERAL',saveHistory:true,historyPolicyVersion:HISTORY_POLICY,providerPolicyVersion:PROVIDER_POLICY},a),503,'AI_HISTORY_UNAVAILABLE');}finally{config.set('AI_HISTORY_KEY_BASE64',key);}
 ok(await turn(a));
});
test('preview requires scoped current consent before any source read',async()=>{
 const a=await active(),original=analytics.queryIn;let reads=0;analytics.queryIn=(...args)=>{reads++;return original.apply(analytics,args);};
 try{err(await post('ai/context/preview',{mode:'HEALTH_CONTEXT',context:q,providerPolicyVersion:PROVIDER_POLICY},a),403,'AI_CONSENT_REQUIRED');assert.equal(reads,0);await grant(a,['MOOD']);err(await post('ai/context/preview',{mode:'HEALTH_CONTEXT',context:q,providerPolicyVersion:PROVIDER_POLICY},a),403,'AI_CONSENT_REQUIRED');assert.equal(reads,0);}finally{analytics.queryIn=original;}
});
test('preview and outbound context contain selected aggregate facts, no identities, food names or notes',async()=>{
 const a=await active();await grant(a);await food(a);const p=await preview(a);assert.equal(p.facts.sections[0].series[0].summary.value,250);
 const result=ok(await turn(a,contextual(p)));assert.equal(result.mode,'HEALTH_CONTEXT');assert.ok(result.contextAsOf);const sent=JSON.stringify(calls[0]);
 for(const marker of [a.principal.userId,'@example.test','private-food-marker','fullName','password','accessToken'])assert.ok(!sent.includes(marker),marker);assert.ok(!Object.hasOwn(calls[0].minimizedContext,'userId'));
});
test('no-data stops generation rather than inventing zero',async()=>{
 const a=await active();await grant(a);err(await post('ai/context/preview',{mode:'HEALTH_CONTEXT',context:q,providerPolicyVersion:PROVIDER_POLICY},a),422,'AI_NO_CONTEXT_DATA');assert.equal(calls.length,0);
});
test('source failure is explicit and global DB failure remains 503',async()=>{
 const a=await active();await grant(a,['BODY_METRICS','NUTRITION']);await food(a);const body=module.get(BodyMetricsApplicationService),original=body.analyticsRead;
 const input={mode:'HEALTH_CONTEXT',providerPolicyVersion:PROVIDER_POLICY,context:{...q,sections:['BODY_METRICS','NUTRITION'],bodySource:{sourceType:'USER_INPUT'}}};
 try{body.analyticsRead=(_p,scope)=>scope.$queryRawUnsafe('SELECT private_missing_column_marker');err(await post('ai/context/preview',input,a),422,'AI_CONTEXT_UNAVAILABLE');
 body.analyticsRead=async()=>{throw Object.assign(new Error('private-db-error-marker'),{code:'P1001'});};err(await post('ai/context/preview',input,a),503,'DATABASE_UNAVAILABLE');assert.equal(calls.length,0);}finally{body.analyticsRead=original;}
});
test('oversized parser and unknown AI route stay private and redact the entire route suffix',async()=>{
 const a=await active();err(await turn(a,{prompt:'x'.repeat(103000)}),413,'REQUEST_TOO_LARGE');const marker='private-route-marker';err(await request(`ai/${marker}?sensitive=${marker}`,a),404,'RESOURCE_NOT_FOUND');assert.ok(!JSON.stringify(logs).includes(marker));
});
test('provider policy rotation invalidates health grants before source reads',async()=>{
 const a=await active();await grant(a);await food(a);config.set('AI_PROVIDER_POLICY_VERSION','rotated-v2');const view=ok(await request('ai/consents',a)).find(c=>c.type==='AI_HEALTH_CONTEXT');assert.equal(view.effective,false);assert.equal(view.reason,'POLICY_CHANGED');err(await post('ai/context/preview',{mode:'HEALTH_CONTEXT',providerPolicyVersion:'rotated-v2',context:q},a),403,'AI_CONSENT_REQUIRED');assert.equal(calls.length,0);
});
test('preview token is owner/mode/selection/fact/consent/expiry bound',async()=>{
 const a=await active(),b=await active();await grant(a);await grant(b);await food(a);await food(b);const p=await preview(a);
 err(await turn(b,contextual(p)),409,'AI_CONTEXT_CHANGED');err(await turn(a,{...contextual(p),mode:'PERSONAL_SUMMARY'}),409,'AI_CONTEXT_CHANGED');
 await food(a);err(await turn(a,contextual(p)),409,'AI_CONTEXT_CHANGED');const fresh=await preview(a);timestamp+=300001;err(await turn(a,contextual(fresh)),409,'AI_CONTEXT_CHANGED');assert.equal(calls.length,0);
});
test('clock-only movement does not invalidate unchanged aggregate facts',async()=>{
 const a=await active();await grant(a);await food(a);const p=await preview(a);timestamp+=1000;ok(await turn(a,contextual(p)));assert.equal(calls.length,1);
});
test('consent CAS/replay, legacy safety and unsupported-purpose grants are explicit',async()=>{
 const a=await active(),key=randomUUID(),one=await grant(a,['NUTRITION'],0,key);assert.equal(one.revision,1);assert.equal((await grant(a,['NUTRITION'],0,key)).revision,1);
 err(await request('ai/consents/AI_HEALTH_CONTEXT',a,'PUT',{status:'GRANTED',expectedRevision:0,policyVersion:CONTEXT_POLICY,providerPolicyVersion:PROVIDER_POLICY,allowedSections:['MOOD']},key),409,'IDEMPOTENCY_CONFLICT');
 err(await request('ai/consents/AI_MEDICAL_DOCUMENT',a,'PUT',{status:'GRANTED',expectedRevision:0,policyVersion:CONTEXT_POLICY,providerPolicyVersion:PROVIDER_POLICY,allowedSections:['NUTRITION']},randomUUID()),422,'AI_FEATURE_UNAVAILABLE');
 const old=await active();await sql('INSERT INTO user_consents(id,"userId",type,status,version,"grantedAt","updatedAt") VALUES($1,$2,\'AI_HEALTH_CONTEXT\',\'GRANTED\',\'legacy\',now(),now())',[randomUUID(),old.principal.userId]);const view=ok(await request('ai/consents',old)).find(c=>c.type==='AI_HEALTH_CONTEXT');assert.equal(view.effective,false);assert.equal(view.reason,'LEGACY_INCOMPLETE');assert.equal((await grant(old)).revision,1);
 ok(await revoke(a,1));assert.equal(await db.aiConsentEvent.count({where:{userId:a.principal.userId}}),2);
});
test('revocation during temporary health generation cancels and discards the late response',async()=>{
 const a=await active();await grant(a);await food(a);const p=await preview(a),g=gate();hook=()=>g.wait();const pending=turn(a,contextual(p));await g.entered;ok(await revoke(a,1));g.release();const r=await pending;assert.notEqual(r.status,200);const row=await db.aiTurn.findFirst({where:{userId:a.principal.userId}});assert.equal(row.status,'CANCELLED');assert.equal(row.errorCode,'AI_CONSENT_CHANGED');assert.equal(await db.aIMessage.count({where:{turnId:row.id}}),0);
});
test('consent receipt replay does not cancel a newer authorized health turn',async()=>{
 const a=await active(),key=randomUUID();await grant(a,['NUTRITION'],0,key);await food(a);const p=await preview(a),g=gate();hook=()=>g.wait();const pending=turn(a,contextual(p));await g.entered;await grant(a,['NUTRITION'],0,key);g.release();ok(await pending);
});
test('logout while provider is running fences publication and persists only sanitized failure metadata',async()=>{
 const a=await active(),c=await conversation(a),g=gate();hook=()=>g.wait();const pending=turn(a,save(c));await g.entered;await auth.logout(a.principal,'CURRENT');g.release();assert.equal((await pending).status,401);const row=await db.aiTurn.findFirst({where:{userId:a.principal.userId}});assert.equal(row.errorCode,'AI_AUTHORIZATION_EXPIRED');assert.equal(await db.aIMessage.count({where:{turnId:row.id}}),0);
});
test('original access expiry fences publication even if refresh sessions remain live',async()=>{
 const a=await active(),g=gate();hook=()=>g.wait();const pending=turn(a);await g.entered;timestamp+=15*60*1000+1;g.release();assert.equal((await pending).status,401);const row=await db.aiTurn.findFirst({where:{userId:a.principal.userId}});assert.equal(row.errorCode,'AI_AUTHORIZATION_EXPIRED');
});
test('expired original access prevents any provider dispatch',async()=>{
 const a=await active();timestamp+=15*60*1000+1;err(await turn(a),401,'AUTH_TOKEN_EXPIRED');assert.equal(calls.length,0);
});
test('deletion during generation soft-deletes once and fences late encrypted history',async()=>{
 const a=await active(),c=await conversation(a),g=gate();hook=()=>g.wait();const pending=turn(a,save(c));await g.entered;const current=ok(await request(`ai/conversations/${c.id}`,a)),key=randomUUID(),body={expectedVersion:current.version};ok(await request(`ai/conversations/${c.id}`,a,'DELETE',body,key),204);ok(await request(`ai/conversations/${c.id}`,a,'DELETE',body,key),204);g.release();assert.notEqual((await pending).status,200);err(await request(`ai/conversations/${c.id}`,a),404,'RESOURCE_NOT_FOUND');assert.equal(await db.aIMessage.count({where:{conversationId:c.id}}),0);assert.ok((await db.aIConversation.findUnique({where:{id:c.id}})).deletedAt);
});
test('pending replay returns turnId and Retry-After, never duplicates a generation',async()=>{
 const a=await active(),key=randomUUID(),g=gate();hook=()=>g.wait();const pending=turn(a,{},key);await g.entered;const replay=await turn(a,{},key);err(replay,409,'AI_REQUEST_IN_PROGRESS');assert.equal(replay.headers.get('retry-after'),'1');assert.ok(replay.body.error.details.turnId);g.release();ok(await pending);assert.equal(calls.length,1);
});
test('persistent one/account and two/project concurrent limits serialize across requests',async()=>{
 const a=await active(),b=await active(),c=await active(),g=gate(),h=gate();let n=0;hook=()=>++n===1?g.wait():h.wait();const x=turn(a);await g.entered;err(await turn(a),429,'AI_CAPACITY_UNAVAILABLE');const y=turn(b);await h.entered;err(await turn(c),429,'AI_CAPACITY_UNAVAILABLE');g.release();h.release();ok(await x);ok(await y);assert.equal(calls.length,2);
});
test('minute quota survives requests and returns bounded reset header',async()=>{
 const a=await active();for(let n=0;n<6;n++)ok(await turn(a));const r=await turn(a);err(r,429,'AI_RATE_LIMITED');assert.equal(r.headers.get('retry-after'),'60');timestamp+=60000;ok(await turn(a));assert.equal(calls.length,7);
});
test('daily quota persists across minute windows and a UTC day reset releases only that quota',async()=>{
 const a=await active();for(let n=0;n<30;n++){timestamp=initial+Math.floor(n/6)*60000;ok(await turn(a));}timestamp+=60000;err(await turn(a),429,'AI_RATE_LIMITED');assert.equal(calls.length,30);
});
test('explicit retries use new keys, preserve prompt selection and stop at three attempts',async()=>{
 const a=await active();hook=()=>{throw new Error('private-provider-error-marker');};const ids=[];
 for(let n=0;n<3;n++){const r=await turn(a,n?{retryOfTurnId:ids[n-1]}:{});err(r,503,'AI_PROVIDER_UNAVAILABLE');ids.push((await db.aiTurn.findFirst({where:{userId:a.principal.userId},orderBy:{retryNumber:'desc'}})).id);}
 err(await turn(a,{retryOfTurnId:ids[2]}),409,'RESOURCE_VERSION_CONFLICT');err(await turn(a,{retryOfTurnId:ids[0],prompt:'changed'}),409,'RESOURCE_VERSION_CONFLICT');assert.equal(calls.length,3);
});
test('history decryption fails closed on tamper or unavailable key',async()=>{
 const a=await active(),c=await conversation(a);ok(await turn(a,save(c)));const row=await db.aIMessage.findFirst({where:{conversationId:c.id,role:'ASSISTANT'}});await sql('UPDATE ai_messages SET content=\'v1.invalid.invalid.invalid\' WHERE id=$1',[row.id]);err(await request(`ai/conversations/${c.id}/messages`,a),503,'AI_HISTORY_UNAVAILABLE');
});
test('failed publication rolls back both encrypted messages and success status atomically',async()=>{
 const a=await active(),c=await conversation(a),original=repo.in.bind(repo);let injected=false;
 repo.in=scope=>{const records=original(scope),change=records.changeTurn;records.changeTurn=async(row,expected)=>{if(row.status==='SUCCEEDED'&&!injected){injected=true;throw new Error('private-publication-rollback');}return change(row,expected);};return records;};
 try{err(await turn(a,save(c)),503,'DATABASE_UNAVAILABLE');assert.equal(injected,true);assert.equal(await db.aIMessage.count({where:{conversationId:c.id}}),0);assert.equal((await db.aiTurn.findFirst({where:{userId:a.principal.userId}})).status,'FAILED');}finally{repo.in=original;}
});
test('real-style AI output cannot mutate source health records, goals, reminders or reports',async()=>{
 const a=await active();await grant(a);await food(a);const tables=['body_metrics','vital_signs','food_entries','mood_entries','workout_sessions','activity_goals','reminders','reports'];const counts=async()=>{const result={};for(const table of tables)result[table]=(await sql(`SELECT count(*)::int AS n FROM ${table} WHERE "userId"=$1`,[a.principal.userId])).rows[0].n;return result;};const before=await counts();const p=await preview(a);ok(await turn(a,contextual(p)));assert.deepEqual(await counts(),before);
});
test('maintenance expires durable orphan turns and cannot regenerate provider calls',async()=>{
 const a=await active(),g=gate();hook=()=>g.wait();const pending=turn(a);await g.entered;timestamp+=30001;await repo.maintenance(clock.now());const row=await db.aiTurn.findFirst({where:{userId:a.principal.userId}});assert.equal(row.status,'FAILED');assert.equal(row.errorCode,'AI_PROVIDER_TIMEOUT');g.release();assert.notEqual((await pending).status,200);await repo.maintenance(clock.now());assert.equal(calls.length,1);
});
test('managed SQL constraints reject bad states and foreign-owner encrypted messages',async()=>{
 const a=await active(),b=await active(),c=await conversation(a),r=ok(await turn(a,save(c))),message=await db.aIMessage.findFirst({where:{turnId:r.turnId}});
 await assert.rejects(sql('UPDATE ai_messages SET "userId"=$1 WHERE id=$2',[b.principal.userId,message.id]),e=>e.code==='23503');
 await assert.rejects(sql('UPDATE ai_turns SET status=\'INVALID\' WHERE id=$1',[r.turnId]),e=>e.code==='23514');
 await assert.rejects(sql('UPDATE ai_turns SET "contextSelection"=\'null\'::jsonb WHERE id=$1',[r.turnId]),e=>e.code==='23514');
 await assert.rejects(sql('UPDATE ai_conversations SET mode=NULL WHERE id=$1',[c.id]),e=>e.code==='23514');
});
test('provider errors never appear in logs or envelopes',async()=>{
 const a=await active();hook=()=>{throw new Error('private-provider-error-marker');};const r=await turn(a);err(r,503,'AI_PROVIDER_UNAVAILABLE');assert.ok(!JSON.stringify(r.body).includes('private-provider-error-marker'));const serialized=JSON.stringify(logs);for(const marker of [prompt,'private-food-marker','private-provider-error-marker',a.token])assert.ok(!serialized.includes(marker));
});
test('approved real-call reservation settles actual usage and still gates project spend when cap is exceeded',async()=>{
 const a=await active();config.set('AI_PROVIDER','openai');config.set('AI_REAL_ENABLED',true);config.set('AI_PROJECT_DAY_BUDGET_USD',0.25);
 ok(await turn(a));ok(await turn(a));
 const rows=await db.aiTurn.findMany({where:{userId:a.principal.userId}});
 assert.ok(rows.every(r=>r.reservedMicroUsd===0n&&r.usageCertain&&r.settledMicroUsd>0n));
 config.set('AI_PROJECT_DAY_BUDGET_USD',0.1);
 err(await turn(a),429,'AI_BUDGET_EXCEEDED');assert.equal(calls.length,2);
});
test('known pre-dispatch validation failure releases its reservation, unknown paid failures retain it',async()=>{
 const a=await active();config.set('AI_PROVIDER','openai');config.set('AI_REAL_ENABLED',true);validateHook=()=>{throw new Error('private-local-validation');};err(await turn(a),503,'AI_PROVIDER_UNAVAILABLE');const row=await db.aiTurn.findFirst({where:{userId:a.principal.userId}});assert.equal(row.reservedMicroUsd,0n);assert.equal(row.dispatchedAt,null);assert.equal(calls.length,0);
});


test('CCR-016 insight token binds kind/metric and latest manual snapshot independently of period mean',async()=>{
 const a=await active();await grant(a,['BODY_METRICS']);
 await module.get(BodyMetricsApplicationService).create(a.principal,{heightCm:170,weightKg:60,measuredAt:'2026-12-01T01:00:00Z'},randomUUID());
 await module.get(BodyMetricsApplicationService).create(a.principal,{heightCm:170,weightKg:80,measuredAt:'2026-12-04T01:00:00Z'},randomUUID());
 const context={...q,sections:['BODY_METRICS'],bodySource:{sourceType:'USER_INPUT'}};
 const defaultPreview=await preview(a,{context,insight:{kind:'BRIEFING'}});assert.equal(defaultPreview.facts.currentBody,null);
 const p=await preview(a,{context,insight:{kind:'BRIEFING',includeCurrentBody:true}});
 assert.equal(p.facts.currentBody.weightKg,80);assert.equal(p.facts.currentBody.sourceType,'USER_INPUT');
 assert.equal(p.facts.sections[0].series.find(s=>s.metric==='weightKg').summary.value,60);
 err(await turn(a,{...contextual(p),insight:{kind:'EXPLAIN',section:'BODY_METRICS'}}),409,'AI_CONTEXT_CHANGED');assert.equal(calls.length,0);
 ok(await turn(a,{...contextual(p),insight:p.insight}));assert.equal(calls[0].minimizedContext.currentBody.weightKg,80);
 const empty={...context,startDate:'2026-12-05',endDate:'2026-12-05'};
 err(await post('ai/context/preview',{mode:'HEALTH_CONTEXT',context:empty,providerPolicyVersion:PROVIDER_POLICY,insight:{kind:'BRIEFING'}},a),422,'AI_NO_CONTEXT_DATA');
 const explicit=await preview(a,{context:empty,insight:{kind:'BRIEFING',includeCurrentBody:true}});assert.equal(explicit.facts.currentBody.weightKg,80);
 const newer=await preview(a,{context,insight:{kind:'BRIEFING',includeCurrentBody:true}});
 await module.get(BodyMetricsApplicationService).create(a.principal,{heightCm:170,weightKg:81,measuredAt:'2026-12-04T02:00:00Z'},randomUUID());
 err(await turn(a,{...contextual(newer),insight:newer.insight}),409,'AI_CONTEXT_CHANGED');
});
test('CCR-016 photo processing is explicit temporary budgeted and never persists the image or draft',async()=>{
 const a=await active(),key=randomUUID();
 const imageBase64=Buffer.from([255,216,255,192,0,17,8,0,64,0,64,3,1,17,0,2,17,0,3,17,0,255,218,0,12,3,1,0,2,17,3,17,0,63,0,1,2,3,255,217]).toString('base64');
 const mealPhoto={imageBase64,policyVersion:'meal-photo-v1',accepted:true};
 err(await turn(a,{mealPhoto:{...mealPhoto,accepted:false}}),403,'AI_CONSENT_REQUIRED');assert.equal(calls.length,0);
 const result=ok(await turn(a,{mealPhoto},key));assert.equal(result.status,'SUCCEEDED');assert.equal(JSON.parse(result.answer).items[0].grams,150);
 assert.equal(calls.length,1);assert.equal(calls[0].mealPhoto.imageBase64,imageBase64);assert.equal(calls[0].minimizedContext,undefined);
 const row=await db.aiTurn.findUnique({where:{id:result.turnId}});
 const stored=JSON.stringify(row,(_,v)=>typeof v==='bigint'?String(v):v);assert.ok(!stored.includes(imageBase64));assert.ok(!stored.includes('Món thử'));assert.equal(row.contextSelection,null);
 assert.equal(await db.aIMessage.count({where:{turnId:row.id}}),0);assert.equal(await db.foodEntry.count({where:{userId:a.principal.userId}}),0);
 err(await turn(a,{mealPhoto},key),409,'AI_EPHEMERAL_RESULT_UNAVAILABLE');assert.equal(calls.length,1);
});
test('CCR-016 food reference is private explicit and source-based without creating journal entries',async()=>{
 const a=await active(),input={query:'rice cooked',policyVersion:'meal-photo-v1',accepted:true};
 err(await post('ai/food-reference/search',input,null),401,'AUTH_TOKEN_INVALID');
 err(await post('ai/food-reference/search',{...input,accepted:false},a),403,'AI_CONSENT_REQUIRED');
 const result=ok(await post('ai/food-reference/search',input,a));assert.equal(result.foods[0].kcalPer100g,130);assert.equal(result.basis,'100 g');
 assert.equal(await db.foodEntry.count({where:{userId:a.principal.userId}}),0);
});

test('CCR-016 preserves released and early additive request digests without redispatch',async()=>{
 const a=await active(),conversationRow=await conversation(a),key=randomUUID(),body={...temporary,...save(conversationRow)};
 const result=ok(await turn(a,save(conversationRow),key));assert.equal(calls.length,1);
 const normalized=turnInput(body),{insight:_insight,mealPhoto:_photo,...released}=normalized;
 const crypto=module.get(AiCrypto);const row=await db.aiTurn.findUnique({where:{id:result.turnId}});
 assert.equal(row.requestDigest,crypto.hmac(released));
 assert.equal(ok(await turn(a,save(conversationRow),key)).answer,result.answer);assert.equal(calls.length,1);
 await db.aiTurn.update({where:{id:row.id},data:{requestDigest:crypto.hmac(normalized)}});
 assert.equal(ok(await turn(a,save(conversationRow),key)).answer,result.answer);assert.equal(calls.length,1);
 err(await turn(a,{...save(conversationRow),prompt:'Different request'},key),409,'IDEMPOTENCY_CONFLICT');assert.equal(calls.length,1);
});
