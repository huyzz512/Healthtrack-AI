import assert from 'node:assert/strict';
import {before,after,beforeEach,test} from 'node:test';
import {randomBytes,randomUUID,createHash} from 'node:crypto';
import {readFile,readdir,writeFile,mkdir} from 'node:fs/promises';
import dotenv from 'dotenv';import pg from 'pg';import {PrismaPg} from '@prisma/adapter-pg';import {Test} from '@nestjs/testing';import {ConfigService} from '@nestjs/config';
import {PrismaClient} from '../dist/generated/prisma/client.js';import {PrismaService} from '../dist/infrastructure/database/prisma.service.js';
import {AppModule} from '../dist/app.module.js';import {configureApplication} from '../dist/app.setup.js';import {AuthCrypto} from '../dist/modules/auth/auth.crypto.js';import {AuthApplicationService} from '../dist/modules/auth/auth.service.js';import {AuthClock} from '../dist/modules/auth/auth.port.js';
import {AnalyticsClock} from '../dist/modules/analytics/analytics.port.js';import {AnalyticsApplicationService} from '../dist/modules/analytics/analytics.service.js';
import {ReportsClock,ReportsRepository} from '../dist/modules/reports/reports.port.js';import {ReportsApplicationService} from '../dist/modules/reports/reports.service.js';import {ReportsWorker} from '../dist/modules/reports/reports.worker.js';
import {BodyMetricsApplicationService} from '../dist/modules/body-metrics/body-metrics.service.js';import {ActivityClock} from '../dist/modules/activity/activity.port.js';import {HealthSyncClock} from '../dist/modules/health-sync/health-sync.port.js';
import {HealthSyncApplicationService} from '../dist/modules/health-sync/health-sync.service.js';
import {FILE_STORAGE,PDF_RENDERER,OTP_PROVIDER} from '../dist/infrastructure/providers/provider.tokens.js';import {S3FileStorage} from '../dist/infrastructure/providers/storage/s3-file.storage.js';import {PdfKitRenderer,PdfFontAssets} from '../dist/infrastructure/providers/pdf/pdfkit.renderer.js';import {MockPdfRenderer} from '../dist/infrastructure/providers/pdf/mock-pdf.renderer.js';
dotenv.config({path:['.env','../.env'],quiet:true});const connectionString=process.env.PHASE8_TEST_DATABASE_URL??process.env.DATABASE_URL;if(!connectionString)throw new Error('PostgreSQL is required; connection URL is not logged.');
const schema=`phase8_test_${randomUUID().replaceAll('-','')}`;assert.match(schema,/^phase8_test_[a-f0-9]{32}$/);
const initial=Date.parse('2026-12-05T12:00:00Z');let timestamp=initial;const clock={now:()=>new Date(timestamp)},deliveries=new Map(),logs=[],uploads=[];
const crypto=new AuthCrypto(new ConfigService({JWT_ACCESS_SECRET:randomBytes(48).toString('hex'),JWT_REFRESH_SECRET:randomBytes(48).toString('hex')}));
const renderer=new PdfKitRenderer(new PdfFontAssets());let renderMode='real',storageMode='real',renderModel,storage,app,module,db,auth,repo,reports,worker,analytics,base,beforeLegacy,afterLegacy,legacyUser;
const password='Phase8Synthetic!234';let putHook=null;
const q={startDate:'2026-12-01',endDate:'2026-12-01',timezone:'UTC',sections:['NUTRITION','MOOD']};
const food={foodName:'private-food-name-marker',portion:3,portionUnit:'SERVING',caloriesKcal:250,mealType:'LUNCH',consumedAt:'2026-12-01T03:00:00Z'};
const workout={activityType:'WALKING',startedAt:'2026-12-01T03:00:00Z',durationSeconds:1800,steps:100,distanceMeters:100,caloriesBurnedKcal:5,note:'private-workout-note-marker'};
async function sql(query,values=[]){const c=new pg.Client({connectionString});await c.connect();try{await c.query(`SET search_path TO "${schema}"`);return await c.query(query,values);}finally{await c.end();}}
async function active(){const email=`phase8-${randomUUID()}@example.test`,r=await auth.register({email,password,confirmPassword:password,fullName:'Synthetic Phase Eight'});await auth.verifyOtp(r.challenge.challengeId,deliveries.get(r.challenge.challengeId).code);const session=await auth.login({email,password});return {token:session.accessToken,principal:await auth.authenticate(session.accessToken)};}
async function request(path,owner,method='GET',body,key){const r=await fetch(`${base}/api/v1/${path}`,{method,headers:{'Content-Type':'application/json',...(owner?{Authorization:`Bearer ${owner.token}`} : {}),...(key?{'Idempotency-Key':key}:{})},...(body===undefined?{}:{body:JSON.stringify(body)})});return {status:r.status,headers:r.headers,body:r.headers.get('content-type')?.startsWith('application/pdf')?Buffer.from(await r.arrayBuffer()):await r.json()};}
const post=(path,body,owner,key=randomUUID())=>request(path,owner,'POST',body,key);
function ok(r,status=200){assert.equal(r.status,status,Buffer.isBuffer(r.body)?'Unexpected binary':JSON.stringify(r.body));assert.equal(r.headers.get('cache-control'),'no-store');return r.body.data;}
function err(r,status,code){assert.equal(r.status,status,JSON.stringify(r.body));assert.equal(r.body.error.code,code);assert.equal(r.headers.get('cache-control'),'no-store');}
const query=(owner,extra={})=>post('analytics/query',{...q,...extra},owner);
const section=(data,name)=>data.sections.find(s=>s.section===name);
const metric=(data,group,name)=>section(data,group).series.find(s=>s.metric===name);
const createReport=(owner,extra={},key=randomUUID())=>post('reports',{...q,includeAiSummary:false,...extra},owner,key);
async function drain(){for(let n=0;n<100;n++)if(!await worker.runOnce())return;throw new Error('Worker did not drain bounded synthetic queue');}
async function generate(id,owner){for(let n=0;n<100;n++){const row=ok(await request(`reports/${id}`,owner));if(['READY','FAILED'].includes(row.status))return row;if(!await worker.runOnce())throw new Error('Requested report could not be claimed');}throw new Error('Synthetic report did not finish');}
async function importSource(owner,types=['WEIGHT','HEIGHT','HEART_RATE','STEPS','EXERCISE','SLEEP']){
 const fixture=JSON.parse(await readFile(new URL('./fixtures/phase6-contract.json',import.meta.url),'utf8'));
 const connection=ok(await post('health-sync/connections',{installationId:randomUUID(),allowedDataTypes:types,consentPolicyVersion:fixture.policy},owner),201);
 for(const type of types){const snapshot=ok(await post(`health-sync/connections/${connection.id}/reconciliations`,{recordType:type,connectionVersion:1,from:'2026-11-30T00:00:00Z',to:'2026-12-02T00:00:00Z'},owner),201);
  ok(await post(`health-sync/connections/${connection.id}/batches`,{recordType:type,connectionVersion:1,sequence:1,snapshotId:snapshot.snapshotId,changes:[{changeId:randomUUID(),operation:'UPSERT',sourceRecordId:`synthetic-${type}`,sourceApp:fixture.sourceApp,sourceDeviceType:null,sourceModifiedAt:fixture.sourceModifiedAt,payload:fixture.payloads[type]}]},owner));
  ok(await post(`health-sync/connections/${connection.id}/reconciliations/${snapshot.snapshotId}/complete`,{connectionVersion:1,expectedNextSequence:2,action:'COMPLETE',observedRecordCount:1},owner));
 }return {connection,fixture,source:{sourceType:'HEALTH_CONNECT',connectionId:connection.id,sourceApp:fixture.sourceApp}};
}
before(async()=>{
 const setup=new pg.Client({connectionString});await setup.connect();try{await setup.query(`CREATE SCHEMA "${schema}"`);await setup.query(`SET search_path TO "${schema}"`);
  const entries=(await readdir(new URL('../prisma/migrations/',import.meta.url),{withFileTypes:true})).filter(e=>e.isDirectory()).sort((a,b)=>a.name.localeCompare(b.name));
  for(const entry of entries){if(entry.name==='20261205040000_analytics_reports'){
    legacyUser=randomUUID();await setup.query('INSERT INTO users(id,"fullName",status,"updatedAt") VALUES($1,\'Synthetic Legacy Reports\',\'ACTIVE\',now())',[legacyUser]);
    for(const status of ['REQUESTED','GENERATING','READY','FAILED'])await setup.query('INSERT INTO reports(id,"userId","periodFrom","periodTo","selectedSections",status,"storageKey","aiSummaryIncluded","createdAt","generatedAt") VALUES($1,$2,$3,$4,$5,$6,$7,true,$3,$4)',[randomUUID(),legacyUser,'2026-01-01T01:02:03.123456Z','2026-01-02T01:02:03.654321Z',['legacy arbitrary section'],status,'legacy/'+randomUUID()]);
    beforeLegacy=(await setup.query('SELECT to_jsonb(t) AS row FROM reports t ORDER BY id')).rows;
   }await setup.query(await readFile(new URL(`../prisma/migrations/${entry.name}/migration.sql`,import.meta.url),'utf8'));
  }
  const fields=['version','contractVersion','idempotencyKey','creationDigest','timezone','request','updatedAt','requestedAt','startedAt','dataAsOf','attemptNumber','contentType','byteCount','sha256'];afterLegacy=(await setup.query('SELECT to_jsonb(t)-$1::text[] AS row FROM reports t ORDER BY id',[fields])).rows;
 }finally{await setup.end();}
 db=new PrismaClient({adapter:new PrismaPg({connectionString,max:5},{schema})});
 module=await Test.createTestingModule({imports:[AppModule]}).overrideProvider(PrismaService).useValue(db).overrideProvider(AuthCrypto).useValue(crypto).overrideProvider(AuthClock).useValue(clock).overrideProvider(AnalyticsClock).useValue(clock).overrideProvider(ReportsClock).useValue(clock).overrideProvider(ActivityClock).useValue(clock).overrideProvider(HealthSyncClock).useValue(clock)
 .overrideProvider(OTP_PROVIDER).useValue({async deliver(r){deliveries.set(r.challengeId,r);return {accepted:true,provider:'synthetic-only'};}})
 .overrideProvider(PDF_RENDERER).useValue({async render(r){renderModel=r.model;if(renderMode==='throw')throw new Error('private-render-error-marker');return (renderMode==='mock'?new MockPdfRenderer():renderer).render(r);}})
 .overrideProvider(FILE_STORAGE).useValue({async putPrivateObject(r){if(putHook)await putHook();if(storageMode==='throw')throw new Error('private-storage-error-marker');uploads.push(r.key);return storage.putPrivateObject(r);},async getPrivateObject(key,opts){const result=await storage.getPrivateObject(key,opts);return storageMode==='corrupt'?{...result,body:Buffer.from('bad')}:result;},async isAvailable(){return storage.isAvailable();}}).compile();
 const url=new URL(connectionString);url.searchParams.set('schema',schema);module.get(ConfigService).set('DATABASE_URL',url.toString());module.get(ConfigService).set('REGISTRATION_VERIFICATION_MODE','required');module.get(ConfigService).set('PDF_PROVIDER','pdfkit');
 storage=new S3FileStorage(module.get(ConfigService));assert.equal(await storage.isAvailable(),true,'Real private Silo/S3 storage is required');
 auth=module.get(AuthApplicationService);repo=module.get(ReportsRepository);reports=module.get(ReportsApplicationService);worker=module.get(ReportsWorker);analytics=module.get(AnalyticsApplicationService);
 worker.onApplicationBootstrap=()=>{};app=module.createNestApplication({logger:false});configureApplication(app,{error(v){logs.push(v);}});await app.listen(0,'127.0.0.1');base=await app.getUrl();
},{timeout:30000});
beforeEach(()=>{timestamp=initial;renderMode='real';storageMode='real';putHook=null;});
after(async()=>{await app?.close();await db?.$disconnect();console.log(`Isolated Phase 8 synthetic schema retained: ${schema}`);});

test('additive migration preserves every original Report field, enum, AI flag and microsecond',()=>assert.deepEqual(afterLegacy,beforeLegacy));
test('all eight operations are private, enforce strict queries/fields, and hide foreign ownership',async()=>{
 const a=await active(),b=await active();for(const path of ['dashboard?date=2026-12-01&timezone=UTC','analytics/options','reports'])err(await request(path,null),401,'AUTH_TOKEN_INVALID');
 err(await request('analytics/options?unknown=1',a),400,'VALIDATION_FAILED');err(await request('dashboard?date=2026-12-01&date=2026-12-02&timezone=UTC',a),400,'VALIDATION_FAILED');err(await query(a,{userId:b.principal.userId}),400,'VALIDATION_FAILED');
 const r=ok(await createReport(a),202);err(await request(`reports/${r.id}`,b),404,'RESOURCE_NOT_FOUND');err(await request(`reports/${r.id}/content`,b),404,'RESOURCE_NOT_FOUND');err(await post(`reports/${r.id}/retry`,{expectedVersion:1},b),404,'RESOURCE_NOT_FOUND');
 err(await createReport(a,{includeAiSummary:true}),422,'REPORT_AI_SUMMARY_UNAVAILABLE');err(await request(`reports/${r.id}/content`,a),409,'REPORT_NOT_READY');
 const f=JSON.parse(await readFile(new URL('./fixtures/phase8-contract.json',import.meta.url),'utf8'));assert.deepEqual(Object.keys(r).sort(),Object.keys(f.report.data).sort());await drain();
});
test('no observations is null; explicit zero calories is available and portion does not multiply kcal',async()=>{
 const a=await active();let data=ok(await query(a));assert.equal(metric(data,'NUTRITION','caloriesKcal').summary.state,'NO_DATA');assert.equal(metric(data,'NUTRITION','caloriesKcal').summary.value,null);
 ok(await post('food-entries',{...food,caloriesKcal:0,portion:99},a),201);data=ok(await query(a));assert.equal(metric(data,'NUTRITION','caloriesKcal').summary.value,0);assert.equal(metric(data,'NUTRITION','caloriesKcal').summary.counts.LUNCH,1);
 ok(await post('food-entries',food,a),201);assert.equal(metric(ok(await query(a)),'NUTRITION','caloriesKcal').summary.value,250);
});
test('body/vital means, extrema and paired BP agree with source records; BMI is never a sum',async()=>{
 const a=await active();for(const weightKg of [60,80])ok(await post('body-metrics',{heightCm:170,weightKg,measuredAt:'2026-12-01T03:00:00Z'},a),201);
 ok(await post('vital-signs',{heartRateBpm:80,systolicMmHg:120,diastolicMmHg:80,measuredAt:'2026-12-01T03:00:00Z'},a),201);
 const d=ok(await query(a,{sections:['BODY_METRICS','VITAL_SIGNS'],bodySource:{sourceType:'USER_INPUT'},vitalsSource:{sourceType:'USER_INPUT'}}));
 assert.equal(metric(d,'BODY_METRICS','weightKg').summary.value,70);assert.equal(metric(d,'BODY_METRICS','weightKg').summary.min,60);assert.equal(metric(d,'BODY_METRICS','weightKg').summary.max,80);assert.equal(metric(d,'BODY_METRICS','bmi').aggregation,'MEAN');assert.equal(metric(d,'VITAL_SIGNS','systolicMmHg').summary.value,120);assert.equal(metric(d,'VITAL_SIGNS','bodyTemperatureCelsius').summary.state,'NO_DATA');
});
test('SQL read retains sub-millisecond event precision and local date boundaries',async()=>{
 const a=await active();await sql('INSERT INTO body_metrics(id,"userId","heightCm","weightKg",bmi,"measuredAt","sourceType","updatedAt") VALUES($1,$2,170,68.5,23.7,$3,\'USER_INPUT\',now())',[randomUUID(),a.principal.userId,'2026-12-01T03:00:00.000001Z']);
 const d=ok(await query(a,{sections:['BODY_METRICS'],bodySource:{sourceType:'USER_INPUT'}}));assert.equal(metric(d,'BODY_METRICS','weightKg').summary.latestAt,'2026-12-01T03:00:00.000001000Z');
});

test('CCR-015 manual current record stays distinct from period mean and newer imports remain in history',async()=>{
 const f=JSON.parse(await readFile(new URL('./fixtures/manual-body-client.json',import.meta.url),'utf8'));
 const a=await active();for(const record of f.manualRecords)ok(await post('body-metrics',record,a),201);
 await importSource(a,['WEIGHT','HEIGHT']);
 const list=ok(await request(`${f.currentRequest.path}?sourceType=${f.currentRequest.sourceType}&page=1&pageSize=20`,a));
 assert.equal(list[0].weightKg,f.expectedCurrentWeightKg);assert.equal(list[0].sourceType,'USER_INPUT');assert.equal(list[0].heightCm,170.25);
 const data=ok(await query(a,f.analysisRequest)),series=metric(data,'BODY_METRICS','weightKg');
 assert.equal(series.source.sourceType,'USER_INPUT');assert.equal(series.aggregation,'MEAN');assert.equal(series.summary.value,f.expectedPeriodMeanWeightKg);
 assert.notEqual(list[0].weightKg,series.summary.value);
 const history=ok(await request('health-data/body-metrics?from=2026-12-01T00:00:00Z&to=2026-12-02T00:00:00Z&page=1&pageSize=20',a));
 const imported=history.find(row=>row.kind==='HC_WEIGHT');assert.ok(imported);assert.equal(imported.editable,false);assert.ok(Date.parse(imported.observedAt)>Date.parse(list[0].measuredAt));
 assert.ok(history.some(row=>row.kind==='BODY_METRIC'&&row.id===list[0].id));
 const empty=ok(await query(a,{...f.analysisRequest,startDate:'2026-11-29',endDate:'2026-11-29'}));assert.equal(metric(empty,'BODY_METRICS','weightKg').summary.value,null);
 assert.equal(ok(await request('body-metrics?sourceType=USER_INPUT&page=1&pageSize=20',a))[0].id,list[0].id);
});
test('a failed SQL section rolls back to savepoint and other sections still render, with no fake zero',async()=>{
 const a=await active();ok(await post('food-entries',food,a),201);const body=module.get(BodyMetricsApplicationService),original=body.analyticsRead;body.analyticsRead=(_p,scope)=>scope.$queryRawUnsafe('SELECT private_missing_column_marker');
 try{const d=ok(await query(a,{sections:['BODY_METRICS','NUTRITION'],bodySource:{sourceType:'USER_INPUT'}}));assert.equal(section(d,'BODY_METRICS').state,'SOURCE_UNAVAILABLE');assert.equal(section(d,'BODY_METRICS').errorCode,'ANALYTICS_SOURCE_UNAVAILABLE');assert.equal(metric(d,'NUTRITION','caloriesKcal').summary.value,250);}finally{body.analyticsRead=original;}
});
test('a broken database connection is a global 503 rather than section empty data',async()=>{
 const a=await active(),body=module.get(BodyMetricsApplicationService),original=body.analyticsRead;body.analyticsRead=async()=>{throw Object.assign(new Error('private-db-error-marker'),{code:'P1001'});};
 try{err(await query(a,{sections:['BODY_METRICS'],bodySource:{sourceType:'USER_INPUT'}}),503,'DATABASE_UNAVAILABLE');}finally{body.analyticsRead=original;}
});
test('activity union/conflict and immutable goal revisions/unique weekly periods survive analytics composition',async()=>{
 const a=await active();ok(await post('workouts',workout,a),201);ok(await post('workouts',{...workout,startedAt:'2026-12-01T03:15:00Z'},a),201);
 const d=ok(await query(a,{sections:['ACTIVITY'],activitySource:{sourceType:'USER_INPUT'}}));assert.equal(metric(d,'ACTIVITY','elapsedMinutes').summary.value,45);assert.equal(metric(d,'ACTIVITY','steps').summary.state,'CONFLICTED');assert.equal(metric(d,'ACTIVITY','sessionCount').summary.value,null);
 const b=await active();ok(await post('workouts',workout,b),201);const g=ok(await post('activity-goals',{type:'WORKOUT_SESSIONS',targetValue:3,unit:'SESSIONS',period:'WEEKLY',timezone:'UTC',startDate:'2026-11-23',source:{sourceType:'USER_INPUT'}},b),201);
 ok(await request(`activity-goals/${g.id}`,b,'PATCH',{expectedVersion:1,targetValue:1}));const goals=section(ok(await query(b,{startDate:'2026-11-23',endDate:'2026-12-05',sections:['GOALS'],goalIds:[g.id]})),'GOALS').goalPeriods;assert.equal(goals.length,2);assert.equal(goals[0].targetValue,3);assert.equal(goals[1].targetValue,1);assert.equal(goals[1].completionPercent,100);
 const dash=ok(await request('dashboard?date=2026-12-01&timezone=UTC',b));assert.ok(dash.goalSelection.goalIds.includes(g.id));assert.equal(dash.sections.find(s=>s.section==='ACTIVITY').series[0].source.sourceType,'USER_INPUT');
});
test('all six HC types preserve precision, source choice, raw sample mean and unavailable metrics',async()=>{
 const a=await active(),{source}=await importSource(a);const extra={sections:['BODY_METRICS','VITAL_SIGNS','ACTIVITY','SLEEP'],bodySource:source,vitalsSource:source,activitySource:source,sleepSource:source};const d=ok(await query(a,extra));
 assert.equal(metric(d,'BODY_METRICS','weightKg').summary.value,68.51);assert.equal(metric(d,'BODY_METRICS','bmi').state,'SOURCE_UNAVAILABLE');assert.equal(metric(d,'VITAL_SIGNS','heartRateBpm').summary.value,358.33);assert.equal(metric(d,'VITAL_SIGNS','heartRateBpm').summary.observationCount,3);assert.equal(metric(d,'ACTIVITY','steps').summary.value,1234);assert.equal(metric(d,'ACTIVITY','caloriesBurnedKcal').state,'SOURCE_UNAVAILABLE');assert.equal(metric(d,'SLEEP','elapsedMinutes').summary.value,1.01);
 const options=ok(await request('analytics/options',a));assert.equal(options.capabilities.realPdfEnabled,true);assert.equal(options.capabilities.aiSummary,false);assert.ok(options.sources.some(s=>s.sourceApp===source.sourceApp));
 const b=await active();err(await query(b,{sections:['BODY_METRICS'],bodySource:source}),404,'RESOURCE_NOT_FOUND');
});
test('disconnected HC remains readable with PARTIAL null instead of fabricated progress',async()=>{
 const a=await active(),{source,connection}=await importSource(a,['WEIGHT']);ok(await request(`health-sync/connections/${connection.id}`,a,'PATCH',{expectedVersion:1,status:'DISCONNECTED'}));
 const d=ok(await query(a,{sections:['BODY_METRICS'],bodySource:source}));assert.equal(metric(d,'BODY_METRICS','weightKg').summary.state,'PARTIAL');assert.equal(metric(d,'BODY_METRICS','weightKg').summary.value,null);assert.equal(metric(d,'BODY_METRICS','weightKg').lastKnownSummary,null);
});

test('CCR-014 returns confirmed numeric and interval totals without changing current PARTIAL summaries',async()=>{
 const a=await active(),{source}=await importSource(a);
 const extra={endDate:'2026-12-05',sections:['BODY_METRICS','VITAL_SIGNS','ACTIVITY','SLEEP'],bodySource:source,vitalsSource:source,activitySource:source,sleepSource:source};
 const data=ok(await query(a,extra));
 for(const [group,name,value]of [['BODY_METRICS','weightKg',68.51],['VITAL_SIGNS','heartRateBpm',358.33],['ACTIVITY','steps',1234],['SLEEP','elapsedMinutes',1.01]]){
  const series=metric(data,group,name);assert.equal(series.state,'PARTIAL');assert.equal(series.summary.value,null);
  assert.equal(series.lastKnownSummary.state,'AVAILABLE');assert.equal(series.lastKnownSummary.value,value);
  assert.equal(series.lastKnownSummary.observedTo,'2026-12-02T00:00:00.000000000Z');
  assert.equal(series.lastKnownSummary.from,series.summary.from);assert.equal(series.lastKnownSummary.to,series.summary.to);
 }
 assert.equal(metric(data,'BODY_METRICS','bmi').lastKnownSummary??null,null);
 const complete=ok(await query(a,{...extra,endDate:'2026-12-01'}));assert.equal(metric(complete,'ACTIVITY','steps').summary.value,1234);assert.equal(metric(complete,'ACTIVITY','steps').lastKnownSummary,null);
 const other=await active();err(await query(other,extra),404,'RESOURCE_NOT_FOUND');
});

test('CCR-014 does not invent fallback coverage, empty values, deleted data or an open snapshot',async()=>{
 const a=await active(),{source,connection}=await importSource(a,['WEIGHT']);
 const qx={endDate:'2026-12-05',sections:['BODY_METRICS'],bodySource:source};
 for(const startDate of ['2026-11-29','2026-12-03'])assert.equal(metric(ok(await query(a,{...qx,startDate})),'BODY_METRICS','weightKg').lastKnownSummary,null);
 assert.equal(metric(ok(await query(a,qx)),'BODY_METRICS','weightKg').lastKnownSummary.value,68.51);
 ok(await post(`health-sync/connections/${connection.id}/reconciliations`,{recordType:'WEIGHT',connectionVersion:1,from:'2026-11-30T00:00:00Z',to:'2026-12-02T00:00:00Z'},a),201);
 assert.equal(metric(ok(await query(a,qx)),'BODY_METRICS','weightKg').lastKnownSummary,null);
 const b=await active(),other=await importSource(b,['WEIGHT']);
 ok(await post(`health-sync/connections/${other.connection.id}/batches`,{recordType:'WEIGHT',connectionVersion:1,sequence:2,snapshotId:null,changes:[{changeId:randomUUID(),operation:'DELETE',sourceRecordId:'synthetic-WEIGHT'}]},b));
 assert.equal(metric(ok(await query(b,{...qx,bodySource:other.source})),'BODY_METRICS','weightKg').lastKnownSummary,null);
});
test('real PDF report/private storage round trip has owner-only content, selected model and stable metadata',async()=>{
 await drain();const a=await active();ok(await post('food-entries',food,a),201);ok(await post('mood-entries',{mood:'HAPPY',note:'private-mood-note-marker',recordedAt:'2026-12-01T03:00:00Z'},a),201);
 const r=ok(await createReport(a),202),ready=await generate(r.id,a);assert.equal(ready.status,'READY');assert.ok(ready.byteCount>100);assert.equal(ready.contentType,'application/pdf');assert.equal(ready.includeAiSummary,false);assert.ok(!JSON.stringify(renderModel).includes('private-'));assert.ok(!JSON.stringify(renderModel).includes('@example.test'));
 const content=await request(`reports/${r.id}/content`,a);assert.equal(content.status,200);assert.ok(Buffer.isBuffer(content.body));assert.equal(createHash('sha256').update(content.body).digest('hex'),ready.sha256);assert.equal(content.headers.get('x-content-type-options'),'nosniff');assert.ok(content.headers.get('content-disposition').includes(r.id));assert.equal(content.headers.get('cache-control'),'no-store');
 // A clean CI checkout has no ignored tmp directory. Create the artifact parent
 // explicitly so verification does not depend on earlier local runs.
 await mkdir('../tmp',{recursive:true});await writeFile('../tmp/phase8-synthetic-report.pdf',content.body);
 const b=await active();err(await request(`reports/${r.id}/content`,b),404,'RESOURCE_NOT_FOUND');storageMode='corrupt';err(await request(`reports/${r.id}/content`,a),503,'REPORT_CONTENT_UNAVAILABLE');storageMode='real';assert.equal(ok(await request(`reports/${r.id}`,a)).version,ready.version);
 const internal=await db.report.findUnique({where:{id:r.id}});assert.ok(!JSON.stringify(ready).includes(internal.storageKey));assert.ok(!JSON.stringify(await db.reportGenerationAttempt.findFirst({where:{reportId:r.id}})).includes(a.token));
});
test('concurrent creation/lost ACK replays one resource, preserves immutable digest and rejects changed input',async()=>{
 await drain();const a=await active();ok(await post('food-entries',food,a),201);const key=randomUUID(),[x,y]=await Promise.all([createReport(a,{},key),createReport(a,{},key)]),r=ok(x,202);assert.equal(ok(y,202).id,r.id);err(await createReport(a,{endDate:'2026-12-02'},key),409,'IDEMPOTENCY_CONFLICT');assert.equal(await db.report.count({where:{userId:a.principal.userId}}),1);
 const ready=await generate(r.id,a);assert.equal(ready.status,'READY');timestamp+=61000;const again=ok(await createReport(a,{},key),202);assert.equal(again.version,ready.version);assert.equal(await db.reportGenerationAttempt.count({where:{reportId:r.id}}),1);
});
test('empty and mock failures do not publish READY; explicit CAS retry can create a real artifact',async()=>{
 await drain();const a=await active(),empty=ok(await createReport(a),202);assert.equal((await generate(empty.id,a)).errorCode,'REPORT_NO_DATA');
 const b=await active();ok(await post('food-entries',food,b),201);renderMode='mock';const r=ok(await createReport(b),202),failed=await generate(r.id,b);assert.equal(failed.status,'FAILED');assert.equal(failed.errorCode,'REPORT_PDF_PROVIDER_UNAVAILABLE');assert.equal(failed.contentAvailable,false);
 renderMode='real';err(await post(`reports/${r.id}/retry`,{expectedVersion:1},b),409,'RESOURCE_VERSION_CONFLICT');const next=ok(await post(`reports/${r.id}/retry`,{expectedVersion:failed.version},b),202);assert.equal(next.attemptNumber,2);assert.equal((await generate(r.id,b)).status,'READY');assert.equal(await db.reportGenerationAttempt.count({where:{reportId:r.id}}),2);
});
test('revoked initiating session cannot read sources or publish a queued report',async()=>{
 await drain();const a=await active();ok(await post('food-entries',food,a),201);const r=ok(await createReport(a),202);await auth.logout(a.principal,'CURRENT');await drain();const row=await db.report.findUnique({where:{id:r.id}});assert.equal(row.status,'FAILED');assert.equal(row.errorCode,'REPORT_AUTHORIZATION_EXPIRED');assert.equal(row.storageKey,null);
});
test('expired lease is recovered, explicit retry creates a new generation and stale worker cannot publish',async()=>{
 await drain();const a=await active();ok(await post('food-entries',food,a),201);const r=ok(await createReport(a),202),old=await repo.claim(clock.now());assert.equal(old.report.id,r.id);timestamp+=61000;await repo.claim(clock.now());let failed=ok(await request(`reports/${r.id}`,a));assert.equal(failed.status,'FAILED');
 ok(await post(`reports/${r.id}/retry`,{expectedVersion:failed.version},a),202);await reports.generate(old,new AbortController().signal);assert.equal(ok(await request(`reports/${r.id}`,a)).attemptNumber,2);assert.equal((await generate(r.id,a)).status,'READY');
});
test('two worker claimers cannot own the same current attempt',async()=>{
 await drain();const a=await active();ok(await post('food-entries',food,a),201);const r=ok(await createReport(a),202),jobs=await Promise.all([repo.claim(clock.now()),repo.claim(clock.now())]);assert.equal(jobs.filter(Boolean).length,1);await reports.generate(jobs.find(Boolean),new AbortController().signal);assert.equal(ok(await request(`reports/${r.id}`,a)).status,'READY');
});
test('revocation after render/storage check cannot publish bytes or authorize later download',async()=>{
 await drain();const a=await active();ok(await post('food-entries',food,a),201);const r=ok(await createReport(a),202);putHook=async()=>{putHook=null;await auth.logout(a.principal,'CURRENT');};await drain();const row=await db.report.findUnique({where:{id:r.id}});assert.equal(row.status,'FAILED');assert.equal(row.errorCode,'REPORT_AUTHORIZATION_EXPIRED');assert.equal(row.storageKey,null);assert.equal(row.sha256,null);
});
test('managed constraints and same-owner attempt FK reject invalid data without rewriting legacy',async()=>{
 const a=await active(),b=await active();ok(await post('food-entries',food,a),201);const r=ok(await createReport(a),202),attempt=await db.reportGenerationAttempt.findFirst({where:{reportId:r.id}});await assert.rejects(sql('UPDATE report_generation_attempts SET "userId"=$1 WHERE id=$2',[b.principal.userId,attempt.id]),e=>e.code==='23503');await assert.rejects(sql('UPDATE reports SET request=request||\'{"timezone":null}\'::jsonb WHERE id=$1',[r.id]),e=>e.code==='23514');await assert.rejects(sql('UPDATE reports SET status=\'READY\' WHERE id=$1',[r.id]),e=>e.code==='23514');await drain();
});
test('candidate over-limit fails explicitly rather than returning a first-page aggregate',async()=>{
 const a=await active();await sql('INSERT INTO food_entries(id,"userId","foodName",portion,"portionUnit","caloriesKcal","mealType","consumedAt","updatedAt") SELECT gen_random_uuid(),$1::uuid,\'Synthetic\',1,\'SERVING\',1,\'LUNCH\',$2::timestamptz,now() FROM generate_series(1,100001)',[a.principal.userId,'2026-12-01T03:00:00Z']);err(await query(a,{sections:['NUTRITION']}),422,'ANALYTICS_QUERY_LIMIT_EXCEEDED');
});
test('HC source-discovery SQL failure is isolated while an independent journal remains available',async()=>{
 const a=await active(),{source}=await importSource(a,['WEIGHT']);ok(await post('food-entries',food,a),201);const sync=module.get(HealthSyncApplicationService),original=sync.analyticsSources;
 sync.analyticsSources=(_p,scope)=>scope.$queryRawUnsafe('SELECT private_missing_source_marker');
 try{const d=ok(await query(a,{sections:['BODY_METRICS','NUTRITION'],bodySource:source}));assert.equal(section(d,'BODY_METRICS').state,'SOURCE_UNAVAILABLE');assert.equal(metric(d,'NUTRITION','caloriesKcal').summary.value,250);}finally{sync.analyticsSources=original;}
});
test('source failure fails a report without invoking renderer or publishing incomplete content',async()=>{
 await drain();const a=await active();ok(await post('food-entries',food,a),201);const r=ok(await createReport(a,{sections:['BODY_METRICS','NUTRITION'],bodySource:{sourceType:'USER_INPUT'}}),202),body=module.get(BodyMetricsApplicationService),original=body.analyticsRead;renderModel=null;
 body.analyticsRead=(_p,scope)=>scope.$queryRawUnsafe('SELECT private_missing_source_marker');try{const failed=await generate(r.id,a);assert.equal(failed.errorCode,'REPORT_SOURCE_UNAVAILABLE');assert.equal(failed.contentAvailable,false);assert.equal(renderModel,null);}finally{body.analyticsRead=original;}
});
test('a heart sample exactly at record end and day start belongs to the next half-open day',async()=>{
 const a=await active(),{source}=await importSource(a,['HEART_RATE']),row=await db.healthSyncImportedRecord.findFirst({where:{userId:a.principal.userId,recordType:'HEART_RATE'}});
 await db.healthSyncImportedRecord.update({where:{id:row.id},data:{eventStartNs:'1795996740000000000',eventEndNs:'1795996800000000000',payload:{startTime:'2026-11-29T23:59:00Z',endTime:'2026-11-30T00:00:00Z',samples:[{time:'2026-11-30T00:00:00Z',bpm:72}]}}});
 const d=ok(await query(a,{startDate:'2026-11-30',endDate:'2026-11-30',sections:['VITAL_SIGNS'],vitalsSource:source}));assert.equal(metric(d,'VITAL_SIGNS','heartRateBpm').summary.value,72);
});
test('overlapping HC heart records conflict; a different app is never merged into a chosen source',async()=>{
 const a=await active(),{source}=await importSource(a,['HEART_RATE']),row=await db.healthSyncImportedRecord.findFirst({where:{userId:a.principal.userId,recordType:'HEART_RATE'}});const copy={...row,id:randomUUID(),sourceRecordId:'other-app',sourceApp:'example.synthetic.other'};await db.healthSyncImportedRecord.create({data:copy});
 assert.equal(metric(ok(await query(a,{sections:['VITAL_SIGNS'],vitalsSource:source})),'VITAL_SIGNS','heartRateBpm').summary.observationCount,3);
 await db.healthSyncImportedRecord.update({where:{id:copy.id},data:{sourceApp:source.sourceApp}});const s=metric(ok(await query(a,{sections:['VITAL_SIGNS'],vitalsSource:source})),'VITAL_SIGNS','heartRateBpm').summary;assert.equal(s.state,'CONFLICTED');assert.equal(s.value,null);
});
test('normalized HC samples share the global cap even when record count is small',async()=>{
 const a=await active(),{source}=await importSource(a,['HEART_RATE']),row=await db.healthSyncImportedRecord.findFirst({where:{userId:a.principal.userId,recordType:'HEART_RATE'}});const payload={...row.payload,samples:Array.from({length:1000},(_,i)=>({time:`2026-12-01T03:00:00.${String(200000000+i).padStart(9,'0')}Z`,bpm:70}))};
 await db.healthSyncImportedRecord.createMany({data:Array.from({length:101},(_,i)=>({...row,id:randomUUID(),sourceRecordId:`bounded-samples-${i}`,payload}))});err(await query(a,{sections:['VITAL_SIGNS'],vitalsSource:source}),422,'ANALYTICS_QUERY_LIMIT_EXCEEDED');
});
test('mutation replays count toward rate limit and a durable queue is bounded independently',async()=>{
 await drain();const a=await active(),key=randomUUID(),r=ok(await createReport(a,{},key),202);ok(await createReport(a,{},key),202);ok(await createReport(a,{},key),202);const limited=await createReport(a,{},key);err(limited,429,'REPORT_RATE_LIMITED');assert.equal(limited.headers.get('retry-after'),'60');assert.equal(await db.reportGenerationAttempt.count({where:{reportId:r.id}}),1);
 const b=await active();for(let i=0;i<10;i++){timestamp+=61000;ok(await createReport(b),202);}timestamp+=61000;err(await createReport(b),409,'REPORT_QUEUE_FULL');assert.equal(await db.report.count({where:{userId:b.principal.userId,status:'REQUESTED'}}),10);await drain();
});
test('queued access-expired work is recovered without source access or PDF rendering',async()=>{
 await drain();const a=await active();ok(await post('food-entries',food,a),201);const r=ok(await createReport(a),202),deadline=(await db.reportGenerationAttempt.findFirst({where:{reportId:r.id}})).authorizedUntil;timestamp=deadline.getTime();renderModel=null;await drain();const row=await db.report.findUnique({where:{id:r.id}});assert.equal(row.errorCode,'REPORT_AUTHORIZATION_EXPIRED');assert.equal(renderModel,null);
});
test('failed create rolls back report and attempt together; the same request key remains usable',async()=>{
 await drain();const a=await active(),key=randomUUID(),original=repo.in;
 repo.in=function(scope){const records=original.call(this,scope);return {...records,async insert(...args){await records.insert(...args);throw new Error('private-transaction-marker');}};};
 try{err(await createReport(a,{},key),503,'DATABASE_UNAVAILABLE');}finally{repo.in=original;}
 assert.equal(await db.report.count({where:{userId:a.principal.userId}}),0);assert.equal(await db.reportGenerationAttempt.count({where:{userId:a.principal.userId}}),0);ok(await createReport(a,{},key),202);await drain();
});
test('a finalization rollback cannot retain READY metadata or a successful attempt receipt',async()=>{
 await drain();const a=await active();ok(await post('food-entries',food,a),201);const r=ok(await createReport(a),202),original=repo.in;
 repo.in=function(scope){const records=original.call(this,scope);return {...records,async ready(...args){await records.ready(...args);throw new Error('private-finalization-marker');}};};
 try{await drain();}finally{repo.in=original;}
 const row=ok(await request(`reports/${r.id}`,a)),attempt=await db.reportGenerationAttempt.findFirst({where:{reportId:r.id}});assert.equal(row.status,'FAILED');assert.equal(row.sha256,null);assert.equal(row.contentAvailable,false);assert.equal(attempt.status,'FAILED');assert.equal(attempt.errorCode,'REPORT_GENERATION_FAILED');
});
test('storage and renderer exceptions remain failed sanitized metadata without a READY artifact',async()=>{
 await drain();const a=await active();ok(await post('food-entries',food,a),201);renderMode='throw';const r=ok(await createReport(a),202);assert.equal((await generate(r.id,a)).errorCode,'REPORT_GENERATION_FAILED');renderMode='real';storageMode='throw';const next=ok(await post(`reports/${r.id}/retry`,{expectedVersion:3},a),202);const failed=await generate(next.id,a);assert.equal(failed.errorCode,'REPORT_GENERATION_FAILED');assert.equal(failed.sha256,null);assert.equal(failed.contentAvailable,false);
});
test('legacy owned metadata stays visible without inventing query, downloads or retry authorization',async()=>{
 const a=await active();await sql('INSERT INTO reports(id,"userId","periodFrom","periodTo","selectedSections",status,"storageKey","aiSummaryIncluded") VALUES($1,$2,$3,$4,$5,\'READY\',\'legacy/private-marker\',true)',[randomUUID(),a.principal.userId,'2026-01-01','2026-01-02',['arbitrary legacy']]);const r=ok(await request('reports',a))[0];assert.equal(r.dataState,'LEGACY_INCOMPLETE');assert.equal(r.query,null);assert.equal(r.aiSummaryIncluded,true);assert.equal(r.contentAvailable,false);err(await request(`reports/${r.id}/content`,a),409,'REPORT_NOT_READY');err(await post(`reports/${r.id}/retry`,{expectedVersion:r.version},a),409,'REPORT_NOT_READY');
});
test('production worker polling claims durable requests and shutdown clears its timer',async()=>{
 await drain();const a=await active();ok(await post('food-entries',food,a),201);const r=ok(await createReport(a),202),poller=new ReportsWorker(repo,reports,clock);poller.onApplicationBootstrap();try{const deadline=Date.now()+10000;for(;;){const row=ok(await request(`reports/${r.id}`,a));if(row.status==='READY')break;assert.ok(Date.now()<deadline,'Background worker did not publish');await new Promise(resolve=>setTimeout(resolve,100));}}finally{await poller.onModuleDestroy();}assert.equal(poller.timer,null);
});
test('parser and private route errors stay no-store and redact arbitrary suffixes, notes and queries',async()=>{
 const a=await active();err(await request('reports/private-path-marker?token=private-query-marker',a),400,'VALIDATION_FAILED');
 const r=await fetch(`${base}/api/v1/analytics/query`,{method:'POST',headers:{Authorization:`Bearer ${a.token}`,'Content-Type':'application/json'},body:'{"private-body-marker":'});assert.equal(r.status,400);assert.equal(r.headers.get('cache-control'),'no-store');const huge=await fetch(`${base}/api/v1/reports`,{method:'POST',headers:{Authorization:`Bearer ${a.token}`,'Content-Type':'application/json'},body:JSON.stringify({note:'x'.repeat(110000)})});assert.equal(huge.status,413);assert.equal(huge.headers.get('cache-control'),'no-store');assert.ok(!JSON.stringify(logs).includes('private-'));
});
