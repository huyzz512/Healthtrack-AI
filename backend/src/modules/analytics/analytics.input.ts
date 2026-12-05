import { HttpException } from '@nestjs/common';
import { calendar, invalid, member, object, resourceError, uuid } from '../../common/validation/health-input.js';
import { dayStart, shift, source, zone, instant, nsNow } from '../activity/activity.input.js';
import type { SourcePolicy } from '../activity/activity.input.js';
import { localDayExists } from '../../common/time/local-day.js';
export const SECTIONS = ['BODY_METRICS','VITAL_SIGNS','ACTIVITY','NUTRITION','MOOD','GOALS','SLEEP'] as const;
export type Section = typeof SECTIONS[number];
export interface AnalyticsQuery {
  startDate: string; endDate: string; timezone: string; sections: Section[];
  bodySource?: SourcePolicy; vitalsSource?: SourcePolicy; activitySource?: SourcePolicy; sleepSource?: SourcePolicy; goalIds?: string[];
}
export interface DayWindow { date: string; from: bigint; to: bigint; observedTo: bigint | null }
export const failure = (code: string): never => { throw resourceError(422,code); };
export function queryInput(input: unknown, report = false): AnalyticsQuery {
  const raw=object(input,['startDate','endDate','timezone','sections','bodySource','vitalsSource','activitySource','sleepSource','goalIds',...(report?['includeAiSummary']:[])]);
  if(report && raw.includeAiSummary!==false) { if(raw.includeAiSummary===true)return failure('REPORT_AI_SUMMARY_UNAVAILABLE'); return invalid(); }
  if(typeof raw.startDate!=='string'||typeof raw.endDate!=='string'||typeof raw.timezone!=='string')return invalid();
  let startDate:string|null,endDate:string|null;
  try{startDate=calendar(raw.startDate);endDate=calendar(raw.endDate);}catch{return failure('ANALYTICS_RANGE_INVALID');}
  if(!startDate||!endDate||startDate>endDate||(Date.parse(endDate)-Date.parse(startDate))/86400000>=366)return failure('ANALYTICS_RANGE_INVALID');
  let timezone: string;
  try { timezone=zone(raw.timezone); } catch { return failure('ANALYTICS_RANGE_INVALID'); }
  if(!Array.isArray(raw.sections)||!raw.sections.length||raw.sections.length>7)return invalid();
  const selected=raw.sections.map(v=>member(v,SECTIONS));if(new Set(selected).size!==selected.length)return invalid();
  const q:AnalyticsQuery={startDate,endDate,timezone,sections:SECTIONS.filter(s=>selected.includes(s))};
  for(const [section,key]of [['BODY_METRICS','bodySource'],['VITAL_SIGNS','vitalsSource'],['ACTIVITY','activitySource'],['SLEEP','sleepSource']] as const){
    if(q.sections.includes(section)){q[key]=source(raw[key]);if(section==='SLEEP'&&q[key]!.sourceType!=='HEALTH_CONNECT')return failure('ANALYTICS_SOURCE_UNAVAILABLE');}
    else if(Object.hasOwn(raw,key))return invalid();
  }
  if(q.sections.includes('GOALS')){if(!Array.isArray(raw.goalIds)||!raw.goalIds.length||raw.goalIds.length>10)return invalid();q.goalIds=raw.goalIds.map(uuid).sort();if(new Set(q.goalIds).size!==q.goalIds.length)return invalid();}
  else if(Object.hasOwn(raw,'goalIds'))return invalid();
  windows(q,new Date(0)); // Validate even future/skipped dates before database reads.
  return q;
}
export function windows(q:AnalyticsQuery,now:Date):DayWindow[]{
  try{
    const result:DayWindow[]=[];let day=q.startDate;const cut=nsNow(now);
    for(;;){const from=dayStart(day,q.timezone),next=shift(day,1);let boundary=next;
      while(!localDayExists(boundary,q.timezone))boundary=shift(boundary,1);
      const to=dayStart(boundary,q.timezone);
      result.push({date:day,from,to,observedTo:cut<=from?null:cut<to?cut:to});if(day===q.endDate)return result;day=next;}
  }catch(e){if(e instanceof HttpException)return failure('ANALYTICS_RANGE_INVALID');throw e;}
}
export function wireWindow(day:DayWindow){return {date:day.date,from:instant(day.from),to:instant(day.to),observedTo:day.observedTo===null?null:instant(day.observedTo)};}
