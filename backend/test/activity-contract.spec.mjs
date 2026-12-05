import { readFile } from 'node:fs/promises';
const f=JSON.parse(await readFile(new URL('./fixtures/activity-contract.json',import.meta.url),'utf8'));
const api=JSON.parse(await readFile(new URL('../../docs/api/openapi.json',import.meta.url),'utf8'));
const ccr=await readFile(new URL('../../docs/governance/contract-changes/CCR-009-activity-goals.md',import.meta.url),'utf8');
const integration=await readFile(new URL('../../docs/api/integration-contract.md',import.meta.url),'utf8');
const schemas=api.components.schemas;
function properties(name){const s=schemas[name];return {...Object.assign({},...(s.allOf??[]).map(x=>x.$ref?properties(x.$ref.split('/').at(-1)):x.properties??{})),...s.properties};}
const groups=[['workouts',['get','post']],['workouts/{id}',['get','patch','delete']],['activity/history',['get']],['activity/summary',['get']],['activity/sources',['get']],['activity-goals',['get','post']],['activity-goals/{id}',['get','patch']],['activity-goals/{id}/progress',['get']],['activity-goals/{id}/revisions',['get']],['exercise-recommendations',['get','post']],['exercise-recommendations/{id}',['get','patch']]];
describe('approved Activity & Goals wire contract and synthetic Android fixtures',()=>{
 it('publishes eighteen authenticated operations with private error envelopes and existing health-sync/manual routes',()=>{
  let count=0;for(const [path,methods]of groups)for(const method of methods){const op=api.paths[`/api/v1/${path}`][method];expect(op.security).toEqual([{bearer:[]}]);for(const status of [400,401,403,404,409,410,413,422,503])expect(op.responses[status].content['application/json'].schema.$ref).toBe('#/components/schemas/ApiErrorEnvelopeDto');count++;}expect(count).toBe(18);for(const path of ['health','auth/login','medical-records','body-metrics','vital-signs','health-sync/connections','food-entries','mood-entries'])expect(api.paths[`/api/v1/${path}`]).toBeDefined();
 });
 it('matches fixture response field sets and excludes private retry/owner/persistence metadata',()=>{
  for(const [name,data]of [['WorkoutDto',f.workout.data],['GoalDto',f.goal.data],['GoalProgressDto',f.progress.data],['SuggestionDto',f.suggestion.data]]){expect(Object.keys(properties(name)).sort()).toEqual(Object.keys(data).sort());for(const key of ['userId','idempotencyKey','creationDigest','contractVersion','deletedAt'])expect(properties(name)[key]).toBeUndefined();}
 });
 it('defines units, goal types, manual timing and explicit single-source policy',()=>{
  expect(properties('GoalCreateDto').type.enum).toEqual(f.goalTypes);expect(properties('GoalCreateDto').unit.enum).toEqual(['STEPS','MINUTES','SESSIONS','METERS','KCAL']);expect(properties('GoalCreateDto').source.oneOf).toHaveLength(2);expect(properties('GoalDto').source.nullable).toBe(true);
  expect(properties('WorkoutCreateDto').durationSeconds).toMatchObject({minimum:1,maximum:604800});expect(properties('WorkoutCreateDto').caloriesBurnedKcal.description).toContain('Total exercise kcal');expect(properties('WorkoutCreateDto').startedAt.description).toContain('0–3');expect(properties('ActivityHistoryQueryDto').from.pattern).toContain('{1,9}');expect(properties('GoalProgressDto').actualValue.nullable).toBe(true);expect(properties('GoalProgressDto').exactValue.nullable).toBe(true);
 });
 it('requires retry UUIDs and expectedVersion while keeping imported detail/history read-only',()=>{
  for(const path of ['workouts','activity-goals','exercise-recommendations'])expect(api.paths[`/api/v1/${path}`].post.parameters.find(p=>p.name==='Idempotency-Key')).toMatchObject({in:'header',required:true,schema:{format:'uuid'}});
  for(const name of ['WorkoutPatchDto','GoalPatchDto','SuggestionPatchDto','ActivityVersionDto'])expect(properties(name).expectedVersion).toMatchObject({minimum:1,maximum:2147483646});
  for(const field of ['sourceType','sourceApp','userId','endedAt'])expect(properties('WorkoutCreateDto')[field]).toBeUndefined();expect(properties('GoalPatchDto').source).toBeUndefined();expect(properties('SuggestionPatchDto').status.enum).toEqual(['ACCEPTED','DISMISSED']);expect(api.paths['/api/v1/workouts/{id}'].delete.responses[204]).toBeDefined();
 });
 it('declares mock/legacy/missing states, exact rational quantities and known coverage fields',()=>{
  expect(properties('SuggestionDto').mode.enum).toEqual(['MOCK','LEGACY_UNKNOWN']);expect(f.suggestion.data.isMock).toBe(true);expect(properties('GoalProgressDto').state.enum).toEqual(['AVAILABLE','NO_DATA','PARTIAL','CONFLICTED','SOURCE_UNAVAILABLE','OUTSIDE_RANGE','LEGACY_UNSUPPORTED']);expect(properties('ExactQuantityDto').denominator.pattern).toBe('^[1-9][0-9]*$');expect(properties('ActivityMetricsDto').steps.$ref).toContain('ActivityQuantityDto');
 });
 it('records approval, proposed errors now registered and pending joint acceptance without provider claims',()=>{
  expect(ccr).toContain('Backend approval: **APPROVED**');expect(ccr).toContain('Android approval: **APPROVED**');expect(ccr).toContain('Cả hai đã duyệt, gồm migration local');for(const code of f.newErrors)expect(integration).toContain(code);expect(api.info.description).toContain('CCR-009, DB-ACT-001 and ADR-010 approved');expect(api.info.description).toContain('joint acceptance pending');
 });
});
