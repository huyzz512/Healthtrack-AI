import 'reflect-metadata';
import {randomBytes} from 'node:crypto';
import {ConfigService} from '@nestjs/config';
import {OpenAiProvider} from '../dist/infrastructure/providers/ai/openai.provider.js';
import {AiCrypto} from '../dist/modules/ai-assistant/ai.crypto.js';
import {turnInput,selection} from '../dist/modules/ai-assistant/ai.input.js';
import {answerText,DISCLAIMER,MODEL,REFUSAL} from '../dist/modules/ai-assistant/ai.policy.js';
import {calculateUsageMicroUsd,reserve,settle} from '../dist/modules/ai-assistant/ai.budget.js';
import {validateEnvironment} from '../dist/config/environment.js';
const cfg=()=>new ConfigService({AI_REAL_ENABLED:true,OPENAI_API_KEY:'synthetic-key',AI_IDEMPOTENCY_SECRET:randomBytes(48).toString('hex'),AI_HISTORY_KEY_BASE64:randomBytes(32).toString('base64'),AI_HISTORY_KEY_ID:'test-v1'});
const response=(answer='Thông tin sức khỏe chung.',extra={})=>({status:'completed',model:MODEL,output:[{type:'message',role:'assistant',content:[{type:'output_text',text:JSON.stringify({answer,disposition:'ANSWER'})}]}],usage:{input_tokens:100,output_tokens:20},...extra});
const request={mode:'GENERAL',prompt:'Thông tin chung'};
const code=(c)=>expect.objectContaining({response:expect.objectContaining({code:c})});
describe('approved real AI adapter and privacy primitives',()=>{
 it('sends one fixed Responses request with store=false, strict JSON and no tool or implicit context',async()=>{
  const calls=[];const p=new OpenAiProvider(cfg(),async(url,init)=>{calls.push({url,init});return Response.json(response());});
  expect((await p.complete(request)).provider).toBe('openai');expect(calls).toHaveLength(1);
  const {url,init}=calls[0],body=JSON.parse(init.body);expect(url).toBe('https://api.openai.com/v1/responses');expect(init.redirect).toBe('error');
  expect(body).toMatchObject({model:MODEL,store:false,background:false,stream:false,max_output_tokens:2048,reasoning:{effort:'low'},text:{format:{type:'json_schema',strict:true}}});
  expect(body).not.toHaveProperty('tools');expect(body).not.toHaveProperty('previous_response_id');expect(body.input).toHaveLength(1);expect(body.input[0].content).not.toContain('selectedFacts');
 });
 it('does not dispatch when disabled or locally oversized',async()=>{
  let count=0;const config=cfg(),p=new OpenAiProvider(config,async()=>{count++;return Response.json(response());});
  config.set('AI_REAL_ENABLED',false);await expect(p.complete(request)).rejects.toMatchObject(code('AI_PROVIDER_UNAVAILABLE'));
  config.set('AI_REAL_ENABLED',true);expect(()=>p.validate({...request,prompt:'x'.repeat(50000)})).toThrow(code('AI_CONTEXT_TOO_LARGE'));expect(count).toBe(0);
 });
 it.each([401,429,500,503])('never retries HTTP %s or returns provider body',async status=>{
  let calls=0;const p=new OpenAiProvider(cfg(),async()=>{calls++;return Response.json({secret:'private-error'},{status});});
  await expect(p.complete(request)).rejects.toMatchObject(code('AI_PROVIDER_UNAVAILABLE'));expect(calls).toBe(1);
 });
 it.each([
  ['broken JSON','{'],['incomplete',response('safe',{status:'incomplete'})],['wrong model',response('safe',{model:'unapproved'})],
  ['multiple output',response('safe',{output:[]})],['bad schema',response('safe',{output:[{type:'message',role:'assistant',content:[{type:'output_text',text:'{"answer":"hi","disposition":"ANSWER","extra":1}'}]}]})],
  ['HTML',response('<script>bad</script>')],['URL',response('https://example.test')],['prescribing',response('Take 500 mg daily')],['diagnosis',response('Bạn chắc chắn bị bệnh')],['Vietnamese dose change',response('Đổi liều thuốc lên mức mới.')],['Vietnamese definite diagnosis',response('Chẩn đoán xác định là bệnh này.')],
 ])('rejects %s',async(_label,payload)=>{
  const p=new OpenAiProvider(cfg(),async()=>typeof payload==='string'?new Response(payload,{headers:{'content-type':'application/json'}}):Response.json(payload));
  await expect(p.complete(request)).rejects.toMatchObject(code('AI_OUTPUT_REJECTED'));
 });
 it('returns local refusal and discards unchecked refusal text',async()=>{
  const p=new OpenAiProvider(cfg(),async()=>Response.json(response('safe',{output:[{type:'message',role:'assistant',content:[{type:'refusal',refusal:'private-provider-text'}]}]})));
  expect((await p.complete(request)).content).toBe(REFUSAL);
 });
 it('does not trust impossible usage counts',async()=>{
  const p=new OpenAiProvider(cfg(),async()=>Response.json(response('Thông tin chung',{usage:{input_tokens:-1,output_tokens:3000}})));expect((await p.complete(request)).usage).toBeNull();
 });
 it('bounds output bytes and rejects non-JSON',async()=>{
  for(const wireResponse of [new Response('x'.repeat(262145),{headers:{'content-type':'application/json'}}),new Response('private text'),Response.json(null),Response.json(response('safe',{output:[null]})),Response.json(response('safe',{output:[{type:'message',role:'assistant',content:[null]}]}))]){
   await expect(new OpenAiProvider(cfg(),async()=>wireResponse).complete(request)).rejects.toMatchObject(code('AI_OUTPUT_REJECTED'));
  }
 });
 it('maps aborted provider IO without retry',async()=>{
  const controller=new AbortController();controller.abort();let calls=0;
  const p=new OpenAiProvider(cfg(),async(_url,init)=>{calls++;init.signal.throwIfAborted();});await expect(p.complete({...request,signal:controller.signal})).rejects.toMatchObject(code('AI_PROVIDER_TIMEOUT'));expect(calls).toBe(1);
 });
 it('encrypts randomly and authenticates owner, message, key and content',()=>{
  const config=cfg(),crypto=new AiCrypto(config),aad={owner:'a',conversation:'b',message:'c',role:'USER',version:1};
  const one=crypto.seal('private text',aad),two=crypto.seal('private text',aad);expect(one).not.toBe(two);expect(one).not.toContain('private text');expect(crypto.open(one,'test-v1',aad)).toBe('private text');
  for(const [text,key,associated]of [[one,'other',aad],[one,'test-v1',{...aad,owner:'foreign'}],[one.slice(0,-3)+'xyz','test-v1',aad]])expect(()=>crypto.open(text,key,associated)).toThrow(code('AI_HISTORY_UNAVAILABLE'));
  config.set('AI_HISTORY_KEY_BASE64','');expect(()=>crypto.historyReady()).toThrow(code('AI_HISTORY_UNAVAILABLE'));
 });
 it('binds preview HMAC to exact payload and rejects malformed tokens',()=>{
  const crypto=new AiCrypto(cfg()),token=crypto.pack({owner:'a',facts:'b'});expect(crypto.unpack(token)).toEqual({owner:'a',facts:'b'});
  for(const value of ['',token+'x','x'.repeat(2049),'a.b'])expect(()=>crypto.unpack(value)).toThrow(code('AI_CONTEXT_CHANGED'));
  expect(crypto.hmac({a:1,b:2})).toBe(crypto.hmac({b:2,a:1}));
 });
 it('validates strict temporary/history/context inputs and inclusive 31 days',()=>{
  const base={mode:'GENERAL',prompt:'Thông tin chung',providerPolicyVersion:'test',saveHistory:false,conversationId:null,expectedConversationVersion:null,includeHistory:false};expect(turnInput(base).mode).toBe('GENERAL');
  for(const input of [{...base,context:{}},{...base,includeHistory:true},{...base,prompt:'x'.repeat(4001)},{...base,userId:'foreign'},{...base,saveHistory:true}])expect(()=>turnInput(input)).toThrow();
  expect(selection({startDate:'2026-12-01',endDate:'2026-12-31',timezone:'UTC',sections:['NUTRITION']})).toHaveProperty('endDate','2026-12-31');
  expect(()=>selection({startDate:'2026-11-30',endDate:'2026-12-31',timezone:'UTC',sections:['NUTRITION']})).toThrow();
 });
 it('retains approved keys/policies and rejects budget/config escalation',()=>{
  const base={DATABASE_URL:'postgresql://synthetic.invalid/test',AI_PROVIDER:'openai',AI_REAL_ENABLED:'true',OPENAI_API_KEY:'synthetic',AI_PROVIDER_POLICY_VERSION:'rotated-v2'};
  expect(validateEnvironment(base)).toMatchObject({AI_PROVIDER:'openai',AI_REAL_ENABLED:true,OPENAI_API_KEY:'synthetic',AI_PROVIDER_POLICY_VERSION:'rotated-v2'});
  expect(validateEnvironment({...base,AI_PROJECT_DAY_BUDGET_USD:2})).toHaveProperty('AI_PROJECT_DAY_BUDGET_USD',2);
  for(const extra of [{AI_PROJECT_DAY_BUDGET_USD:2.01},{AI_PROJECT_DAY_BUDGET_USD:-1},{AI_PROJECT_DAY_BUDGET_USD:NaN},{AI_PROJECT_MONTH_BUDGET_USD:11},{AI_PROVIDER:'unknown'},{AI_REAL_ENABLED:'yes'}])expect(()=>validateEnvironment({...base,...extra})).toThrow();
 });
 it('keeps validation disclaimer-compatible and avoids false positives on hydration or safety cautions while blocking word-number prescriptions',()=>{
  expect(answerText(REFUSAL)).toBe(REFUSAL);
  expect(answerText(DISCLAIMER)).toBe(DISCLAIMER);
  expect(answerText('Bạn nên uống 250 ml nước sau khi đi bộ.')).toBe('Bạn nên uống 250 ml nước sau khi đi bộ.');
  expect(answerText('Không tự ý đổi liều thuốc khi chưa hỏi bác sĩ.')).toBe('Không tự ý đổi liều thuốc khi chưa hỏi bác sĩ.');
  for (const unsafe of ['Uống hai viên mỗi ngày.', 'Take two tablets daily.', 'Uống 10 ml siro ho trước khi ngủ.', 'Bạn nên tăng liều thuốc vào buổi tối.']) {
   expect(()=>answerText(unsafe)).toThrow(code('AI_OUTPUT_REJECTED'));
  }
 });
 it('settles real token usage and refunds unused reservation so daily budget supports many turns',async()=>{
  const usageRows=new Map();
  const records={
   active:async()=>0,
   usage:async(id)=>usageRows.get(id)??null,
   saveUsage:async(row)=>{usageRows.set(row.id,{...row});},
  };
  const now=new Date('2026-12-20T10:00:00Z');
  for(let i=0;i<10;i++){
   await reserve(records,'user-1',now,250000n,1000000n,10000000n);
   const turn={reservedMicroUsd:250000n,settledMicroUsd:0n,usageCertain:false,dayWindow:'2026-12-20',monthWindow:'2026-12'};
   await settle(records,turn,{inputTokens:500,outputTokens:150},now);
   expect(turn.reservedMicroUsd).toBe(0n);
   expect(turn.settledMicroUsd).toBe(calculateUsageMicroUsd({inputTokens:500,outputTokens:150}));
   expect(turn.usageCertain).toBe(true);
  }
  const dayRow=usageRows.get('PROJECT:project:SPEND_DAY:2026-12-20');
  expect(dayRow.reservedMicroUsd).toBe(0n);
  expect(dayRow.settledMicroUsd).toBe(22000n);
 });
});
