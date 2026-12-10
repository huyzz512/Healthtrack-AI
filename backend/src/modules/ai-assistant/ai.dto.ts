import { ApiProperty as P, ApiPropertyOptional as O, PickType } from '@nestjs/swagger';
import { Allow } from 'class-validator';
import { AnalyticsQueryDto, AnalyticsBucketDto, NUMERIC_STATES } from '../analytics/analytics.dto.js';
import { GoalProgressDto } from '../activity/activity.dto.js';
import { SECTIONS } from '../analytics/analytics.input.js';
import { ActivityPageDto } from '../activity/activity.dto.js';
import { MeasurementPageMetaDto } from '../../common/measurements/measurement.dto.js';
import { MODES, PURPOSES } from './ai.policy.js';
export class AiSelectionDto extends AnalyticsQueryDto {
  @Allow()
  @P({ format: 'date', description: 'Inclusive local range, max 31 days for AI.' })
  declare startDate: string;
  @Allow()
  @O({ type: [String], minItems: 1, maxItems: 5, uniqueItems: true })
  declare goalIds?: string[];
}
export class AiInsightDto {
  @Allow()
  @P({ enum: ['EXPLAIN', 'BRIEFING'] })
  kind!: string;
  @Allow()
  @O({ enum: SECTIONS })
  section?: string;
  @Allow()
  @O({ maxLength: 80 })
  metric?: string;
  @Allow()
  @O({
    type: Boolean,
    default: false,
    description: "Explicitly include latest manual body values even outside the selected period."
  })
  includeCurrentBody?: boolean;
}
export class AiMealPhotoDto {
  @Allow()
  @P({ maxLength: 87384, description: 'Canonical JPEG base64, <=64 KiB, <=512 px, no metadata.' })
  imageBase64!: string;
  @Allow()
  @P({ enum: ['meal-photo-v1'] })
  policyVersion!: string;
  @Allow()
  @P({ type: Boolean, enum: [true] })
  accepted!: boolean;
}
export class AiPreviewInputDto {
  @Allow()
  @P({ enum: ['HEALTH_CONTEXT', 'PERSONAL_SUMMARY'] })
  mode!: string;
  @Allow()
  @P({ type: AiSelectionDto })
  context!: AiSelectionDto;
  @Allow()
  @O({ type: AiInsightDto })
  insight?: AiInsightDto;
  @Allow()
  @P()
  providerPolicyVersion!: string;
}
export class AiConsentInputDto {
  @Allow()
  @P({ enum: ['GRANTED', 'REVOKED'] })
  status!: string;
  @Allow()
  @P({ type: 'integer', minimum: 0, maximum: 2147483646 })
  expectedRevision!: number;
  @Allow()
  @O()
  policyVersion?: string;
  @Allow()
  @O()
  providerPolicyVersion?: string;
  @Allow()
  @O({ type: [String], description: 'Nonempty selected section scope for GRANTED only.' })
  allowedSections?: string[];
}
export class AiConversationInputDto {
  @Allow()
  @P({ enum: MODES })
  mode!: string;
  @Allow()
  @P({ type: Boolean, enum: [true] })
  saveHistory!: boolean;
  @Allow()
  @P()
  historyPolicyVersion!: string;
  @Allow()
  @P()
  providerPolicyVersion!: string;
}
export class AiExpectedVersionDto {
  @Allow()
  @P({ type: 'integer', minimum: 1, maximum: 2147483646 })
  expectedVersion!: number;
}
export class AiTurnInputDto {
  @Allow()
  @O({ type: AiInsightDto })
  insight?: AiInsightDto;
  @Allow()
  @O({ type: AiMealPhotoDto })
  mealPhoto?: AiMealPhotoDto;
  @Allow()
  @P({ enum: MODES })
  mode!: string;
  @Allow()
  @P({
    minLength: 1,
    maxLength: 4000,
    description: 'NFC, <=16 KiB UTF-8. Typed personal text still goes to provider in GENERAL.'
  })
  prompt!: string;
  @Allow()
  @P()
  providerPolicyVersion!: string;
  @Allow()
  @P({ type: Boolean })
  saveHistory!: boolean;
  @Allow()
  @P({ type: String, format: 'uuid', nullable: true })
  conversationId!: string | null;
  @Allow()
  @P({ type: 'integer', minimum: 1, maximum: 2147483646, nullable: true })
  expectedConversationVersion!: number | null;
  @Allow()
  @P({
    type: Boolean,
    description: 'Explicitly share <=3 matching completed pairs; false for temporary.'
  })
  includeHistory!: boolean;
  @Allow()
  @O({ type: AiSelectionDto })
  context?: AiSelectionDto;
  @Allow()
  @O({ maxLength: 2048 })
  previewToken?: string;
  @Allow()
  @O({ format: 'uuid' })
  retryOfTurnId?: string;
}
export class AiConsentDto {
  @P({ enum: PURPOSES })
  type!: string;
  @P({ type: String, nullable: true, enum: ['GRANTED', 'REVOKED'] })
  status!: string | null;
  @P({ type: 'integer', minimum: 0 })
  revision!: number;
  @P({ type: String, nullable: true })
  policyVersion!: string | null;
  @P({ type: String, nullable: true })
  providerPolicyVersion!: string | null;
  @P({ type: [String] })
  allowedSections!: string[];
  @P({ type: Boolean })
  effective!: boolean;
  @P({ type: String, nullable: true })
  reason!: string | null;
  @P({ type: String, format: 'date-time', nullable: true })
  grantedAt!: string | null;
  @P({ type: String, format: 'date-time', nullable: true })
  revokedAt!: string | null;
}
export class AiConversationDto {
  @P({ format: 'uuid' })
  id!: string;
  @P({ type: String, nullable: true })
  title!: string | null;
  @P({ type: String, nullable: true, enum: MODES })
  mode!: string | null;
  @P({ type: 'integer', minimum: 1 })
  version!: number;
  @P({ enum: ['VALID', 'LEGACY_INCOMPLETE'] })
  dataState!: string;
  @P({ type: Boolean, nullable: true, enum: [true] })
  saveHistory!: boolean | null;
  @P({ type: String, nullable: true })
  historyPolicyVersion!: string | null;
  @P({ type: String, nullable: true })
  providerPolicyVersion!: string | null;
  @P({ format: 'date-time' })
  createdAt!: string;
  @P({ format: 'date-time' })
  updatedAt!: string;
}
export class AiMessageDto {
  @P({ format: 'uuid' })
  id!: string;
  @P({ format: 'uuid' })
  conversationId!: string;
  @P({ type: String, nullable: true, format: 'uuid' })
  turnId!: string | null;
  @P({ enum: ['USER', 'ASSISTANT'] })
  role!: string;
  @P()
  content!: string;
  @P({ format: 'date-time' })
  createdAt!: string;
  @P({ enum: ['VALID', 'LEGACY_INCOMPLETE'] })
  dataState!: string;
  @P({ type: Boolean, nullable: true })
  isAiGenerated!: boolean | null;
  @P({ type: Boolean, nullable: true })
  isMock!: boolean | null;
  @P({ type: String, nullable: true })
  provider!: string | null;
  @P({ type: String, nullable: true })
  model!: string | null;
  @P({ type: [String] })
  contextCategories!: string[];
}
export class AiUsageDto {
  @P({ type: 'integer', minimum: 0 })
  inputTokens!: number;
  @P({ type: 'integer', minimum: 0 })
  outputTokens!: number;
}
export class AiContextSummaryDto {
  @P({ type: [String] })
  sections!: string[];
  @P({ format: 'date' })
  startDate!: string;
  @P({ format: 'date' })
  endDate!: string;
  @P()
  timezone!: string;
}
export class AiTurnDto {
  @P({ format: 'uuid' })
  turnId!: string;
  @P({ type: String, nullable: true, format: 'uuid' })
  conversationId!: string | null;
  @P({ enum: MODES })
  mode!: string;
  @P({ enum: ['REQUESTED', 'GENERATING', 'SUCCEEDED', 'FAILED', 'CANCELLED'] })
  status!: string;
  @P({ type: 'integer', minimum: 1 })
  version!: number;
  @P({ type: String, nullable: true })
  answer!: string | null;
  @P({ type: Boolean, enum: [true] })
  isAiGenerated!: boolean;
  @P({ type: Boolean })
  isMock!: boolean;
  @P()
  provider!: string;
  @P()
  model!: string;
  @P()
  disclaimer!: string;
  @P({ type: String, nullable: true, format: 'date-time' })
  contextAsOf!: string | null;
  @P({ type: AiContextSummaryDto, nullable: true })
  contextSummary!: AiContextSummaryDto | null;
  @P({ type: AiUsageDto, nullable: true })
  usage!: AiUsageDto | null;
  @P({ type: String, nullable: true })
  errorCode!: string | null;
  @P({ format: 'date-time' })
  createdAt!: string;
  @P({ type: String, nullable: true, format: 'date-time' })
  completedAt!: string | null;
}
export class AiCapabilitiesDto {
  @P({ type: Boolean })
  realProviderConfigured!: boolean;
  @P({ enum: ['mock', 'openai'] })
  provider!: string;
  @P()
  model!: string;
  @P({ type: Boolean, enum: [true] })
  insights!: boolean;
  @P({ type: Boolean, enum: [true] })
  mealPhotos!: boolean;
  @P({ type: Boolean, enum: [true] })
  temporary!: boolean;
  @P({ type: Boolean, enum: [true] })
  savedHistory!: boolean;
  @P({ type: Boolean, enum: [false] })
  medicalDocuments!: boolean;
  @P({ type: Boolean, enum: [false] })
  reportSummary!: boolean;
  @P({ type: Boolean, enum: [false] })
  streaming!: boolean;
}
export class AiLimitsDto {
  @P({ enum: [6] })
  requestsPerMinute!: number;
  @P({ enum: [30] })
  requestsPerDay!: number;
  @P({ enum: [1] })
  activePerAccount!: number;
  @P({ enum: [2] })
  activePerProject!: number;
  @P({ enum: [31] })
  maxDays!: number;
  @P({ enum: [5] })
  maxGoals!: number;
  @P({ enum: [4000] })
  maxPromptCharacters!: number;
  @P({ enum: [3] })
  maxHistoryPairs!: number;
  @P({ enum: [49152] })
  maxProviderBytes!: number;
  @P({ enum: [8000] })
  maxAnswerCharacters!: number;
  @P({ enum: [30] })
  deadlineSeconds!: number;
}
export class AiPolicyDto {
  @P()
  version!: string;
  @P()
  description!: string;
}
export class AiProviderPolicyDto extends AiPolicyDto {
  @P()
  provider!: string;
  @P()
  model!: string;
  @P()
  endpoint!: string;
  @P()
  reference!: string;
}
export class AiPoliciesDto {
  @P({ type: AiProviderPolicyDto })
  provider!: AiProviderPolicyDto;
  @P({ type: AiPolicyDto })
  context!: AiPolicyDto;
  @P({ type: AiPolicyDto })
  history!: AiPolicyDto;
}
export class AiFoodReferenceInputDto {
  @Allow()
  @P({ maxLength: 100 })
  query!: string;
  @Allow()
  @P({ enum: ['meal-photo-v1'] })
  policyVersion!: string;
  @Allow()
  @P({ type: Boolean, enum: [true] })
  accepted!: boolean;
}
export class AiFoodReferenceDto {
  @P()
  id!: string;
  @P()
  description!: string;
  @P({ minimum: 0, maximum: 1000 })
  kcalPer100g!: number;
  @P()
  source!: string;
}
export class AiFoodReferencesDto {
  @P({ type: [AiFoodReferenceDto], maxItems: 5 })
  foods!: AiFoodReferenceDto[];
  @P()
  source!: string;
  @P()
  basis!: string;
  @P({ type: Boolean, enum: [true] })
  estimated!: boolean;
}
export class AiFoodReferenceEnvelopeDto {
  @P({ type: AiFoodReferencesDto })
  data!: AiFoodReferencesDto;
}
export class AiMealPhotoOptionsDto {
  @P()
  policyVersion!: string;
  @P()
  description!: string;
  @P({ enum: [65536] })
  maxImageBytes!: number;
  @P({ enum: [512] })
  maxImageDimension!: number;
}
export class AiOptionsDto {
  @P({ type: AiMealPhotoOptionsDto })
  mealPhotos!: AiMealPhotoOptionsDto;
  @P({ enum: MODES, isArray: true })
  modes!: string[];
  @P({ type: AiCapabilitiesDto })
  capabilities!: AiCapabilitiesDto;
  @P({ type: AiLimitsDto })
  limits!: AiLimitsDto;
  @P({ type: AiPoliciesDto })
  policies!: AiPoliciesDto;
}
export class AiFactBucketDto extends PickType(AnalyticsBucketDto, [
  'date',
  'state',
  'value',
  'exactValue',
  'min',
  'max',
  'latest',
  'latestAt',
  'counts',
  'latestMood',
  'observationCount',
  'excludedCount'
] as const) {
}
export class AiFactSeriesDto {
  @P()
  sourceRef!: string;
  @P({ enum: ['USER_INPUT', 'HEALTH_CONNECT'] })
  sourceType!: string;
  @P()
  metric!: string;
  @P()
  unit!: string;
  @P({ enum: ['MEAN', 'SUM', 'UNION', 'COUNT', 'COUNTS'] })
  aggregation!: string;
  @P({ enum: NUMERIC_STATES })
  state!: string;
  @P({ type: AiFactBucketDto })
  summary!: AiFactBucketDto;
  @P({ type: [AiFactBucketDto], maxItems: 31 })
  days!: AiFactBucketDto[];
}
export class AiFactGoalDto extends PickType(GoalProgressDto, [
  'date',
  'period',
  'timezone',
  'unit',
  'targetValue',
  'actualValue',
  'exactValue',
  'state',
  'completionPercent'
] as const) {
  @P()
  sourceRef!: string;
  @P({ type: String, nullable: true, enum: ['USER_INPUT', 'HEALTH_CONNECT'] })
  sourceType!: string | null;
}
export class AiCoverageDto {
  @P({ enum: SECTIONS })
  section!: string;
  @P({ enum: ['AVAILABLE', 'NO_DATA', 'PARTIAL', 'SOURCE_UNAVAILABLE', 'LEGACY_UNSUPPORTED'] })
  state!: string;
}
export class AiFactSectionDto extends AiCoverageDto {
  @P({ type: [AiFactSeriesDto] })
  series!: AiFactSeriesDto[];
  @P({ type: [AiFactGoalDto], maxItems: 155 })
  goals!: AiFactGoalDto[];
}
export class AiCurrentBodyDto {
  @P({ type: Number, nullable: true })
  heightCm!: number | null;
  @P({ type: Number, nullable: true })
  weightKg!: number | null;
  @P({ type: Number, nullable: true })
  bmi!: number | null;
  @P({ format: 'date-time' })
  measuredAt!: string;
  @P({ enum: ['USER_INPUT'] })
  sourceType!: string;
  @P({ minimum: 1 })
  version!: number;
}
export class AiComparisonItemDto {
  @P({ enum: SECTIONS })
  section!: string;
  @P()
  metric!: string;
  @P()
  unit!: string;
  @P()
  current!: number;
  @P()
  previous!: number;
  @P()
  delta!: number;
}
export class AiComparisonDto {
  @P({ enum: ['AVAILABLE', 'UNAVAILABLE'] })
  state!: string;
  @P({ type: String, nullable: true })
  reason!: string | null;
  @O({ format: 'date' })
  startDate?: string;
  @O({ format: 'date' })
  endDate?: string;
  @O({ format: 'date' })
  currentStartDate?: string;
  @O({ format: 'date' })
  currentEndDate?: string;
  @O({ minimum: 1, maximum: 31 })
  days?: number;
  @P({ type: [AiComparisonItemDto] })
  items!: AiComparisonItemDto[];
}
export class AiFactsDto {
  @O({ type: AiInsightDto })
  insight?: AiInsightDto;
  @O({ type: AiCurrentBodyDto, nullable: true })
  currentBody?: AiCurrentBodyDto | null;
  @O({ type: AiComparisonDto })
  comparison?: AiComparisonDto;
  @P({ format: 'date' })
  startDate!: string;
  @P({ format: 'date' })
  endDate!: string;
  @P()
  timezone!: string;
  @P({ type: [AiFactSectionDto], maxItems: 7 })
  sections!: AiFactSectionDto[];
}
export class AiPreviewDto {
  @O({ type: AiInsightDto })
  insight?: AiInsightDto;
  @P({ enum: MODES })
  mode!: string;
  @P({ type: AiSelectionDto })
  context!: AiSelectionDto;
  @P({ format: 'date-time' })
  asOf!: string;
  @P({ type: [AiCoverageDto] })
  coverage!: AiCoverageDto[];
  @P({
    type: AiFactsDto,
    description: 'Allowlisted minimized facts; no contacts, notes, source record IDs or raw samples.'
  })
  facts!: AiFactsDto;
  @P()
  previewToken!: string;
  @P({ format: 'date-time' })
  expiresAt!: string;
}
export class AiPageDto extends ActivityPageDto {
}
export class AiConversationEnvelopeDto {
  @P({ type: AiConversationDto })
  data!: AiConversationDto;
}
export class AiTurnEnvelopeDto {
  @P({ type: AiTurnDto })
  data!: AiTurnDto;
}
export class AiConsentEnvelopeDto {
  @P({ type: AiConsentDto })
  data!: AiConsentDto;
}
export class AiConsentsEnvelopeDto {
  @P({ type: [AiConsentDto] })
  data!: AiConsentDto[];
}
export class AiOptionsEnvelopeDto {
  @P({ type: AiOptionsDto })
  data!: AiOptionsDto;
}
export class AiPreviewEnvelopeDto {
  @P({ type: AiPreviewDto })
  data!: AiPreviewDto;
}
export class AiConversationsEnvelopeDto {
  @P({ type: [AiConversationDto] })
  data!: AiConversationDto[];
  @P({ type: MeasurementPageMetaDto })
  meta!: MeasurementPageMetaDto;
}
export class AiMessagesEnvelopeDto {
  @P({ type: [AiMessageDto] })
  data!: AiMessageDto[];
  @P({ type: MeasurementPageMetaDto })
  meta!: MeasurementPageMetaDto;
}
