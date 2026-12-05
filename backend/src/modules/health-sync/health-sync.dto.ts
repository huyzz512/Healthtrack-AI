import { ApiProperty, ApiPropertyOptional, getSchemaPath } from '@nestjs/swagger';
import { Allow } from 'class-validator';
import { SYNC_TYPES, POLICY, MAX_SEQUENCE } from './health-sync.input.js';
import { MeasurementPageMetaDto } from '../../common/measurements/measurement.dto.js';

const NS = { type: String, format: 'date-time', pattern: '^(?!0000)[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(?:\\.[0-9]{1,9})?Z$' } as const;
const VERSION = { type: 'integer', minimum: 1, maximum: 2147483647 } as const;
const SEQUENCE = { type: 'integer', minimum: 1, maximum: MAX_SEQUENCE } as const;
export class SyncConnectionCreateDto {
  @Allow() @ApiProperty({ format: 'uuid' }) installationId!: string;
  @Allow() @ApiProperty({ type: 'array', items: { type: 'string', enum: [...SYNC_TYPES] }, uniqueItems: true, minItems: 1, maxItems: 6 }) allowedDataTypes!: string[];
  @Allow() @ApiProperty({ enum: [POLICY] }) consentPolicyVersion!: string;
}
export class SyncConnectionPatchDto {
  @Allow() @ApiProperty(VERSION) expectedVersion!: number;
  @Allow() @ApiPropertyOptional({ enum: ['ACTIVE', 'DISCONNECTED'] }) status?: string;
  @Allow() @ApiPropertyOptional({ type: 'array', items: { type: 'string', enum: [...SYNC_TYPES] }, uniqueItems: true, maxItems: 6 }) allowedDataTypes?: string[];
}
export class SyncConnectionDto {
  @ApiProperty({ format: 'uuid' }) id!: string;
  @ApiProperty({ format: 'uuid' }) installationId!: string;
  @ApiProperty({ enum: ['ACTIVE', 'DISCONNECTED'] }) status!: string;
  @ApiProperty(VERSION) version!: number;
  @ApiProperty({ type: 'array', items: { type: 'string', enum: [...SYNC_TYPES] } }) allowedDataTypes!: string[];
  @ApiProperty({ enum: [POLICY] }) consentPolicyVersion!: string;
  @ApiProperty({ format: 'date-time' }) consentRecordedAt!: string;
  @ApiProperty({ format: 'date-time' }) createdAt!: string;
  @ApiProperty({ format: 'date-time' }) updatedAt!: string;
}
export class SyncPageDto {
  @Allow() @ApiPropertyOptional({ type: 'integer', default: 1, minimum: 1, maximum: 1000000 }) page?: string;
  @Allow() @ApiPropertyOptional({ type: 'integer', default: 20, minimum: 1, maximum: 100 }) pageSize?: string;
}
export class SyncRecordQueryDto extends SyncPageDto {
  @Allow() @ApiProperty({ format: 'uuid' }) connectionId!: string;
  @Allow() @ApiProperty({ enum: SYNC_TYPES }) recordType!: string;
  @Allow() @ApiPropertyOptional(NS) from?: string;
  @Allow() @ApiPropertyOptional(NS) to?: string;
}
export class SyncWeightDto { @ApiProperty(NS) time!: string; @ApiProperty({ type: Number, exclusiveMinimum: true, minimum: 0, maximum: 1000 }) weightKg!: number; }
export class SyncHeightDto { @ApiProperty(NS) time!: string; @ApiProperty({ type: Number, exclusiveMinimum: true, minimum: 0, maximum: 300 }) heightCm!: number; }
export class SyncIntervalDto { @ApiProperty(NS) startTime!: string; @ApiProperty(NS) endTime!: string; }
export class SyncStepsDto extends SyncIntervalDto { @ApiProperty({ type: 'integer', minimum: 0, maximum: Number.MAX_SAFE_INTEGER }) count!: number; }
export class SyncHeartSampleDto { @ApiProperty(NS) time!: string; @ApiProperty({ type: 'integer', minimum: 0, maximum: 1000 }) bpm!: number; }
export class SyncHeartDto extends SyncIntervalDto { @ApiProperty({ type: [SyncHeartSampleDto], minItems: 1 }) samples!: SyncHeartSampleDto[]; }
export class SyncStageDto extends SyncIntervalDto { @ApiProperty({ type: 'integer', minimum: 0, maximum: 2147483647 }) stageCode!: number; }
export class SyncSleepDto extends SyncIntervalDto { @ApiProperty({ type: [SyncStageDto] }) stages!: SyncStageDto[]; }
export class SyncExerciseDto extends SyncIntervalDto { @ApiProperty({ type: 'integer', minimum: 0, maximum: 2147483647 }) exerciseTypeCode!: number; }
export const SYNC_PAYLOADS = [SyncWeightDto, SyncHeightDto, SyncStepsDto, SyncHeartDto, SyncSleepDto, SyncExerciseDto];
const payloadUnion = { oneOf: SYNC_PAYLOADS.map(model => ({ $ref: getSchemaPath(model) })), description: 'Must match the enclosing recordType; source instants preserve nanoseconds.' };
export class SyncChangeBaseDto {
  @ApiProperty({ format: 'uuid' }) changeId!: string;
  @ApiProperty({ maxLength: 255, minLength: 1 }) sourceRecordId!: string;
}
export class SyncUpsertDto extends SyncChangeBaseDto {
  @ApiProperty({ enum: ['UPSERT'] }) operation!: string;
  @ApiProperty({ maxLength: 255, minLength: 1 }) sourceApp!: string;
  @ApiProperty({ type: 'integer', minimum: 0, maximum: 2147483647, nullable: true }) sourceDeviceType!: number | null;
  @ApiProperty(NS) sourceModifiedAt!: string;
  @ApiProperty(payloadUnion) payload!: object;
}
export class SyncDeleteDto extends SyncChangeBaseDto { @ApiProperty({ enum: ['DELETE'] }) operation!: string; }
export class SyncSkipDto extends SyncChangeBaseDto {
  @ApiProperty({ enum: ['SKIP'] }) operation!: string;
  @ApiProperty({ enum: ['RECORD_TOO_LARGE', 'UNSUPPORTED_SOURCE_VALUE', 'SOURCE_READ_FAILED'] }) reason!: string;
}
export class SyncBatchDto {
  @Allow() @ApiProperty({ enum: SYNC_TYPES }) recordType!: string;
  @Allow() @ApiProperty(VERSION) connectionVersion!: number;
  @Allow() @ApiProperty(SEQUENCE) sequence!: number;
  @Allow() @ApiProperty({ type: String, format: 'uuid', nullable: true }) snapshotId!: string | null;
  @Allow() @ApiProperty({ type: 'array', maxItems: 100, items: { oneOf: [SyncUpsertDto, SyncDeleteDto, SyncSkipDto].map(model => ({ $ref: getSchemaPath(model) })), discriminator: { propertyName: 'operation' } } }) changes!: object[];
}
export class SyncCountsDto {
  @ApiProperty({ type: 'integer', minimum: 0 }) applied!: number;
  @ApiProperty({ type: 'integer', minimum: 0 }) unchanged!: number;
  @ApiProperty({ type: 'integer', minimum: 0 }) deleted!: number;
  @ApiProperty({ type: 'integer', minimum: 0 }) alreadyDeleted!: number;
  @ApiProperty({ type: 'integer', minimum: 0 }) stale!: number;
  @ApiProperty({ type: 'integer', minimum: 0 }) rejected!: number;
}
export class SyncResultDto {
  @ApiProperty({ format: 'uuid' }) changeId!: string;
  @ApiProperty({ enum: ['APPLIED', 'UNCHANGED', 'DELETED', 'ALREADY_DELETED', 'STALE', 'REJECTED'] }) outcome!: string;
  @ApiProperty({ type: String, format: 'uuid', nullable: true }) resourceId!: string | null;
  @ApiProperty({ type: String, nullable: true, enum: ['HEALTH_SYNC_REJECTED', null] }) errorCode!: string | null;
}
export class SyncReceiptDto {
  @ApiProperty({ format: 'uuid' }) batchId!: string;
  @ApiProperty(SEQUENCE) sequence!: number;
  @ApiProperty({ ...SEQUENCE, maximum: Number.MAX_SAFE_INTEGER }) nextSequence!: number;
  @ApiProperty({ format: 'date-time' }) processedAt!: string;
  @ApiProperty({ type: SyncCountsDto }) counts!: SyncCountsDto;
  @ApiProperty({ type: [SyncResultDto] }) results!: SyncResultDto[];
}
export class SyncSnapshotCreateDto {
  @Allow() @ApiProperty({ enum: SYNC_TYPES }) recordType!: string;
  @Allow() @ApiProperty(VERSION) connectionVersion!: number;
  @Allow() @ApiProperty(NS) from!: string;
  @Allow() @ApiProperty(NS) to!: string;
}
export class SyncSnapshotDto {
  @ApiProperty({ format: 'uuid' }) snapshotId!: string;
  @ApiProperty({ enum: SYNC_TYPES }) recordType!: string;
  @ApiProperty(VERSION) connectionVersion!: number;
  @ApiProperty(NS) from!: string;
  @ApiProperty(NS) to!: string;
  @ApiProperty({ ...SEQUENCE, maximum: Number.MAX_SAFE_INTEGER }) startSequence!: number;
  @ApiProperty({ format: 'date-time' }) createdAt!: string;
}
export class SyncSnapshotCompleteDto {
  @Allow() @ApiProperty(VERSION) connectionVersion!: number;
  @Allow() @ApiProperty({ ...SEQUENCE, maximum: Number.MAX_SAFE_INTEGER }) expectedNextSequence!: number;
  @Allow() @ApiProperty({ enum: ['COMPLETE', 'ABORT'] }) action!: string;
  @Allow() @ApiProperty({ type: 'integer', minimum: 0, maximum: 100000 }) observedRecordCount!: number;
}
export class SyncSnapshotResultDto {
  @ApiProperty({ format: 'uuid' }) snapshotId!: string;
  @ApiProperty({ enum: ['COMPLETED', 'ABORTED'] }) state!: string;
  @ApiProperty({ type: 'integer' }) observedRecordCount!: number;
  @ApiProperty({ type: 'integer' }) absentCount!: number;
  @ApiProperty({ format: 'date-time' }) finalizedAt!: string;
}
export class SyncStreamDto {
  @ApiProperty({ enum: SYNC_TYPES }) recordType!: string;
  @ApiProperty({ ...SEQUENCE, maximum: Number.MAX_SAFE_INTEGER }) nextSequence!: number;
  @ApiProperty({ type: SyncSnapshotDto, nullable: true }) openSnapshot!: SyncSnapshotDto | null;
  @ApiProperty({ type: SyncCountsDto, nullable: true }) latestOutcomes!: SyncCountsDto | null;
  @ApiProperty({ type: String, format: 'date-time', nullable: true }) lastAcknowledgedBatchAt!: string | null;
  @ApiProperty({ type: String, format: 'date-time', nullable: true }) lastCompletedSnapshotAt!: string | null;
  @ApiProperty({ enum: ['NEVER_SYNCED', 'COMPLETE_WITHIN_WINDOW', 'PARTIAL', 'REBASE_REQUIRED'] }) coverageState!: string;
  @ApiProperty({ ...NS, nullable: true }) verifiedFrom!: string | null;
  @ApiProperty({ ...NS, nullable: true }) verifiedTo!: string | null;
}
export class SyncStatusDto { @ApiProperty({ type: SyncConnectionDto }) connection!: SyncConnectionDto; @ApiProperty({ type: [SyncStreamDto] }) streams!: SyncStreamDto[]; }
export class SyncRecordDto {
  @ApiProperty({ format: 'uuid' }) id!: string;
  @ApiProperty({ format: 'uuid' }) connectionId!: string;
  @ApiProperty({ enum: SYNC_TYPES }) recordType!: string;
  @ApiProperty({ enum: ['HEALTH_CONNECT'] }) sourceType!: string;
  @ApiProperty() sourceApp!: string;
  @ApiProperty({ type: 'integer', minimum: 0, maximum: 2147483647, nullable: true }) sourceDeviceType!: number | null;
  @ApiProperty() sourceRecordId!: string;
  @ApiProperty(NS) sourceModifiedAt!: string;
  @ApiProperty(VERSION) version!: number;
  @ApiProperty({ format: 'date-time' }) createdAt!: string;
  @ApiProperty({ format: 'date-time' }) updatedAt!: string;
  @ApiProperty({ type: String, format: 'date-time', nullable: true }) lastVerifiedAt!: string | null;
  @ApiPropertyOptional(NS) time?: string;
  @ApiPropertyOptional(NS) startTime?: string;
  @ApiPropertyOptional(NS) endTime?: string;
  @ApiPropertyOptional({ type: Number }) weightKg?: number;
  @ApiPropertyOptional({ type: Number }) heightCm?: number;
  @ApiPropertyOptional({ type: 'integer' }) count?: number;
  @ApiPropertyOptional({ type: 'integer' }) exerciseTypeCode?: number;
  @ApiPropertyOptional({ type: 'integer' }) sampleCount?: number;
  @ApiPropertyOptional({ type: 'integer' }) stageCount?: number;
}
export class SyncRecordDetailDto extends SyncRecordDto { @ApiProperty(payloadUnion) payload!: object; }
export class SyncConnectionEnvelopeDto { @ApiProperty({ type: SyncConnectionDto }) data!: SyncConnectionDto; }
export class SyncConnectionListDto { @ApiProperty({ type: [SyncConnectionDto] }) data!: SyncConnectionDto[]; @ApiProperty({ type: MeasurementPageMetaDto }) meta!: MeasurementPageMetaDto; }
export class SyncStatusEnvelopeDto { @ApiProperty({ type: SyncStatusDto }) data!: SyncStatusDto; }
export class SyncReceiptEnvelopeDto { @ApiProperty({ type: SyncReceiptDto }) data!: SyncReceiptDto; }
export class SyncSnapshotEnvelopeDto { @ApiProperty({ type: SyncSnapshotDto }) data!: SyncSnapshotDto; }
export class SyncSnapshotResultEnvelopeDto { @ApiProperty({ type: SyncSnapshotResultDto }) data!: SyncSnapshotResultDto; }
export class SyncRecordListDto { @ApiProperty({ type: [SyncRecordDto] }) data!: SyncRecordDto[]; @ApiProperty({ type: MeasurementPageMetaDto }) meta!: MeasurementPageMetaDto; }
export class SyncRecordEnvelopeDto { @ApiProperty({ type: SyncRecordDetailDto }) data!: SyncRecordDetailDto; }
