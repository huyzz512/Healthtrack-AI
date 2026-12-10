import assert from 'node:assert/strict';
import {before,after,beforeEach,test} from 'node:test';
import {randomUUID,randomBytes} from 'node:crypto';
import {readFile,readdir} from 'node:fs/promises';
import {spawnSync} from 'node:child_process';
import dotenv from 'dotenv';import pg from 'pg';import {PrismaPg} from '@prisma/adapter-pg';import {Test} from '@nestjs/testing';import {ConfigService} from '@nestjs/config';
import {PrismaClient} from '../dist/generated/prisma/client.js';import {PrismaService} from '../dist/infrastructure/database/prisma.service.js';
import {AppModule} from '../dist/app.module.js';import {configureApplication} from '../dist/app.setup.js';
import {AuthCrypto} from '../dist/modules/auth/auth.crypto.js';import {AuthClock} from '../dist/modules/auth/auth.port.js';import {AuthApplicationService} from '../dist/modules/auth/auth.service.js';
import {HealthSyncClock} from '../dist/modules/health-sync/health-sync.port.js';import {MeasurementClock} from '../dist/common/measurements/measurement.js';
import {AlertClock,AlertRepository,AlertSourceSink} from '../dist/modules/smart-alerts/alerts.port.js';import {AlertsWorker} from '../dist/modules/smart-alerts/alerts.worker.js';import {HCAlertsEvaluator,heartSampleKey} from '../dist/modules/smart-alerts/hc-alerts.evaluator.js';
import {AiMaintenance} from '../dist/modules/ai-assistant/ai.maintenance.js';import {AiClock} from '../dist/modules/ai-assistant/ai.port.js';import {AnalyticsClock} from '../dist/modules/analytics/analytics.port.js';import {ReportsClock} from '../dist/modules/reports/reports.port.js';import {ReportsWorker} from '../dist/modules/reports/reports.worker.js';import {AI_PROVIDER,PDF_RENDERER,FILE_STORAGE} from '../dist/infrastructure/providers/provider.tokens.js';
import {PdfKitRenderer,PdfFontAssets} from '../dist/infrastructure/providers/pdf/pdfkit.renderer.js';
import {instant} from '../dist/modules/health-sync/health-sync.input.js';
dotenv.config({path:['.env','../.env'],quiet:true});
const connectionString=process.env.HEALTH_DATA_TEST_DATABASE_URL??process.env.DATABASE_URL;if(!connectionString)throw new Error('Database URL required; never logged.');
const schema=`health_data_test_${randomUUID().replaceAll('-','')}`;assert.match(schema,/^health_data_test_[a-f0-9]{32}$/);
const fixture=JSON.parse(await readFile(new URL('../../docs/development/fixtures/health-connect-demo-2026-12-08.json',import.meta.url),'utf8'));
const initial=Date.parse('2026-12-08T12:00:00Z'),policy='personal-threshold-info-hc-v2',manualPolicy='personal-threshold-info-v1';let time=initial;const clock={now:()=>new Date(time)};
let app,module,db,auth,worker,repository,evaluator,sink,base,aiCalls=0;
let migrationPreserved=false;
let allowSyntheticAi=false,reportModel,sentFacts;const pdfRenderer=new PdfKitRenderer(new PdfFontAssets()),privateObjects=new Map();
const logs=[];
function migrationFingerprint(mode){const result=spawnSync(process.execPath,['scripts/verify-system-health-migration.mjs',mode],{encoding:'utf8',env:{...process.env,DATABASE_URL:connectionString,SYSTEM_HEALTH_VERIFY_SCHEMA:schema}});assert.equal(result.status,0,result.stderr);return JSON.parse(result.stdout.trim());}
async function active(){const email=`system-${randomUUID()}@example.test`,password='Synthetic!System234';await auth.register({email,password,confirmPassword:password,fullName:'Synthetic System'});const s=await auth.login({email,password});return {token:s.accessToken,principal:await auth.authenticate(s.accessToken)};}
async function request(path,owner,method='GET',body,key){const r=await fetch(`${base}/api/v1/${path}`,{method,headers:{'Content-Type':'application/json',...(owner?{Authorization:`Bearer ${owner.token}`} : {}),...(key?{'Idempotency-Key':key}:{})},...(body===undefined?{}:{body:JSON.stringify(body)})});return {status:r.status,headers:r.headers,body:r.status===204?null:await r.json()};}
const post=(path,owner,body,key=randomUUID())=>request(path,owner,'POST',body,key),patch=(path,owner,body,key=randomUUID())=>request(path,owner,'PATCH',body,key);
function ok(r,status=200){assert.equal(r.status,status,JSON.stringify(r.body));assert.equal(r.headers.get('cache-control'),'no-store');return r.body?.data;}
function err(r,status,code){assert.equal(r.status,status,JSON.stringify(r.body));assert.equal(r.body.error.code,code);}
async function imported(){const owner=await active(),c=ok(await post('health-sync/connections',owner,{installationId:randomUUID(),allowedDataTypes:['WEIGHT','HEIGHT','HEART_RATE','STEPS','EXERCISE','SLEEP'],consentPolicyVersion:'health-connect-upload-v1'}),201);
 for(const type of ['WEIGHT','HEIGHT','HEART_RATE','STEPS','EXERCISE','SLEEP']){
  const rows=fixture.records.filter(r=>r.recordType===type),s=ok(await post(`health-sync/connections/${c.id}/reconciliations`,owner,{recordType:type,connectionVersion:1,from:'2026-11-29T00:00:00Z',to:clock.now().toISOString()}),201);
  const b=ok(await post(`health-sync/connections/${c.id}/batches`,owner,{recordType:type,connectionVersion:1,sequence:1,snapshotId:s.snapshotId,changes:rows.map(r=>({changeId:randomUUID(),operation:'UPSERT',sourceRecordId:r.key,sourceApp:fixture.sourceApp,sourceDeviceType:null,sourceModifiedAt:clock.now().toISOString(),payload:r.observedPayload}))}));assert.equal(b.counts.rejected,0);
  ok(await post(`health-sync/connections/${c.id}/reconciliations/${s.snapshotId}/complete`,owner,{connectionVersion:1,expectedNextSequence:2,action:'COMPLETE',observedRecordCount:rows.length}));
 }return {owner,c,source:{sourceType:'HEALTH_CONNECT',connectionId:c.id,sourceApp:fixture.sourceApp}};
}
const history=(category,owner,extra={})=>request(`health-data/${category}?${new URLSearchParams({from:'2026-11-29T00:00:00Z',to:'2026-12-09T00:00:00Z',pageSize:'100',...extra})}`,owner);
const rawRule=source=>({metric:'heartRateBpm',lower:null,upper:100,notificationsEnabled:true,policyVersion:policy,source});
async function enabled(x){const rule=ok(await post('health-data/smart-alert-rules',x.owner,rawRule(x.source)),201);return ok(await patch(`health-data/smart-alert-rules/${rule.id}`,x.owner,{expectedVersion:1,enabled:true,policyVersion:policy}));}
async function uploadHR(x,{id=randomUUID(),count=1,bpm=120,complete=true}={}){
 time+=2000;const start=BigInt(time-1000)*1_000_000n,samples=Array.from({length:count},(_,i)=>({time:instant(start+BigInt(i)),bpm}));
 const status=ok(await request(`health-sync/connections/${x.c.id}/status`,x.owner)),seq=status.streams.find(s=>s.recordType==='HEART_RATE').nextSequence;
 const snapshot=ok(await post(`health-sync/connections/${x.c.id}/reconciliations`,x.owner,{recordType:'HEART_RATE',connectionVersion:x.c.version,from:'2026-12-08T00:00:00Z',to:clock.now().toISOString()}),201);
 const change={changeId:randomUUID(),operation:'UPSERT',sourceRecordId:id,sourceApp:fixture.sourceApp,sourceDeviceType:null,sourceModifiedAt:clock.now().toISOString(),payload:{startTime:instant(start),endTime:instant(start+500_000_000n),samples}};
 const result=ok(await post(`health-sync/connections/${x.c.id}/batches`,x.owner,{recordType:'HEART_RATE',connectionVersion:x.c.version,sequence:seq,snapshotId:snapshot.snapshotId,changes:[change]}));assert.equal(result.counts.applied,1);
 const finish=async()=>ok(await post(`health-sync/connections/${x.c.id}/reconciliations/${snapshot.snapshotId}/complete`,x.owner,{connectionVersion:x.c.version,expectedNextSequence:seq+1,action:'COMPLETE',observedRecordCount:1}));if(complete)await finish();
 return {id:result.results[0].resourceId,sdkId:id,change,finish,snapshot};
}
const alerts=async owner=>ok(await request('health-data/smart-alerts',owner));
async function drain(){for(let i=0;i<20;i++)if(!await worker.runOnce())return;throw new Error('Synthetic bounded queue did not drain');}
before(async()=>{
 const setup=new pg.Client({connectionString});await setup.connect();try{await setup.query(`CREATE SCHEMA "${schema}"`);await setup.query(`SET search_path TO "${schema}"`);for(const entry of (await readdir(new URL('../prisma/migrations/',import.meta.url),{withFileTypes:true})).filter(e=>e.isDirectory()).sort((a,b)=>a.name.localeCompare(b.name))){
  if(entry.name==='20261208090000_system_health_data'){
   const owner=randomUUID(),source=randomUUID(),rule=randomUUID();await setup.query('INSERT INTO users(id,"fullName",status,"updatedAt") VALUES($1,\'Migration Synthetic\',\'ACTIVE\',now())',[owner]);
   await setup.query('INSERT INTO body_metrics(id,"userId","heightCm","weightKg",bmi,"measuredAt","sourceType","updatedAt") VALUES($1,$2,170.12,65.12,22.5,\'2026-12-01T00:00:00.123456Z\',\'USER_INPUT\',now())',[randomUUID(),owner]);
   await setup.query('INSERT INTO vital_signs(id,"userId","heartRateBpm","measuredAt","sourceType","updatedAt") VALUES($1,$2,75,\'2026-12-01T00:00:00.654321Z\',\'USER_INPUT\',now())',[source,owner]);
   await setup.query('INSERT INTO smart_alert_rules(id,"userId",metric,"upper",enabled,"notificationsEnabled","policyVersion",version,"effectiveAt","createdAt","updatedAt") VALUES($1,$2,\'heartRateBpm\',100,false,false,\'personal-threshold-info-v1\',1,now(),now(),now())',[rule,owner]);
   await setup.query('INSERT INTO smart_alert_rule_revisions(id,"userId","ruleId",version,configuration,"createdAt") VALUES($1,$2,$3,1,\'{"synthetic":true}\',now())',[randomUUID(),owner,rule]);
   await setup.query('INSERT INTO smart_alert_evaluations(id,"userId","ruleId","ruleVersion","sourceId","sourceVersion",outcome,"evaluatedAt") VALUES($1,$2,$3,1,$4,1,\'WITHIN_BOUNDS\',now())',[randomUUID(),owner,rule,source]);
   await setup.query('INSERT INTO smart_alert_source_changes(id,"userId","sourceId","sourceVersion","changeType","occurredAt",status) VALUES($1,$2,$3,1,\'CREATE\',now(),\'DONE\')',[randomUUID(),owner,source]);
   migrationFingerprint('--before');
  }
  await setup.query(await readFile(new URL(`../prisma/migrations/${entry.name}/migration.sql`,import.meta.url),'utf8'));
  if(entry.name==='20261208090000_system_health_data')migrationPreserved=migrationFingerprint('--after').preserved;
 }}finally{await setup.end();}
 db=new PrismaClient({adapter:new PrismaPg({connectionString,max:10},{schema})});const crypto=new AuthCrypto(new ConfigService({JWT_ACCESS_SECRET:randomBytes(48).toString('hex'),JWT_REFRESH_SECRET:randomBytes(48).toString('hex')}));
 module=await Test.createTestingModule({imports:[AppModule]}).overrideProvider(PrismaService).useValue(db).overrideProvider(AuthCrypto).useValue(crypto).overrideProvider(AuthClock).useValue({now:()=>new Date(initial)}).overrideProvider(HealthSyncClock).useValue(clock).overrideProvider(MeasurementClock).useValue(clock).overrideProvider(AlertClock).useValue(clock).overrideProvider(AnalyticsClock).useValue(clock).overrideProvider(AiClock).useValue(clock).overrideProvider(ReportsClock).useValue(clock)
 .overrideProvider(AI_PROVIDER).useValue({async complete(input){assert.equal(allowSyntheticAi,true,'No AI call outside dedicated mock acceptance');aiCalls++;sentFacts=input.minimizedContext;return {content:'Synthetic aggregate explanation for integration acceptance.',provider:'mock',model:'foundation-mock',usage:{inputTokens:0,outputTokens:0}};}})
 .overrideProvider(PDF_RENDERER).useValue({async render(input){reportModel=input.model;return pdfRenderer.render(input);}})
 .overrideProvider(FILE_STORAGE).useValue({async putPrivateObject(input){privateObjects.set(input.key,{body:Buffer.from(input.body),contentType:input.contentType});return {};},async getPrivateObject(key){const value=privateObjects.get(key);assert.ok(value);return value;},async isAvailable(){return true;}}).compile();
 const config=module.get(ConfigService),url=new URL(connectionString);url.searchParams.set('schema',schema);config.set('DATABASE_URL',url.toString());config.set('REGISTRATION_VERIFICATION_MODE','optional');config.set('AI_PROVIDER','mock');config.set('AI_REAL_ENABLED',false);config.set('PDF_PROVIDER','pdfkit');config.set('AI_IDEMPOTENCY_SECRET',randomBytes(48).toString('hex'));auth=module.get(AuthApplicationService);worker=module.get(AlertsWorker);repository=module.get(AlertRepository);evaluator=module.get(HCAlertsEvaluator);sink=module.get(AlertSourceSink);
 worker.onApplicationBootstrap=()=>{};module.get(AiMaintenance).onApplicationBootstrap=()=>{};module.get(ReportsWorker).onApplicationBootstrap=()=>{};app=module.createNestApplication({logger:false});configureApplication(app,{error(value){logs.push(value);}});await app.listen(0,'127.0.0.1');base=await app.getUrl();
},{timeout:60000});
beforeEach(()=>{time=initial;});after(async()=>{await app?.close();await db?.$disconnect();assert.equal(aiCalls,1,'Exactly one intentionally authorized local mock call');console.log(`Isolated system health-data schema retained: ${schema}; paid provider calls: 0`);});

test('isolated migration preserves every original column including measurements, rules, revisions, evaluations and jobs',()=>assert.equal(migrationPreserved,true));

test('all thirteen operations require authentication and reject repeated or unknown query inputs',async()=>{
 for(const [path,method,body] of [['options','GET'],['body-metrics','GET'],['vital-signs','GET'],['activity','GET'],['sleep','GET'],['smart-alerts/options','GET'],['smart-alert-rules','GET'],['smart-alert-rules','POST',{}],[`smart-alert-rules/${randomUUID()}`,'PATCH',{}],[`smart-alert-rules/${randomUUID()}`,'DELETE',{}],['smart-alerts','GET'],[`smart-alerts/${randomUUID()}`,'GET'],[`smart-alerts/${randomUUID()}`,'PATCH',{}]])err(await request(`health-data/${path}`,null,method,body,randomUUID()),401,'AUTH_TOKEN_INVALID');
 const owner=await active();for(const path of ['options?unknown=1','body-metrics?from=x&from=y&to=z','sleep?from=2026-12-01T00:00:00Z&to=2026-12-02T00:00:00Z&metric=SLEEP','smart-alerts/options?unknown=1'])err(await request(`health-data/${path}`,owner),400,'VALIDATION_FAILED');
 const missing=await request('health-data/private-path-marker?token=private-query-marker',owner);err(missing,404,'RESOURCE_NOT_FOUND');assert.equal(missing.headers.get('cache-control'),'no-store');assert.ok(!JSON.stringify(logs).includes('private-path-marker'));assert.ok(!JSON.stringify(logs).includes('private-query-marker'));
});
test('all 36 real demo payloads appear through owned read-only history without manual copies',async()=>{
 const x=await imported(),counts={'body-metrics':8,'vital-signs':7,activity:14,sleep:7};let total=0;
 for(const [category,count] of Object.entries(counts)){const response=await history(category,x.owner,{...x.source});const rows=ok(response);assert.equal(response.body.meta.total,count);assert.equal(rows.length,count);total+=count;for(const row of rows){assert.equal(row.editable,false);assert.equal(row.dataState,'VALID');assert.equal(row.source.connectionId,x.c.id);assert.equal(row.source.sourceApp,fixture.sourceApp);assert.ok(!('payload' in row));assert.ok(!('samples' in row.summary));assert.match(row.detailPath,/^\/api\/v1\/health-sync\/records\//);}}
 assert.equal(total,36);for(const name of ['bodyMetric','vitalSign','workoutSession'])assert.equal(await db[name].count({where:{userId:x.owner.principal.userId}}),0);
 const weights=ok(await history('body-metrics',x.owner,{...x.source,metric:'WEIGHT'}));assert.equal(weights.length,7);assert.ok(weights.some(r=>r.summary.weightKg===65.125));
 const repeated=ok(await history('body-metrics',x.owner,{...x.source}));assert.equal(new Set(repeated.map(r=>r.id)).size,8);
 const other=await active();err(await history('body-metrics',other,{...x.source}),404,'RESOURCE_NOT_FOUND');err(await history('body-metrics',x.owner,{...x.source,sourceApp:'unknown.source'}),422,'HEALTH_DATA_SOURCE_UNAVAILABLE');
});
test('history merges distinct provenance, preserves nano boundaries and never infers HC BMI',async()=>{
 const x=await imported();ok(await post('body-metrics',x.owner,{heightCm:170,weightKg:60,measuredAt:'2026-12-01T00:00:00Z'}),201);
 const all=await history('body-metrics',x.owner);assert.equal(all.body.meta.total,9);assert.equal(ok(all).filter(r=>r.editable).length,1);
 const manual=ok(await history('body-metrics',x.owner,{sourceType:'USER_INPUT'}));assert.equal(manual.length,1);assert.equal(ok(await history('body-metrics',x.owner,{...x.source,metric:'BMI'})).length,0);
 const source=await db.healthSyncImportedRecord.findFirst({where:{userId:x.owner.principal.userId,recordType:'HEART_RATE'}}),sample=source.payload.samples[1],at=BigInt(Date.parse(sample.time))*1_000_000n;
 const exact=ok(await history('vital-signs',x.owner,{...x.source,from:sample.time,to:instant(at+1n)}));assert.equal(exact.length,1);assert.equal(exact[0].summary.selectedSampleCount,1);assert.equal(exact[0].summary.lastSampleTime,sample.time);assert.equal(exact[0].summary.lastBpm,sample.bpm);assert.equal(exact[0].event.startTime,source.payload.startTime);
 const page=await history('activity',x.owner,{...x.source,pageSize:'1',page:'2'});assert.equal(ok(page).length,1);assert.equal(page.body.meta.total,14);
 const end=ok(await history('vital-signs',x.owner,{...x.source,from:instant(at-1n),to:sample.time}));assert.ok(end.every(r=>r.summary.lastSampleTime!==sample.time));
});
test('v2 has one manual identity, separate receipt namespace, disabled HC rules and no historical alerts',async()=>{
 const x=await imported(),key=randomUUID(),manual={metric:'heartRateBpm',lower:null,upper:100,policyVersion:manualPolicy,notificationsEnabled:false};const v1=ok(await post('smart-alert-rules',x.owner,manual,key),201);
 const throughV2=ok(await request('health-data/smart-alert-rules',x.owner));assert.equal(throughV2[0].id,v1.id);assert.equal(throughV2[0].source.sourceType,'USER_INPUT');
 const rule=ok(await post('health-data/smart-alert-rules',x.owner,rawRule(x.source),key),201);assert.equal(rule.enabled,false);assert.equal(ok(await request('smart-alert-rules',x.owner)).length,1);
 ok(await patch(`health-data/smart-alert-rules/${rule.id}`,x.owner,{expectedVersion:1,enabled:true,policyVersion:policy}));await drain();assert.deepEqual(await alerts(x.owner),[]);
 err(await post('health-data/smart-alert-rules',x.owner,{...rawRule(x.source),metric:'bodyTemperatureCelsius'}),400,'VALIDATION_FAILED');
 err(await patch(`smart-alert-rules/${rule.id}`,x.owner,{expectedVersion:2,enabled:false}),404,'RESOURCE_NOT_FOUND');
});
test('fresh HC samples create immutable exact evidence; replay/cooldown produce one notification',async()=>{
 const x=await imported();await enabled(x);const source=await uploadHR(x,{count:101});await drain();const [alert]=await alerts(x.owner);assert.equal((await alerts(x.owner)).length,1);assert.equal(alert.severity,'INFO');assert.equal(alert.evidence.sourceId,source.id);assert.equal(alert.evidence.measuredAt,source.change.payload.samples[0].time);assert.equal(alert.evidence.sampleKey,heartSampleKey(source.id,1,0,source.change.payload.samples[0].time));assert.ok(alert.notificationEligibleAt);
 assert.equal(await db.smartAlertEvaluation.count({where:{userId:x.owner.principal.userId,sourceId:source.id}}),101);const job=await db.smartAlertSourceChange.findFirst({where:{userId:x.owner.principal.userId,sourceId:source.id}});assert.equal(job.nextSampleIndex,101);assert.equal(job.status,'DONE');await drain();assert.equal((await alerts(x.owner))[0].version,alert.version);
 assert.deepEqual(ok(await request('smart-alerts',x.owner)),[]);err(await request(`smart-alerts/${alert.id}`,x.owner),404,'RESOURCE_NOT_FOUND');
 assert.notEqual(heartSampleKey(source.id,1,0,source.change.payload.samples[0].time),heartSampleKey(source.id,1,1,source.change.payload.samples[1].time));
});
test('partial/open snapshot suppresses publication; completion recovers a durable bounded scan',async()=>{
 const x=await imported();await enabled(x);const source=await uploadHR(x,{complete:false});await drain();assert.deepEqual(await alerts(x.owner),[]);await source.finish();const old=await repository.claimScan(clock.now());assert.ok(old);time+=31000;const fresh=await repository.claimScan(clock.now());assert.ok(fresh);await evaluator.scan(old);assert.deepEqual(await alerts(x.owner),[]);await evaluator.scan(fresh);await drain();assert.equal((await alerts(x.owner)).length,1);
});
test('source updates and deletes invalidate atomically and permanently mask evidence',async()=>{
 const x=await imported();await enabled(x);const first=await uploadHR(x);await drain();const [alert]=await alerts(x.owner);await uploadHR(x,{id:first.sdkId,bpm:90});assert.equal(ok(await request(`health-data/smart-alerts/${alert.id}`,x.owner)).invalidationReason,'SOURCE_CHANGED');await drain();
 const status=ok(await request(`health-sync/connections/${x.c.id}/status`,x.owner)),seq=status.streams.find(s=>s.recordType==='HEART_RATE').nextSequence;ok(await post(`health-sync/connections/${x.c.id}/batches`,x.owner,{recordType:'HEART_RATE',connectionVersion:1,sequence:seq,snapshotId:null,changes:[{changeId:randomUUID(),operation:'DELETE',sourceRecordId:first.sdkId}]}));const deleted=ok(await request(`health-data/smart-alerts/${alert.id}`,x.owner));assert.equal(deleted.invalidationReason,'SOURCE_DELETED');assert.equal(deleted.evidence,null);
});
test('revocation before publication fences jobs, invalidates prior conclusions and retains private history',async()=>{
 const x=await imported();await enabled(x);await uploadHR(x);await drain();const [alert]=await alerts(x.owner);const before=(await alerts(x.owner)).length;
 x.c=ok(await patch(`health-sync/connections/${x.c.id}`,x.owner,{expectedVersion:1,status:'DISCONNECTED'}));await drain();assert.equal((await alerts(x.owner)).length,before);const revoked=ok(await request(`health-data/smart-alerts/${alert.id}`,x.owner));assert.equal(revoked.invalidationReason,'SOURCE_UNAVAILABLE');assert.equal(revoked.notificationEligibleAt,null);assert.ok(ok(await history('vital-signs',x.owner,{...x.source})).length>0);err(await post('health-data/smart-alert-rules',x.owner,rawRule(x.source)),422,'HEALTH_DATA_SOURCE_UNAVAILABLE');
 const y=await imported();await enabled(y);await uploadHR(y);ok(await patch(`health-sync/connections/${y.c.id}`,y.owner,{expectedVersion:1,status:'DISCONNECTED'}));await drain();assert.deepEqual(await alerts(y.owner),[]);
});
test('source owner transaction rolls back if durable snapshot scan cannot be recorded',async()=>{
 const x=await imported();await enabled(x);const source=await uploadHR(x,{complete:false}),original=sink.snapshotCompleted;sink.snapshotCompleted=async()=>{throw new Error('synthetic outbox failure');};try{await assert.rejects(source.finish);}finally{sink.snapshotCompleted=original;}
 const state=ok(await request(`health-sync/connections/${x.c.id}/status`,x.owner)).streams.find(s=>s.recordType==='HEART_RATE');assert.equal(state.openSnapshot.snapshotId,source.snapshot.snapshotId);await source.finish();await drain();assert.equal((await alerts(x.owner)).length,1);
});

test('36-fixture history, Analytics, private PDF and consented AI agree; edited source invalidates preview while old PDF stays immutable',async()=>{
 const x=await imported(),sections=['BODY_METRICS','VITAL_SIGNS','ACTIVITY','SLEEP'],q={startDate:'2026-11-29',endDate:'2026-12-08',timezone:'UTC',sections,bodySource:x.source,vitalsSource:x.source,activitySource:x.source,sleepSource:x.source};
 const analytics=ok(await post('analytics/query',x.owner,q));const metric=(data,section,key)=>data.sections.find(s=>s.section===section).series.find(s=>s.metric===key);
 const activity=ok(await history('activity',x.owner,{...x.source}));assert.equal(activity.filter(r=>r.kind==='HC_STEPS').reduce((sum,r)=>sum+r.summary.count,0),46200);assert.equal(metric(analytics,'ACTIVITY','steps').summary.value,46200);assert.equal(metric(analytics,'ACTIVITY','elapsedMinutes').summary.value,210);assert.equal(metric(analytics,'SLEEP','elapsedMinutes').summary.value,49*60);assert.equal(metric(analytics,'BODY_METRICS','bmi').summary.state,'SOURCE_UNAVAILABLE');
 const report=ok(await post('reports',x.owner,{...q,includeAiSummary:false}),202),reportsWorker=module.get(ReportsWorker);assert.equal(await reportsWorker.runOnce(),true);const ready=ok(await request(`reports/${report.id}`,x.owner));assert.equal(ready.status,'READY');assert.deepEqual(reportModel.sections,analytics.sections);assert.equal(ready.includeAiSummary,false);
 const response=await fetch(`${base}/api/v1/reports/${report.id}/content`,{headers:{Authorization:`Bearer ${x.owner.token}`}});assert.equal(response.status,200);const pdf=Buffer.from(await response.arrayBuffer());assert.equal(pdf.subarray(0,5).toString(),'%PDF-');assert.ok(pdf.length>1000);
 const options=ok(await request('ai/options',x.owner)),providerPolicyVersion=options.policies.provider.version,previewBody={mode:'HEALTH_CONTEXT',context:q,providerPolicyVersion};
 err(await post('ai/context/preview',x.owner,previewBody),403,'AI_CONSENT_REQUIRED');ok(await request('ai/consents/AI_HEALTH_CONTEXT',x.owner,'PUT',{status:'GRANTED',expectedRevision:0,policyVersion:options.policies.context.version,providerPolicyVersion,allowedSections:['NUTRITION','MOOD']},randomUUID()));err(await post('ai/context/preview',x.owner,previewBody),403,'AI_CONSENT_REQUIRED');
 ok(await request('ai/consents/AI_HEALTH_CONTEXT',x.owner,'PUT',{status:'GRANTED',expectedRevision:1,policyVersion:options.policies.context.version,providerPolicyVersion,allowedSections:sections},randomUUID()));const preview=ok(await post('ai/context/preview',x.owner,previewBody));
 for(const group of preview.facts.sections)for(const series of group.series){const expected=metric(analytics,group.section,series.metric);assert.equal(series.summary.value,expected.summary.value);assert.equal(series.summary.observationCount,expected.summary.observationCount);assert.equal(series.sourceType,'HEALTH_CONNECT');}
 const turn={mode:'HEALTH_CONTEXT',prompt:'Explain these synthetic aggregate facts briefly.',saveHistory:false,conversationId:null,expectedConversationVersion:null,includeHistory:false,context:preview.context,previewToken:preview.previewToken,providerPolicyVersion};
 allowSyntheticAi=true;try{assert.equal(ok(await post('ai/turns',x.owner,turn)).status,'SUCCEEDED');}finally{allowSyntheticAi=false;}assert.deepEqual(sentFacts,{...preview.facts,asOf:preview.asOf});for(const key of ['sourceRecordId','samples','connectionId','sourceApp','userId'])assert.ok(!JSON.stringify(sentFacts).includes(`"${key}"`));
 const record=await db.healthSyncImportedRecord.findFirst({where:{userId:x.owner.principal.userId,recordType:'WEIGHT'},orderBy:{id:'asc'}}),updated={...record.payload,weightKg:66.875};time+=1000;ok(await post(`health-sync/connections/${x.c.id}/batches`,x.owner,{recordType:'WEIGHT',connectionVersion:1,sequence:2,snapshotId:null,changes:[{changeId:randomUUID(),operation:'UPSERT',sourceRecordId:record.sourceRecordId,sourceApp:fixture.sourceApp,sourceDeviceType:null,sourceModifiedAt:clock.now().toISOString(),payload:updated}]}));
 const changed=ok(await history('body-metrics',x.owner,{...x.source})).find(r=>r.id===record.id);assert.equal(changed.summary.weightKg,66.875);err(await post('ai/turns',x.owner,{...turn,prompt:'Explain the updated synthetic facts.'}),409,'AI_CONTEXT_CHANGED');assert.equal(aiCalls,1);
 const prior=ok(await request(`reports/${report.id}`,x.owner));assert.equal(prior.sha256,ready.sha256);assert.equal(prior.version,ready.version);assert.equal(prior.status,'READY');
});

test('manual and imported UUID collisions stay isolated in queues and evidence invalidation',async()=>{
 const x=await imported(),manual=ok(await post('smart-alert-rules',x.owner,{metric:'heartRateBpm',lower:null,upper:100,notificationsEnabled:false,policyVersion:manualPolicy}),201);ok(await patch(`smart-alert-rules/${manual.id}`,x.owner,{expectedVersion:1,enabled:true,policyVersion:manualPolicy}));await enabled(x);const source=await uploadHR(x);
 await db.vitalSign.create({data:{id:source.id,userId:x.owner.principal.userId,heartRateBpm:120,measuredAt:new Date(time-1000),sourceType:'USER_INPUT',version:1}});await auth.runAuthorized(x.owner.principal,scope=>sink.changed(scope,x.owner.principal.userId,source.id,1,'CREATE'));await drain();
 const rows=await alerts(x.owner);assert.equal(rows.length,2);assert.ok(rows.every(row=>row.evidence.sourceId===source.id));assert.equal(new Set(rows.map(row=>row.evidence.sourceType)).size,2);
 const hc=rows.find(row=>row.evidence.sourceType==='HEALTH_CONNECT'),user=rows.find(row=>row.evidence.sourceType==='USER_INPUT');ok(await patch(`vital-signs/${source.id}`,x.owner,{expectedVersion:1,heartRateBpm:90}));assert.equal(ok(await request(`health-data/smart-alerts/${hc.id}`,x.owner)).validity,'VALID');assert.equal(ok(await request(`smart-alerts/${user.id}`,x.owner)).invalidationReason,'SOURCE_CHANGED');
 ok(await post(`health-sync/connections/${x.c.id}/batches`,x.owner,{recordType:'HEART_RATE',connectionVersion:1,sequence:3,snapshotId:null,changes:[{changeId:randomUUID(),operation:'DELETE',sourceRecordId:source.sdkId}]}));assert.equal(ok(await request(`health-data/smart-alerts/${hc.id}`,x.owner)).evidence,null);assert.ok(ok(await request(`smart-alerts/${user.id}`,x.owner)).evidence);await drain();
});

test('connection revocation racing a claimed evaluator leaves no valid HC publication',async()=>{
 const x=await imported();await enabled(x);await uploadHR(x);for(let i=0;i<20;i++){const scan=await repository.claimScan(clock.now());if(!scan)break;await evaluator.scan(scan);}
 let target;for(let i=0;i<20;i++){const job=await repository.claim(clock.now());if(!job)break;if(job.userId===x.owner.principal.userId){target=job;break;}await evaluator.evaluate(job);}assert.ok(target);
 await Promise.all([evaluator.evaluate(target),patch(`health-sync/connections/${x.c.id}`,x.owner,{expectedVersion:1,status:'DISCONNECTED'}).then(r=>ok(r))]);await drain();assert.ok((await alerts(x.owner)).every(row=>row.validity==='INVALIDATED'&&row.notificationEligibleAt===null));
});

test('durable snapshot scan advances over more than five keyset pages without duplicate source-version jobs',async()=>{
 const x=await imported();await enabled(x);time+=2000;
 const snapshot=ok(await post(`health-sync/connections/${x.c.id}/reconciliations`,x.owner,{recordType:'HEART_RATE',connectionVersion:1,from:'2026-12-08T00:00:00Z',to:clock.now().toISOString()}),201);
 const at=BigInt(time-1000)*1_000_000n;let sequence=2;
 for(let first=0;first<601;first+=100){const changes=Array.from({length:Math.min(100,601-first)},(_,offset)=>{const ordinal=first+offset,start=at+BigInt(ordinal*10);return {changeId:randomUUID(),operation:'UPSERT',sourceRecordId:`bounded-${ordinal}`,sourceApp:fixture.sourceApp,sourceDeviceType:null,sourceModifiedAt:clock.now().toISOString(),payload:{startTime:instant(start),endTime:instant(start+1n),samples:[{time:instant(start),bpm:80}]}};});const receipt=ok(await post(`health-sync/connections/${x.c.id}/batches`,x.owner,{recordType:'HEART_RATE',connectionVersion:1,sequence:sequence++,snapshotId:snapshot.snapshotId,changes}));assert.equal(receipt.counts.applied,changes.length);}
 ok(await post(`health-sync/connections/${x.c.id}/reconciliations/${snapshot.snapshotId}/complete`,x.owner,{connectionVersion:1,expectedNextSequence:sequence,action:'COMPLETE',observedRecordCount:601}));
 // Older synthetic scans can remain in the global durable queue. Drain scans only.
 let pages=0;for(let i=0;i<100;i++){const claim=await repository.claimScan(clock.now());if(!claim)break;await evaluator.scan(claim);if(claim.snapshotId===snapshot.snapshotId)pages++;}
 assert.equal(pages,7);const scan=await db.smartAlertHCScan.findFirst({where:{userId:x.owner.principal.userId,snapshotId:snapshot.snapshotId}});assert.equal(scan.status,'COMPLETE');assert.equal(scan.attempts,0);assert.ok(scan.afterRecordId);
 assert.equal(await db.smartAlertSourceChange.count({where:{userId:x.owner.principal.userId,sourceKind:'HC_HEART_RATE'}}),601);assert.deepEqual(await alerts(x.owner),[]);
});
