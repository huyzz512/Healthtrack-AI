import { ApiProperty as P, ApiPropertyOptional as O, getSchemaPath } from '@nestjs/swagger';
import { Allow } from 'class-validator';
import { MeasurementPageMetaDto } from '../../common/measurements/measurement.dto.js';
import { ACTIVITIES, GOALS } from './activity.input.js';
const UTC = {
  type: String,
  format: 'date-time',
  description: 'UTC Z, positive four-digit year; manual writes accept 0–3 fractional digits.'
} as const;
const NS = {
  type: String,
  format: 'date-time',
  pattern: '^(?!0000)[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(?:\\.[0-9]{1,9})?Z$'
} as const;
const VERSION = { type: 'integer', minimum: 1, maximum: 2147483646 } as const;
const AMOUNT = { type: Number, minimum: 0, maximum: 9999999999.99, multipleOf: 0.01 } as const;
const STATES = [
  'AVAILABLE',
  'NO_DATA',
  'PARTIAL',
  'CONFLICTED',
  'SOURCE_UNAVAILABLE',
  'OUTSIDE_RANGE',
  'LEGACY_UNSUPPORTED'
];
export class ActivityPageDto {
  @Allow()
  @O({ type: 'integer', default: 1, minimum: 1, maximum: 1000000 })
  page?: string;
  @Allow()
  @O({ type: 'integer', default: 20, minimum: 1, maximum: 100 })
  pageSize?: string;
}
export class WorkoutQueryDto extends ActivityPageDto {
  @Allow()
  @O(UTC)
  from?: string;
  @Allow()
  @O(UTC)
  to?: string;
  @Allow()
  @O({ maxLength: 100 })
  activityType?: string;
  @Allow()
  @O({ enum: ['USER_INPUT', 'HEALTH_CONNECT', 'IMPORTED', 'SYSTEM_GENERATED'] })
  sourceType?: string;
}
export class WorkoutCreateDto {
  @Allow()
  @P({ enum: ACTIVITIES })
  activityType!: string;
  @Allow()
  @P(UTC)
  startedAt!: string;
  @Allow()
  @P({ type: 'integer', minimum: 1, maximum: 604800 })
  durationSeconds!: number;
  @Allow()
  @O({ type: String, nullable: true, maxLength: 1000 })
  note?: string | null;
  @Allow()
  @O({ ...AMOUNT, nullable: true })
  distanceMeters?: number | null;
  @Allow()
  @O({
    ...AMOUNT,
    nullable: true,
    description: 'Total exercise kcal as reported by the user; never nutrition intake or an inferred rate.'
  })
  caloriesBurnedKcal?: number | null;
  @Allow()
  @O({ type: 'integer', minimum: 0, maximum: 2147483647, nullable: true })
  steps?: number | null;
}
export class WorkoutPatchDto {
  @Allow()
  @P(VERSION)
  expectedVersion!: number;
  @Allow()
  @O({ enum: ACTIVITIES })
  activityType?: string;
  @Allow()
  @O(UTC)
  startedAt?: string;
  @Allow()
  @O({ type: 'integer', minimum: 1, maximum: 604800 })
  durationSeconds?: number;
  @Allow()
  @O({ type: String, nullable: true, maxLength: 1000 })
  note?: string | null;
  @Allow()
  @O({ ...AMOUNT, nullable: true })
  distanceMeters?: number | null;
  @Allow()
  @O({ ...AMOUNT, nullable: true })
  caloriesBurnedKcal?: number | null;
  @Allow()
  @O({ type: 'integer', minimum: 0, maximum: 2147483647, nullable: true })
  steps?: number | null;
}
export class ActivityVersionDto {
  @Allow()
  @P(VERSION)
  expectedVersion!: number;
}
export class ActivityMetadataDto {
  @P({ format: 'uuid' })
  id!: string;
  @P({ ...VERSION, maximum: 2147483647 })
  version!: number;
  @P(UTC)
  createdAt!: string;
  @P(UTC)
  updatedAt!: string;
}
export class WorkoutDto extends ActivityMetadataDto {
  @P()
  activityType!: string;
  @P(UTC)
  startedAt!: string;
  @P({ ...UTC, nullable: true })
  endedAt!: string | null;
  @P({ type: 'integer', nullable: true })
  durationSeconds!: number | null;
  @P({ type: Number, nullable: true })
  distanceMeters!: number | null;
  @P({ type: Number, nullable: true })
  caloriesBurnedKcal!: number | null;
  @P({ type: String, nullable: true, enum: ['USER_REPORTED', 'UNKNOWN', null] })
  caloriesBurnedSource!: string | null;
  @P({ type: 'integer', nullable: true })
  steps!: number | null;
  @P({ type: String, nullable: true })
  note!: string | null;
  @P({ enum: ['USER_INPUT', 'HEALTH_CONNECT', 'IMPORTED', 'SYSTEM_GENERATED'] })
  sourceType!: string;
  @P({ type: String, nullable: true })
  sourceApp!: string | null;
  @P({ type: String, nullable: true })
  sourceDevice!: string | null;
  @P({ type: String, nullable: true })
  sourceRecordId!: string | null;
  @P({ enum: ['VALID', 'LEGACY_INCOMPLETE'] })
  dataState!: string;
}
export class ManualActivitySourceDto {
  @P({ enum: ['USER_INPUT'] })
  sourceType!: string;
}
export class ImportedActivitySourceDto {
  @P({ enum: ['HEALTH_CONNECT'] })
  sourceType!: string;
  @P({ format: 'uuid' })
  connectionId!: string;
  @P({ minLength: 1, maxLength: 255 })
  sourceApp!: string;
}
const SOURCE = {
  oneOf: [ManualActivitySourceDto, ImportedActivitySourceDto].map(model => ({ $ref: getSchemaPath(model) })),
  discriminator: { propertyName: 'sourceType' }
};
export class GoalCreateDto {
  @Allow()
  @P({ enum: GOALS })
  type!: string;
  @Allow()
  @P({ ...AMOUNT, exclusiveMinimum: true, minimum: 0 })
  targetValue!: number;
  @Allow()
  @P({ enum: ['STEPS', 'MINUTES', 'SESSIONS', 'METERS', 'KCAL'] })
  unit!: string;
  @Allow()
  @P({ enum: ['DAILY', 'WEEKLY'] })
  period!: string;
  @Allow()
  @P({ maxLength: 100, example: 'Asia/Ho_Chi_Minh' })
  timezone!: string;
  @Allow()
  @P({ format: 'date' })
  startDate!: string;
  @Allow()
  @O({ type: String, format: 'date', nullable: true })
  endDate?: string | null;
  @Allow()
  @P(SOURCE)
  source!: object;
  @Allow()
  @O({ type: Boolean, default: false })
  allowOverlap?: boolean;
}
export class GoalPatchDto {
  @Allow()
  @P(VERSION)
  expectedVersion!: number;
  @Allow()
  @O({ ...AMOUNT, exclusiveMinimum: true })
  targetValue?: number;
  @Allow()
  @O({ type: String, format: 'date', nullable: true })
  endDate?: string | null;
  @Allow()
  @O({ enum: ['ACTIVE', 'PAUSED', 'ENDED'] })
  status?: string;
}
export class GoalQueryDto extends ActivityPageDto {
  @Allow()
  @O({ enum: GOALS })
  type?: string;
  @Allow()
  @O({ enum: ['ACTIVE', 'PAUSED', 'ENDED'] })
  status?: string;
}
export class GoalDto extends ActivityMetadataDto {
  @P()
  type!: string;
  @P({ type: Number })
  targetValue!: number;
  @P()
  unit!: string;
  @P({ enum: ['DAILY', 'WEEKLY'] })
  period!: string;
  @P({ type: String, nullable: true })
  timezone!: string | null;
  @P({ format: 'date' })
  startDate!: string;
  @P({ type: String, format: 'date', nullable: true })
  endDate!: string | null;
  @P({ ...SOURCE, nullable: true })
  source!: object | null;
  @P({ type: String, enum: ['ACTIVE', 'PAUSED', 'ENDED', null], nullable: true })
  status!: string | null;
  @P({ ...UTC, nullable: true })
  endedAt!: string | null;
  @P({ enum: ['VALID', 'LEGACY_INCOMPLETE'] })
  dataState!: string;
}
export class GoalConfigurationDto {
  @P({ enum: GOALS })
  type!: string;
  @P({ type: Number })
  targetValue!: number;
  @P()
  unit!: string;
  @P({ enum: ['DAILY', 'WEEKLY'] })
  period!: string;
  @P()
  timezone!: string;
  @P({ format: 'date' })
  startDate!: string;
  @P({ type: String, format: 'date', nullable: true })
  endDate!: string | null;
  @P(SOURCE)
  source!: object;
  @P({ enum: ['ACTIVE', 'PAUSED', 'ENDED'] })
  status!: string;
}
export class GoalRevisionDto {
  @P({ type: 'integer' })
  version!: number;
  @P({ format: 'date' })
  effectiveDate!: string;
  @P({ type: GoalConfigurationDto })
  configuration!: GoalConfigurationDto;
  @P(UTC)
  createdAt!: string;
}
export class ProgressQueryDto {
  @Allow()
  @P({ format: 'date', description: 'Calendar date in the saved goal timezone.' })
  date!: string;
}
export class ExactQuantityDto {
  @P({ pattern: '^[0-9]+$' })
  numerator!: string;
  @P({ pattern: '^[1-9][0-9]*$' })
  denominator!: string;
}
export class ActivityCoverageDto {
  @P({ type: String, nullable: true })
  connectionStatus!: string | null;
  @P()
  state!: string;
  @P({ ...NS, nullable: true })
  verifiedFrom!: string | null;
  @P({ ...NS, nullable: true })
  verifiedTo!: string | null;
  @P({ ...UTC, nullable: true })
  lastCompletedSnapshotAt!: string | null;
}
export class GoalProgressDto {
  @P({ format: 'uuid' })
  goalId!: string;
  @P({ type: 'integer' })
  goalVersion!: number;
  @P({ type: 'integer', nullable: true })
  effectiveRevisionVersion!: number | null;
  @P({ format: 'date' })
  date!: string;
  @P()
  period!: string;
  @P({ type: String, nullable: true })
  timezone!: string | null;
  @P({ ...NS, nullable: true })
  from!: string | null;
  @P({ ...NS, nullable: true })
  to!: string | null;
  @P({ ...NS, nullable: true })
  observedTo!: string | null;
  @P({ ...SOURCE, nullable: true })
  source!: object | null;
  @P()
  unit!: string;
  @P({ type: Number })
  targetValue!: number;
  @P({ enum: STATES })
  state!: string;
  @P({ type: Number, nullable: true })
  actualValue!: number | null;
  @P({ type: ExactQuantityDto, nullable: true })
  exactValue!: ExactQuantityDto | null;
  @P({ type: Number, nullable: true })
  remainingValue!: number | null;
  @P({ type: Number, nullable: true, minimum: 0, maximum: 100 })
  completionPercent!: number | null;
  @P({ type: 'integer' })
  observationCount!: number;
  @P({ type: 'integer' })
  excludedCount!: number;
  @P({ type: 'integer' })
  conflictingCount!: number;
  @P({ type: 'integer' })
  crossingBoundaryCount!: number;
  @P({ type: 'integer' })
  missingValueCount!: number;
  @P({ type: ActivityCoverageDto, nullable: true })
  coverage!: ActivityCoverageDto | null;
  @P(UTC)
  asOf!: string;
}
export class ActivityHistoryQueryDto extends ActivityPageDto {
  @Allow()
  @P(NS)
  from!: string;
  @Allow()
  @P(NS)
  to!: string;
  @Allow()
  @O({ maxLength: 100 })
  activityType?: string;
  @Allow()
  @O({ enum: ['USER_INPUT', 'HEALTH_CONNECT'] })
  sourceType?: string;
}
export class ActivitySummaryQueryDto {
  @Allow()
  @P(NS)
  from!: string;
  @Allow()
  @P(NS)
  to!: string;
  @Allow()
  @P({ enum: ['USER_INPUT', 'HEALTH_CONNECT'] })
  sourceType!: string;
  @Allow()
  @O({ format: 'uuid' })
  connectionId?: string;
  @Allow()
  @O({ maxLength: 255 })
  sourceApp?: string;
  @Allow()
  @O({ maxLength: 100 })
  activityType?: string;
}
export class ActivityHistoryDto {
  @P({ enum: ['WORKOUT', 'HEALTH_SYNC'] })
  kind!: string;
  @P({ format: 'uuid' })
  id!: string;
  @P({ type: String, format: 'uuid', nullable: true })
  connectionId!: string | null;
  @P({ type: String, nullable: true })
  activityType!: string | null;
  @P({ type: 'integer', nullable: true })
  exerciseTypeCode!: number | null;
  @P(NS)
  startedAt!: string;
  @P({ ...NS, nullable: true })
  endedAt!: string | null;
  @P({ type: Number, nullable: true })
  durationSeconds!: number | null;
  @P({ type: Number, nullable: true })
  distanceMeters!: number | null;
  @P({ type: Number, nullable: true })
  caloriesBurnedKcal!: number | null;
  @P({ type: String, nullable: true })
  caloriesBurnedSource!: string | null;
  @P({ type: 'integer', nullable: true })
  steps!: number | null;
  @P()
  sourceType!: string;
  @P({ type: String, nullable: true })
  sourceApp!: string | null;
  @P({ type: String, nullable: true })
  sourceDevice!: string | null;
  @P({ type: 'integer', nullable: true })
  sourceDeviceType!: number | null;
  @P({ type: String, nullable: true })
  sourceRecordId!: string | null;
  @P({ type: Boolean })
  editable!: boolean;
  @P()
  dataState!: string;
  @P()
  detailPath!: string;
}
export class ActivitySourceStateDto {
  @P()
  recordType!: string;
  @P()
  state!: string;
}
export class ActivitySourceChoiceDto {
  @P({ enum: ['USER_INPUT', 'HEALTH_CONNECT'] })
  sourceType!: string;
  @P({ type: String, format: 'uuid', nullable: true })
  connectionId!: string | null;
  @P({ type: String, nullable: true })
  sourceApp!: string | null;
  @P({ type: String, nullable: true })
  connectionStatus!: string | null;
  @P({ type: 'array', items: { type: 'string', enum: [...GOALS] } })
  supportedGoalTypes!: string[];
  @P({ type: [ActivitySourceStateDto], nullable: true })
  syncCoverage!: ActivitySourceStateDto[] | null;
}
export class ActivitySourcesDto {
  @P({ type: [ActivitySourceChoiceDto] })
  sources!: ActivitySourceChoiceDto[];
}
export class ActivityQuantityDto {
  @P({ enum: STATES })
  state!: string;
  @P({ type: Number, nullable: true })
  value!: number | null;
  @P({ type: ExactQuantityDto, nullable: true })
  exactValue!: ExactQuantityDto | null;
}
export class ActivityMetricsDto {
  @P({ type: ActivityQuantityDto })
  sessionCount!: ActivityQuantityDto;
  @P({ type: ActivityQuantityDto })
  elapsedMinutes!: ActivityQuantityDto;
  @P({ type: ActivityQuantityDto })
  distanceMeters!: ActivityQuantityDto;
  @P({ type: ActivityQuantityDto })
  caloriesBurnedKcal!: ActivityQuantityDto;
  @P({ type: ActivityQuantityDto })
  steps!: ActivityQuantityDto;
}
export class ActivitySummaryDto {
  @P(NS)
  from!: string;
  @P(NS)
  to!: string;
  @P(SOURCE)
  source!: object;
  @P(UTC)
  asOf!: string;
  @P({ type: 'integer' })
  observationCount!: number;
  @P({ type: 'integer' })
  excludedCount!: number;
  @P({ type: ActivityMetricsDto })
  metrics!: ActivityMetricsDto;
}
export class SuggestionCreateDto {
  @Allow()
  @P({ enum: ['WALKING', 'CYCLING', 'YOGA'] })
  preferredActivityType!: string;
  @Allow()
  @P({ type: 'integer', minimum: 1, maximum: 1440 })
  requestedDurationMinutes!: number;
  @Allow()
  @P({ enum: ['LOW', 'MODERATE'] })
  intensity!: string;
  @Allow()
  @P({ type: Boolean })
  needsProfessionalGuidance!: boolean;
  @Allow()
  @O({ type: String, format: 'uuid', nullable: true })
  activityGoalId?: string | null;
}
export class SuggestionPatchDto {
  @Allow()
  @P(VERSION)
  expectedVersion!: number;
  @Allow()
  @P({ enum: ['ACCEPTED', 'DISMISSED'] })
  status!: string;
}
export class SuggestionQueryDto extends ActivityPageDto {
  @Allow()
  @O({ enum: ['SUGGESTED', 'ACCEPTED', 'DISMISSED'] })
  status?: string;
}
export class SuggestionDto extends ActivityMetadataDto {
  @P({ type: String, format: 'uuid', nullable: true })
  activityGoalId!: string | null;
  @P({ type: 'integer', nullable: true })
  goalVersion!: number | null;
  @P({ type: String, nullable: true })
  activityType!: string | null;
  @P({ type: 'integer', nullable: true })
  durationMinutes!: number | null;
  @P({ type: String, nullable: true })
  intensity!: string | null;
  @P()
  title!: string;
  @P()
  description!: string;
  @P({ type: String, nullable: true })
  rationale!: string | null;
  @P({ type: String, nullable: true })
  rationaleCode!: string | null;
  @P({ type: String, nullable: true })
  contextState!: string | null;
  @P({ enum: ['MOCK', 'LEGACY_UNKNOWN'] })
  mode!: string;
  @P({ type: Boolean, nullable: true })
  isMock!: boolean | null;
  @P({ type: String, nullable: true })
  catalogVersion!: string | null;
  @P({ enum: ['SUGGESTED', 'ACCEPTED', 'DISMISSED'] })
  status!: string;
  @P(UTC)
  generatedAt!: string;
  @P({ ...UTC, nullable: true })
  expiresAt!: string | null;
}
export class WorkoutEnvelopeDto {
  @P({ type: WorkoutDto })
  data!: WorkoutDto;
}
export class WorkoutListDto {
  @P({ type: [WorkoutDto] })
  data!: WorkoutDto[];
  @P({ type: MeasurementPageMetaDto })
  meta!: MeasurementPageMetaDto;
}
export class GoalEnvelopeDto {
  @P({ type: GoalDto })
  data!: GoalDto;
}
export class GoalListDto {
  @P({ type: [GoalDto] })
  data!: GoalDto[];
  @P({ type: MeasurementPageMetaDto })
  meta!: MeasurementPageMetaDto;
}
export class GoalProgressEnvelopeDto {
  @P({ type: GoalProgressDto })
  data!: GoalProgressDto;
}
export class GoalRevisionListDto {
  @P({ type: [GoalRevisionDto] })
  data!: GoalRevisionDto[];
  @P({ type: MeasurementPageMetaDto })
  meta!: MeasurementPageMetaDto;
}
export class ActivityHistoryListDto {
  @P({ type: [ActivityHistoryDto] })
  data!: ActivityHistoryDto[];
  @P({ type: MeasurementPageMetaDto })
  meta!: MeasurementPageMetaDto;
}
export class ActivitySummaryEnvelopeDto {
  @P({ type: ActivitySummaryDto })
  data!: ActivitySummaryDto;
}
export class ActivitySourcesEnvelopeDto {
  @P({ type: ActivitySourcesDto })
  data!: ActivitySourcesDto;
}
export class SuggestionEnvelopeDto {
  @P({ type: SuggestionDto })
  data!: SuggestionDto;
}
export class SuggestionListDto {
  @P({ type: [SuggestionDto] })
  data!: SuggestionDto[];
  @P({ type: MeasurementPageMetaDto })
  meta!: MeasurementPageMetaDto;
}
