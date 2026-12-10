// Opt-in real-provider smoke, two calls maximum, using a new synthetic account.
// Uses the normal running Backend and its existing durable project budget.
import assert from 'node:assert/strict';
import {randomBytes,randomUUID} from 'node:crypto';
import {readFile,writeFile,access} from 'node:fs/promises';
import {validateMealJpeg} from '../dist/modules/ai-assistant/ai.meal-photo.js';
if(!process.argv.includes('--approved-synthetic'))throw new Error('Explicit synthetic live acceptance required.');
const report=new URL('../../tmp/ccr016-insights-live.json',import.meta.url);
let previousReservationUsd=0;
try{await access(report);const previous=JSON.parse(await readFile(report,'utf8'));
 const preDispatch=process.argv.includes('--resume-pre-dispatch')&&previous.status==='FAIL'&&!previous.currentCase&&!previous.results.length;
 const reviewedFilter=process.argv.includes('--reviewed-date-filter-fix')&&previous.status==='FAIL'&&previous.currentCase==='Metric explanation'&&previous.code==='AI_OUTPUT_REJECTED'&&!previous.results.length&&!previous.previousReservationUsd;
 if(!preDispatch&&!reviewedFilter)throw new Error('An acceptance receipt exists; inspect before any further paid run.');
 if(reviewedFilter)previousReservationUsd=0.25;
 await writeFile(new URL(reviewedFilter?'../../tmp/ccr016-insights-live-filter-failure.json':'../../tmp/ccr016-insights-live-pre-dispatch.json',import.meta.url),JSON.stringify(previous,null,2));
}catch(error){if(error.code!=='ENOENT')throw error;}
validateMealJpeg((await readFile(new URL('../../tmp/ccr016-food.jpg',import.meta.url))).toString('base64'));
const base='http://127.0.0.1:3001/api/v1';let token;const receipt={startedAt:new Date().toISOString(),status:'PREPARING',maximumPaidCalls:2,reservationBoundUsd:0.5,previousReservationUsd,scope:'New synthetic account only; normal project budget, no automatic retries',results:[]};
async function request(path,method='GET',body,key){
 const response=await fetch(base+'/'+path,{method,headers:{'Content-Type':'application/json',...(token?{Authorization:'Bearer '+token}:{}),...(key?{'Idempotency-Key':key}:{})},...(body?{body:JSON.stringify(body)}:{})});
 const data=response.status===204?null:await response.json();if(!response.ok)throw new Error(data?.error?.code??'HTTP_'+response.status);return data?.data;
}
try{
 await writeFile(report,JSON.stringify(receipt,null,2));
 const email='ccr016-synthetic-'+randomUUID()+'@example.test',password=randomBytes(16).toString('base64url')+'Aa1!';
 await request('auth/register','POST',{email,password,confirmPassword:password,fullName:'CCR016 Synthetic Acceptance'});
 const session=await request('auth/login','POST',{email,password});token=session.accessToken;
 const options=await request('ai/options');assert.equal(options.capabilities.realProviderConfigured,true);assert.equal(options.capabilities.provider,'openai');
 const policy=options.policies.provider.version;const now=new Date(),yesterday=new Date(now.getTime()-86400000).toISOString().slice(0,10),today=now.toISOString().slice(0,10),week=new Date(now.getTime()-6*86400000).toISOString().slice(0,10);
 await request('food-entries','POST',{foodName:'SYNTHETIC_FIXTURE_NOT_PERSONAL',portion:1,portionUnit:'SERVING',caloriesKcal:250,mealType:'LUNCH',consumedAt:yesterday+'T03:00:00Z'},randomUUID());
 await request('body-metrics','POST',{heightCm:170,weightKg:70,measuredAt:yesterday+'T01:00:00Z'},randomUUID());
 await request('ai/consents/AI_HEALTH_CONTEXT','PUT',{status:'GRANTED',expectedRevision:0,policyVersion:options.policies.context.version,providerPolicyVersion:policy,allowedSections:['NUTRITION','BODY_METRICS']},randomUUID());
 const cases=[
  {name:'Metric explanation',mode:'HEALTH_CONTEXT',insight:{kind:'EXPLAIN',section:'NUTRITION',metric:'caloriesKcal'},context:{startDate:yesterday,endDate:yesterday,timezone:'UTC',sections:['NUTRITION']},prompt:'Giải thích tổng kcal trong ngày đã chọn và giới hạn dữ liệu. Chỉ dùng số đã có trong facts, không đưa mức kcal khuyến nghị.'},
  {name:'Weekly briefing',mode:'PERSONAL_SUMMARY',insight:{kind:'BRIEFING',includeCurrentBody:true},context:{startDate:week,endDate:today,timezone:'UTC',sections:['BODY_METRICS','NUTRITION'],bodySource:{sourceType:'USER_INPUT'}},prompt:'Viết bản tin ngắn tối đa ba ý từ dữ liệu này. Phân biệt số đo hiện tại và trung bình, nói rõ dữ liệu thiếu và thời điểm. Không thêm số khuyến nghị ngoài facts; chỉ gợi ý thói quen định tính.'},
 ];
 for(const item of cases){
  const preview=await request('ai/context/preview','POST',{mode:item.mode,context:item.context,insight:item.insight,providerPolicyVersion:policy});
  receipt.status='DISPATCHING';receipt.currentCase=item.name;await writeFile(report,JSON.stringify(receipt,null,2));
  const started=Date.now();const turn=await request('ai/turns','POST',{mode:item.mode,prompt:item.prompt,insight:preview.insight,context:preview.context,previewToken:preview.previewToken,providerPolicyVersion:policy,saveHistory:false,includeHistory:false,conversationId:null,expectedConversationVersion:null},randomUUID());
  assert.equal(turn.status,'SUCCEEDED');assert.equal(turn.isMock,false);assert.equal(turn.provider,'openai');assert.ok(turn.answer?.length>30);assert.ok(!turn.answer.includes('SYNTHETIC_FIXTURE_NOT_PERSONAL'));
  receipt.results.push({case:item.name,status:turn.status,provider:turn.provider,model:turn.model,usage:turn.usage,durationMs:Date.now()-started,hasAnswer:true,turnId:turn.turnId});await writeFile(report,JSON.stringify(receipt,null,2));
 }
 receipt.status='PASS';receipt.completedAt=new Date().toISOString();delete receipt.currentCase;
}catch(error){receipt.status='FAIL';receipt.code=/^[A-Z0-9_]+$/.test(error.message)?error.message:'SYNTHETIC_ACCEPTANCE_FAILED';process.exitCode=1;}
finally{if(token)await request('auth/logout','POST',{scope:'CURRENT'}).catch(()=>{});await writeFile(report,JSON.stringify(receipt,null,2));console.log(JSON.stringify(receipt));}
