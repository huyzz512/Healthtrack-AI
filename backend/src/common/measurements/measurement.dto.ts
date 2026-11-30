import { ApiProperty, ApiPropertyOptional } from '@nestjs/swagger';
import { Allow } from 'class-validator';
import { SOURCES } from './measurement.js';
import type { Source } from './measurement.js';

export const UTC_INPUT = { format: 'date-time', pattern: '^(?!0000)[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(?:\\.[0-9]{1,3})?Z$' } as const;

export class MeasurementQueryDto {
  @Allow() @ApiPropertyOptional({ type: 'integer', minimum: 1, maximum: 1000000, default: 1 }) page?: string;
  @Allow() @ApiPropertyOptional({ type: 'integer', minimum: 1, maximum: 100, default: 20 }) pageSize?: string;
  @Allow() @ApiPropertyOptional({ ...UTC_INPUT, description: 'Inclusive UTC instant, up to millisecond precision.' }) from?: string;
  @Allow() @ApiPropertyOptional({ ...UTC_INPUT, description: 'Exclusive UTC instant, up to millisecond precision.' }) to?: string;
  @Allow() @ApiPropertyOptional({ enum: SOURCES }) sourceType?: Source;
}
export class MeasurementVersionDto {
  @Allow() @ApiProperty({ type: 'integer', minimum: 1, maximum: 2147483646 }) expectedVersion!: number;
}
export class MeasurementMetadataDto {
  @ApiProperty({ format: 'uuid' }) id!: string;
  @ApiProperty({ format: 'date-time' }) measuredAt!: string;
  @ApiProperty({ enum: SOURCES }) sourceType!: Source;
  @ApiProperty({ type: String, nullable: true }) sourceApp!: string | null;
  @ApiProperty({ type: String, nullable: true }) sourceDevice!: string | null;
  @ApiProperty({ type: String, nullable: true }) sourceRecordId!: string | null;
  @ApiProperty({ type: 'integer', minimum: 1 }) version!: number;
  @ApiProperty({ format: 'date-time' }) createdAt!: string;
  @ApiProperty({ format: 'date-time' }) updatedAt!: string;
}
export class MeasurementPageMetaDto {
  @ApiProperty({ type: 'integer', minimum: 1 }) page!: number;
  @ApiProperty({ type: 'integer', minimum: 1 }) pageSize!: number;
  @ApiProperty({ type: 'integer', minimum: 0 }) total!: number;
}
