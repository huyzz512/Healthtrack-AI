import {readFile} from 'node:fs/promises';
const read=async path=>readFile(new URL(path,import.meta.url),'utf8');
const api=JSON.parse(await read('../../docs/api/openapi.json')),f=JSON.parse(await read('./fixtures/phase8-contract.json'));
const integration=await read('../../docs/api/integration-contract.md'),ccr=await read('../../docs/governance/contract-changes/CCR-010-analytics-reports.md');
const schemas=api.components.schemas;
function properties(name){const s=schemas[name];return {...Object.assign({},...(s.allOf??[]).map(x=>x.$ref?properties(x.$ref.split('/').at(-1)):x.properties??{})),...s.properties};}
const operations=[['dashboard','get'],['analytics/options','get'],['analytics/query','post'],['reports','post'],['reports','get'],['reports/{id}','get'],['reports/{id}/retry','post'],['reports/{id}/content','get']];
describe('approved Phase 8 wire contract and Android fixtures',()=>{
 it('publishes eight authenticated operations with JSON errors even when success is a PDF',()=>{
  expect(operations).toHaveLength(8);for(const [path,method]of operations){const op=api.paths[`/api/v1/${path}`][method];expect(op.security).toEqual([{bearer:[]}]);for(const status of [400,401,403,404,409,413,422,429,503])expect(op.responses[status].content['application/json'].schema.$ref).toBe('#/components/schemas/ApiErrorEnvelopeDto');expect(op.responses[429].headers['Retry-After'].schema.minimum).toBe(1);}
  expect(api.paths['/api/v1/reports/{id}/content'].get.responses[200].content['application/pdf'].schema).toEqual({type:'string',format:'binary'});
 });
 it('requires idempotency on report mutations only, with explicit CAS retry',()=>{
  for(const path of ['reports','reports/{id}/retry']){const op=api.paths[`/api/v1/${path}`].post;expect(op.responses[202]).toBeDefined();expect(op.parameters.find(p=>p.name==='Idempotency-Key')).toMatchObject({required:true,in:'header',schema:{type:'string',format:'uuid'}});}
  expect(api.paths['/api/v1/analytics/query'].post.responses[200]).toBeDefined();expect(api.paths['/api/v1/analytics/query'].post.parameters??[]).not.toContainEqual(expect.objectContaining({name:'Idempotency-Key'}));expect(properties('ReportRetryDto').expectedVersion).toMatchObject({minimum:1,maximum:2147483646});
 });
 it('matches report fixture fields and hides owner, session, storage keys and receipts',()=>{
  expect(Object.keys(properties('ReportDto')).sort()).toEqual(Object.keys(f.report.data).sort());for(const field of ['userId','storageKey','request','requestedFamilyId','authorizedUntil','contractVersion','creationDigest','idempotencyKey','leaseToken'])expect(properties('ReportDto')[field]).toBeUndefined();expect(properties('ReportDto').query.nullable).toBe(true);expect(properties('ReportDto').dataState.enum).toEqual(['VALID','LEGACY_INCOMPLETE']);expect(properties('ReportCreateDto').includeAiSummary).toMatchObject({type:'boolean',enum:[false]});
 });
 it('defines explicit source, selected sections, null quantities, exact rational and daily limits',()=>{
  const q=properties('AnalyticsQueryDto');expect(q.sections.items.enum).toEqual(f.sections);expect(q.sections).toMatchObject({minItems:1,maxItems:7,uniqueItems:true});expect(q.goalIds).toMatchObject({minItems:1,maxItems:10,uniqueItems:true});expect(q.bodySource.oneOf).toHaveLength(2);expect(q.sleepSource.description).toContain('HEALTH_CONNECT');
  const b=properties('AnalyticsBucketDto');expect(b.state.enum).toEqual(f.states);for(const field of ['value','exactValue','min','max','latest','latestAt','counts','latestMood','observedTo'])expect(b[field].nullable).toBe(true);expect(properties('ExactQuantityDto').denominator.pattern).toBe('^[1-9][0-9]*$');expect(properties('AnalyticsSeriesDto').buckets.maxItems).toBe(366);expect(properties('AnalyticsSectionDto').goalPeriods.maxItems).toBe(3660);
 });
 it('records the approved package, explicit non-AI behavior and shared error registry',()=>{
  expect(ccr).toContain('Backend approval: **APPROVED**');expect(ccr).toContain('Android approval: **APPROVED**');for(const code of f.newErrors)expect(integration).toContain(code);expect(api.info.description).toContain('CCR-010');expect(api.info.description).toContain('joint acceptance pending');for(const flag of ['aiSummary','comparison','medicalAttachments'])expect(properties('AnalyticsCapabilitiesDto')[flag].enum).toEqual([false]);
 });
});
