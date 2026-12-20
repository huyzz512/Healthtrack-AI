import { createHash } from 'node:crypto';
import { createRequire } from 'node:module';
import { check, dateAgo, expect, finish, fixture, instantAgo, key, login, remember, request, today, zone } from './live-support.mjs';

await login();
const source = {sourceType:'USER_INPUT'};
const range = {startDate:dateAgo(6),endDate:today,timezone:zone};
await expect('ANALYTICS rejects unselected source', 'POST', 'analytics/query', {...range,sections:['BODY_METRICS']},400);
await expect('ANALYTICS rejects reversed range', 'POST', 'analytics/query', {...range,startDate:today,endDate:dateAgo(1),sections:['NUTRITION']},422);
await expect('BODY rejects invalid measurement', 'POST', 'body-metrics', {heightCm:40,weightKg:68,measuredAt:instantAgo(0)},422,{key:key()});
await expect('WORKOUT rejects future time', 'POST', 'workouts', {activityType:'WALKING',startedAt:new Date(Date.now()+86400000).toISOString(),durationSeconds:1800},422,{key:key()});
await expect('WATER rejects negative volume', 'POST', 'water-intakes', {amountMl:-1,consumedAt:instantAgo(0)},422,{key:key()});

for (const [collection,create,patch] of [
    ['body-metrics',{heightCm:172,weightKg:68.5,measuredAt:instantAgo(2)},{weightKg:68.4}],
    ['vital-signs',{heartRateBpm:72,measuredAt:instantAgo(2)},{heartRateBpm:74}],
    ['food-entries',{foodName:'Sữa chua',portion:1,portionUnit:'SERVING',caloriesKcal:110,mealType:'SNACK',consumedAt:instantAgo(2)},{caloriesKcal:120}],
    ['mood-entries',{mood:'NORMAL',recordedAt:instantAgo(2),note:'Nghỉ ngơi sau công việc'},{mood:'HAPPY'}],
    ['water-intakes',{amountMl:250,consumedAt:instantAgo(2)},{amountMl:300}],
    ['workouts',{activityType:'WALKING',startedAt:instantAgo(2,6),durationSeconds:1200},{durationSeconds:1500}],
]) {
    const operationKey = key();
    const created = await expect(collection+' CRUD create','POST',collection,create,201,{key:operationKey});
    if (!created.data?.id) continue;
    const id = created.data.id;
    const replay = await expect(collection+' idempotent replay','POST',collection,create,201,{key:operationKey});
    check(collection+' replay retains id',replay.data?.id===id);
    await expect(collection+' CRUD read','GET',collection+'/'+id);
    const updated = await expect(collection+' CRUD update','PATCH',collection+'/'+id,{...patch,expectedVersion:created.data.version});
    check(collection+' increments version',updated.data?.version===created.data.version+1);
    await expect(collection+' rejects stale update','PATCH',collection+'/'+id,{...patch,expectedVersion:created.data.version},409);
    await expect(collection+' CRUD delete own temporary fixture','DELETE',collection+'/'+id,{expectedVersion:updated.data.version},204);
}

const recommendation = await expect('SUGGESTION temporary create','POST','exercise-recommendations',{
    preferredActivityType:'YOGA',requestedDurationMinutes:15,intensity:'LOW',needsProfessionalGuidance:false,activityGoalId:null,
},201,{key:key()});
if (recommendation.data?.id) {
    await expect('SUGGESTION detail','GET','exercise-recommendations/'+recommendation.data.id);
    await expect('SUGGESTION dismiss','PATCH','exercise-recommendations/'+recommendation.data.id,
        {expectedVersion:recommendation.data.version,status:'DISMISSED'});
}
const goalId = fixture.created['activity-goals'][0];
if (goalId) {
    const goal = await expect('GOAL detail','GET','activity-goals/'+goalId);
    const paused = await expect('GOAL pause','PATCH','activity-goals/'+goalId,{expectedVersion:goal.data.version,status:'PAUSED'});
    await expect('GOAL resume','PATCH','activity-goals/'+goalId,{expectedVersion:paused.data.version,status:'ACTIVE'});
}

const require = createRequire(new URL('../../backend/package.json', import.meta.url));
const PDFDocument = require('pdfkit');
const chunks = [];
const pdf = new PDFDocument({size:'A4',margin:40});
pdf.on('data',chunk=>chunks.push(chunk));
const completed = new Promise(resolve=>pdf.on('end',resolve));
pdf.fontSize(18).text('HealthTrack AI - Ke hoach sinh hoat');
pdf.moveDown().fontSize(12).text('Demonstration document. No diagnosis, laboratory result or prescription.');
pdf.moveDown().text('Walking, hydration reminders and daily journaling.');
pdf.end();
await completed;
const bytes = Buffer.concat(chunks);
const uploadBody = () => {
    const form = new FormData();
    form.set('title','Kế hoạch sinh hoạt tháng 12');
    form.set('type','OTHER');
    form.set('documentDate',today);
    form.set('file',new Blob([bytes],{type:'application/pdf'}),'ke-hoach-sinh-hoat.pdf');
    return form;
};
const uploadKey=key();
const document=await expect('MEDICAL upload PDF','POST','medical-records',uploadBody(),201,{key:uploadKey});
if(document.data?.id){
    remember('medical-records',document.data);
    await expect('MEDICAL read metadata','GET','medical-records/'+document.data.id);
    const content=await expect('MEDICAL private download','GET','medical-records/'+document.data.id+'/content');
    check('MEDICAL private content is byte-identical',Buffer.isBuffer(content.body)&&createHash('sha256').update(content.body).digest('hex')===createHash('sha256').update(bytes).digest('hex'));
    check('MEDICAL content is no-store',content.private);
    await expect('MEDICAL metadata edit','PATCH','medical-records/'+document.data.id,{title:'Kế hoạch sinh hoạt và vận động'});
    const replay=await expect('MEDICAL idempotent replay','POST','medical-records',uploadBody(),201,{key:uploadKey});
    check('MEDICAL replay retains id',replay.data?.id===document.data.id);
}
const badFile = new FormData();
badFile.set('title','Tệp không được hỗ trợ');badFile.set('type','OTHER');
badFile.set('file',new Blob(['plain text'],{type:'text/plain'}),'notes.txt');
await expect('MEDICAL rejects unsupported content','POST','medical-records',badFile,422,{key:key()});

const options=await expect('AI capabilities','GET','ai/options');
const provider=options.data.policies.provider.version;
const contextPolicy=options.data.policies.context.version;
const historyPolicy=options.data.policies.history.version;
console.log(JSON.stringify({stage:'provider-capabilities',aiProvider:options.data.capabilities.provider,realAiReady:options.data.capabilities.realProviderConfigured}));
const consentState=await expect('AI read consent before grant','GET','ai/consents');
const previous=consentState.data.find(item=>item.type==='AI_HEALTH_CONTEXT');
const granted=await expect('AI grant scoped consent','PUT','ai/consents/AI_HEALTH_CONTEXT',{
    status:'GRANTED',expectedRevision:previous?.revision??0,policyVersion:contextPolicy,providerPolicyVersion:provider,allowedSections:['NUTRITION','MOOD'],
},200,{key:key()});
const preview=await expect('AI preview minimized facts','POST','ai/context/preview',{mode:'HEALTH_CONTEXT',context:{...range,sections:['NUTRITION','MOOD']},providerPolicyVersion:provider});
if(preview.data?.facts){
    const facts=JSON.stringify(preview.data.facts);
    check('AI preview excludes clinical notes and contacts',!facts.includes('example.test')&&!facts.includes('Một ngày sinh hoạt đều đặn')&&!facts.includes('Hồ sơ minh họa'));
}
const conversation=await expect('AI saved conversation create','POST','ai/conversations',{
    mode:'GENERAL',saveHistory:true,historyPolicyVersion:historyPolicy,providerPolicyVersion:provider,
},201,{key:key()});
if(conversation.data?.id){
    await expect('AI saved conversation detail','GET','ai/conversations/'+conversation.data.id);
    await expect('AI saved conversation messages','GET','ai/conversations/'+conversation.data.id+'/messages');
    await expect('AI delete own empty conversation','DELETE','ai/conversations/'+conversation.data.id,{expectedVersion:conversation.data.version},204,{key:key()});
}
const aiTurn=await request('POST','ai/turns',{
    mode:'GENERAL',prompt:'Giải thích ngắn gọn cách ghi nhật ký sinh hoạt hằng ngày.',providerPolicyVersion:provider,
    saveHistory:false,conversationId:null,expectedConversationVersion:null,includeHistory:false,
},{key:key()});
check('AI responds consistently with configured capability',options.data.capabilities.realProviderConfigured?aiTurn.status===200:aiTurn.status===503&&aiTurn.code==='AI_PROVIDER_UNAVAILABLE',
    {status:aiTurn.status,...(aiTurn.code?{code:aiTurn.code,traceId:aiTurn.traceId}:{})});
if (options.data.capabilities.realProviderConfigured) {
    check('AI real GENERAL returns a completed non-mock answer', aiTurn.status === 200
        && aiTurn.data?.status === 'SUCCEEDED' && aiTurn.data?.provider === 'openai'
        && aiTurn.data?.isMock === false && typeof aiTurn.data?.answer === 'string'
        && aiTurn.data.answer.trim().length > 0 && aiTurn.data?.usage?.inputTokens > 0,
        {status:aiTurn.status,...(aiTurn.code?{code:aiTurn.code,traceId:aiTurn.traceId}:{})});
}
await expect('AI revoke scoped consent','PUT','ai/consents/AI_HEALTH_CONTEXT',{status:'REVOKED',expectedRevision:granted.data.revision},200,{key:key()});
await expect('AI refuses context after revoke','POST','ai/context/preview',{mode:'HEALTH_CONTEXT',context:{...range,sections:['NUTRITION','MOOD']},providerPolicyVersion:provider},403);
// Leave sharing disabled after testing.

const reportOptions=await expect('REPORT provider capabilities','GET','analytics/options');
const report=await expect('REPORT create requested snapshot','POST','reports',{...range,sections:['NUTRITION','MOOD'],includeAiSummary:false},202,{key:key()});
if(report.data?.id){
    remember('reports',report.data);
    let observed=report.data;
    for(let attempt=0;attempt<60&&!['READY','FAILED'].includes(observed.status);attempt++){
        await new Promise(resolve=>setTimeout(resolve,500));
        const response=await request('GET','reports/'+observed.id);
        observed=response.data;
    }
    check('REPORT reaches explicit terminal state',['READY','FAILED'].includes(observed.status),{state:observed.status,errorCode:observed.errorCode});
    if (reportOptions.data?.capabilities.realPdfEnabled) {
        check('REPORT real renderer reaches READY', observed.status === 'READY', {state:observed.status,errorCode:observed.errorCode});
    }
    const content=await expect('REPORT guarded content download','GET','reports/'+observed.id+'/content',undefined,observed.status==='READY'?200:409);
    if (observed.status === 'READY') {
        check('REPORT download is a nonempty PDF', Buffer.isBuffer(content.body)
            && content.body.length > 500 && content.body.subarray(0,5).toString('ascii') === '%PDF-');
        check('REPORT PDF content is no-store', content.private);
    }
    console.log(JSON.stringify({stage:'report-provider',status:observed.status,errorCode:observed.errorCode}));
}
await expect('REPORT rejects unsupported AI summary','POST','reports',{...range,sections:['NUTRITION'],includeAiSummary:true},422,{key:key()});
await expect('HEALTH CONNECT connection list','GET','health-sync/connections');
await expect('ANALYTICS refuses manual sleep source','POST','analytics/query',{...range,sections:['SLEEP'],sleepSource:source},422);
finish('checks');
