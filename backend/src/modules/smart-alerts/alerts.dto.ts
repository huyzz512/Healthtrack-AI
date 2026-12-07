import {ApiProperty as P,ApiPropertyOptional as O} from '@nestjs/swagger';
import {Allow} from 'class-validator';
import {MeasurementPageMetaDto} from '../../common/measurements/measurement.dto.js';
import {ALERT_METRICS,ALERT_POLICY} from './alerts.policy.js';
export class AlertRuleCreateDto {
 @Allow() @P({enum:ALERT_METRICS}) metric!:string;
 @Allow() @P({type:Number,nullable:true,description:'Personal lower threshold; no medical default. At least one bound non-null.'}) lower!:number|null;
 @Allow() @P({type:Number,nullable:true}) upper!:number|null;
 @Allow() @P({enum:[ALERT_POLICY]}) policyVersion!:string;
 @Allow() @P() notificationsEnabled!:boolean;
}
export class AlertVersionDto {@Allow() @P({type:'integer',minimum:1,maximum:2147483646}) expectedVersion!:number;}
export class AlertRulePatchDto extends AlertVersionDto {
 @Allow() @O({type:Number,nullable:true}) lower?:number|null;@Allow() @O({type:Number,nullable:true}) upper?:number|null;
 @Allow() @O() enabled?:boolean;@Allow() @O() notificationsEnabled?:boolean;@Allow() @O({enum:[ALERT_POLICY]}) policyVersion?:string;
}
export class AlertStatusInputDto extends AlertVersionDto {@Allow() @P({enum:['ACKNOWLEDGED','DISMISSED']}) status!:string;}
export class AlertRuleDto {
 @P({format:'uuid'}) id!:string;@P({enum:ALERT_METRICS}) metric!:string;
 @P({type:Number,nullable:true}) lower!:number|null;@P({type:Number,nullable:true}) upper!:number|null;
 @P() unit!:string;@P({enum:['USER_INPUT']}) sourceType!:string;@P() enabled!:boolean;@P() notificationsEnabled!:boolean;
 @P() policyVersion!:string;@P({type:'integer',minimum:1}) version!:number;
 @P({format:'date-time'}) effectiveAt!:string;@P({format:'date-time'}) createdAt!:string;@P({format:'date-time'}) updatedAt!:string;
}
export class AlertEvidenceDto {
 @P({enum:ALERT_METRICS}) metric!:string;@P() value!:number;@P() unit!:string;
 @P({type:Number,nullable:true}) lower!:number|null;@P({type:Number,nullable:true}) upper!:number|null;
 @P({format:'date-time'}) measuredAt!:string;@P({enum:['USER_INPUT']}) sourceType!:string;
 @P({format:'uuid'}) sourceId!:string;@P({type:'integer',minimum:1}) sourceVersion!:number;
}
export class SmartAlertDto {
 @P({format:'uuid'}) id!:string;@P({format:'uuid'}) ruleId!:string;@P({type:'integer',minimum:1}) ruleVersion!:number;
 @P({enum:['INFO']}) severity!:string;@P({enum:['ACTIVE','ACKNOWLEDGED','DISMISSED']}) status!:string;
 @P({enum:['VALID','INVALIDATED']}) validity!:string;
 @P({type:String,nullable:true,enum:['SOURCE_CHANGED','SOURCE_DELETED','RULE_CHANGED','RULE_DISABLED','RULE_DELETED','DATA_EXPIRED']}) invalidationReason!:string|null;
 @P() title!:string;@P() message!:string;@P({enum:[true],type:Boolean}) referenceOnly!:boolean;
 @P({type:AlertEvidenceDto,nullable:true}) evidence!:AlertEvidenceDto|null;
 @P({format:'date-time'}) triggeredAt!:string;@P({format:'date-time'}) evaluatedAt!:string;@P({format:'date-time'}) lastObservedAt!:string;
 @P({type:String,format:'date-time',nullable:true}) notificationEligibleAt!:string|null;@P({type:'integer',minimum:1}) version!:number;
}
export class AlertMetricOptionDto {@P({enum:ALERT_METRICS}) metric!:string;@P() unit!:string;@P({enum:['USER_INPUT']}) sourceType!:string;}
export class AlertOptionsDto {
 @P({enum:[ALERT_POLICY]}) policyVersion!:string;@P({type:[AlertMetricOptionDto]}) metrics!:AlertMetricOptionDto[];
 @P({type:'integer',enum:[86400]}) freshnessSeconds!:number;@P({type:'integer',enum:[86400]}) cooldownSeconds!:number;
 @P({type:'integer',enum:[6]}) maxRules!:number;@P({type:Boolean,enum:[false]}) defaultEnabled!:boolean;
 @P({enum:['INFO']}) severity!:string;@P({type:Boolean,enum:[true]}) referenceOnly!:boolean;@P() disclosure!:string;
}
export class AlertQueryDto {
 @Allow() @O({type:'integer',minimum:1,maximum:1000000,default:1}) page?:number;
 @Allow() @O({type:'integer',minimum:1,maximum:100,default:20}) pageSize?:number;
 @Allow() @O({enum:['ACTIVE','ACKNOWLEDGED','DISMISSED']}) status?:string;
 @Allow() @O({enum:['VALID','INVALIDATED']}) validity?:string;
}
export class AlertRuleEnvelopeDto {@P({type:AlertRuleDto}) data!:AlertRuleDto;}
export class AlertRulesEnvelopeDto {@P({type:[AlertRuleDto]}) data!:AlertRuleDto[];}
export class AlertEnvelopeDto {@P({type:SmartAlertDto}) data!:SmartAlertDto;}
export class AlertsEnvelopeDto {@P({type:[SmartAlertDto]}) data!:SmartAlertDto[];@P({type:MeasurementPageMetaDto}) meta!:MeasurementPageMetaDto;}
export class AlertOptionsEnvelopeDto {@P({type:AlertOptionsDto}) data!:AlertOptionsDto;}
