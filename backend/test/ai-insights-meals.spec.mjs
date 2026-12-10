import 'reflect-metadata';
import { ConfigService } from '@nestjs/config';
import { insightInput, previousPeriod, validateInsightNumbers } from '../dist/modules/ai-assistant/ai.insights.js';
import { AiContext } from '../dist/modules/ai-assistant/ai.context.js';
import { validateMealJpeg, mealPhotoInput, mealDraft, MEAL_PHOTO_POLICY } from '../dist/modules/ai-assistant/ai.meal-photo.js';
import { turnInput,turnDigestInput } from '../dist/modules/ai-assistant/ai.input.js';
import {AiCrypto} from '../dist/modules/ai-assistant/ai.crypto.js';
import { FoodReferenceService } from '../dist/modules/ai-assistant/ai.food-reference.js';
import { OpenAiProvider } from '../dist/infrastructure/providers/ai/openai.provider.js';
import { MODEL } from '../dist/modules/ai-assistant/ai.policy.js';
import {readFileSync} from 'node:fs';

export function jpeg(width=64,height=64){
 const frame=Buffer.from([0xff,0xc0,0,17,8,height>>8,height&255,width>>8,width&255,3,1,0x11,0,2,0x11,0,3,0x11,0]);
 return Buffer.concat([Buffer.from([0xff,0xd8]),frame,Buffer.from([0xff,0xda,0,12,3,1,0,2,0x11,3,0x11,0,63,0,1,2,3,0xff,0xd9])]).toString('base64');
}
const photo=()=>({imageBase64:jpeg(),accepted:true,policyVersion:MEAL_PHOTO_POLICY});
const temporary={mode:'GENERAL',prompt:'Synthetic food',providerPolicyVersion:'provider',saveHistory:false,conversationId:null,expectedConversationVersion:null,includeHistory:false};
const draft={items:[{name:'Cơm trắng',searchTerm:'white rice cooked',grams:150}],note:'Khẩu phần ước tính cần xác nhận.'};
const bucket=(value,state='AVAILABLE')=>({date:null,state,value,exactValue:value===null?null:String(value),min:value,max:value,latest:value,latestAt:'2026-12-01T10:00:00.000Z',counts:null,latestMood:null,observationCount:value===null?0:1,excludedCount:0});
const section=(value,state='AVAILABLE')=>({section:'NUTRITION',state,observationCount:1,errorCode:null,series:[{source:{sourceType:'USER_INPUT'},metric:'caloriesKcal',unit:'kcal',aggregation:'SUM',state,summary:bucket(value,state),buckets:[]}],goalPeriods:[]});
const query={startDate:'2026-12-01',endDate:'2026-12-01',timezone:'UTC',sections:['NUTRITION']};
const auth={reportGrant:()=>({accessExpiresAt:Date.now()+60000}),runReportAuthorized:async(_grant,work)=>work({})};

describe('CCR-016 minimized insights and reviewed meal drafts',()=>{
 it('preserves released no-feature request HMACs while binding new feature choices',()=>{
  const crypto=new AiCrypto(new ConfigService({AI_IDEMPOTENCY_SECRET:'synthetic-independent-secret-32-bytes-long'}));
  const released={...temporary,context:null,previewToken:null,retryOfTurnId:null};
  expect(crypto.hmac(turnDigestInput(turnInput(temporary)))).toBe(crypto.hmac(released));
  const picture=turnDigestInput(turnInput({...temporary,mealPhoto:photo()}));expect(crypto.hmac(picture)).not.toBe(crypto.hmac(released));
 });
 it('keeps shared examples valid for server selection and strict editable draft parsing',()=>{
  const fixture=JSON.parse(readFileSync(new URL('./fixtures/ai-insights-meals.json',import.meta.url),'utf8'));
  expect(insightInput(fixture.explanationSelection)).toEqual(fixture.explanationSelection);
  expect(insightInput(fixture.briefingSelection)).toEqual(fixture.briefingSelection);
  expect(mealDraft(JSON.stringify(fixture.mealDraft))).toEqual(fixture.mealDraft);
  expect(fixture.confirmedPortionExample.caloriesKcal).toBe(fixture.confirmedPortionExample.grams*fixture.foodReference.foods[0].kcalPer100g/100);
 });
 it('validates explicit insight selection and equal previous periods',()=>{
  expect(insightInput({kind:'EXPLAIN',section:'NUTRITION',metric:'caloriesKcal'})).toEqual({kind:'EXPLAIN',section:'NUTRITION',metric:'caloriesKcal'});
  for(const raw of [{kind:'BRIEFING',section:'MOOD'},{kind:'EXPLAIN',metric:'weightKg'},{kind:'other'},{kind:'BRIEFING',includeCurrentBody:'true'},{kind:'EXPLAIN',userId:'foreign'}])expect(()=>insightInput(raw)).toThrow();
  expect(previousPeriod('2026-12-01','2026-12-07')).toEqual({startDate:'2026-11-24',endDate:'2026-11-30'});
 });
 it('computes comparison in code and binds current manual body to digest without mixing means',async()=>{
  let manual=80;const analytics={queryIn:async(_p,_s,q)=>({asOf:'2026-12-08T12:00:00Z',sections:[section(q.startDate==='2026-12-01'?500:400)]})};
  const context=new AiContext(analytics,{hmac:JSON.stringify},{now:()=>new Date('2026-12-08T12:00:00Z')},{currentManual:async()=>({weightKg:manual,heightCm:174,bmi:26.42,sourceType:'USER_INPUT',measuredAt:'2026-12-01T01:00:00Z'})});
  const result=await context.prepare({}, {},query,{kind:'BRIEFING'});
  expect(result.facts.comparison).toMatchObject({state:'AVAILABLE',items:[{current:500,previous:400,delta:100}]});
  expect(result.facts.currentBody).toBeNull(); // No body consent/selection means no body read.
  const bodyQuery={...query,sections:['NUTRITION','BODY_METRICS'],bodySource:{sourceType:'USER_INPUT'}};
  expect((await context.prepare({}, {},bodyQuery,{kind:'BRIEFING'})).facts.currentBody).toBeNull();
  const body=await context.prepare({}, {},bodyQuery,{kind:'BRIEFING',includeCurrentBody:true});expect(body.facts.currentBody.weightKg).toBe(80);
  manual=81;expect((await context.prepare({}, {},bodyQuery,{kind:'BRIEFING',includeCurrentBody:true})).factDigest).not.toBe(body.factDigest);
 });
 it('keeps current-day and partial/missing comparisons unavailable',async()=>{
  let reads=0;const context=new AiContext({queryIn:async()=>{reads++;return {asOf:'2026-12-08T12:00:00Z',sections:[section(null,'PARTIAL')]};}},{hmac:JSON.stringify},{now:()=>new Date('2026-12-08T12:00:00Z')});
  const today=await context.prepare({}, {},{...query,startDate:'2026-12-08',endDate:'2026-12-08'},{kind:'BRIEFING'});
  expect(today.facts.comparison.state).toBe('UNAVAILABLE');expect(reads).toBe(1);
  const historic=await context.prepare({}, {},query,{kind:'BRIEFING'});expect(historic.facts.comparison.items).toEqual([]);
  await expect(context.prepare({}, {},query,{kind:'EXPLAIN',section:'MOOD'})).rejects.toThrow();
  await expect(context.prepare({}, {},query,{kind:'BRIEFING',includeCurrentBody:true})).rejects.toThrow();
 });
 it('compares only the completed subset of a rolling week against an equal preceding period',async()=>{
  const reads=[];const analytics={queryIn:async(_p,_s,q)=>{reads.push(q);return {asOf:'2026-12-08T12:00:00Z',sections:[section(q.endDate==='2026-12-08'?900:q.endDate==='2026-12-07'?600:400)]};}};
  const context=new AiContext(analytics,{hmac:JSON.stringify},{now:()=>new Date('2026-12-08T12:00:00Z')});
  const result=await context.prepare({}, {},{...query,startDate:'2026-12-02',endDate:'2026-12-08'},{kind:'BRIEFING'});
  expect(reads).toHaveLength(3);expect(result.facts.sections[0].series[0].summary.value).toBe(900);
  expect(result.facts.comparison).toMatchObject({currentStartDate:'2026-12-02',currentEndDate:'2026-12-07',startDate:'2026-11-26',endDate:'2026-12-01',days:6,items:[{current:600,previous:400,delta:200}]});
 });
 it('rejects unsupported numbers while preserving factual localized decimals',()=>{
  expect(()=>validateInsightNumbers('Cân nặng 80,25 kg, chiều cao 174 cm.',{weight:80.25,height:174})).not.toThrow();
  expect(()=>validateInsightNumbers('Bạn đã đi 777777 bước.',{steps:1000})).toThrow();
  expect(()=>validateInsightNumbers('Ngày 07/12/2026 có 250 kcal.',{date:'2026-12-07',value:250})).not.toThrow();
  expect(()=>validateInsightNumbers('Giảm -5 kg.',{delta:-5})).not.toThrow();
  expect(()=>validateInsightNumbers('Tăng 5 kg.',{delta:-5})).toThrow();
 });
 it.each(['1.250,5 kcal','1,250.5 kcal','1.250,50 kcal','1,250.50 kcal'])('accepts an exact fact in grouped decimal format: %s',answer=>{
  expect(()=>validateInsightNumbers(answer,{value:1250.5})).not.toThrow();
 });
 it.each(['1.251,5 kcal','1,251.5 kcal','1.25,50 kcal','1,25.50 kcal','1.250,5 kcal; 777777 bước'])('rejects invented or malformed grouped values: %s',answer=>{
  expect(()=>validateInsightNumbers(answer,{value:1250.5})).toThrow();
 });
 it('accepts only signed facts when the typographic minus sign is used',()=>{
  expect(()=>validateInsightNumbers('Thay đổi −5 kg.',{delta:-5})).not.toThrow();
  expect(()=>validateInsightNumbers('Thay đổi −5 kg.',{delta:5})).toThrow();
  expect(()=>validateInsightNumbers('Thay đổi 5 kg.',{delta:-5})).toThrow();
 });
 it.each([
  ['Asia/Ho_Chi_Minh','2026-12-08T16:47:43.000Z','23:47 ngày 08/12/2026'],
  ['Asia/Ho_Chi_Minh','2026-05-30T19:41:00Z','02:41 ngày 31/05/2026'],
  ['Asia/Kathmandu','2026-12-08T09:16:00Z','15:01 ngày 08/12/2026'],
  ['America/New_York','2026-12-08T18:47:00Z','13:47 ngày 08/12/2026'],
 ])('accepts the timestamp in the selected zone %s', (timezone,asOf,answer)=>{
  expect(()=>validateInsightNumbers(answer,{timezone,asOf})).not.toThrow();
  expect(()=>validateInsightNumbers('99:59 ngày 29/09/2025',{timezone,asOf})).toThrow();
 });
 it('does not infer a timezone or round numeric facts to permit unsupported values',()=>{
  expect(()=>validateInsightNumbers('23:47 ngày 08/12/2026',{asOf:'2026-12-08T16:47:43.000Z'})).toThrow();
  expect(()=>validateInsightNumbers('80,3 kg',{weight:80.25})).toThrow();
 });
 it('rejects remote URLs, metadata, oversized/invalid JPEGs and consent bypass',()=>{
  expect(validateMealJpeg(jpeg())).toBe(jpeg());
  const bytes=Buffer.from(jpeg(),'base64');
  const exif=Buffer.concat([bytes.subarray(0,2),Buffer.from([0xff,0xe1,0,4,0,0]),bytes.subarray(2)]).toString('base64');
  const tailExif=Buffer.concat([bytes.subarray(0,-2),Buffer.from([0xff,0xe1,0,4,0,0]),bytes.subarray(-2)]).toString('base64');
  for(const image of [jpeg(513),jpeg(0),'https://private.invalid/image','not-base64',Buffer.alloc(65537).toString('base64'),exif,tailExif,jpeg()+'\n'])expect(()=>validateMealJpeg(image)).toThrow();
  expect(()=>mealPhotoInput({...photo(),accepted:false})).toThrow();expect(()=>mealPhotoInput({...photo(),policyVersion:'stale'})).toThrow();
  for(const body of [{...temporary,mealPhoto:photo(),includeHistory:true},{...temporary,mealPhoto:photo(),insight:{kind:'BRIEFING'}},{...temporary,insight:{kind:'EXPLAIN'}}])expect(()=>turnInput(body)).toThrow();
 });
 it('accepts editable food suggestions but rejects calorie invention and malformed model fields',()=>{
  expect(mealDraft(JSON.stringify(draft))).toEqual(draft);
  expect(mealDraft(JSON.stringify({items:[],note:'Không có món ăn.'})).items).toEqual([]);
  for(const value of ['not json',JSON.stringify({...draft,items:[{...draft.items[0],grams:-1}]}),JSON.stringify({...draft,items:[{...draft.items[0],calories:200}]}),JSON.stringify({...draft,items:[{...draft.items[0],name:'https://unsafe.invalid'}]})])expect(()=>mealDraft(value)).toThrow();
 });
 it('sends bounded inline low-detail image without provider files/history or tools',async()=>{
  let wire;const provider=new OpenAiProvider(new ConfigService({AI_REAL_ENABLED:true,OPENAI_API_KEY:'synthetic'}),async(_url,init)=>{wire=JSON.parse(init.body);return Response.json({status:'completed',model:MODEL,output:[{type:'message',role:'assistant',content:[{type:'output_text',text:JSON.stringify({answer:JSON.stringify(draft),disposition:'ANSWER'})}]}]});});
  const result=await provider.complete({prompt:'Synthetic',mode:'GENERAL',mealPhoto:photo()});expect(mealDraft(result.content)).toEqual(draft);
  expect(wire.input[0].content[1]).toEqual({type:'input_image',image_url:'data:image/jpeg;base64,'+jpeg(),detail:'low'});expect(wire.store).toBe(false);expect(wire).not.toHaveProperty('tools');expect(wire).not.toHaveProperty('previous_response_id');
 });
 it('looks up bounded authoritative kcal per 100g with auth recheck and rate limiting',async()=>{
  let called=0;const service=new FoodReferenceService(auth,new ConfigService(),async(_url,init)=>{called++;expect(JSON.parse(init.body)).toEqual({query:'rice cooked',pageSize:5});return Response.json({foods:[{fdcId:123,description:'Rice, cooked',foodNutrients:[{nutrientId:1008,unitName:'KCAL',value:130}]},{fdcId:124,description:'No energy',foodNutrients:[]}]});});
  const input={query:'rice cooked',accepted:true,policyVersion:MEAL_PHOTO_POLICY};
  expect(await service.search({userId:'test'},input)).toMatchObject({basis:'100 g',foods:[{id:'123',kcalPer100g:130}]});
  for(let i=0;i<5;i++)await service.search({userId:'test'},input);
  await expect(service.search({userId:'test'},input)).rejects.toThrow();expect(called).toBe(6);
  await expect(service.search({userId:'other'},{...input,accepted:false})).rejects.toThrow();expect(called).toBe(6);
 });
});
