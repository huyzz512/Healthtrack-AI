import { readFile } from 'node:fs/promises';
const fixture=JSON.parse(await readFile(new URL('./fixtures/phase5-contract.json',import.meta.url),'utf8'));
const api=JSON.parse(await readFile(new URL('../../docs/api/openapi.json',import.meta.url),'utf8'));
const contract=await readFile(new URL('../../docs/governance/contract-changes/CCR-006-nutrition-mood.md',import.meta.url),'utf8');
const schemas=api.components.schemas;
function properties(name){const s=schemas[name];return {...Object.assign({},...(s.allOf??[]).map(x=>x.$ref?properties(x.$ref.split('/').at(-1)):x.properties??{})),...s.properties};}
describe('approved Phase 5 contract and synthetic Android fixtures',()=>{
 it('documents twelve authenticated operations with envelopes and existing errors',()=>{
  let n=0;for(const collection of ['food-entries','mood-entries'])for(const [suffix,methods]of [['',['get','post']],['/{id}',['get','patch','delete']],[collection==='food-entries'?'/summary':'/trends',['get']]])for(const method of methods){const op=api.paths[`/api/v1/${collection}${suffix}`][method];expect(op.security).toEqual([{bearer:[]}]);for(const status of [400,401,403,404,409,410,413,422,503])expect(op.responses[status]).toBeDefined();n++;}expect(n).toBe(12);
  for(const path of ['health','auth/login','medical-records','body-metrics','vital-signs','reminders','water-intakes'])expect(api.paths[`/api/v1/${path}`]).toBeDefined();
 });
 it('matches complete fixture response shapes while excluding private metadata',()=>{
  for(const [schema,data]of [['FoodDto',fixture.food.data],['MoodDto',fixture.mood.data],['FoodSummaryDto',fixture.foodSummary.data],['MoodTrendsDto',fixture.moodTrends.data],['MoodDayDto',fixture.moodTrends.data.days[0]],['MoodCountsDto',fixture.moodTrends.data.days[0].counts],['MealTotalDto',fixture.foodSummary.data.meals[0]]])expect(Object.keys(properties(schema)).sort()).toEqual(Object.keys(data).sort());
  for(const name of ['FoodDto','MoodDto'])for(const key of ['userId','idempotencyKey','creationDigest','deletedAt'])expect(properties(name)[key]).toBeUndefined();
  expect(properties('MoodDayDto').latestMood.nullable).toBe(true);expect(properties('MoodDayDto').latestRecordedAt.nullable).toBe(true);expect(properties('MoodDto').note.nullable).toBe(true);
 });
 it('defines units, total kcal, numeric precision and canonical meal/mood values',()=>{
  const f=properties('FoodCreateDto');expect(f.portionUnit.enum).toEqual(['G','ML','SERVING']);expect(f.mealType.enum).toEqual(['BREAKFAST','LUNCH','DINNER','SNACK']);expect(f.portion.minimum).toBe(0.01);expect(f.caloriesKcal.minimum).toBe(0);expect(f.caloriesKcal.multipleOf).toBe(0.01);expect(f.caloriesKcal.maximum).toBe(99999999.99);expect(f.caloriesKcal.description).toContain('Total kcal');expect(schemas.FoodCreateDto.required.sort()).toEqual(Object.keys(fixture.foodCreate).sort());
  expect(properties('MoodCreateDto').mood.enum).toEqual(['HAPPY','NORMAL','SAD','STRESSED','ANXIOUS']);expect(properties('FoodDto').portionUnit.enum).toBeUndefined();expect(properties('MoodPatchDto').recordedAt).toBeUndefined();expect(properties('MoodCreateDto').note.maxLength).toBe(1000);
 });
 it('declares retry headers, CAS patch/delete bodies and response status codes',()=>{
  for(const collection of ['food-entries','mood-entries']){const root=api.paths[`/api/v1/${collection}`],item=api.paths[`/api/v1/${collection}/{id}`];expect(root.post.parameters.find(p=>p.name==='Idempotency-Key')).toMatchObject({in:'header',required:true,schema:{format:'uuid'}});expect(root.post.responses['201']).toBeDefined();expect(item.delete.responses['204']).toBeDefined();expect(item.delete.requestBody.content['application/json'].schema.$ref).toContain('MeasurementVersionDto');}
  for(const name of ['FoodPatchDto','MoodPatchDto'])expect(properties(name).expectedVersion.maximum).toBe(2147483646);
 });
 it('defines exact query names and required local date/zone inputs',()=>{
  for(const [path,names]of [['food-entries',['page','pageSize','from','to','date','timezone','mealType']],['mood-entries',['page','pageSize','from','to','date','timezone','mood']]])expect(api.paths[`/api/v1/${path}`].get.parameters.map(p=>p.name)).toEqual(names);
  for(const [path,names]of [['food-entries/summary',['date','timezone']],['mood-entries/trends',['startDate','endDate','timezone']]]){const ps=api.paths[`/api/v1/${path}`].get.parameters;expect(ps.map(p=>p.name)).toEqual(names);expect(ps.every(p=>p.required)).toBe(true);}
  expect(properties('MoodTrendsDto').days.maxItems).toBe(31);expect(properties('FoodSummaryDto').meals.minItems).toBe(4);
 });
 it('records dual approval, new errors and empty versus zero behavior without diagnosis',()=>{
  expect(contract).toContain('Backend approval: **APPROVED**');expect(contract).toContain('Android approval: **APPROVED**');for(const code of fixture.newErrors)expect(contract).toContain(code);expect(api.info.description).toContain('CCR-006 and DB-P5-001 approved');expect(api.info.description).toContain('Android review pending');expect(fixture.moodTrends.data.days[0].counts.NORMAL).toBe(0);expect(fixture.moodTrends.data.days[0].latestMood).toBeNull();expect(fixture.emptyList.meta.total).toBe(0);
 });
});
