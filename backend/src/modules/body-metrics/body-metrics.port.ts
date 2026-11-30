import { MeasurementRepository } from '../../common/measurements/measurement.js';
export interface BodyValues { heightCm: number | null; weightKg: number | null; bmi: number | null }
export abstract class BodyMetricsRepository extends MeasurementRepository<BodyValues> {}
