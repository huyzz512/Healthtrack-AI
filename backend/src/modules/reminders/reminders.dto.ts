import { ApiExtraModels, ApiProperty, ApiPropertyOptional, getSchemaPath } from '@nestjs/swagger';
import { Allow } from 'class-validator';
import { MeasurementVersionDto, UTC_INPUT } from '../../common/measurements/measurement.dto.js';
import { OCCURRENCE_STATUSES, REMINDER_STATUSES, REMINDER_TYPES } from './reminders.port.js';

const WALL_TIME = { type: String, pattern: '^([01][0-9]|2[0-3]):[0-5][0-9]$' } as const;
const DAYS = { type: 'array' as const, items: { type: 'integer' as const, minimum: 1, maximum: 7 }, minItems: 1, maxItems: 7, uniqueItems: true, description: 'Unique ISO weekdays, Monday=1 through Sunday=7.' };
export class WaterScheduleDto {
  @ApiProperty({ enum: ['WATER_INTERVAL'] }) kind!: string;
  @ApiProperty(DAYS) weekdays!: number[];
  @ApiProperty(WALL_TIME) startTime!: string;
  @ApiProperty(WALL_TIME) endTime!: string;
  @ApiProperty({ type: 'integer', minimum: 1, maximum: 1440 }) intervalMinutes!: number;
}
export class SleepScheduleDto {
  @ApiProperty({ enum: ['SLEEP_DAILY'] }) kind!: string;
  @ApiProperty(DAYS) weekdays!: number[];
  @ApiProperty(WALL_TIME) bedtime!: string;
  @ApiProperty(WALL_TIME) wakeTime!: string;
  @ApiProperty({ type: 'integer', minimum: 0, maximum: 1439 }) remindBeforeMinutes!: number;
}
export class MedicationScheduleDto {
  @ApiProperty({ enum: ['MEDICATION_TIMES'] }) kind!: string;
  @ApiProperty(DAYS) weekdays!: number[];
  @ApiProperty({ type: [String], minItems: 1, maxItems: 24, uniqueItems: true, description: 'Unique HH:mm values, sorted in responses.' }) times!: string[];
}
export class AppointmentScheduleDto {
  @ApiProperty({ enum: ['APPOINTMENT_ONCE'] }) kind!: string;
  @ApiProperty({ type: 'integer', minimum: 0, maximum: 1439 }) remindBeforeMinutes!: number;
}
const SCHEDULE = { oneOf: [WaterScheduleDto, SleepScheduleDto, MedicationScheduleDto, AppointmentScheduleDto].map(type => ({ $ref: getSchemaPath(type) })), discriminator: { propertyName: 'kind' } };
export class MedicationInputDto {
  @ApiProperty({ maxLength: 150 }) medicationName!: string;
  @ApiPropertyOptional({ type: String, nullable: true, maxLength: 120 }) dosage?: string | null;
  @ApiPropertyOptional({ type: String, nullable: true, maxLength: 1000 }) instructions?: string | null;
}
export class MedicationDetailsDto {
  @ApiProperty({ maxLength: 150 }) medicationName!: string;
  @ApiProperty({ type: String, nullable: true }) dosage!: string | null;
  @ApiProperty({ type: String, nullable: true }) instructions!: string | null;
}
export class AppointmentInputDto {
  @ApiProperty(UTC_INPUT) scheduledAt!: string;
  @ApiPropertyOptional({ type: String, nullable: true, maxLength: 150 }) healthcareProvider?: string | null;
  @ApiPropertyOptional({ type: String, nullable: true, maxLength: 255 }) location?: string | null;
}
export class AppointmentDetailsDto {
  @ApiProperty({ format: 'date-time' }) scheduledAt!: string;
  @ApiProperty({ type: String, nullable: true }) healthcareProvider!: string | null;
  @ApiProperty({ type: String, nullable: true }) location!: string | null;
}
@ApiExtraModels(WaterScheduleDto, SleepScheduleDto, MedicationScheduleDto, AppointmentScheduleDto)
export class ReminderCreateDto {
  @Allow() @ApiProperty({ enum: REMINDER_TYPES }) type!: string;
  @Allow() @ApiProperty({ maxLength: 150, minLength: 1 }) title!: string;
  @Allow() @ApiProperty({ maxLength: 100, description: 'Configured IANA named zone; UTC accepted. Device zone changes do not silently alter it.' }) timezone!: string;
  @Allow() @ApiProperty(SCHEDULE) schedule!: unknown;
  @Allow() @ApiPropertyOptional({ type: String, nullable: true, maxLength: 1000 }) notes?: string | null;
  @Allow() @ApiPropertyOptional({ enum: REMINDER_STATUSES, default: 'ACTIVE' }) status?: string;
  @Allow() @ApiPropertyOptional({ type: String, format: 'date', nullable: true, description: 'Required for recurring types; inclusive.' }) startDate?: string | null;
  @Allow() @ApiPropertyOptional({ type: String, format: 'date', nullable: true, description: 'Inclusive; null for no ending date.' }) endDate?: string | null;
  @Allow() @ApiPropertyOptional({ type: 'integer', minimum: 1, maximum: 2147483647, nullable: true, description: 'Required only for WATER, canonical ml; no health target default.' }) targetAmountMl?: number | null;
  @Allow() @ApiPropertyOptional({ type: MedicationInputDto, nullable: true }) medication?: MedicationInputDto | null;
  @Allow() @ApiPropertyOptional({ type: AppointmentInputDto, nullable: true }) appointment?: AppointmentInputDto | null;
}
export class ReminderPatchDto extends MeasurementVersionDto {
  @Allow() @ApiPropertyOptional({ maxLength: 150, minLength: 1 }) title?: string;
  @Allow() @ApiPropertyOptional({ maxLength: 100 }) timezone?: string;
  @Allow() @ApiPropertyOptional({ ...SCHEDULE, description: 'Replaces the complete nested schedule; type is immutable.' }) schedule?: unknown;
  @Allow() @ApiPropertyOptional({ type: String, nullable: true, maxLength: 1000 }) notes?: string | null;
  @Allow() @ApiPropertyOptional({ enum: REMINDER_STATUSES }) status?: string;
  @Allow() @ApiPropertyOptional({ type: String, format: 'date', nullable: true }) startDate?: string | null;
  @Allow() @ApiPropertyOptional({ type: String, format: 'date', nullable: true }) endDate?: string | null;
  @Allow() @ApiPropertyOptional({ type: 'integer', minimum: 1, maximum: 2147483647, nullable: true }) targetAmountMl?: number | null;
  @Allow() @ApiPropertyOptional({ type: MedicationInputDto, nullable: true }) medication?: MedicationInputDto | null;
  @Allow() @ApiPropertyOptional({ type: AppointmentInputDto, nullable: true }) appointment?: AppointmentInputDto | null;
}
export class ReminderDto {
  @ApiProperty({ format: 'uuid' }) id!: string;
  @ApiProperty({ enum: REMINDER_TYPES }) type!: string;
  @ApiProperty() title!: string;
  @ApiProperty({ type: String, nullable: true }) notes!: string | null;
  @ApiProperty() timezone!: string;
  @ApiProperty({ ...SCHEDULE, nullable: true, oneOf: [...SCHEDULE.oneOf, { type: 'object', nullable: true, enum: [null] }] }) schedule!: unknown;
  @ApiProperty({ type: String, format: 'date', nullable: true }) startDate!: string | null;
  @ApiProperty({ type: String, format: 'date', nullable: true }) endDate!: string | null;
  @ApiProperty({ type: 'integer', nullable: true }) targetAmountMl!: number | null;
  @ApiProperty({ enum: REMINDER_STATUSES }) status!: string;
  @ApiProperty({ type: MedicationDetailsDto, nullable: true }) medication!: MedicationDetailsDto | null;
  @ApiProperty({ type: AppointmentDetailsDto, nullable: true }) appointment!: AppointmentDetailsDto | null;
  @ApiProperty({ type: 'integer', minimum: 1 }) version!: number;
  @ApiProperty({ description: 'Legacy uncontracted schedules need a full reviewed edit before local scheduling.' }) requiresReview!: boolean;
  @ApiProperty({ format: 'date-time' }) createdAt!: string;
  @ApiProperty({ format: 'date-time' }) updatedAt!: string;
}
export class OccurrenceReportDto {
  @Allow() @ApiProperty({ type: 'integer', minimum: 1, maximum: 2147483647 }) reminderVersion!: number;
  @Allow() @ApiProperty({ ...UTC_INPUT, description: 'Task due instant, not an earlier notification instant.' }) scheduledAt!: string;
  @Allow() @ApiProperty({ enum: ['COMPLETED', 'SKIPPED', 'MISSED'] }) status!: string;
  @Allow() @ApiProperty({ ...UTC_INPUT, description: 'Due <= actedAt <= server now; retain original payload on retry.' }) actedAt!: string;
}
export class ReminderOccurrenceDto {
  @ApiProperty({ format: 'uuid' }) id!: string;
  @ApiProperty({ format: 'uuid' }) reminderId!: string;
  @ApiProperty({ type: 'integer', nullable: true }) reminderVersion!: number | null;
  @ApiProperty({ format: 'date-time' }) scheduledAt!: string;
  @ApiProperty({ enum: OCCURRENCE_STATUSES }) status!: string;
  @ApiProperty({ type: String, format: 'date-time', nullable: true }) actedAt!: string | null;
  @ApiProperty({ type: String, format: 'date-time', nullable: true }) completedAt!: string | null;
  @ApiProperty({ format: 'date-time' }) createdAt!: string;
}
export class WaterIntakeCreateDto {
  @Allow() @ApiProperty({ type: 'integer', minimum: 1, maximum: 2147483647, description: 'Actual intake in ml; no implicit log from completing a reminder.' }) amountMl!: number;
  @Allow() @ApiProperty(UTC_INPUT) consumedAt!: string;
}
export class WaterIntakePatchDto extends MeasurementVersionDto {
  @Allow() @ApiPropertyOptional({ type: 'integer', minimum: 1, maximum: 2147483647 }) amountMl?: number;
  @Allow() @ApiPropertyOptional(UTC_INPUT) consumedAt?: string;
}
export class WaterIntakeDto {
  @ApiProperty({ format: 'uuid' }) id!: string;
  @ApiProperty({ type: 'integer' }) amountMl!: number;
  @ApiProperty({ format: 'date-time' }) consumedAt!: string;
  @ApiProperty({ type: 'integer', minimum: 1 }) version!: number;
  @ApiProperty({ format: 'date-time' }) createdAt!: string;
  @ApiProperty({ format: 'date-time' }) updatedAt!: string;
}
export class ReminderPageQueryDto {
  @Allow() @ApiPropertyOptional({ type: 'integer', minimum: 1, maximum: 1000000, default: 1 }) page?: string;
  @Allow() @ApiPropertyOptional({ type: 'integer', minimum: 1, maximum: 100, default: 20 }) pageSize?: string;
}
export class ReminderEventQueryDto extends ReminderPageQueryDto {
  @Allow() @ApiPropertyOptional({ ...UTC_INPUT, description: 'Inclusive event time.' }) from?: string;
  @Allow() @ApiPropertyOptional({ ...UTC_INPUT, description: 'Exclusive event time.' }) to?: string;
}
export class ReminderQueryDto extends ReminderPageQueryDto {
  @Allow() @ApiPropertyOptional({ enum: REMINDER_TYPES }) type?: string;
  @Allow() @ApiPropertyOptional({ enum: REMINDER_STATUSES }) status?: string;
}
export class OccurrenceQueryDto extends ReminderEventQueryDto {
  @Allow() @ApiPropertyOptional({ enum: REMINDER_TYPES }) type?: string;
  @Allow() @ApiPropertyOptional({ enum: OCCURRENCE_STATUSES }) status?: string;
  @Allow() @ApiPropertyOptional({ format: 'uuid' }) reminderId?: string;
}
export class WaterSummaryQueryDto {
  @Allow() @ApiProperty({ format: 'date' }) date!: string;
  @Allow() @ApiProperty({ maxLength: 100 }) timezone!: string;
  @Allow() @ApiPropertyOptional({ format: 'uuid' }) reminderId?: string;
}
export class WaterSummaryDto {
  @ApiProperty({ format: 'date' }) date!: string;
  @ApiProperty() timezone!: string;
  @ApiProperty({ type: 'integer', maximum: Number.MAX_SAFE_INTEGER }) totalAmountMl!: number;
  @ApiProperty({ type: 'integer', minimum: 0, maximum: Number.MAX_SAFE_INTEGER }) entryCount!: number;
  @ApiProperty({ type: String, format: 'uuid', nullable: true }) reminderId!: string | null;
  @ApiProperty({ type: 'integer', nullable: true }) targetAmountMl!: number | null;
  @ApiProperty({ type: 'integer', nullable: true, description: 'Current configured target version; not historical target reconstruction.' }) targetVersion!: number | null;
}
export class ReminderMetaDto {
  @ApiProperty({ type: 'integer' }) page!: number;
  @ApiProperty({ type: 'integer' }) pageSize!: number;
  @ApiProperty({ type: 'integer' }) total!: number;
}

export class ReminderEnvelopeDto { @ApiProperty({ type: ReminderDto }) data!: ReminderDto; }
export class ReminderListDto {
  @ApiProperty({ type: [ReminderDto] }) data!: ReminderDto[];
  @ApiProperty({ type: ReminderMetaDto }) meta!: ReminderMetaDto;
}

export class OccurrenceEnvelopeDto { @ApiProperty({ type: ReminderOccurrenceDto }) data!: ReminderOccurrenceDto; }
export class OccurrenceListDto {
  @ApiProperty({ type: [ReminderOccurrenceDto] }) data!: ReminderOccurrenceDto[];
  @ApiProperty({ type: ReminderMetaDto }) meta!: ReminderMetaDto;
}

export class WaterIntakeEnvelopeDto { @ApiProperty({ type: WaterIntakeDto }) data!: WaterIntakeDto; }
export class WaterIntakeListDto {
  @ApiProperty({ type: [WaterIntakeDto] }) data!: WaterIntakeDto[];
  @ApiProperty({ type: ReminderMetaDto }) meta!: ReminderMetaDto;
}
export class WaterSummaryEnvelopeDto { @ApiProperty({ type: WaterSummaryDto }) data!: WaterSummaryDto; }
