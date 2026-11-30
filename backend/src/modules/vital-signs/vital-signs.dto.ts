import { ApiProperty, ApiPropertyOptional } from '@nestjs/swagger';
import { Allow } from 'class-validator';
import { MeasurementMetadataDto, MeasurementPageMetaDto, MeasurementQueryDto, MeasurementVersionDto, UTC_INPUT } from '../../common/measurements/measurement.dto.js';
import { VITAL_METRICS } from '../../common/measurements/measurement.js';

export class VitalSignsCreateDto {
  @Allow() @ApiProperty({ ...UTC_INPUT, description: 'Non-future UTC instant; zero to three fractional digits; Z required.' }) measuredAt!: string;
  @Allow() @ApiPropertyOptional({ type: 'integer', minimum: 20, maximum: 250, nullable: true }) heartRateBpm?: number | null;
  @Allow() @ApiPropertyOptional({ type: 'integer', minimum: 50, maximum: 260, nullable: true }) systolicMmHg?: number | null;
  @Allow() @ApiPropertyOptional({ type: 'integer', minimum: 30, maximum: 180, nullable: true }) diastolicMmHg?: number | null;
  @Allow() @ApiPropertyOptional({ type: Number, minimum: 30, maximum: 45, multipleOf: 0.01, nullable: true }) bodyTemperatureCelsius?: number | null;
  @Allow() @ApiPropertyOptional({ type: Number, minimum: 4, maximum: 60, multipleOf: 0.01, nullable: true }) respiratoryRatePerMin?: number | null;
  @Allow() @ApiPropertyOptional({ type: Number, minimum: 50, maximum: 100, multipleOf: 0.01, nullable: true }) oxygenSaturationPercent?: number | null;
}
export class VitalSignsPatchDto extends MeasurementVersionDto {
  @Allow() @ApiPropertyOptional(UTC_INPUT) measuredAt?: string;
  @Allow() @ApiPropertyOptional({ type: 'integer', minimum: 20, maximum: 250, nullable: true }) heartRateBpm?: number | null;
  @Allow() @ApiPropertyOptional({ type: 'integer', minimum: 50, maximum: 260, nullable: true }) systolicMmHg?: number | null;
  @Allow() @ApiPropertyOptional({ type: 'integer', minimum: 30, maximum: 180, nullable: true }) diastolicMmHg?: number | null;
  @Allow() @ApiPropertyOptional({ type: Number, minimum: 30, maximum: 45, multipleOf: 0.01, nullable: true }) bodyTemperatureCelsius?: number | null;
  @Allow() @ApiPropertyOptional({ type: Number, minimum: 4, maximum: 60, multipleOf: 0.01, nullable: true }) respiratoryRatePerMin?: number | null;
  @Allow() @ApiPropertyOptional({ type: Number, minimum: 50, maximum: 100, multipleOf: 0.01, nullable: true }) oxygenSaturationPercent?: number | null;
}
export class VitalSignsQueryDto extends MeasurementQueryDto {
  @Allow() @ApiPropertyOptional({ enum: VITAL_METRICS }) metric?: string;
}
export class VitalSignDto extends MeasurementMetadataDto {
  @ApiProperty({ type: Number, nullable: true }) heartRateBpm!: number | null;
  @ApiProperty({ type: Number, nullable: true }) systolicMmHg!: number | null;
  @ApiProperty({ type: Number, nullable: true }) diastolicMmHg!: number | null;
  @ApiProperty({ type: Number, nullable: true }) bodyTemperatureCelsius!: number | null;
  @ApiProperty({ type: Number, nullable: true }) respiratoryRatePerMin!: number | null;
  @ApiProperty({ type: Number, nullable: true }) oxygenSaturationPercent!: number | null;
}
export class VitalSignsEnvelopeDto {
  @ApiProperty({ type: VitalSignDto }) data!: VitalSignDto;
}
export class VitalSignsListDto {
  @ApiProperty({ type: [VitalSignDto] }) data!: VitalSignDto[];
  @ApiProperty({ type: MeasurementPageMetaDto }) meta!: MeasurementPageMetaDto;
}
