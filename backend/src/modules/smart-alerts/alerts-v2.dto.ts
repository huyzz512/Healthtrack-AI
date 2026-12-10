import {ApiProperty as P,ApiPropertyOptional as O,OmitType} from '@nestjs/swagger';
import {Allow} from 'class-validator';
import {MeasurementPageMetaDto} from '../../common/measurements/measurement.dto.js';
import {AlertRuleDto,AlertRuleCreateDto,AlertRulePatchDto,AlertEvidenceDto,SmartAlertDto,AlertMetricOptionDto} from './alerts.dto.js';
import {ALERT_POLICY} from './alerts.policy.js';
import {HC_ALERT_POLICY} from './alerts.service.js';
export class AlertSourceV2Dto {
 @Allow() @P({enum:['USER_INPUT','HEALTH_CONNECT']}) sourceType!:string;
 @Allow() @O({type:String,format:'uuid',nullable:true}) connectionId?:string|null;
 @Allow() @O({type:String,maxLength:255,nullable:true}) sourceApp?:string|null;
}
export class AlertRuleCreateV2Dto extends OmitType(AlertRuleCreateDto,['policyVersion'] as const){
 @Allow() @P({enum:[ALERT_POLICY,HC_ALERT_POLICY]}) policyVersion!:string;
 @Allow() @P({type:AlertSourceV2Dto}) source!:AlertSourceV2Dto;
}
export class AlertRulePatchV2Dto extends OmitType(AlertRulePatchDto,['policyVersion'] as const){@Allow() @O({enum:[ALERT_POLICY,HC_ALERT_POLICY]}) policyVersion?:string;}
export class AlertRuleV2Dto extends OmitType(AlertRuleDto,['sourceType'] as const){
 @P({enum:['USER_INPUT','HEALTH_CONNECT']}) sourceType!:string;
 @P({type:AlertSourceV2Dto}) source!:AlertSourceV2Dto;
}
export class AlertEvidenceV2Dto extends OmitType(AlertEvidenceDto,['sourceType'] as const){
 @P({enum:['USER_INPUT','HEALTH_CONNECT']}) sourceType!:string;
 @P({type:String,format:'uuid',nullable:true}) connectionId!:string|null;
 @P({type:String,nullable:true}) sourceApp!:string|null;
 @P({type:String,nullable:true,pattern:'^[a-f0-9]{64}$'}) sampleKey!:string|null;
}
export class SmartAlertV2Dto extends OmitType(SmartAlertDto,['evidence','invalidationReason'] as const){
 @P({type:AlertEvidenceV2Dto,nullable:true}) evidence!:AlertEvidenceV2Dto|null;
 @P({type:String,nullable:true,enum:['SOURCE_CHANGED','SOURCE_DELETED','SOURCE_UNAVAILABLE','RULE_CHANGED','RULE_DISABLED','RULE_DELETED','DATA_EXPIRED']}) invalidationReason!:string|null;
}
export class AlertMetricOptionV2Dto extends OmitType(AlertMetricOptionDto,['sourceType'] as const){@P({enum:['USER_INPUT','HEALTH_CONNECT']}) sourceType!:string;}
export class AlertOptionsV2Dto {
 @P({type:[String],enum:[ALERT_POLICY,HC_ALERT_POLICY]}) policies!:string[];
 @P({type:[AlertMetricOptionV2Dto]}) metrics!:AlertMetricOptionV2Dto[];
 @P({type:[AlertSourceV2Dto]}) sources!:AlertSourceV2Dto[];
 @P({enum:[86400],type:'integer'}) freshnessSeconds!:number;@P({enum:[86400],type:'integer'}) cooldownSeconds!:number;
 @P({enum:[6],type:'integer'}) maxManualRules!:number;@P({enum:[6],type:'integer'}) maxHealthConnectRules!:number;
 @P({enum:[false],type:Boolean}) defaultEnabled!:boolean;@P({enum:['INFO']}) severity!:string;
 @P({enum:[true],type:Boolean}) referenceOnly!:boolean;@P() disclosure!:string;
}
export class AlertRuleV2EnvelopeDto {@P({type:AlertRuleV2Dto}) data!:AlertRuleV2Dto;}
export class AlertRulesV2EnvelopeDto {@P({type:[AlertRuleV2Dto]}) data!:AlertRuleV2Dto[];}
export class AlertV2EnvelopeDto {@P({type:SmartAlertV2Dto}) data!:SmartAlertV2Dto;}
export class AlertsV2EnvelopeDto {@P({type:[SmartAlertV2Dto]}) data!:SmartAlertV2Dto[];@P({type:MeasurementPageMetaDto}) meta!:MeasurementPageMetaDto;}
export class AlertOptionsV2EnvelopeDto {@P({type:AlertOptionsV2Dto}) data!:AlertOptionsV2Dto;}
