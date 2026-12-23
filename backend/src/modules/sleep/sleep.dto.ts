import { ApiProperty as P, ApiPropertyOptional as O } from '@nestjs/swagger';
import { Allow } from 'class-validator';

export const SLEEP_QUALITIES = ['EXCELLENT', 'GOOD', 'FAIR', 'POOR'] as const;
export type SleepQuality = typeof SLEEP_QUALITIES[number];

export class SleepSessionCreateDto {
  @Allow() @P({ format: 'date-time', example: '2026-12-22T16:15:00.000Z' }) startedAt!: string;
  @Allow() @P({ format: 'date-time', example: '2026-12-22T23:45:00.000Z' }) endedAt!: string;
  @Allow() @O({ enum: SLEEP_QUALITIES, nullable: true }) quality?: string | null;
  @Allow() @O({ type: String, nullable: true, maxLength: 500 }) note?: string | null;
}

export class SleepSessionPatchDto {
  @Allow() @P({ type: 'integer', minimum: 1 }) expectedVersion!: number;
  @Allow() @O({ format: 'date-time' }) startedAt?: string;
  @Allow() @O({ format: 'date-time' }) endedAt?: string;
  @Allow() @O({ enum: SLEEP_QUALITIES, nullable: true }) quality?: string | null;
  @Allow() @O({ type: String, nullable: true, maxLength: 500 }) note?: string | null;
}

export class SleepSessionDeleteDto {
  @Allow() @P({ type: 'integer', minimum: 1 }) expectedVersion!: number;
}

export class SleepSessionDto {
  @P({ format: 'uuid' }) id!: string;
  @P({ format: 'date-time' }) startedAt!: string;
  @P({ format: 'date-time' }) endedAt!: string;
  @P({ type: 'integer', minimum: 1, maximum: 1440 }) durationMinutes!: number;
  @P({ enum: SLEEP_QUALITIES, nullable: true }) quality!: string | null;
  @P({ type: String, nullable: true }) note!: string | null;
  @P({ enum: ['USER_INPUT'] }) sourceType!: string;
  @P({ type: 'integer', minimum: 1 }) version!: number;
  @P({ format: 'date-time' }) createdAt!: string;
  @P({ format: 'date-time' }) updatedAt!: string;
}

export class SleepSessionEnvelopeDto {
  @P({ type: SleepSessionDto }) data!: SleepSessionDto;
}

export class SleepSessionsPageMetaDto {
  @P({ type: 'integer' }) page!: number;
  @P({ type: 'integer' }) pageSize!: number;
  @P({ type: 'integer' }) total!: number;
}

export class SleepSessionsPageDto {
  @P({ type: [SleepSessionDto] }) data!: SleepSessionDto[];
  @P({ type: SleepSessionsPageMetaDto }) meta!: SleepSessionsPageMetaDto;
}

export class SleepListQueryDto {
  @Allow() @O({ format: 'date-time' }) from?: string;
  @Allow() @O({ format: 'date-time' }) to?: string;
  @Allow() @O({ type: String, default: '1' }) page?: string;
  @Allow() @O({ type: String, default: '20' }) pageSize?: string;
}
