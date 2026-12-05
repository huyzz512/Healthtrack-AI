import { Injectable } from '@nestjs/common';
import type { AnalyticsQuery } from '../analytics/analytics.input.js';
export type Status='REQUESTED'|'GENERATING'|'READY'|'FAILED';
export interface ReportRow {
  id:string;userId:string;periodFrom:Date;periodTo:Date;selectedSections:string[];status:Status;storageKey:string|null;aiSummaryIncluded:boolean;errorCode:string|null;createdAt:Date;generatedAt:Date|null;
  version:number;contractVersion:number|null;idempotencyKey:string|null;creationDigest:string|null;timezone:string|null;request:(AnalyticsQuery&{includeAiSummary:false})|null;
  updatedAt:Date;requestedAt:Date|null;startedAt:Date|null;dataAsOf:Date|null;attemptNumber:number;contentType:string|null;byteCount:number|null;sha256:string|null;
}
export interface Attempt {
  id:string;userId:string;reportId:string;number:number;operation:string;requestKey:string;requestDigest:string;requestedFamilyId:string;authorizedUntil:Date;status:Status;
  leaseToken:string|null;leaseExpiresAt:Date|null;candidateStorageKey:string|null;errorCode:string|null;createdAt:Date;startedAt:Date|null;finishedAt:Date|null;
}
export interface Artifact {storageKey:string;contentType:'application/pdf';byteCount:number;sha256:string;dataAsOf:Date}
export interface ReportRecords {
  get(owner:string,id:string):Promise<ReportRow|null>;
  byKey(owner:string,key:string):Promise<ReportRow|null>;
  retryByKey(owner:string,id:string,key:string):Promise<Attempt|null>;
  list(owner:string,page:number,pageSize:number,status:Status|null):Promise<{rows:ReportRow[];total:number}>;
  pending(owner:string):Promise<number>;
  insert(row:ReportRow,attempt:Attempt):Promise<void>;
  retry(row:ReportRow,expected:number,attempt:Attempt):Promise<void>;
  ready(attempt:Attempt,now:Date,artifact:Artifact):Promise<boolean>;
}
export abstract class ReportsRepository {
  abstract in(scope:object):ReportRecords;
  abstract claim(now:Date):Promise<{report:ReportRow;attempt:Attempt}|null>;
  abstract fail(attempt:Attempt,now:Date,error:string):Promise<void>;
}
@Injectable() export class ReportsClock {now():Date{return new Date();}}
