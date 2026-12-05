import type { Observation } from './activity.port.js';
import { error, hundredths } from './activity.input.js';
export type Metric = 'STEPS' | 'ACTIVE_MINUTES' | 'WORKOUT_SESSIONS' | 'DISTANCE' | 'CALORIES_BURNED';
export interface Quantity {
  state: string; value: number | null; exactValue: { numerator: string; denominator: string } | null;
  observationCount: number; excludedCount: number; conflictingCount: number; crossingBoundaryCount: number; missingValueCount: number;
}
export function display(n: bigint, d: bigint): number {
  const scaled = (n * 100n + d / 2n) / d, fraction = String(scaled % 100n).padStart(2, '0').replace(/0+$/, '');
  const raw = `${scaled / 100n}${fraction ? `.${fraction}` : ''}`, value = Number(raw);
  if (!Number.isSafeInteger(Number(scaled / 100n)) || String(value) !== raw) return error('ACTIVITY_QUERY_LIMIT_EXCEEDED');
  return value;
}
export function metric(rows: Observation[], kind: Metric, from: bigint, to: bigint, complete = true): Quantity {
  const base: Quantity = { state: 'NO_DATA', value: null, exactValue: null, observationCount: 0, excludedCount: 0, conflictingCount: 0, crossingBoundaryCount: 0, missingValueCount: 0 };
  const valid: Observation[] = [];
  for (const row of rows) {
    if (!row.valid || row.end === null || row.end <= row.start) { base.excludedCount++; continue; }
    if (kind === 'WORKOUT_SESSIONS' && (row.start < from || row.start >= to)) continue;
    if (row.start < to && row.end > from) valid.push(row);
  }
  base.observationCount = valid.length;
  if (!valid.length) return { ...base, state: !complete || base.excludedCount ? 'PARTIAL' : 'NO_DATA' };
  valid.sort((a, b) => a.start < b.start ? -1 : a.start > b.start ? 1 : a.id.localeCompare(b.id));
  const conflicts = new Set<string>(); let high = valid[0]!;
  for (const row of valid.slice(1)) {
    if (row.start < high.end!) { conflicts.add(row.id); conflicts.add(high.id); }
    if (row.end! > high.end!) high = row;
  }
  let numerator = 0n, denominator = 1n;
  if (kind === 'ACTIVE_MINUTES') {
    denominator = 60_000_000_000n;
    let start: bigint | null = null, end = from;
    for (const row of valid) {
      const left = row.start > from ? row.start : from, right = row.end! < to ? row.end! : to;
      if (start === null) { start = left; end = right; }
      else if (left > end) { numerator += end - start; start = left; end = right; }
      else if (right > end) end = right;
    }
    numerator += end - start!;
  } else if (kind === 'WORKOUT_SESSIONS') {
    numerator = BigInt(valid.length); base.conflictingCount = conflicts.size;
  } else {
    denominator = kind === 'STEPS' ? 1n : 100n; base.conflictingCount = conflicts.size;
    for (const row of valid) {
      if (row.start < from || row.end! > to) base.crossingBoundaryCount++;
      const value = kind === 'STEPS' ? row.steps : kind === 'DISTANCE' ? row.distance : row.kcal;
      if (value === null) base.missingValueCount++;
      else numerator += kind === 'STEPS' ? BigInt(value) : hundredths(value);
    }
  }
  const state = base.conflictingCount ? 'CONFLICTED' : !complete || base.excludedCount || base.crossingBoundaryCount || base.missingValueCount ? 'PARTIAL' : 'AVAILABLE';
  return state === 'AVAILABLE' ? { ...base, state, value: display(numerator, denominator), exactValue: { numerator: numerator.toString(), denominator: denominator.toString() } } : { ...base, state };
}
export function achievement(quantity: Quantity, target: number) {
  if (!quantity.exactValue) return { actualValue: null, exactValue: null, remainingValue: null, completionPercent: null };
  const n = BigInt(quantity.exactValue.numerator), d = BigInt(quantity.exactValue.denominator), t = hundredths(target);
  const remaining = t * d - n * 100n;
  return { actualValue: quantity.value, exactValue: quantity.exactValue, remainingValue: display(remaining > 0n ? remaining : 0n, 100n * d), completionPercent: n * 100n >= t * d ? 100 : display(n * 10_000n, d * t) };
}
