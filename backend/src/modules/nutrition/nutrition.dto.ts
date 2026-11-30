import { ApiProperty, ApiPropertyOptional } from '@nestjs/swagger';
import { Allow } from 'class-validator';
import { MEALS } from '../../common/journals/journal.js';
import type { Meal } from '../../common/journals/journal.js';
import { DATE_INPUT, JournalMetadataDto, JournalQueryDto } from '../../common/journals/journal.dto.js';
import { MeasurementPageMetaDto, MeasurementVersionDto, UTC_INPUT } from '../../common/measurements/measurement.dto.js';
const PORTION = { type: Number, minimum: 0.01, maximum: 99999999.99, multipleOf: 0.01 } as const;
const CALORIES = { type: Number, minimum: 0, maximum: 99999999.99, multipleOf: 0.01, description: 'Total kcal for the entered portion, not per-unit energy.' } as const;
export class FoodCreateDto {
  @Allow() @ApiProperty({ maxLength: 150, minLength: 1 }) foodName!: string;
  @Allow() @ApiProperty(PORTION) portion!: number;
  @Allow() @ApiProperty({ enum: ['G', 'ML', 'SERVING'] }) portionUnit!: string;
  @Allow() @ApiProperty(CALORIES) caloriesKcal!: number;
  @Allow() @ApiProperty({ enum: MEALS }) mealType!: Meal;
  @Allow() @ApiProperty({ ...UTC_INPUT, description: 'Nonfuture captured consumption time; retained across offline retries.' }) consumedAt!: string;
}
export class FoodPatchDto extends MeasurementVersionDto {
  @Allow() @ApiPropertyOptional({ maxLength: 150, minLength: 1 }) foodName?: string;
  @Allow() @ApiPropertyOptional(PORTION) portion?: number;
  @Allow() @ApiPropertyOptional({ enum: ['G', 'ML', 'SERVING'] }) portionUnit?: string;
  @Allow() @ApiPropertyOptional(CALORIES) caloriesKcal?: number;
  @Allow() @ApiPropertyOptional({ enum: MEALS }) mealType?: Meal;
  @Allow() @ApiPropertyOptional(UTC_INPUT) consumedAt?: string;
}
export class FoodQueryDto extends JournalQueryDto {
  @Allow() @ApiPropertyOptional({ enum: MEALS }) mealType?: Meal;
}
export class FoodDto extends JournalMetadataDto {
  @ApiProperty() foodName!: string;
  @ApiProperty({ type: Number, description: 'Original stored value, including unmodified legacy values.' }) portion!: number;
  @ApiProperty({ description: 'New writes: G/ML/SERVING. Legacy arbitrary units preserved.' }) portionUnit!: string;
  @ApiProperty({ type: Number, description: 'Total kcal for portion. Original legacy values preserved.' }) caloriesKcal!: number;
  @ApiProperty({ enum: MEALS }) mealType!: Meal;
  @ApiProperty({ format: 'date-time' }) consumedAt!: string;
}
export class FoodEnvelopeDto { @ApiProperty({ type: FoodDto }) data!: FoodDto; }
export class FoodListDto {
  @ApiProperty({ type: [FoodDto] }) data!: FoodDto[];
  @ApiProperty({ type: MeasurementPageMetaDto }) meta!: MeasurementPageMetaDto;
}
export class MealTotalDto {
  @ApiProperty({ enum: MEALS }) mealType!: Meal;
  @ApiProperty({ type: Number, minimum: 0, multipleOf: 0.01 }) caloriesKcal!: number;
  @ApiProperty({ type: 'integer', minimum: 0 }) entryCount!: number;
}
export class FoodSummaryDto {
  @ApiProperty(DATE_INPUT) date!: string;
  @ApiProperty() timezone!: string;
  @ApiProperty({ type: Number, minimum: 0, multipleOf: 0.01 }) totalCaloriesKcal!: number;
  @ApiProperty({ type: 'integer', minimum: 0 }) entryCount!: number;
  @ApiProperty({ type: [MealTotalDto], minItems: 4, maxItems: 4, description: 'BREAKFAST, LUNCH, DINNER, SNACK; includes empty meals.' }) meals!: MealTotalDto[];
}
export class FoodSummaryEnvelopeDto { @ApiProperty({ type: FoodSummaryDto }) data!: FoodSummaryDto; }
