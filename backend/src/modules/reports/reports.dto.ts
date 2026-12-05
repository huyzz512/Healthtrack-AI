import { ApiProperty as P,ApiPropertyOptional as O } from '@nestjs/swagger';
import { Allow } from 'class-validator';
import { AnalyticsQueryDto } from '../analytics/analytics.dto.js';
import { ActivityPageDto } from '../activity/activity.dto.js';
import { MeasurementPageMetaDto } from '../../common/measurements/measurement.dto.js';
export class ReportCreateDto extends AnalyticsQueryDto { @Allow() @P({type:Boolean,enum:[false],description:'AI summary is unavailable in Phase 8; no consent/provider call.'}) includeAiSummary!:false; }
export class ReportRetryDto { @Allow() @P({type:'integer',minimum:1,maximum:2147483646}) expectedVersion!:number; }
export class ReportQueryDto extends ActivityPageDto { @Allow() @O({enum:['REQUESTED','GENERATING','READY','FAILED']}) status?:string; }
export class ReportDto {
  @P({format:'uuid'}) id!:string; @P({enum:['REQUESTED','GENERATING','READY','FAILED']}) status!:string;
  @P({type:'integer',minimum:1}) version!:number; @P({enum:['VALID','LEGACY_INCOMPLETE']}) dataState!:string;
  @P({type:AnalyticsQueryDto,nullable:true}) query!:AnalyticsQueryDto|null;
  @P({enum:[false]}) includeAiSummary!:boolean; @P({type:Boolean,description:'Legacy marker preserved; no AI generation in Phase 8.'}) aiSummaryIncluded!:boolean;
  @P({format:'date-time'}) createdAt!:string; @P({format:'date-time'}) updatedAt!:string;
  @P({type:String,format:'date-time',nullable:true}) requestedAt!:string|null;
  @P({type:String,format:'date-time',nullable:true}) startedAt!:string|null; @P({type:String,format:'date-time',nullable:true}) generatedAt!:string|null; @P({type:String,format:'date-time',nullable:true}) dataAsOf!:string|null;
  @P({type:'integer',minimum:0}) attemptNumber!:number; @P({type:String,nullable:true}) errorCode!:string|null;
  @P({type:Boolean}) contentAvailable!:boolean; @P({type:String,nullable:true,enum:['application/pdf']}) contentType!:string|null;
  @P({type:'integer',nullable:true,minimum:1,maximum:10000000}) byteCount!:number|null;
  @P({type:String,nullable:true,pattern:'^[0-9a-f]{64}$'}) sha256!:string|null;
  @P({type:String,nullable:true,description:'Relative authenticated API route only, never an object-storage/public URL.'}) downloadPath!:string|null;
}
export class ReportEnvelopeDto { @P({type:ReportDto}) data!:ReportDto; }
export class ReportListDto { @P({type:[ReportDto]}) data!:ReportDto[]; @P({type:MeasurementPageMetaDto}) meta!:MeasurementPageMetaDto; }
