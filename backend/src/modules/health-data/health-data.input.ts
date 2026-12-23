import { invalid, member, object, uuid } from '../../common/validation/health-input.js';
import { SOURCES, VITAL_METRICS } from '../../common/measurements/measurement.js';
import { nanos, sourceId } from '../health-sync/health-sync.input.js';

export const CATEGORIES = ['body-metrics', 'vital-signs', 'activity', 'sleep'] as const;
export type Category = typeof CATEGORIES[number];
export const KINDS = ['BODY_METRIC','VITAL_SIGN','WORKOUT','SLEEP_SESSION','HC_WEIGHT','HC_HEIGHT','HC_HEART_RATE','HC_STEPS','HC_SLEEP','HC_EXERCISE'] as const;
export type Kind = typeof KINDS[number];
export interface HistoryInput {
  from: bigint; to: bigint; page: number; pageSize: number; metric: string | null;
  sourceType: string | null; source: { connectionId: string; sourceApp: string } | null;
}
const filters = { 'body-metrics': ['WEIGHT','HEIGHT','BMI'], 'vital-signs': VITAL_METRICS, activity: ['STEPS','EXERCISE'], sleep: [] };
const page = (value: unknown, fallback: number, maximum: number) => {
  if (value === undefined) return fallback;
  if (typeof value !== 'string' || !/^[1-9]\d{0,6}$/.test(value) || Number(value) > maximum) return invalid();
  return Number(value);
};
export function historyInput(category: Category, input: unknown): HistoryInput {
  const raw = object(input, ['from','to','page','pageSize','sourceType','connectionId','sourceApp', ...(category === 'sleep' ? [] : ['metric'])]);
  const from = nanos(raw.from), to = nanos(raw.to);
  if (from >= to || to - from > 366n * 86_400_000_000_000n) return invalid();
  const sourceType = raw.sourceType === undefined ? null : member(raw.sourceType, SOURCES);
  let source: HistoryInput['source'] = null;
  if (Object.hasOwn(raw, 'connectionId') || Object.hasOwn(raw, 'sourceApp')) {
    if (sourceType !== 'HEALTH_CONNECT') return invalid();
    source = { connectionId: uuid(raw.connectionId), sourceApp: sourceId(raw.sourceApp) };
  }
  return { from, to, page: page(raw.page, 1, 1_000_000), pageSize: page(raw.pageSize, 20, 100),
    sourceType, source, metric: raw.metric === undefined ? null : member(raw.metric, filters[category]) };
}
