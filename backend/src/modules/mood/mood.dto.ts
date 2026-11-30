import { ApiProperty, ApiPropertyOptional } from '@nestjs/swagger';
import { Allow } from 'class-validator';
import { MOODS } from '../../common/journals/journal.js';
import type { Mood } from '../../common/journals/journal.js';
import { DATE_INPUT, JournalMetadataDto, JournalQueryDto } from '../../common/journals/journal.dto.js';
import { MeasurementPageMetaDto, MeasurementVersionDto, UTC_INPUT } from '../../common/measurements/measurement.dto.js';
export class MoodCreateDto {
  @Allow() @ApiProperty({ enum: MOODS }) mood!: Mood;
  @Allow() @ApiPropertyOptional({ type: String, nullable: true, maxLength: 1000, description: 'Trimmed; blank normalized to null.' }) note?: string | null;
  @Allow() @ApiProperty({ ...UTC_INPUT, description: 'Captured nonfuture recording time; immutable after creation.' }) recordedAt!: string;
}
export class MoodPatchDto extends MeasurementVersionDto {
  @Allow() @ApiPropertyOptional({ enum: MOODS }) mood?: Mood;
  @Allow() @ApiPropertyOptional({ type: String, nullable: true, maxLength: 1000 }) note?: string | null;
}
export class MoodQueryDto extends JournalQueryDto {
  @Allow() @ApiPropertyOptional({ enum: MOODS }) mood?: Mood;
}
export class MoodDto extends JournalMetadataDto {
  @ApiProperty({ enum: MOODS }) mood!: Mood;
  @ApiProperty({ type: String, nullable: true, description: 'Original legacy notes can exceed the new-write limit.' }) note!: string | null;
  @ApiProperty({ format: 'date-time' }) recordedAt!: string;
}
export class MoodEnvelopeDto { @ApiProperty({ type: MoodDto }) data!: MoodDto; }
export class MoodListDto {
  @ApiProperty({ type: [MoodDto] }) data!: MoodDto[];
  @ApiProperty({ type: MeasurementPageMetaDto }) meta!: MeasurementPageMetaDto;
}
export class MoodTrendsQueryDto {
  @Allow() @ApiProperty({ ...DATE_INPUT, description: 'Inclusive first local date; maximum 31 days.' }) startDate!: string;
  @Allow() @ApiProperty({ ...DATE_INPUT, description: 'Inclusive last local date.' }) endDate!: string;
  @Allow() @ApiProperty({ description: 'Named IANA zone or UTC.' }) timezone!: string;
}
export class MoodCountsDto {
  @ApiProperty({ type: 'integer', minimum: 0 }) HAPPY!: number;
  @ApiProperty({ type: 'integer', minimum: 0 }) NORMAL!: number;
  @ApiProperty({ type: 'integer', minimum: 0 }) SAD!: number;
  @ApiProperty({ type: 'integer', minimum: 0 }) STRESSED!: number;
  @ApiProperty({ type: 'integer', minimum: 0 }) ANXIOUS!: number;
}
export class MoodDayDto {
  @ApiProperty(DATE_INPUT) date!: string;
  @ApiProperty({ type: 'integer', minimum: 0 }) entryCount!: number;
  @ApiProperty({ type: MoodCountsDto }) counts!: MoodCountsDto;
  @ApiProperty({ type: String, enum: MOODS, nullable: true }) latestMood!: Mood | null;
  @ApiProperty({ type: String, format: 'date-time', nullable: true }) latestRecordedAt!: string | null;
}
export class MoodTrendsDto {
  @ApiProperty(DATE_INPUT) startDate!: string;
  @ApiProperty(DATE_INPUT) endDate!: string;
  @ApiProperty() timezone!: string;
  @ApiProperty({ type: 'integer', minimum: 0 }) entryCount!: number;
  @ApiProperty({ type: [MoodDayDto], minItems: 1, maxItems: 31 }) days!: MoodDayDto[];
}
export class MoodTrendsEnvelopeDto { @ApiProperty({ type: MoodTrendsDto }) data!: MoodTrendsDto; }
