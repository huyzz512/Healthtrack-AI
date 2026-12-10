import { ApiProperty as P, ApiPropertyOptional as O, getSchemaPath } from '@nestjs/swagger';
import { Allow } from 'class-validator';
import { SECTIONS } from './analytics.input.js';
import { ManualActivitySourceDto, ImportedActivitySourceDto, ExactQuantityDto, ActivityCoverageDto, GoalProgressDto } from '../activity/activity.dto.js';
const UTC = { type: String, format: 'date-time' };
const SOURCE = {
  oneOf: [
    { $ref: getSchemaPath(ManualActivitySourceDto) },
    { $ref: getSchemaPath(ImportedActivitySourceDto) }
  ]
};
export const NUMERIC_STATES = [
  'AVAILABLE',
  'NO_DATA',
  'PARTIAL',
  'CONFLICTED',
  'SOURCE_UNAVAILABLE',
  'OUTSIDE_RANGE',
  'LEGACY_UNSUPPORTED'
];
export class AnalyticsQueryDto {
  @Allow()
  @P({ format: 'date', description: 'Inclusive local date, years 0001..9999; max 366 selected days.' })
  startDate!: string;
  @Allow()
  @P({ format: 'date' })
  endDate!: string;
  @Allow()
  @P({
    description: 'Explicit IANA timezone or UTC; DST-aware calendar boundaries.',
    example: 'Asia/Ho_Chi_Minh'
  })
  timezone!: string;
  @Allow()
  @P({ enum: SECTIONS, isArray: true, minItems: 1, maxItems: 7, uniqueItems: true })
  sections!: string[];
  @Allow()
  @O(SOURCE)
  bodySource?: unknown;
  @Allow()
  @O(SOURCE)
  vitalsSource?: unknown;
  @Allow()
  @O(SOURCE)
  activitySource?: unknown;
  @Allow()
  @O({ ...SOURCE, description: 'Requires one HEALTH_CONNECT connection/app; no manual sleep source.' })
  sleepSource?: unknown;
  @Allow()
  @O({
    type: [String],
    format: 'uuid',
    minItems: 1,
    maxItems: 10,
    uniqueItems: true,
    description: 'Required only with GOALS; period/source/timezone remain owned goal configuration.'
  })
  goalIds?: string[];
}
export class DashboardQueryDto {
  @Allow()
  @P({ format: 'date' })
  date!: string;
  @Allow()
  @P({ example: 'Asia/Ho_Chi_Minh' })
  timezone!: string;
}
export class AnalyticsBucketDto {
  @P({ format: 'date' })
  date!: string;
  @P(UTC)
  from!: string;
  @P(UTC)
  to!: string;
  @P({ ...UTC, nullable: true })
  observedTo!: string | null;
  @P({ enum: NUMERIC_STATES })
  state!: string;
  @P({ type: 'integer', minimum: 0 })
  observationCount!: number;
  @P({ type: 'integer', minimum: 0 })
  excludedCount!: number;
  @P({ type: Number, nullable: true })
  value!: number | null;
  @P({ type: ExactQuantityDto, nullable: true })
  exactValue!: ExactQuantityDto | null;
  @P({ type: Number, nullable: true })
  min!: number | null;
  @P({ type: Number, nullable: true })
  max!: number | null;
  @P({ type: Number, nullable: true })
  latest!: number | null;
  @P({ ...UTC, nullable: true })
  latestAt!: string | null;
  @P({
    type: 'object',
    nullable: true,
    additionalProperties: { type: 'integer', minimum: 0 },
    description: 'Mood or meal label counts; never a numerical mood score.'
  })
  counts!: Record<string, number> | null;
  @P({ type: String, nullable: true, enum: ['HAPPY', 'NORMAL', 'SAD', 'STRESSED', 'ANXIOUS'] })
  latestMood!: string | null;
}
export class AnalyticsSeriesDto {
  @P()
  metric!: string;
  @P()
  unit!: string;
  @P(SOURCE)
  source!: unknown;
  @P({ enum: ['MEAN', 'SUM', 'UNION', 'COUNT', 'COUNTS'] })
  aggregation!: string;
  @P({ enum: NUMERIC_STATES })
  state!: string;
  @P({ type: AnalyticsBucketDto })
  summary!: AnalyticsBucketDto;
  @O({
    type: AnalyticsBucketDto,
    nullable: true,
    description: 'Display-only last confirmed aggregate through observedTo; never a complete current-window total or a goal/report/AI fallback.'
  })
  lastKnownSummary?: AnalyticsBucketDto | null;
  @P({ type: [AnalyticsBucketDto], maxItems: 366 })
  buckets!: AnalyticsBucketDto[];
  @P({ type: ActivityCoverageDto, nullable: true })
  coverage!: ActivityCoverageDto | null;
}
export class AnalyticsSectionDto {
  @P({ enum: SECTIONS })
  section!: string;
  @P({ enum: ['AVAILABLE', 'NO_DATA', 'PARTIAL', 'SOURCE_UNAVAILABLE', 'LEGACY_UNSUPPORTED'] })
  state!: string;
  @P({ type: String, nullable: true })
  errorCode!: string | null;
  @P({ type: [AnalyticsSeriesDto] })
  series!: AnalyticsSeriesDto[];
  @P({ type: [GoalProgressDto], maxItems: 3660 })
  goalPeriods!: GoalProgressDto[];
  @P({ type: 'integer', minimum: 0 })
  observationCount!: number;
  @P({ type: 'integer', minimum: 0 })
  excludedCount!: number;
}
export class AnalyticsResultDto {
  @P({ format: 'date' })
  startDate!: string;
  @P({ format: 'date' })
  endDate!: string;
  @P()
  timezone!: string;
  @P(UTC)
  from!: string;
  @P(UTC)
  to!: string;
  @P({ ...UTC, nullable: true })
  observedTo!: string | null;
  @P(UTC)
  asOf!: string;
  @P({ type: [AnalyticsSectionDto] })
  sections!: AnalyticsSectionDto[];
}
export class DashboardGoalSelectionDto {
  @P({ type: [String], maxItems: 10 })
  goalIds!: string[];
  @P({ type: 'integer', minimum: 0 })
  total!: number;
  @P({ enum: [10] })
  limit!: number;
}
export class DashboardResultDto extends AnalyticsResultDto {
  @P({ format: 'date' })
  date!: string;
  @P({ type: DashboardGoalSelectionDto })
  goalSelection!: DashboardGoalSelectionDto;
}
export class AnalyticsMetricOptionDto {
  @P({ enum: SECTIONS })
  section!: string;
  @P()
  metric!: string;
  @P()
  unit!: string;
  @P()
  aggregation!: string;
  @P({ type: [String], enum: ['USER_INPUT', 'HEALTH_CONNECT'] })
  sourceTypes!: string[];
}
export class AnalyticsCoverageOptionDto {
  @P()
  recordType!: string;
  @P()
  state!: string;
}
export class AnalyticsSourceOptionDto {
  @P({ enum: ['USER_INPUT', 'HEALTH_CONNECT'] })
  sourceType!: string;
  @P({ type: String, nullable: true, format: 'uuid' })
  connectionId!: string | null;
  @P({ type: String, nullable: true })
  sourceApp!: string | null;
  @P({ type: String, nullable: true, enum: ['ACTIVE', 'DISCONNECTED'] })
  connectionStatus!: string | null;
  @P({ enum: SECTIONS, isArray: true })
  supportedSections!: string[];
  @P({ type: [String] })
  supportedMetrics!: string[];
  @P({ type: [AnalyticsCoverageOptionDto], nullable: true })
  coverage!: AnalyticsCoverageOptionDto[] | null;
}
export class AnalyticsLimitsDto {
  @P({ enum: [366] })
  maxDays!: number;
  @P({ enum: [10] })
  maxGoals!: number;
  @P({ enum: [100000] })
  maxCandidateRecords!: number;
  @P({ enum: [100000] })
  maxObservations!: number;
  @P({ enum: [3660] })
  maxGoalPeriods!: number;
}
export class AnalyticsCapabilitiesDto {
  @P({ enum: [false] })
  aiSummary!: boolean;
  @P({ enum: [false] })
  comparison!: boolean;
  @P({ enum: [false] })
  medicalAttachments!: boolean;
  @P({ type: Boolean })
  realPdfEnabled!: boolean;
}
export class AnalyticsOptionsDto {
  @P({ enum: SECTIONS, isArray: true })
  sections!: string[];
  @P({ type: [AnalyticsMetricOptionDto] })
  metrics!: AnalyticsMetricOptionDto[];
  @P({ type: [AnalyticsSourceOptionDto] })
  sources!: AnalyticsSourceOptionDto[];
  @P({ type: AnalyticsLimitsDto })
  limits!: AnalyticsLimitsDto;
  @P({ type: AnalyticsCapabilitiesDto })
  capabilities!: AnalyticsCapabilitiesDto;
}
export class AnalyticsEnvelopeDto {
  @P({ type: AnalyticsResultDto })
  data!: AnalyticsResultDto;
}
export class DashboardEnvelopeDto {
  @P({ type: DashboardResultDto })
  data!: DashboardResultDto;
}
export class AnalyticsOptionsEnvelopeDto {
  @P({ type: AnalyticsOptionsDto })
  data!: AnalyticsOptionsDto;
}
