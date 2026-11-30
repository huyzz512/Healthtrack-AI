import { MeasurementRepository } from '../../common/measurements/measurement.js';
export interface VitalValues {
  heartRateBpm: number | null; systolicMmHg: number | null; diastolicMmHg: number | null;
  bodyTemperatureCelsius: number | null; respiratoryRatePerMin: number | null; oxygenSaturationPercent: number | null;
}
export const VITAL_LIMITS = {
  heartRateBpm: [20, 250, true], systolicMmHg: [50, 260, true], diastolicMmHg: [30, 180, true],
  bodyTemperatureCelsius: [30, 45, false], respiratoryRatePerMin: [4, 60, false], oxygenSaturationPercent: [50, 100, false],
} as const;
export abstract class VitalSignsRepository extends MeasurementRepository<VitalValues> {}
