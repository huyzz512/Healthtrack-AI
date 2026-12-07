import {Inject,Injectable} from '@nestjs/common';
import {randomUUID} from 'node:crypto';
import {Prisma} from '../../generated/prisma/client.js';
import type {SmartAlert,SmartAlertRule} from '../../generated/prisma/client.js';
import {PrismaService} from '../../infrastructure/database/prisma.service.js';
import {AlertRepository} from './alerts.port.js';
import type {Rule,AlertRow,AlertRecords,Change} from './alerts.port.js';
const json=(v:unknown)=>v===null?Prisma.JsonNull:v as Prisma.InputJsonValue;
const rule=(r:SmartAlertRule):Rule=>({...r,metric:r.metric as Rule['metric'],lower:r.lower?.toNumber()??null,upper:r.upper?.toNumber()??null});
const alert=(r:SmartAlert)=>r as unknown as AlertRow;
@Injectable()
export class PrismaAlertRepository extends AlertRepository {
 constructor(@Inject(PrismaService) private readonly prisma:PrismaService){super();}
 in(scope:object):AlertRecords{
  const db=scope as Prisma.TransactionClient;
  const audit=async(owner:string,id:string,action:string,version:number,now:Date)=>{await db.smartAlertAudit.create({data:{id:randomUUID(),userId:owner,entityId:id,action,version,createdAt:now}});};
  const invalidate=async(owner:string,filter:Prisma.SmartAlertWhereInput,reason:string,now:Date)=>{
   const rows=await db.smartAlert.findMany({where:{userId:owner,contractVersion:1,...filter},select:{id:true,version:true}});
   for(const r of rows){await db.smartAlert.update({where:{id:r.id},data:{validity:'INVALIDATED',invalidationReason:reason,notificationEligibleAt:null,version:{increment:1}}});await audit(owner,r.id,reason,r.version+1,now);}
  };
  return {
   rules:async owner=>(await db.smartAlertRule.findMany({where:{userId:owner,deletedAt:null},orderBy:{metric:'asc'}})).map(rule),
   rule:async(owner,id)=>{const r=await db.smartAlertRule.findFirst({where:{id,userId:owner}});return r?rule(r):null;},
   async saveRule(r,create){if(create)await db.smartAlertRule.create({data:r});else await db.smartAlertRule.update({where:{id:r.id},data:r});},
   async revision(r){await db.smartAlertRuleRevision.create({data:{id:randomUUID(),userId:r.userId,ruleId:r.id,version:r.version,configuration:json({...r,effectiveAt:r.effectiveAt.toISOString(),createdAt:r.createdAt.toISOString(),updatedAt:r.updatedAt.toISOString(),deletedAt:r.deletedAt?.toISOString()??null}),createdAt:r.updatedAt}});},
   receipt:(owner,operation,requestKey)=>db.smartAlertMutation.findUnique({where:{userId_operation_requestKey:{userId:owner,operation,requestKey}}}),
   async saveReceipt(owner,operation,requestKey,digest,result,now){await db.smartAlertMutation.create({data:{id:randomUUID(),userId:owner,operation,requestKey,digest,result:json(result),createdAt:now}});},
   audit,
   async suppressNotifications(owner,ruleId,now){const rows=await db.smartAlert.findMany({where:{userId:owner,ruleId,contractVersion:1,notificationEligibleAt:{not:null}},select:{id:true,version:true}});for(const row of rows){await db.smartAlert.update({where:{id:row.id},data:{notificationEligibleAt:null,version:{increment:1}}});await audit(owner,row.id,'NOTIFICATIONS_DISABLED',row.version+1,now);}},
   invalidate:(owner,filter,reason,now)=>invalidate(owner,{...filter,...(reason==='SOURCE_DELETED'?{OR:[{invalidationReason:null},{invalidationReason:{not:'SOURCE_DELETED'}}]}:{validity:'VALID'})},reason,now),
   expire:(owner,now)=>invalidate(owner,{validity:'VALID',expiresAt:{lt:now}},'DATA_EXPIRED',now),
   alert:async(owner,id)=>{const r=await db.smartAlert.findFirst({where:{id,userId:owner,contractVersion:1}});return r?alert(r):null;},
   async alerts(owner,q){const where:Prisma.SmartAlertWhereInput={userId:owner,contractVersion:1,...(q.status?{status:q.status as 'ACTIVE'}:{}),...(q.validity?{validity:q.validity}:{})};const [rows,total]=await Promise.all([db.smartAlert.findMany({where,orderBy:[{triggeredAt:'desc'},{id:'desc'}],skip:(q.page-1)*q.pageSize,take:q.pageSize}),db.smartAlert.count({where})]);return {rows:rows.map(alert),total};},
   async saveAlert(r,create){const data={...r,evidence:json(r.evidence),contractVersion:1,alertType:'PERSONAL_THRESHOLD'};if(create)await db.smartAlert.create({data});else await db.smartAlert.update({where:{id:r.id},data});},
   async enqueue(r){await db.smartAlertSourceChange.create({data:r});},
   job:(owner,id)=>db.smartAlertSourceChange.findFirst({where:{id,userId:owner}}),
   async finish(r){await db.smartAlertSourceChange.update({where:{id:r.id},data:r});},
   evaluated:async r=>!!await db.smartAlertEvaluation.findUnique({where:{userId_ruleId_ruleVersion_sourceId_sourceVersion:{userId:r.userId,ruleId:r.ruleId,ruleVersion:r.ruleVersion,sourceId:r.sourceId,sourceVersion:r.sourceVersion}}}),
   async evaluation(r){await db.smartAlertEvaluation.create({data:r});},
   cooldown:(owner,ruleId)=>db.smartAlertCooldown.findUnique({where:{userId_ruleId:{userId:owner,ruleId}}}),
   async setCooldown(owner,ruleId,alertId,now){await db.smartAlertCooldown.upsert({where:{userId_ruleId:{userId:owner,ruleId}},create:{id:randomUUID(),userId:owner,ruleId,alertId,lastTriggeredAt:now},update:{alertId,lastTriggeredAt:now}});},
  };
 }
 async claim(now:Date){
  // CAS claim outside account lock; no job-row lock is held while waiting for it.
  const where={OR:[{status:'PENDING'},{status:'RUNNING',leaseUntil:{lte:now}}]};
  await this.prisma.smartAlertSourceChange.updateMany({where:{...where,attempts:{gte:5}},data:{status:'FAILED',errorCode:'SMART_ALERT_EVALUATION_FAILED',leaseToken:null,leaseUntil:null}});
  const candidate=await this.prisma.smartAlertSourceChange.findFirst({where:{...where,attempts:{lt:5}},orderBy:[{occurredAt:'asc'},{id:'asc'}]});if(!candidate)return null;
  const leaseToken=randomUUID(),leaseUntil=new Date(now.getTime()+30000);
  const r=await this.prisma.smartAlertSourceChange.updateMany({where:{id:candidate.id,...where,attempts:candidate.attempts},data:{status:'RUNNING',leaseToken,leaseUntil,attempts:{increment:1}}});
  return r.count?{...candidate,status:'RUNNING',leaseToken,leaseUntil,attempts:candidate.attempts+1}:null;
 }
 async fail(job:Change,now:Date){await this.prisma.smartAlertSourceChange.updateMany({where:{id:job.id,leaseToken:job.leaseToken,status:'RUNNING'},data:{status:job.attempts>=5?'FAILED':'RUNNING',leaseUntil:new Date(now.getTime()+5000),errorCode:'SMART_ALERT_EVALUATION_FAILED'}});}
 async expiringOwners(now:Date){return (await this.prisma.smartAlert.findMany({where:{contractVersion:1,validity:'VALID',expiresAt:{lt:now}},select:{userId:true},distinct:['userId'],take:20})).map(r=>r.userId);}
}
