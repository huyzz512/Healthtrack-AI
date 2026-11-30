import { ApiProperty, ApiPropertyOptional } from '@nestjs/swagger';
import { Allow } from 'class-validator';
import { HEALTH_SEX } from './health-profile.port.js';
import type { HealthSex } from './health-profile.port.js';

export class NamedEntryDto {
  @ApiProperty({ maxLength: 150 }) name!: string;
  @ApiProperty({ type: String, nullable: true, maxLength: 1000 }) notes!: string | null;
}
export class MedicationEntryDto extends NamedEntryDto {
  @ApiProperty({ type: String, format: 'date', nullable: true }) startDate!: string | null;
  @ApiProperty({ type: String, format: 'date', nullable: true }) endDate!: string | null;
}
export class NamedEntryInputDto {
  @ApiProperty({ maxLength: 150 }) name!: string;
  @ApiPropertyOptional({ type: String, nullable: true, maxLength: 1000 }) notes?: string | null;
}
export class MedicationEntryInputDto extends NamedEntryInputDto {
  @ApiPropertyOptional({ type: String, format: 'date', nullable: true }) startDate?: string | null;
  @ApiPropertyOptional({ type: String, format: 'date', nullable: true }) endDate?: string | null;
}
export class ProfilePatchDto {
  @Allow() @ApiProperty({ type: 'integer', minimum: 0, maximum: 2147483646 }) expectedVersion!: number;
  @Allow() @ApiPropertyOptional({ type: String, format: 'date', nullable: true }) birthDate?: string | null;
  @Allow() @ApiPropertyOptional({ enum: HEALTH_SEX }) sex?: HealthSex;
  @Allow() @ApiPropertyOptional({ type: String, nullable: true }) bloodType?: string | null;
  @Allow() @ApiPropertyOptional({ type: String, nullable: true, maxLength: 1000 }) notes?: string | null;
  @Allow() @ApiPropertyOptional({ type: [NamedEntryInputDto], maxItems: 50 }) allergies?: NamedEntryInputDto[];
  @Allow() @ApiPropertyOptional({ type: [NamedEntryInputDto], maxItems: 50 }) medicalHistory?: NamedEntryInputDto[];
  @Allow() @ApiPropertyOptional({ type: [MedicationEntryInputDto], maxItems: 50 }) currentMedications?: MedicationEntryInputDto[];
}
export class HealthProfileDto {
  @ApiProperty({ type: String, format: 'date', nullable: true }) birthDate!: string | null;
  @ApiProperty({ enum: HEALTH_SEX }) sex!: HealthSex;
  @ApiProperty({ type: String, nullable: true }) bloodType!: string | null;
  @ApiProperty({ type: [NamedEntryDto] }) allergies!: NamedEntryDto[];
  @ApiProperty({ type: [NamedEntryDto] }) medicalHistory!: NamedEntryDto[];
  @ApiProperty({ type: [MedicationEntryDto] }) currentMedications!: MedicationEntryDto[];
  @ApiProperty({ type: String, nullable: true }) notes!: string | null;
  @ApiProperty({ type: 'integer', minimum: 0 }) version!: number;
  @ApiProperty({ type: String, format: 'date-time', nullable: true }) createdAt!: string | null;
  @ApiProperty({ type: String, format: 'date-time', nullable: true }) updatedAt!: string | null;
}
export class HealthProfileEnvelopeDto {
  @ApiProperty({ type: HealthProfileDto }) data!: HealthProfileDto;
}
