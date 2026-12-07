import {readFile} from 'node:fs/promises';
const read=async path=>readFile(new URL(path,import.meta.url),'utf8');
const api=JSON.parse(await read('../../docs/api/openapi.json')),f=JSON.parse(await read('./fixtures/phase9-contract.json'));
const integration=await read('../../docs/api/integration-contract.md'),ccr=await read('../../docs/governance/contract-changes/CCR-011-ai-assistant.md');
function properties(name){const s=api.components.schemas[name];return {...Object.assign({},...(s.allOf??[]).map(x=>x.$ref?properties(x.$ref.split('/').at(-1)):x.properties??{})),...s.properties};}
const ops=[['ai/options','get'],['ai/consents','get'],['ai/consents/{type}','put'],['ai/context/preview','post'],['ai/conversations','post'],['ai/conversations','get'],['ai/conversations/{id}','get'],['ai/conversations/{id}/messages','get'],['ai/conversations/{id}','delete'],['ai/turns','post'],['ai/turns/{id}','get']];
describe('Phase 9 approved wire contract and Android fixtures',()=>{
 it('publishes eleven authenticated operations and consistent JSON errors',()=>{
  expect(ops).toHaveLength(11);for(const [path,method]of ops){const op=api.paths[`/api/v1/${path}`][method];expect(op.security).toEqual([{bearer:[]}]);for(const status of [400,401,403,404,409,413,422,429,503,504])expect(op.responses[status].content['application/json'].schema.$ref).toBe('#/components/schemas/ApiErrorEnvelopeDto');expect(op.responses[429].headers['Retry-After'].schema.minimum).toBe(1);}
 });
 it('requires UUID keys on consent, history creation/deletion and turn dispatch',()=>{
  for(const [path,method]of [['ai/consents/{type}','put'],['ai/conversations','post'],['ai/conversations/{id}','delete'],['ai/turns','post']])expect(api.paths[`/api/v1/${path}`][method].parameters.find(p=>p.name==='Idempotency-Key')).toMatchObject({required:true,in:'header',schema:{type:'string',format:'uuid'}});
  expect(api.paths['/api/v1/ai/turns'].post.responses[200]).toBeDefined();expect(api.paths['/api/v1/ai/conversations/{id}'].delete.responses[204]).toBeDefined();
 });
 it('matches fixture DTOs and excludes owner, keys, digests and authorization metadata',()=>{
  for(const [name,fields]of [['AiConversationDto',f.conversationFields],['AiTurnDto',f.turnFields],['AiMessageDto',f.messageFields]]){expect(Object.keys(properties(name)).sort()).toEqual([...fields].sort());for(const hidden of ['userId','requestDigest','requestKey','promptDigest','generationNonce','requestedFamilyId','authorizedUntil','contentKeyId','providerMessageId'])expect(properties(name)[hidden]).toBeUndefined();}
  expect(properties('AiTurnDto').answer.nullable).toBe(true);expect(properties('AiTurnDto').mode.enum).toEqual(f.modes);expect(properties('AiTurnInputDto').prompt.maxLength).toBe(4000);
 });
 it('types policy/capability/facts and limits AI sources without changing Analytics',()=>{
  expect(properties('AiSelectionDto').goalIds.maxItems).toBe(5);expect(properties('AnalyticsQueryDto').goalIds.maxItems).toBe(10);
  expect(properties('AiCapabilitiesDto').medicalDocuments.enum).toEqual([false]);expect(properties('AiCapabilitiesDto').reportSummary.enum).toEqual([false]);expect(properties('AiLimitsDto').maxDays.enum).toEqual([31]);
  const bucket=properties('AiFactBucketDto');expect(bucket.value.nullable).toBe(true);for(const excluded of ['from','to','observedTo','userId'])expect(bucket[excluded]).toBeUndefined();
  expect(properties('AiFactSeriesDto').days.maxItems).toBe(31);expect(properties('AiProviderPolicyDto').reference).toBeDefined();
 });
 it('registers approved errors/disclosures and keeps deferred report AI unavailable',()=>{
  expect(ccr).toContain('Backend approval: **APPROVED**');expect(ccr).toContain('Android approval: **APPROVED**');for(const code of f.newErrors)expect(integration).toContain(code);expect(api.info.description).toContain('CCR-011');expect(properties('ReportCreateDto').includeAiSummary.enum).toEqual([false]);
 });
});
