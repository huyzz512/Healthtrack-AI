import { ApiProperty, ApiPropertyOptional } from '@nestjs/swagger';
import { Allow } from 'class-validator';
import { UTC_INPUT } from '../measurements/measurement.dto.js';
export const DATE_INPUT = { format: 'date', pattern: '^(?!0000)[0-9]{4}-[0-9]{2}-[0-9]{2}$' } as const;
export class JournalMetadataDto {
  @ApiProperty({ format: 'uuid' }) id!: string;
  @ApiProperty({ type: 'integer', minimum: 1 }) version!: number;
  @ApiProperty({ format: 'date-time' }) createdAt!: string;
  @ApiProperty({ format: 'date-time' }) updatedAt!: string;
}
export class JournalQueryDto {
  @Allow() @ApiPropertyOptional({ type: 'integer', minimum: 1, maximum: 1000000, default: 1 }) page?: string;
  @Allow() @ApiPropertyOptional({ type: 'integer', minimum: 1, maximum: 100, default: 20 }) pageSize?: string;
  @Allow() @ApiPropertyOptional({ ...UTC_INPUT, description: 'Inclusive event instant; cannot combine with date/timezone.' }) from?: string;
  @Allow() @ApiPropertyOptional({ ...UTC_INPUT, description: 'Exclusive event instant.' }) to?: string;
  @Allow() @ApiPropertyOptional({ ...DATE_INPUT, description: 'Requires timezone; mutually exclusive with from/to.' }) date?: string;
  @Allow() @ApiPropertyOptional({ description: 'Named IANA zone or UTC; requires date.' }) timezone?: string;
}
export class JournalDayQueryDto {
  @Allow() @ApiProperty(DATE_INPUT) date!: string;
  @Allow() @ApiProperty({ description: 'Named IANA timezone or UTC; aliases canonicalized.' }) timezone!: string;
}
