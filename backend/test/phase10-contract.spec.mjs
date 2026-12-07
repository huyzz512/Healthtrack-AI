import {readFile} from 'node:fs/promises';
const read=p=>readFile(new URL(p,import.meta.url),'utf8');
const api=JSON.parse(await read('../../docs/api/openapi.json')),f=JSON.parse(await read('./fixtures/phase10-contract.json'));
const props=name=>api.components.schemas[name].properties;
describe('Phase 10 Android handoff contract',()=>{
 it('publishes eight private operations with typed responses and safe errors',()=>{expect(f.operations).toHaveLength(8);for(const [path,verb]of f.operations){const o=api.paths[`/api/v1/${path}`][verb];expect(o.security).toEqual([{bearer:[]}]);for(const status of [400,401,404,409,413,503])expect(o.responses[status].content['application/json'].schema.$ref).toBe('#/components/schemas/ApiErrorEnvelopeDto');}});
 it('requires write keys and uses 204 for delete',()=>{for(const [path,verb]of f.operations.filter(([,v])=>v!=='get'))expect(api.paths[`/api/v1/${path}`][verb].parameters.find(p=>p.name==='Idempotency-Key')).toMatchObject({required:true,in:'header',schema:{type:'string',format:'uuid'}});expect(api.paths['/api/v1/smart-alert-rules/{id}'].delete.responses[204]).toBeDefined();});
 it('matches reviewable DTO fields and hides internal ownership/lease/audit metadata',()=>{for(const [name,fields]of [['AlertRuleDto',f.ruleFields],['SmartAlertDto',f.alertFields],['AlertEvidenceDto',f.evidenceFields]])expect(Object.keys(props(name)).sort()).toEqual([...fields].sort());expect(props('SmartAlertDto').severity.enum).toEqual(['INFO']);expect(props('SmartAlertDto').evidence.nullable).toBe(true);expect(props('AlertEvidenceDto').sourceType.enum).toEqual(['USER_INPUT']);});
 it('keeps clinical classification and enabling out of rule creation',()=>{const p=props('AlertRuleCreateDto');expect(p.enabled).toBeUndefined();expect(p.severity).toBeUndefined();expect(p.policyVersion.enum).toEqual([f.policyVersion]);expect(p.lower.nullable).toBe(true);expect(p.upper.nullable).toBe(true);});
});
