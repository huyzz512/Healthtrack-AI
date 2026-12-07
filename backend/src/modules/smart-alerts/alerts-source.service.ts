import {Inject,Injectable} from '@nestjs/common';
import {randomUUID} from 'node:crypto';
import {AlertClock,AlertRepository,AlertSourceSink} from './alerts.port.js';
@Injectable()
export class AlertsSourceService extends AlertSourceSink {
 constructor(@Inject(AlertRepository) private readonly repository:AlertRepository,@Inject(AlertClock) private readonly clock:AlertClock){super();}
 async changed(scope:object,owner:string,id:string,version:number,type:'CREATE'|'UPDATE'|'DELETE'){
  const r=this.repository.in(scope),now=this.clock.now();
  if(type!=='CREATE')await r.invalidate(owner,{sourceId:id},type==='DELETE'?'SOURCE_DELETED':'SOURCE_CHANGED',now);
  await r.enqueue({id:randomUUID(),userId:owner,sourceId:id,sourceVersion:version,changeType:type,occurredAt:now,status:'PENDING',attempts:0,leaseToken:null,leaseUntil:null,completedAt:null,errorCode:null});
 }
}
