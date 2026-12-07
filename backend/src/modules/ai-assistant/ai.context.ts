import {Inject,Injectable} from '@nestjs/common';
import type {Principal} from '../auth/auth.crypto.js';
import {AnalyticsApplicationService} from '../analytics/analytics.service.js';
import type {AnalyticsQuery} from '../analytics/analytics.input.js';
import {AiCrypto} from './ai.crypto.js';
import {AiClock} from './ai.port.js';
import {fail} from './ai.policy.js';
@Injectable()
export class AiContext {
 constructor(@Inject(AnalyticsApplicationService) private readonly analytics:AnalyticsApplicationService,@Inject(AiCrypto) private readonly crypto:AiCrypto,@Inject(AiClock) private readonly clock:AiClock){}
 async prepare(principal:Principal,scope:object,query:AnalyticsQuery){
  const data=await this.analytics.queryIn(principal,scope,query,this.clock.now());
  if(data.sections.some(section=>section.errorCode))return fail(422,'AI_CONTEXT_UNAVAILABLE');
  if(!data.sections.some(section=>section.observationCount>0))return fail(422,'AI_NO_CONTEXT_DATA');
  const bucket=(b:typeof data.sections[number]['series'][number]['summary'])=>({date:b.date,state:b.state,value:b.value,exactValue:b.exactValue,min:b.min,max:b.max,latest:b.latest,latestAt:b.latestAt,counts:b.counts,latestMood:b.latestMood,observationCount:b.observationCount,excludedCount:b.excludedCount});
  const facts={startDate:query.startDate,endDate:query.endDate,timezone:query.timezone,sections:data.sections.map((section,i)=>({section:section.section,state:section.state,
   series:section.series.map(series=>({sourceRef:`source-${i+1}`,sourceType:series.source.sourceType,metric:series.metric,unit:series.unit,aggregation:series.aggregation,state:series.state,summary:bucket(series.summary),days:series.buckets.map(bucket)})),
   goals:section.goalPeriods.map((g,j)=>({sourceRef:`goal-${j+1}`,sourceType:g.source?.sourceType??null,date:g.date,period:g.period,timezone:g.timezone,unit:g.unit,targetValue:g.targetValue,actualValue:g.actualValue,exactValue:g.exactValue,state:g.state,completionPercent:g.completionPercent}))}))};
  if(Buffer.byteLength(JSON.stringify(facts))>40*1024)return fail(422,'AI_CONTEXT_TOO_LARGE');
  return {facts,asOf:data.asOf,coverage:data.sections.map(section=>({section:section.section,state:section.state})),factDigest:this.crypto.hmac({query,facts})};
 }
}
