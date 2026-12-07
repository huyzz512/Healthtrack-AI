import {Inject,Injectable} from '@nestjs/common';
import {createHash,randomUUID} from 'node:crypto';
import {AuthApplicationService} from '../auth/auth.service.js';
import type {Principal} from '../auth/auth.crypto.js';
import {AccountUnitOfWork} from '../users/account.port.js';
import {VitalSignsApplicationService} from '../vital-signs/vital-signs.service.js';
import {database,invalid,member,object,resourceError,uuid} from '../../common/validation/health-input.js';
import {expectedVersion} from '../../common/measurements/measurement.js';
import {PageResult} from '../../common/http/private-resource.js';
import {AlertClock,AlertRepository} from './alerts.port.js';
import type {AlertRecords,AlertRow,Change,Evaluation,Rule} from './alerts.port.js';
import {ALERT_METRICS,ALERT_POLICY,ALERT_UNITS,ALERT_WINDOW,alertQuery,boolean,bounds,createRule,matches,policy} from './alerts.policy.js';
const notFound=()=>resourceError(404,'RESOURCE_NOT_FOUND');
const digest=(raw:Record<string,unknown>)=>createHash('sha256').update(JSON.stringify(Object.fromEntries(Object.entries(raw).sort(([a],[b])=>a.localeCompare(b))))).digest('hex');
@Injectable()
export class AlertsApplicationService {
 constructor(@Inject(AuthApplicationService) private readonly auth:AuthApplicationService,@Inject(AlertRepository) private readonly repository:AlertRepository,@Inject(AlertClock) private readonly clock:AlertClock,@Inject(AccountUnitOfWork) private readonly uow:AccountUnitOfWork,@Inject(VitalSignsApplicationService) private readonly vitals:VitalSignsApplicationService){}
 private ruleView(r:Rule){return {id:r.id,metric:r.metric,lower:r.lower,upper:r.upper,enabled:r.enabled,notificationsEnabled:r.notificationsEnabled,policyVersion:r.policyVersion,version:r.version,effectiveAt:r.effectiveAt,createdAt:r.createdAt,updatedAt:r.updatedAt,sourceType:'USER_INPUT',unit:ALERT_UNITS[r.metric]};}
 private alertView(r:AlertRow){return {id:r.id,ruleId:r.ruleId,ruleVersion:r.ruleRevision,severity:r.severity,status:r.status,validity:r.validity,invalidationReason:r.invalidationReason,title:r.title,message:r.message,referenceOnly:true,evidence:r.invalidationReason==='SOURCE_DELETED'?null:r.evidence,triggeredAt:r.triggeredAt,evaluatedAt:r.evaluatedAt,lastObservedAt:r.lastObservedAt,notificationEligibleAt:r.notificationEligibleAt,version:r.version};}
 private async current(r:AlertRecords,owner:string,kind:string,id:string){
  if(kind==='DELETE')return null;
  if(kind==='ALERT'){const row=await r.alert(owner,id);if(!row)throw notFound();return this.alertView(row);}
  const row=await r.rule(owner,id);if(!row||row.deletedAt)throw notFound();return this.ruleView(row);
 }
 private mutation(p:Principal,operation:string,key:unknown,raw:Record<string,unknown>,work:(r:AlertRecords,now:Date)=>Promise<{kind:string;id:string}>){
  const requestKey=uuid(key),hash=digest(raw);
  return database(()=>this.auth.runAuthorized(p,async scope=>{
   const r=this.repository.in(scope),now=this.clock.now();await r.expire(p.userId,now);
   const receipt=await r.receipt(p.userId,operation,requestKey);
   if(receipt){if(receipt.digest!==hash)throw resourceError(409,'IDEMPOTENCY_CONFLICT');const saved=receipt.result as {kind:string;id:string};return this.current(r,p.userId,saved.kind,saved.id);}
   const result=await work(r,now);await r.saveReceipt(p.userId,operation,requestKey,hash,result,now);return this.current(r,p.userId,result.kind,result.id);
  }));
 }
 options(p:Principal){return database(()=>this.auth.readAuthorized(p,async()=>({policyVersion:ALERT_POLICY,metrics:ALERT_METRICS.map(metric=>({metric,unit:ALERT_UNITS[metric],sourceType:'USER_INPUT'})),freshnessSeconds:86400,cooldownSeconds:86400,maxRules:6,defaultEnabled:false,severity:'INFO',referenceOnly:true,disclosure:'Ngưỡng cá nhân do bạn cấu hình, không phải ngưỡng y tế được xác nhận. Cảnh báo chỉ tham khảo; không có cảnh báo không có nghĩa sức khỏe bình thường.'})));}
 rules(p:Principal){return database(()=>this.auth.readAuthorized(p,async scope=>(await this.repository.in(scope).rules(p.userId)).map(r=>this.ruleView(r))));}
 create(p:Principal,input:unknown,key:unknown){const parsed=createRule(input);return this.mutation(p,'RULE_CREATE',key,parsed,async(r,now)=>{
  if((await r.rules(p.userId)).some(v=>v.metric===parsed.metric))throw resourceError(409,'SMART_ALERT_RULE_EXISTS');
  const row:Rule={...parsed,id:randomUUID(),userId:p.userId,enabled:false,version:1,effectiveAt:now,createdAt:now,updatedAt:now,deletedAt:null};
  await r.saveRule(row,true);await r.revision(row);await r.audit(p.userId,row.id,'RULE_CREATE',1,now);return {kind:'RULE',id:row.id};
 });}
 patchRule(p:Principal,rawId:unknown,input:unknown,key:unknown){const id=uuid(rawId),raw=object(input,['expectedVersion','lower','upper','enabled','notificationsEnabled','policyVersion']),version=expectedVersion(raw.expectedVersion);
  const hasBounds=Object.hasOwn(raw,'lower')||Object.hasOwn(raw,'upper');
  if(!hasBounds&&!Object.hasOwn(raw,'enabled')&&!Object.hasOwn(raw,'notificationsEnabled'))return invalid();
  if(Object.hasOwn(raw,'enabled'))boolean(raw.enabled);if(Object.hasOwn(raw,'notificationsEnabled'))boolean(raw.notificationsEnabled);
  return this.mutation(p,`RULE_PATCH:${id}`,key,raw,async(r,now)=>{
   const row=await r.rule(p.userId,id);if(!row||row.deletedAt)throw notFound();if(row.version!==version)throw resourceError(409,'VERSION_CONFLICT');
   if(hasBounds)Object.assign(row,bounds(row.metric,raw.lower,raw.upper));
   if(hasBounds||raw.enabled===true)row.policyVersion=policy(raw.policyVersion);
   else if(raw.policyVersion!==undefined)policy(raw.policyVersion);
   const previousEnabled=row.enabled;
   if(Object.hasOwn(raw,'enabled'))row.enabled=boolean(raw.enabled);
   if(Object.hasOwn(raw,'notificationsEnabled'))row.notificationsEnabled=boolean(raw.notificationsEnabled);
   const changed=hasBounds||previousEnabled!==row.enabled;
   row.version++;row.updatedAt=now;if(changed)row.effectiveAt=now;
   await r.saveRule(row,false);await r.revision(row);
   if(raw.notificationsEnabled===false)await r.suppressNotifications(p.userId,id,now);
   if(changed)await r.invalidate(p.userId,{ruleId:id},row.enabled?'RULE_CHANGED':'RULE_DISABLED',now);
   await r.audit(p.userId,id,'RULE_PATCH',row.version,now);return {kind:'RULE',id};
  });
 }
 removeRule(p:Principal,rawId:unknown,input:unknown,key:unknown){const id=uuid(rawId),raw=object(input,['expectedVersion']),version=expectedVersion(raw.expectedVersion);return this.mutation(p,`RULE_DELETE:${id}`,key,raw,async(r,now)=>{
  const row=await r.rule(p.userId,id);if(!row||row.deletedAt)throw notFound();if(row.version!==version)throw resourceError(409,'VERSION_CONFLICT');
  row.deletedAt=now;row.enabled=false;row.updatedAt=now;row.version++;await r.saveRule(row,false);await r.revision(row);await r.invalidate(p.userId,{ruleId:id},'RULE_DELETED',now);await r.audit(p.userId,id,'RULE_DELETE',row.version,now);return {kind:'DELETE',id};
 });}
 list(p:Principal,input:unknown){const q=alertQuery(input);return database(()=>this.auth.runAuthorized(p,async scope=>{const r=this.repository.in(scope);await r.expire(p.userId,this.clock.now());const found=await r.alerts(p.userId,q);return new PageResult(found.rows.map(row=>this.alertView(row)),{page:q.page,pageSize:q.pageSize,total:found.total});}));}
 get(p:Principal,rawId:unknown){const id=uuid(rawId);return database(()=>this.auth.runAuthorized(p,async scope=>{const r=this.repository.in(scope);await r.expire(p.userId,this.clock.now());return this.current(r,p.userId,'ALERT',id);}));}
 status(p:Principal,rawId:unknown,input:unknown,key:unknown){const id=uuid(rawId),raw=object(input,['expectedVersion','status']),version=expectedVersion(raw.expectedVersion),status=member(raw.status,['ACKNOWLEDGED','DISMISSED']);return this.mutation(p,`ALERT_STATUS:${id}`,key,raw,async(r,now)=>{
  const row=await r.alert(p.userId,id);if(!row)throw notFound();if(row.version!==version||row.status==='DISMISSED'&&status!=='DISMISSED')throw resourceError(409,'VERSION_CONFLICT');
  if(row.status!==status){row.status=status;row.version++;await r.saveAlert(row,false);await r.audit(p.userId,id,status,row.version,now);}return {kind:'ALERT',id};
 });}
 async expireOwner(owner:string){await this.uow.run(`account:${owner}`,async(_a,scope)=>this.repository.in(scope).expire(owner,this.clock.now()));}
 async evaluate(claim:Change){
  return this.uow.run(`account:${claim.userId}`,async(accounts,scope)=>{
   const r=this.repository.in(scope),now=this.clock.now(),job=await r.job(claim.userId,claim.id);
   if(!job||job.status!=='RUNNING'||job.leaseToken!==claim.leaseToken||!job.leaseUntil||job.leaseUntil<=now)return;
   const account=await accounts.get(job.userId);
   if(account?.status==='ACTIVE'&&!account.deletedAt){
    const source=await this.vitals.alertSource(scope,job.userId,job.sourceId);
    await r.expire(job.userId,now);
    for(const rule of await r.rules(job.userId)){
     if(!rule.enabled||rule.policyVersion!==ALERT_POLICY)continue;
     const ev:Evaluation={id:randomUUID(),userId:job.userId,ruleId:rule.id,ruleVersion:rule.version,sourceId:job.sourceId,sourceVersion:job.sourceVersion,outcome:'SKIPPED',alertId:null,evaluatedAt:now};
     if(await r.evaluated(ev))continue;
     if(!source||source.deletedAt||source.version!==job.sourceVersion||source.sourceType!=='USER_INPUT')ev.outcome='SOURCE_CHANGED';
     else if(source.measuredAt>now||now.getTime()-source.measuredAt.getTime()>ALERT_WINDOW)ev.outcome='STALE_OR_FUTURE';
     else if(source.measuredAt<rule.effectiveAt||job.occurredAt<rule.effectiveAt)ev.outcome='BEFORE_RULE';
     else {
      const value=source.values[rule.metric];
      if(value===null)ev.outcome='MISSING';
      else if(!matches(value,rule.lower,rule.upper))ev.outcome='WITHIN_BOUNDS';
      else {
       const cooldown=await r.cooldown(job.userId,rule.id);
       if(cooldown&&now.getTime()-cooldown.lastTriggeredAt.getTime()<ALERT_WINDOW){
        ev.outcome='COOLDOWN';ev.alertId=cooldown.alertId;const prior=await r.alert(job.userId,cooldown.alertId);
        if(prior){prior.lastObservedAt=now;prior.version++;await r.saveAlert(prior,false);await r.audit(job.userId,prior.id,'OBSERVED',prior.version,now);}
       }else{
        const row:AlertRow={id:randomUUID(),userId:job.userId,ruleId:rule.id,ruleRevision:rule.version,ruleVersion:String(rule.version),sourceId:source.id,sourceVersion:source.version,metric:rule.metric,severity:'INFO',status:'ACTIVE',validity:'VALID',invalidationReason:null,title:'Ngoài ngưỡng theo dõi cá nhân',message:'Giá trị bạn ghi nhận nằm ngoài ngưỡng theo dõi đã cấu hình. Thông tin tham khảo, không phải kết luận y tế.',evidence:{metric:rule.metric,value,unit:ALERT_UNITS[rule.metric],lower:rule.lower,upper:rule.upper,measuredAt:source.measuredAt.toISOString(),sourceType:'USER_INPUT',sourceId:source.id,sourceVersion:source.version},triggeredAt:now,evaluatedAt:now,lastObservedAt:now,expiresAt:new Date(source.measuredAt.getTime()+ALERT_WINDOW),notificationEligibleAt:rule.notificationsEnabled?now:null,version:1};
        await r.saveAlert(row,true);await r.setCooldown(job.userId,rule.id,row.id,now);await r.audit(job.userId,row.id,'CREATED',1,now);ev.outcome='CREATED';ev.alertId=row.id;
       }
      }
     }
     await r.evaluation(ev);
    }
   }
   job.status='DONE';job.completedAt=now;job.leaseToken=null;job.leaseUntil=null;job.errorCode=null;await r.finish(job);
  });
 }
}
