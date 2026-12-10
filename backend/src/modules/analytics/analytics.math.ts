import { resourceError } from '../../common/validation/health-input.js';
import { instant } from '../activity/activity.input.js';
import type { DayWindow } from './analytics.input.js';
import { wireWindow } from './analytics.input.js';
export interface Point {
  id: string;
  at: bigint;
  value: number | null;
  valid: boolean;
  category?: string;
  conflicted?: boolean;
}
export interface Exact {
  numerator: string;
  denominator: string;
}
export interface Bucket {
  date: string;
  from: string;
  to: string;
  observedTo: string | null;
  state: string;
  observationCount: number;
  excludedCount: number;
  value: number | null;
  exactValue: Exact | null;
  min: number | null;
  max: number | null;
  latest: number | null;
  latestAt: string | null;
  counts: Record<string, number> | null;
  latestMood: string | null;
}
export function rational(value: number): {
  n: bigint;
  d: bigint;
} {
  if (!Number.isFinite(value) || value < 0)
    throw new Error('Invalid bounded quantity');
  const [mantissa, exp = '0'] = String(value).split('e'), [whole, fraction = ''] = mantissa!.split('.');
  let n = BigInt(whole! + fraction), scale = fraction.length - Number(exp);
  if (scale < 0) {
    n *= 10n ** BigInt(-scale);
    scale = 0;
  }
  return { n, d: 10n ** BigInt(scale) };
}
export function rounded(n: bigint, d: bigint): number {
  const scaled = (n * 100n + d / 2n) / d, frac = String(scaled % 100n).padStart(2, '0').replace(/0+$/, ''), raw = `${scaled / 100n}${frac ? '.' + frac : ''}`, value = Number(raw);
  if (!Number.isSafeInteger(Number(scaled / 100n)) || String(value) !== raw)
    throw resourceError(422, 'ANALYTICS_QUERY_LIMIT_EXCEEDED');
  return value;
}
export function emptyBucket(day: DayWindow, state = 'NO_DATA'): Bucket {
  return {
    ...wireWindow(day),
    state,
    observationCount: 0,
    excludedCount: 0,
    value: null,
    exactValue: null,
    min: null,
    max: null,
    latest: null,
    latestAt: null,
    counts: null,
    latestMood: null
  };
}
export function numericBucket(day: DayWindow, points: Point[], mode: 'MEAN' | 'SUM' | 'COUNTS', labels: readonly string[] = [], complete = true): Bucket {
  const base = emptyBucket(day);
  if (day.observedTo === null)
    return { ...base, state: 'OUTSIDE_RANGE' };
  const rows = points.filter(p => p.at >= day.from && p.at < day.observedTo!).sort((a, b) => a.at === b.at ? b.id.localeCompare(a.id) : a.at > b.at ? -1 : 1);
  const valid = rows.filter(p => p.valid && (mode === 'COUNTS' ? !!p.category && labels.includes(p.category) : p.value !== null && Number.isFinite(p.value) && p.value >= 0));
  base.observationCount = valid.length;
  base.excludedCount = rows.length - valid.length;
  base.state = rows.some(p => p.conflicted) ? 'CONFLICTED' : !complete || base.excludedCount ? 'PARTIAL' : !valid.length ? 'NO_DATA' : 'AVAILABLE';
  if (base.state !== 'AVAILABLE')
    return base;
  if (mode === 'COUNTS') {
    base.counts = Object.fromEntries(labels.map(l => [l, 0]));
    for (const p of valid)
      base.counts[p.category!]!++;
    base.latestMood = valid[0]!.category!;
    base.latestAt = instant(valid[0]!.at);
    return base;
  }
  const exact = valid.map(p => rational(p.value!)), denominator = exact.reduce((a, b) => a > b.d ? a : b.d, 1n), sum = exact.reduce((a, b) => a + b.n * (denominator / b.d), 0n), d = denominator * (mode === 'MEAN' ? BigInt(valid.length) : 1n);
  base.value = rounded(sum, d);
  base.exactValue = { numerator: String(sum), denominator: String(d) };
  if (labels.length) {
    base.counts = Object.fromEntries(labels.map(l => [l, 0]));
    for (const p of valid)
      if (p.category && p.category in base.counts)
        base.counts[p.category]!++;
  }
  const values = valid.map(p => p.value!);
  const minimum = values.reduce((a, b) => a < b ? a : b), maximum = values.reduce((a, b) => a > b ? a : b);
  const display = (v: number) => { const r = rational(v); return rounded(r.n, r.d); };
  base.min = display(minimum);
  base.max = display(maximum);
  base.latest = display(values[0]!);
  base.latestAt = instant(valid[0]!.at);
  return base;
}
export function goalCompletion(periods: {
  state: string;
  completionPercent: number | null;
  actualValue: number | null;
  targetValue: number;
  exactValue: Exact | null;
}[]) {
  const available = periods.filter(p => p.state === 'AVAILABLE' && p.exactValue !== null), achieved = available.filter(p => {
    const t = rational(p.targetValue);
    return BigInt(p.exactValue!.numerator) * t.d >= t.n * BigInt(p.exactValue!.denominator);
  }).length;
  return {
    availablePeriods: available.length,
    achievedPeriods: achieved,
    completionPercent: available.length ? rounded(BigInt(achieved) * 100n, BigInt(available.length)) : null
  };
}
