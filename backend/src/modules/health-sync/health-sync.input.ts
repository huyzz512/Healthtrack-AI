import { createHash } from 'node:crypto';
import { invalid, member, object, resourceError, text, uuid } from '../../common/validation/health-input.js';

export const SYNC_TYPES = ['STEPS', 'HEART_RATE', 'SLEEP', 'EXERCISE', 'WEIGHT', 'HEIGHT'] as const;
export type SyncType = typeof SYNC_TYPES[number];
export const POLICY = 'health-connect-upload-v1';
export const MAX_SEQUENCE = Number.MAX_SAFE_INTEGER - 1;
export const RECORD_BYTES = 524_288;
export const DAY_NS = 86_400_000_000_000n;
export function rejected(): never { throw resourceError(422, 'HEALTH_SYNC_REJECTED'); }
export function conflict(): never { throw resourceError(409, 'VERSION_CONFLICT'); }
export function integer(value: unknown, min = 0, max = 2_147_483_647): number {
  if (typeof value !== 'number' || !Number.isSafeInteger(value) || value < min || value > max) return invalid();
  return value;
}
export function recordType(value: unknown): SyncType { return member(value, SYNC_TYPES); }
export function types(value: unknown): SyncType[] {
  if (!Array.isArray(value) || value.length > SYNC_TYPES.length) return invalid();
  const result = value.map(recordType); if (new Set(result).size !== result.length) return invalid();
  return result.sort();
}
export function sourceId(value: unknown): string {
  const result = text(value, 255); if (!result.length || result !== result.trim()) return invalid(); return result;
}
// Millisecond Date is used only for the integral second. Fractional source
// precision and all comparisons are kept in integer nanoseconds.
export function nanos(value: unknown): bigint {
  if (typeof value !== 'string') return invalid();
  const match = /^(?!0000)([0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2})(?:\.([0-9]{1,9}))?Z$/.exec(value);
  if (!match) return invalid();
  const date = new Date(`${match[1]}Z`);
  if (!Number.isFinite(date.getTime()) || date.toISOString().slice(0, 19) !== match[1]) return invalid();
  return BigInt(date.getTime()) * 1_000_000n + BigInt((match[2] ?? '').padEnd(9, '0'));
}
export function instant(ns: bigint): string {
  let seconds = ns / 1_000_000_000n, fraction = ns % 1_000_000_000n;
  if (fraction < 0n) { seconds--; fraction += 1_000_000_000n; }
  return `${new Date(Number(seconds * 1000n)).toISOString().slice(0, 19)}.${String(fraction).padStart(9, '0')}Z`;
}
function stable(value: unknown): unknown {
  if (Array.isArray(value)) return value.map(stable);
  if (value && typeof value === 'object') return Object.fromEntries(Object.entries(value).sort(([a], [b]) => a.localeCompare(b)).map(([key, item]) => [key, stable(item)]));
  return value;
}
export function digest(value: unknown): string { return createHash('sha256').update(JSON.stringify(stable(value))).digest('hex'); }
// Normalize known wire instants without turning malformed per-item values into
// an envelope error. Source identifiers and array order are never rewritten.
export function batchDigest(raw: Record<string, unknown>): string {
  function normalize(value: unknown, key = ''): unknown {
    if (['sourceModifiedAt', 'time', 'startTime', 'endTime'].includes(key) && typeof value === 'string') {
      try { return instant(nanos(value)); } catch { return value; }
    }
    if (['changeId', 'snapshotId'].includes(key) && typeof value === 'string') return value.toLowerCase();
    if (Array.isArray(value)) return value.map(item => normalize(item));
    if (value && typeof value === 'object') return Object.fromEntries(Object.entries(value).map(([name, item]) => [name, normalize(item, name)]));
    return value;
  }
  return digest(normalize(raw));
}
function finite(value: unknown, min: number, max: number, inclusive = true): number {
  if (typeof value !== 'number' || !Number.isFinite(value) || value > max || (inclusive ? value < min : value <= min)) return rejected();
  return Object.is(value, -0) ? 0 : value;
}
export interface Observation {
  sourceRecordId: string; sourceApp: string; sourceDeviceType: number | null;
  sourceModifiedNs: bigint; eventStartNs: bigint; eventEndNs: bigint | null;
  payload: Record<string, unknown>; payloadDigest: string;
}
export function observation(type: SyncType, raw: Record<string, unknown>, now: bigint): Observation {
  object(raw, ['changeId', 'operation', 'sourceRecordId', 'sourceApp', 'sourceDeviceType', 'sourceModifiedAt', 'payload']);
  const sourceRecordId = sourceId(raw.sourceRecordId), sourceApp = sourceId(raw.sourceApp);
  const sourceDeviceType = raw.sourceDeviceType === null ? null : integer(raw.sourceDeviceType);
  const sourceModifiedNs = nanos(raw.sourceModifiedAt);
  const payloadFields = type === 'WEIGHT' ? ['time', 'weightKg'] : type === 'HEIGHT' ? ['time', 'heightCm']
    : ['startTime', 'endTime', type === 'STEPS' ? 'count' : type === 'HEART_RATE' ? 'samples' : type === 'SLEEP' ? 'stages' : 'exerciseTypeCode'];
  const input = object(raw.payload, payloadFields);
  const point = type === 'WEIGHT' || type === 'HEIGHT';
  const eventStartNs = nanos(input[point ? 'time' : 'startTime']), eventEndNs = point ? null : nanos(input.endTime);
  if (sourceModifiedNs > now || eventStartNs > now || (eventEndNs !== null && (eventEndNs > now || eventStartNs >= eventEndNs))) return rejected();
  const payload: Record<string, unknown> = point ? { time: instant(eventStartNs) } : { startTime: instant(eventStartNs), endTime: instant(eventEndNs!) };
  if (type === 'WEIGHT') payload.weightKg = finite(input.weightKg, 0, 1000, false);
  else if (type === 'HEIGHT') payload.heightCm = finite(input.heightCm, 0, 300, false);
  else if (type === 'STEPS') payload.count = integer(input.count, 0, Number.MAX_SAFE_INTEGER);
  else if (type === 'EXERCISE') payload.exerciseTypeCode = integer(input.exerciseTypeCode);
  else if (type === 'HEART_RATE') {
    if (!Array.isArray(input.samples) || !input.samples.length) return rejected();
    let previous = eventStartNs;
    payload.samples = input.samples.map(sample => {
      const row = object(sample, ['time', 'bpm']), time = nanos(row.time);
      if (time < previous || time > eventEndNs!) return rejected(); previous = time;
      return { time: instant(time), bpm: integer(row.bpm, 0, 1000) };
    });
  } else {
    if (!Array.isArray(input.stages)) return invalid();
    let previousEnd = eventStartNs;
    payload.stages = input.stages.map(stage => {
      const row = object(stage, ['startTime', 'endTime', 'stageCode']), start = nanos(row.startTime), end = nanos(row.endTime);
      if (start < previousEnd || end > eventEndNs! || start >= end) return rejected(); previousEnd = end;
      return { startTime: instant(start), endTime: instant(end), stageCode: integer(row.stageCode) };
    });
  }
  const values = { sourceApp, sourceDeviceType, payload };
  return { sourceRecordId, sourceApp, sourceDeviceType, sourceModifiedNs, eventStartNs, eventEndNs, payload, payloadDigest: digest(values) };
}
export interface Change { changeId: string; operation: 'UPSERT' | 'DELETE' | 'SKIP'; sourceRecordId: string; raw: Record<string, unknown> }
export function changes(value: unknown): Change[] {
  if (!Array.isArray(value) || value.length > 100) return invalid();
  const ids = new Set<string>();
  return value.map(item => {
    const raw = object(item, ['changeId', 'operation', 'sourceRecordId', 'sourceApp', 'sourceDeviceType', 'sourceModifiedAt', 'payload', 'reason']);
    const changeId = uuid(raw.changeId); if (ids.has(changeId)) return invalid(); ids.add(changeId);
    const operation = member(raw.operation, ['UPSERT', 'DELETE', 'SKIP'] as const), id = sourceId(raw.sourceRecordId);
    if (operation !== 'UPSERT') object(raw, ['changeId', 'operation', 'sourceRecordId', ...(operation === 'SKIP' ? ['reason'] : [])]);
    if (operation === 'SKIP') member(raw.reason, ['RECORD_TOO_LARGE', 'UNSUPPORTED_SOURCE_VALUE', 'SOURCE_READ_FAILED']);
    return { changeId, operation, sourceRecordId: id, raw };
  });
}
export function pagination(raw: Record<string, unknown>) {
  function page(value: unknown, fallback: number, max: number) {
    if (value === undefined) return fallback;
    if (typeof value !== 'string' || !/^[1-9][0-9]*$/.test(value)) return invalid(); return integer(Number(value), 1, max);
  }
  return { page: page(raw.page, 1, 1_000_000), pageSize: page(raw.pageSize, 20, 100) };
}
