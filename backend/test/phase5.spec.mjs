import { randomUUID } from 'node:crypto';
import { decimalInput, decimalOutput, hundredths } from '../dist/common/journals/decimal.js';
import { dayWindow, queryInput } from '../dist/common/journals/journal.js';
import { NutritionApplicationService } from '../dist/modules/nutrition/nutrition.service.js';
import { MoodApplicationService } from '../dist/modules/mood/mood.service.js';

const now=new Date('2026-11-30T12:00:00Z'),principal={userId:randomUUID(),familyId:randomUUID()};
const food={foodName:'Synthetic rice',portion:1.5,portionUnit:'SERVING',caloriesKcal:210.25,mealType:'LUNCH',consumedAt:'2026-11-30T05:00:00Z'};
const mood={mood:'HAPPY',note:null,recordedAt:food.consumedAt};
const code=value=>expect.objectContaining({response:expect.objectContaining({code:value,details:null})});
function harness(kind){
 const rows=new Map(),keys=new Map(),auth={readAuthorized:(_,work)=>work({}),runAuthorized:(_,work)=>work({})};
 const repo={
  async find(_,owner,id){return rows.get(id)??null;},async byKey(_,owner,key){return rows.get(keys.get(key))??null;},
  async create(_,owner,values,eventAt,key,creationDigest){const row={id:randomUUID(),values,eventAt,version:1,createdAt:now,updatedAt:now,deletedAt:null,creationDigest};rows.set(row.id,row);keys.set(key,row.id);return row;},
  async update(_,owner,id,version,values,eventAt){const row=rows.get(id);Object.assign(row,{values,...(eventAt?{eventAt}:{}),version:version+1});return row;},
  async remove(_,owner,id,version){Object.assign(rows.get(id),{deletedAt:now,version:version+1});},
  async scan(_,owner,query,visit){for(const row of [...rows.values()].filter(x=>!x.deletedAt).sort((a,b)=>b.eventAt-a.eventAt||b.id.localeCompare(a.id)))visit(row);},
 };
 return {rows,repo,service:new (kind==='food'?NutritionApplicationService:MoodApplicationService)(auth,repo,{now:()=>now})};
}
describe('nutrition exact units and decimal behavior',()=>{
 it('accepts storage bounds and explicit zero kcal, never binary-sums decimals',()=>{
  for(const n of [0,0.01,0.1,0.2,99999999.99])expect(decimalInput(n,false)).toBe(n);
  expect(decimalOutput(hundredths('0.1')+hundredths('0.2'))).toBe(0.3);
  expect(decimalOutput(hundredths('99999999.99')*3n)).toBe(299999999.97);
 });
 it('rejects excess precision, nonnumbers and storage-invalid quantities',()=>{
  for(const n of ['1',null,NaN,Infinity,0.001,1.001])expect(()=>decimalInput(n,false)).toThrow();
  for(const n of [0,-1,100000000])expect(()=>decimalInput(n,true)).toThrow();
 });
 it('rejects unsafe or inexact output instead of rounding cents',()=>{
  for(const n of [-1n,9007199254740992n,9007199254740991n])expect(()=>decimalOutput(n)).toThrow();
  expect(()=>hundredths('NaN')).toThrow();
 });
 it('uses total entered kcal regardless of portion and recalculates after edit/delete',async()=>{
  const {service}=harness('food');const a=await service.create(principal,food,randomUUID());
  await service.create(principal,{...food,portion:2,caloriesKcal:0},randomUUID());
  let summary=await service.summary(principal,{date:'2026-11-30',timezone:'UTC'});expect(summary.totalCaloriesKcal).toBe(210.25);expect(summary.entryCount).toBe(2);expect(summary.meals).toHaveLength(4);
  await service.update(principal,a.id,{expectedVersion:1,portion:3});summary=await service.summary(principal,{date:'2026-11-30',timezone:'UTC'});expect(summary.totalCaloriesKcal).toBe(210.25);
  await service.remove(principal,a.id,{expectedVersion:2});summary=await service.summary(principal,{date:'2026-11-30',timezone:'UTC'});expect(summary.totalCaloriesKcal).toBe(0);expect(summary.entryCount).toBe(1);
 });
 it('validates six required fields, code-point name limit, units and malformed timestamps',async()=>{
  const {service}=harness('food');for(const field of Object.keys(food)){const input={...food};delete input[field];await expect(service.create(principal,input,randomUUID())).rejects.toThrow();}
  const d=await service.create(principal,{...food,foodName:'🙂'.repeat(150)},randomUUID());expect([...d.foodName]).toHaveLength(150);
  for(const patch of [{foodName:' '},{foodName:'🙂'.repeat(151)},{portionUnit:'kg'},{userId:randomUUID()},{consumedAt:'2026-02-29T00:00:00Z'},{consumedAt:'2026-11-30T05:00:00.1234Z'}])await expect(service.create(principal,{...food,...patch},randomUUID())).rejects.toThrow();
 });
 it('reports corrupt legacy kcal instead of inventing an empty day',async()=>{
  const {service,rows}=harness('food');const d=await service.create(principal,food,randomUUID());rows.get(d.id).values.caloriesKcal=-1;
  await expect(service.summary(principal,{date:'2026-11-30',timezone:'UTC'})).rejects.toEqual(code('DATABASE_UNAVAILABLE'));
 });
});
describe('journal retries, time and mood privacy',()=>{
 it.each(['food','mood'])('preserves original digest across %s edits and deletion',async kind=>{
  const {service}=harness(kind),input=kind==='food'?food:mood,key=randomUUID();const d=await service.create(principal,input,key);
  await service.update(principal,d.id,{expectedVersion:1,...(kind==='food'?{foodName:'Changed'}:{note:'Changed'})});
  expect((await service.create(principal,input,key)).version).toBe(2);
  await expect(service.create(principal,{...input,...(kind==='food'?{foodName:'Other'}:{note:'Other'})},key)).rejects.toEqual(code('IDEMPOTENCY_CONFLICT'));
  await expect(service.update(principal,d.id,{expectedVersion:1,...(kind==='food'?{portion:2}:{mood:'SAD'})})).rejects.toEqual(code('VERSION_CONFLICT'));
  await service.remove(principal,d.id,{expectedVersion:2});await service.remove(principal,d.id,{expectedVersion:1});
  await expect(service.create(principal,input,key)).rejects.toEqual(code('RESOURCE_DELETED'));
 });
 it('normalizes blank/omitted notes; explicit null clears and recordedAt is immutable',async()=>{
  const {service}=harness('mood'),key=randomUUID();const d=await service.create(principal,{...mood,note:'  '},key);
  expect((await service.create(principal,mood,key)).id).toBe(d.id);
  await service.update(principal,d.id,{expectedVersion:1,note:' Example '});expect((await service.update(principal,d.id,{expectedVersion:2,mood:'SAD'})).note).toBe('Example');
  expect((await service.update(principal,d.id,{expectedVersion:3,note:null})).note).toBeNull();
  await expect(service.update(principal,d.id,{expectedVersion:4,recordedAt:now.toISOString()})).rejects.toEqual(code('VALIDATION_FAILED'));
 });
 it('rejects unknown mood, invalid notes, missing time and future event time',async()=>{
  const {service}=harness('mood');for(const change of [{mood:'UNKNOWN'},{note:'x'.repeat(1001)},{note:'\0'},{note:'\ud800'},{recordedAt:undefined},{recordedAt:'9999-12-31T23:59:59Z'}])await expect(service.create(principal,{...mood,...change},randomUUID())).rejects.toThrow();
 });
 it('returns descriptive counts and empty days without notes, scores or imputation',async()=>{
  const {service}=harness('mood');await service.create(principal,{...mood,note:'private-marker'},randomUUID());await service.create(principal,{...mood,mood:'ANXIOUS',recordedAt:'2026-11-30T06:00:00Z'},randomUUID());
  const r=await service.trends(principal,{startDate:'2026-11-29',endDate:'2026-11-30',timezone:'UTC'});expect(r.entryCount).toBe(2);expect(r.days[0]).toEqual({date:'2026-11-29',entryCount:0,counts:{HAPPY:0,NORMAL:0,SAD:0,STRESSED:0,ANXIOUS:0},latestMood:null,latestRecordedAt:null});expect(r.days[1].latestMood).toBe('ANXIOUS');expect(JSON.stringify(r)).not.toContain('private-marker');expect(Object.keys(r.days[1])).toEqual(['date','entryCount','counts','latestMood','latestRecordedAt']);
 });
 it('canonicalizes Asia/Saigon and Asia/Ho_Chi_Minh consistently for nutrition and mood summaries',async()=>{
  const {service:foodService}=harness('food');
  await foodService.create(principal,{...food,consumedAt:'2026-11-30T05:00:00Z'},randomUUID());
  const bySaigon=await foodService.summary(principal,{date:'2026-11-30',timezone:'Asia/Saigon'});
  const byHcm=await foodService.summary(principal,{date:'2026-11-30',timezone:'Asia/Ho_Chi_Minh'});
  expect(bySaigon.timezone).toBe('Asia/Ho_Chi_Minh');
  expect(byHcm.timezone).toBe('Asia/Ho_Chi_Minh');
  expect(bySaigon.totalCaloriesKcal).toBe(byHcm.totalCaloriesKcal);
  expect(queryInput({date:'2026-11-30',timezone:'Asia/Saigon'},'mood').timezone).toBe('Asia/Ho_Chi_Minh');
 });
 it('bounds trends to 31 real local dates and rejects skipped days',async()=>{
  const {service}=harness('mood');expect((await service.trends(principal,{startDate:'2026-10-01',endDate:'2026-10-31',timezone:'UTC'})).days).toHaveLength(31);
  for(const input of [{startDate:'2026-10-01',endDate:'2026-11-01',timezone:'UTC'},{startDate:'2026-11-01',endDate:'2026-10-01',timezone:'UTC'},{startDate:'2011-12-29',endDate:'2011-12-31',timezone:'Pacific/Apia'}])await expect(service.trends(principal,input)).rejects.toEqual(code('MOOD_ENTRY_INVALID'));
 });
 it('validates list filter combinations and local-calendar bounds',()=>{
  for(const input of [{date:'2026-11-30'},{timezone:'UTC'},{date:'2026-11-30',timezone:'UTC',from:food.consumedAt},{page:['1','2']},{page:'0'},{from:food.consumedAt,to:food.consumedAt},{timezone:'UTC',date:'2026-02-29'}])expect(()=>queryInput(input,'food')).toThrow();
  expect(queryInput({date:'2026-11-30',timezone:'US/Eastern'},'food').timezone).toBe('America/New_York');expect(dayWindow('0001-01-01').from).toBeNull();
 });
});
