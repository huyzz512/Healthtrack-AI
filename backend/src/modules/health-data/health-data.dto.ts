import { ApiProperty as P, ApiPropertyOptional as O, getSchemaPath } from '@nestjs/swagger';
import { Allow } from 'class-validator';
import { SOURCES, VITAL_METRICS } from '../../common/measurements/measurement.js';
import { AnalyticsSourceOptionDto } from '../analytics/analytics.dto.js';

export class HealthHistoryQueryDto {
  @Allow() @P({ format: 'date-time', description: 'Inclusive UTC instant, 0–9 fractional digits; range <=366 days.' }) from!: string;
  @Allow() @P({ format: 'date-time', description: 'Exclusive UTC instant, 0–9 fractional digits.' }) to!: string;
  @Allow() @O({ type: String, pattern: '^[1-9][0-9]*$', default: '1' }) page?: string;
  @Allow() @O({ type: String, default: '20', description: 'Maximum 100.' }) pageSize?: string;
  @Allow() @O({ enum: SOURCES }) sourceType?: string;
  @Allow() @O({ format: 'uuid', description: 'Requires HEALTH_CONNECT and sourceApp.' }) connectionId?: string;
  @Allow() @O({ maxLength: 255 }) sourceApp?: string;
}
export class BodyHistoryQueryDto extends HealthHistoryQueryDto { @Allow() @O({ enum: ['WEIGHT','HEIGHT','BMI'] }) metric?: string; }
export class VitalHistoryQueryDto extends HealthHistoryQueryDto { @Allow() @O({ enum: VITAL_METRICS }) metric?: string; }
export class ActivityHealthQueryDto extends HealthHistoryQueryDto { @Allow() @O({ enum: ['STEPS','EXERCISE'] }) metric?: string; }
export class HealthRowSourceDto {
  @P({ enum: SOURCES }) sourceType!: string;
  @P({ type: String, nullable: true, format: 'uuid' }) connectionId!: string | null;
  @P({ type: String, nullable: true }) sourceApp!: string | null;
  @P({ type: 'integer', nullable: true }) sourceDeviceType!: number | null;
}
export class HealthRowEventDto {
  @P({ type: String, nullable: true, format: 'date-time' }) time!: string | null;
  @P({ type: String, nullable: true, format: 'date-time' }) startTime!: string | null;
  @P({ type: String, nullable: true, format: 'date-time' }) endTime!: string | null;
}
export class BodyHealthSummaryDto {
  @P({ type: Number, nullable: true }) heightCm!: number | null;
  @P({ type: Number, nullable: true }) weightKg!: number | null;
  @P({ type: Number, nullable: true }) bmi!: number | null;
}
export class VitalHealthSummaryDto {
  @P({ type: Number, nullable: true }) heartRateBpm!: number | null;
  @P({ type: Number, nullable: true }) systolicMmHg!: number | null;
  @P({ type: Number, nullable: true }) diastolicMmHg!: number | null;
  @P({ type: Number, nullable: true }) bodyTemperatureCelsius!: number | null;
  @P({ type: Number, nullable: true }) respiratoryRatePerMin!: number | null;
  @P({ type: Number, nullable: true }) oxygenSaturationPercent!: number | null;
}
export class WorkoutHealthSummaryDto {
  @P() activityType!: string;
  @P({ type: Number, nullable: true }) durationSeconds!: number | null;
  @P({ type: Number, nullable: true }) steps!: number | null;
  @P({ type: Number, nullable: true }) distanceMeters!: number | null;
  @P({ type: Number, nullable: true }) caloriesBurnedKcal!: number | null;
}
export class WeightHealthSummaryDto { @P() weightKg!: number; }
export class HeightHealthSummaryDto { @P() heightCm!: number; }
export class HeartHealthSummaryDto {
  @P({ type: 'integer', minimum: 1 }) sampleCount!: number;
  @P({ type: 'integer', minimum: 1 }) selectedSampleCount!: number;
  @P({ type: 'integer', minimum: 0 }) lastBpm!: number;
  @P({ format: 'date-time' }) lastSampleTime!: string;
}
export class StepsHealthSummaryDto { @P({ type: 'integer', minimum: 0 }) count!: number; }
export class SleepHealthSummaryDto { @P({ type: 'integer', minimum: 0 }) stageCount!: number; }
export class ManualSleepHealthSummaryDto {
  @P({ type: 'integer', minimum: 1 }) durationMinutes!: number;
  @P({ type: String, nullable: true }) quality!: string | null;
}
export class ExerciseHealthSummaryDto { @P({ type: 'integer', minimum: 0 }) exerciseTypeCode!: number; }
export class HealthRowBaseDto {
  @P({ format: 'uuid' }) id!: string;
  @P({ type: HealthRowSourceDto }) source!: HealthRowSourceDto;
  @P({ type: HealthRowEventDto }) event!: HealthRowEventDto;
  @P({ type: String, nullable: true, format: 'date-time' }) observedAt!: string | null;
  @P() editable!: boolean;
  @P({ type: 'integer', minimum: 1 }) version!: number;
  @P({ enum: ['VALID','LEGACY_INCOMPLETE'] }) dataState!: string;
  @P({ description: 'Owner-authorized existing resource path; imported rows are read-only.' }) detailPath!: string;
}
export class BodyHealthRowDto extends HealthRowBaseDto { @P({ enum: ['BODY_METRIC'] }) kind!: string; @P({ type: BodyHealthSummaryDto }) summary!: BodyHealthSummaryDto; }
export class VitalHealthRowDto extends HealthRowBaseDto { @P({ enum: ['VITAL_SIGN'] }) kind!: string; @P({ type: VitalHealthSummaryDto }) summary!: VitalHealthSummaryDto; }
export class WorkoutHealthRowDto extends HealthRowBaseDto { @P({ enum: ['WORKOUT'] }) kind!: string; @P({ type: WorkoutHealthSummaryDto }) summary!: WorkoutHealthSummaryDto; }
export class ManualSleepHealthRowDto extends HealthRowBaseDto { @P({ enum: ['SLEEP_SESSION'] }) kind!: string; @P({ type: ManualSleepHealthSummaryDto }) summary!: ManualSleepHealthSummaryDto; }
export class WeightHealthRowDto extends HealthRowBaseDto { @P({ enum: ['HC_WEIGHT'] }) kind!: string; @P({ type: WeightHealthSummaryDto }) summary!: WeightHealthSummaryDto; }
export class HeightHealthRowDto extends HealthRowBaseDto { @P({ enum: ['HC_HEIGHT'] }) kind!: string; @P({ type: HeightHealthSummaryDto }) summary!: HeightHealthSummaryDto; }
export class HeartHealthRowDto extends HealthRowBaseDto { @P({ enum: ['HC_HEART_RATE'] }) kind!: string; @P({ type: HeartHealthSummaryDto }) summary!: HeartHealthSummaryDto; }
export class StepsHealthRowDto extends HealthRowBaseDto { @P({ enum: ['HC_STEPS'] }) kind!: string; @P({ type: StepsHealthSummaryDto }) summary!: StepsHealthSummaryDto; }
export class SleepHealthRowDto extends HealthRowBaseDto { @P({ enum: ['HC_SLEEP'] }) kind!: string; @P({ type: SleepHealthSummaryDto }) summary!: SleepHealthSummaryDto; }
export class ExerciseHealthRowDto extends HealthRowBaseDto { @P({ enum: ['HC_EXERCISE'] }) kind!: string; @P({ type: ExerciseHealthSummaryDto }) summary!: ExerciseHealthSummaryDto; }
export const HEALTH_ROW_DTOS = [BodyHealthRowDto,VitalHealthRowDto,WorkoutHealthRowDto,ManualSleepHealthRowDto,WeightHealthRowDto,HeightHealthRowDto,HeartHealthRowDto,StepsHealthRowDto,SleepHealthRowDto,ExerciseHealthRowDto];
export class HealthPageMetaDto { @P({ type: 'integer' }) page!: number; @P({ type: 'integer' }) pageSize!: number; @P({ type: 'integer' }) total!: number; }
export class HealthHistoryEnvelopeDto {
  @P({ type: 'array', items: { oneOf: HEALTH_ROW_DTOS.map(dto => ({ $ref: getSchemaPath(dto) })) } }) data!: unknown[];
  @P({ type: HealthPageMetaDto }) meta!: HealthPageMetaDto;
}
export class HealthSourceOptionDto extends AnalyticsSourceOptionDto { @P({ type: [String] }) supportedGoalTypes!: string[]; }
export class HealthDataCapabilitiesDto {
  @P({type:Object,additionalProperties:{type:'array',items:{type:'string'}}}) metricFilters!:Record<string,string[]>;
  @P({ type: [String] }) historyCategories!: string[];
  @P({ enum: [100] }) maxPageSize!: number; @P({ enum: [366] }) maxRangeDays!: number;
  @P({ enum: [9] }) sourceTimePrecision!: number; @P({ enum: [true] }) canEditUserInputOnly!: boolean;
  @P() alertsV2Available!: boolean;
}
export class HealthDataOptionsDto { @P({ type: [HealthSourceOptionDto] }) sources!: HealthSourceOptionDto[]; @P({ type: HealthDataCapabilitiesDto }) capabilities!: HealthDataCapabilitiesDto; }
export class HealthDataOptionsEnvelopeDto { @P({ type: HealthDataOptionsDto }) data!: HealthDataOptionsDto; }
