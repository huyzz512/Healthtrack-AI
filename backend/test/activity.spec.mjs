import { randomUUID } from 'node:crypto';
import { amount, goalConfig, source, workoutInput, nanos, dayStart, periodStart } from '../dist/modules/activity/activity.input.js';
import { metric, achievement, display } from '../dist/modules/activity/activity.progress.js';
const now=new Date('2026-12-05T12:00:00Z'),from=nanos('2026-12-01T00:00:00Z'),to=nanos('2026-12-02T00:00:00Z');
const goal={type:'WORKOUT_SESSIONS',targetValue:3,unit:'SESSIONS',period:'WEEKLY',timezone:'Asia/Ho_Chi_Minh',startDate:'2026-12-01',endDate:null,source:{sourceType:'USER_INPUT'}};
const row=(start=from,end=from+60_000_000_000n,extra={})=>({id:randomUUID(),start,end,valid:true,steps:20,distance:0.1,kcal:0.2,...extra});
describe('Activity inputs and declared source/time semantics',()=>{
 it.each([goal,{...goal,type:'STEPS',unit:'STEPS'},{...goal,type:'ACTIVE_MINUTES',unit:'MINUTES',targetValue:2.25},{...goal,type:'DISTANCE',unit:'METERS'},{...goal,type:'CALORIES_BURNED',unit:'KCAL'}])('accepts $type without prescribing a target',input=>expect(goalConfig(input).targetValue).toBe(input.targetValue));
 it.each([{...goal,targetValue:0},{...goal,targetValue:1.5},{...goal,unit:'KCAL'},{...goal,timezone:'+07:00'},{...goal,timezone:'EST'},{...goal,startDate:'2026-02-29'},{...goal,endDate:'2026-11-30'},{...goal,source:{sourceType:'USER_INPUT',sourceApp:'x'}},{...goal,type:'DISTANCE',unit:'METERS',source:{sourceType:'HEALTH_CONNECT',connectionId:randomUUID(),sourceApp:'app'}}])('rejects inconsistent goal configuration %#',input=>expect(()=>goalConfig(input)).toThrow());
 it('keeps zero distinct from null, validates storage precision and derives completed interval',()=>{
  const result=workoutInput({activityType:'WALKING',startedAt:'2026-12-01T00:00:00.123Z',durationSeconds:120,steps:0,caloriesBurnedKcal:0,note:'  example  '},now);expect(result.endedAt.toISOString()).toBe('2026-12-01T00:02:00.123Z');expect(result.distanceMeters).toBeNull();expect(result.caloriesBurnedKcal).toBe(0);expect(result.note).toBe('example');
  for(const value of [-1,0.001,'2',NaN,Infinity,10000000000])expect(()=>amount(value)).toThrow();for(const extra of [{durationSeconds:0},{durationSeconds:604801},{startedAt:'2026-12-06T00:00:00Z'},{steps:2147483648},{note:'x'.repeat(1001)}])expect(()=>workoutInput({activityType:'OTHER',startedAt:'2026-12-01T00:00:00Z',durationSeconds:1,...extra},now)).toThrow();
 });
 it('canonicalizes Asia/Saigon and Asia/Ho_Chi_Minh identically for goals and day boundaries',()=>{
  expect(goalConfig({...goal,timezone:'Asia/Saigon'}).timezone).toBe('Asia/Ho_Chi_Minh');
  expect(goalConfig({...goal,timezone:'Asia/Ho_Chi_Minh'}).timezone).toBe('Asia/Ho_Chi_Minh');
  expect(dayStart('2026-12-01','Asia/Saigon')).toBe(dayStart('2026-12-01','Asia/Ho_Chi_Minh'));
 });
 it('uses calendar boundaries on DST short/long days and a midnight gap',()=>{
  expect(dayStart('2026-03-09','America/New_York')-dayStart('2026-03-08','America/New_York')).toBe(23n*3_600_000_000_000n);
  expect(dayStart('2026-11-02','America/New_York')-dayStart('2026-11-01','America/New_York')).toBe(25n*3_600_000_000_000n);
  expect(dayStart('2018-11-04','America/Sao_Paulo')).toBe(nanos('2018-11-04T03:00:00Z'));
  expect(()=>dayStart('2011-12-30','Pacific/Apia')).toThrow();expect(periodStart('2026-12-06','WEEKLY')).toBe('2026-11-30');
 });
 it('preserves representable calendar extremes and rejects unrepresentable future boundaries',()=>{
  expect(dayStart('0001-01-01','UTC')).toBe(nanos('0001-01-01T00:00:00Z'));expect(dayStart('9999-12-30','UTC')).toBe(nanos('9999-12-30T00:00:00Z'));
  expect(()=>goalConfig({...goal,period:'DAILY',timezone:'UTC',startDate:'9999-12-31'})).toThrow();
  expect(()=>source({sourceType:'HEALTH_CONNECT',connectionId:randomUUID(),sourceApp:' app '})).toThrow();
 });
});
describe('exact observed-source progress, incomplete/ambiguous data and display rounding',()=>{
 it('unions overlapping elapsed time instead of adding duplicate duration',()=>{
  const result=metric([row(),row(from+30_000_000_000n,from+90_000_000_000n)],'ACTIVE_MINUTES',from,to);expect(result.value).toBe(1.5);expect(result.state).toBe('AVAILABLE');expect(result.exactValue).toEqual({numerator:'90000000000',denominator:'60000000000'});
 });
 it.each(['WORKOUT_SESSIONS','STEPS','DISTANCE','CALORIES_BURNED'])('marks overlapping %s as conflicted without a number',type=>{
  const r=metric([row(),row(from+1n,from+90_000_000_000n)],type,from,to);expect(r.state).toBe('CONFLICTED');expect(r.value).toBeNull();expect(r.conflictingCount).toBe(2);
 });
 it('distinguishes no observations, observed zero, missing scalar and incomplete coverage',()=>{
  expect(metric([],'STEPS',from,to)).toMatchObject({state:'NO_DATA',value:null});expect(metric([row(from,from+1n,{steps:0})],'STEPS',from,to)).toMatchObject({state:'AVAILABLE',value:0});expect(metric([row(from,from+1n,{steps:null})],'STEPS',from,to)).toMatchObject({state:'PARTIAL',value:null,missingValueCount:1});expect(metric([row()],'STEPS',from,to,false)).toMatchObject({state:'PARTIAL',value:null});
 });
 it('never proportionally splits a scalar interval; elapsed duration can be clipped exactly',()=>{
  const r=row(from-1n,from+1n);expect(metric([r],'STEPS',from,to)).toMatchObject({state:'PARTIAL',crossingBoundaryCount:1,value:null});expect(metric([r],'ACTIVE_MINUTES',from,to).exactValue).toEqual({numerator:'1',denominator:'60000000000'});expect(metric([r],'WORKOUT_SESSIONS',from,to).state).toBe('NO_DATA');
 });
 it('accumulates exact decimal fractions, clamps percentage and preserves overshoot',()=>{
  const r=metric([row(),row(from+60_000_000_000n,from+120_000_000_000n,{distance:0.2})],'DISTANCE',from,to);expect(r.value).toBe(0.3);expect(achievement(r,0.1)).toMatchObject({actualValue:0.3,remainingValue:0,completionPercent:100});expect(display(1005n,1000n)).toBe(1.01);
 });
 it('uses exact time rather than rounded display value for percentage and excludes legacy/incomplete rows',()=>{
  const r=metric([row(from,from+1_000_000_000n)],'ACTIVE_MINUTES',from,to);expect(r.value).toBe(0.02);expect(achievement(r,1).completionPercent).toBe(1.67);
  expect(metric([row(from,from+1n,{valid:false})],'STEPS',from,to)).toMatchObject({state:'PARTIAL',excludedCount:1,value:null});
 });
});
