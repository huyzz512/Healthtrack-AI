import { calendar, invalid, member, object, resourceError, text, uuid } from '../../common/validation/health-input.js';
import { instant as manualInstant } from '../../common/measurements/measurement.js';
import { localDayExists, localTime, firstWallInstant } from '../../common/time/local-day.js';
import { digest, nanos, instant, integer, pagination } from '../health-sync/health-sync.input.js';
export { digest, nanos, instant, integer, pagination, manualInstant };
export const ACTIVITIES = ['WALKING', 'RUNNING', 'CYCLING', 'SWIMMING', 'STRENGTH_TRAINING', 'YOGA', 'OTHER'] as const;
export const GOALS = ['STEPS', 'ACTIVE_MINUTES', 'WORKOUT_SESSIONS', 'DISTANCE', 'CALORIES_BURNED'] as const;
export type GoalType = typeof GOALS[number];
export const UNITS: Record<GoalType, string> = { STEPS: 'STEPS', ACTIVE_MINUTES: 'MINUTES', WORKOUT_SESSIONS: 'SESSIONS', DISTANCE: 'METERS', CALORIES_BURNED: 'KCAL' };
export type SourcePolicy = { sourceType: 'USER_INPUT' } | { sourceType: 'HEALTH_CONNECT'; connectionId: string; sourceApp: string };
export const error = (code = 'ACTIVITY_ENTRY_INVALID'): never => { throw resourceError(422, code); };
export const missing = (): never => { throw resourceError(404, 'RESOURCE_NOT_FOUND'); };
export const conflict = (): never => { throw resourceError(409, 'VERSION_CONFLICT'); };
export const LIMIT = 100_000;
export const nsNow = (value: Date) => BigInt(value.getTime()) * 1_000_000n;
export function amount(value: unknown, positive = false, integral = false): number {
  if (typeof value !== 'number' || !Number.isFinite(value)) return invalid();
  if (value < (positive ? 0.01 : 0) || value > 9_999_999_999.99 || !/^\d+(?:\.\d{1,2})?$/.test(String(value)) || (integral && !Number.isInteger(value))) return error();
  return Object.is(value, -0) ? 0 : value;
}
export function hundredths(value: number): bigint { const [whole, fraction = ''] = String(amount(value)).split('.'); return BigInt(whole!) * 100n + BigInt(fraction.padEnd(2, '0')); }
export function source(value: unknown): SourcePolicy {
  const raw = object(value, ['sourceType', 'connectionId', 'sourceApp']);
  if (raw.sourceType === 'USER_INPUT') { object(raw, ['sourceType']); return { sourceType: 'USER_INPUT' }; }
  if (raw.sourceType !== 'HEALTH_CONNECT') return invalid();
  const app = text(raw.sourceApp, 255); if (!app || app !== app.trim()) return invalid();
  return { sourceType: 'HEALTH_CONNECT', connectionId: uuid(raw.connectionId), sourceApp: app };
}
export function zone(value: unknown): string {
  if (typeof value !== 'string' || value.length > 100 || (value.toUpperCase() !== 'UTC' && !value.includes('/'))) return error();
  try { return new Intl.DateTimeFormat('en', { timeZone: value }).resolvedOptions().timeZone; } catch { return error(); }
}
export function date(value: unknown): string { return calendar(value) ?? invalid(); }
export function shift(day: string, days: number): string {
  const value = new Date(Date.parse(`${day}T00:00:00Z`) + days * 86_400_000).toISOString();
  if (!/^(?!0000)\d{4}-/.test(value)) return error(); return value.slice(0, 10);
}
export function periodStart(day: string, period: string): string {
  return period === 'DAILY' ? day : shift(day, -((new Date(`${day}T00:00:00Z`).getUTCDay() + 6) % 7));
}
// Find the first instant of a calendar day; a midnight gap starts later that day.
// Verify offsets around it and binary search the transition for second precision.
export function dayStart(day: string, timezone: string): bigint {
  if (!localDayExists(day, timezone)) return error();
  const midnight = firstWallInstant(day, '00:00', timezone);
  let upper = midnight?.getTime();
  if (upper === undefined) for (let h = 1; h < 24; h++) { const found = firstWallInstant(day, `${String(h).padStart(2, '0')}:00`, timezone); if (found) { upper = found.getTime(); break; } }
  if (upper === undefined) return error();
  let lower = Math.max(upper - 172_800_000, Date.parse('0001-01-01T00:00:00Z'));
  while (upper - lower > 1) { const mid = Math.floor((lower + upper) / 2); if (localTime(new Date(mid), timezone).date < day) lower = mid; else upper = mid; }
  const ns = BigInt(upper) * 1_000_000n; if (ns < nanos('0001-01-01T00:00:00Z') || ns > nanos('9999-12-31T23:59:59.999999999Z')) return error(); return ns;
}
export interface GoalConfig { type: GoalType; targetValue: number; unit: string; period: 'DAILY' | 'WEEKLY'; timezone: string; startDate: string; endDate: string | null; source: SourcePolicy; status: 'ACTIVE' | 'PAUSED' | 'ENDED' }
export function goalConfig(raw: Record<string, unknown>): GoalConfig {
  const type = member(raw.type, GOALS), unit = member(raw.unit, [UNITS[type]]), period = member(raw.period, ['DAILY', 'WEEKLY'] as const);
  const timezone = zone(raw.timezone), startDate = date(raw.startDate), endDate = raw.endDate === null || raw.endDate === undefined ? null : date(raw.endDate);
  const targetValue = amount(raw.targetValue, true, type === 'STEPS' || type === 'WORKOUT_SESSIONS');
  if (endDate !== null && endDate < startDate) return error();
  dayStart(startDate, timezone); dayStart(shift(periodStart(endDate ?? startDate, period), period === 'DAILY' ? 1 : 7), timezone);
  const policy = source(raw.source);
  if (policy.sourceType === 'HEALTH_CONNECT' && ['DISTANCE', 'CALORIES_BURNED'].includes(type)) return error('ACTIVITY_SOURCE_UNAVAILABLE');
  return { type, unit, period, timezone, startDate, endDate, targetValue, source: policy, status: member(raw.status ?? 'ACTIVE', ['ACTIVE', 'PAUSED', 'ENDED'] as const) };
}
export const WORKOUT_FIELDS = ['activityType', 'startedAt', 'durationSeconds', 'note', 'distanceMeters', 'caloriesBurnedKcal', 'steps'] as const;
export function workoutInput(raw: Record<string, unknown>, now: Date) {
  const activityType = member(raw.activityType, ACTIVITIES), startedAt = manualInstant(raw.startedAt), durationSeconds = integer(raw.durationSeconds, 1, 604800);
  const endedAt = new Date(startedAt.getTime() + durationSeconds * 1000);
  if (endedAt > now || endedAt.toISOString().length !== 24) return error();
  const note = raw.note == null ? null : text(raw.note, 1000).trim() || null;
  return { activityType, startedAt, endedAt, durationSeconds, note,
    distanceMeters: raw.distanceMeters == null ? null : amount(raw.distanceMeters), caloriesBurnedKcal: raw.caloriesBurnedKcal == null ? null : amount(raw.caloriesBurnedKcal),
    steps: raw.steps == null ? null : integer(raw.steps, 0) };
}
export function range(raw: Record<string, unknown>) {
  const from = nanos(raw.from), to = nanos(raw.to); if (from >= to || to - from > 366n * 86_400_000_000_000n) return error(); return { from, to };
}
