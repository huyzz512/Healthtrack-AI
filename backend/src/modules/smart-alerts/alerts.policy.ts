import { invalid, member, object, resourceError } from '../../common/validation/health-input.js';
import { VITAL_LIMITS } from '../vital-signs/vital-signs.port.js';
export const ALERT_POLICY = 'personal-threshold-info-v1';
export const ALERT_WINDOW = 24 * 60 * 60 * 1000;
export const ALERT_METRICS = Object.keys(VITAL_LIMITS) as (keyof typeof VITAL_LIMITS)[];
export type AlertMetric = keyof typeof VITAL_LIMITS;
export const ALERT_UNITS: Record<AlertMetric, string> = {
  heartRateBpm: 'bpm',
  systolicMmHg: 'mmHg',
  diastolicMmHg: 'mmHg',
  bodyTemperatureCelsius: '°C',
  respiratoryRatePerMin: 'breaths/min',
  oxygenSaturationPercent: '%'
};
export function boolean(value: unknown): boolean {
  if (typeof value !== 'boolean')
    return invalid();
  return value;
}
export function bounds(metric: AlertMetric, lower: unknown, upper: unknown) {
  const [min, max, integer] = VITAL_LIMITS[metric];
  for (const value of [lower, upper])
    if (value !== null && (typeof value !== 'number' || !Number.isFinite(value) || value < min || value > max || (integer ? !Number.isInteger(value) : !/^\d+(?:\.\d{1,2})?$/.test(String(value)))))
      return invalid();
  if (lower === null && upper === null || lower !== null && upper !== null && (lower as number) >= (upper as number))
    return invalid();
  return { lower: lower as number | null, upper: upper as number | null };
}
export function policy(value: unknown) {
  if (value !== ALERT_POLICY)
    throw resourceError(409, 'SMART_ALERT_POLICY_CHANGED');
  return ALERT_POLICY;
}
export function createRule(input: unknown) {
  const r = object(input, ['metric', 'lower', 'upper', 'policyVersion', 'notificationsEnabled']);
  const metric = member(r.metric, ALERT_METRICS);
  return {
    metric,
    ...bounds(metric, r.lower, r.upper),
    policyVersion: policy(r.policyVersion),
    notificationsEnabled: boolean(r.notificationsEnabled)
  };
}
export function alertQuery(input: unknown) {
  const r = object(input, ['page', 'pageSize', 'status', 'validity']);
  const page = (v: unknown, d: number, max: number) => {
    if (v === undefined)
      return d;
    if (typeof v !== 'string' || !/^\d{1,7}$/.test(v) || Number(v) < 1 || Number(v) > max)
      return invalid();
    return Number(v);
  };
  return {
    page: page(r.page, 1, 1000000),
    pageSize: page(r.pageSize, 20, 100),
    status: r.status === undefined ? null : member(r.status, ['ACTIVE', 'ACKNOWLEDGED', 'DISMISSED']),
    validity: r.validity === undefined ? null : member(r.validity, ['VALID', 'INVALIDATED'])
  };
}
export function matches(value: number | null, lower: number | null, upper: number | null) { return value !== null && (lower !== null && value < lower || upper !== null && value > upper); }
