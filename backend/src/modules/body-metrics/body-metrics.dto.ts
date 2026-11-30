import { ApiProperty, ApiPropertyOptional } from '@nestjs/swagger';
import { Allow } from 'class-validator';
import { MeasurementMetadataDto, MeasurementPageMetaDto, MeasurementQueryDto, MeasurementVersionDto, UTC_INPUT } from '../../common/measurements/measurement.dto.js';


export class BodyMetricsCreateDto {
  @Allow() @ApiProperty({ ...UTC_INPUT, description: 'Non-future UTC instant; zero to three fractional digits; Z required.' }) measuredAt!: string;
  @Allow() @ApiProperty({ type: Number, minimum: 80, maximum: 250, multipleOf: 0.01 }) heightCm!: number;
  @Allow() @ApiProperty({ type: Number, minimum: 5, maximum: 300, multipleOf: 0.01 }) weightKg!: number;
}
export class BodyMetricsPatchDto extends MeasurementVersionDto {
  @Allow() @ApiPropertyOptional(UTC_INPUT) measuredAt?: string;
  @Allow() @ApiPropertyOptional({ type: Number, minimum: 80, maximum: 250, multipleOf: 0.01 }) heightCm?: number;
  @Allow() @ApiPropertyOptional({ type: Number, minimum: 5, maximum: 300, multipleOf: 0.01 }) weightKg?: number;
}
export class BodyMetricsQueryDto extends MeasurementQueryDto {

}
export class BodyMetricDto extends MeasurementMetadataDto {
  @ApiProperty({ type: Number, nullable: true }) heightCm!: number | null;
  @ApiProperty({ type: Number, nullable: true }) weightKg!: number | null;
  @ApiProperty({ type: Number, nullable: true, description: 'Server-calculated kg/m², decimal half-up to two places; no clinical classification.' }) bmi!: number | null;
}
export class BodyMetricsEnvelopeDto {
  @ApiProperty({ type: BodyMetricDto }) data!: BodyMetricDto;
}
export class BodyMetricsListDto {
  @ApiProperty({ type: [BodyMetricDto] }) data!: BodyMetricDto[];
  @ApiProperty({ type: MeasurementPageMetaDto }) meta!: MeasurementPageMetaDto;
}
