import { Inject, Injectable } from '@nestjs/common';
import { MeasurementApplicationService, MeasurementClock, metricInvalid, reading } from '../../common/measurements/measurement.js';
import { AuthApplicationService } from '../auth/auth.service.js';
import { BodyMetricsRepository } from './body-metrics.port.js';
import type { BodyValues } from './body-metrics.port.js';

// Positive integer arithmetic implements decimal half-up, including midpoints.
export function calculateBmi(heightCm: number, weightKg: number): number {
  const height = BigInt(Math.round(heightCm * 100)), weight = BigInt(Math.round(weightKg * 100));
  const numerator = weight * 100000000n, denominator = height * height;
  return Number((2n * numerator + denominator) / (2n * denominator)) / 100;
}
@Injectable()
export class BodyMetricsApplicationService extends MeasurementApplicationService<BodyValues> {
  protected readonly fields = ['heightCm', 'weightKg'];
  constructor(@Inject(AuthApplicationService) auth: AuthApplicationService, @Inject(BodyMetricsRepository) repository: BodyMetricsRepository, @Inject(MeasurementClock) clock: MeasurementClock) { super(auth, repository, clock); }
  protected values(raw: Record<string, unknown>, current?: BodyValues): BodyValues {
    const height = Object.hasOwn(raw, 'heightCm') ? raw.heightCm : current?.heightCm;
    const weight = Object.hasOwn(raw, 'weightKg') ? raw.weightKg : current?.weightKg;
    if (height === null || height === undefined || weight === null || weight === undefined) return metricInvalid();
    const heightCm = reading(height, 80, 250), weightKg = reading(weight, 5, 300);
    return { heightCm, weightKg, bmi: calculateBmi(heightCm, weightKg) };
  }
}
