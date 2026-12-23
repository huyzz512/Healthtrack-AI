import type { HealthHistoryRow } from '../../common/measurements/health-history.js';
import type { ImportedRecord } from '../health-sync/health-sync.port.js';
import type { Workout } from '../activity/activity.port.js';
import type { ManualSleepRow } from '../sleep/sleep.service.js';
import { instant, nanos } from '../health-sync/health-sync.input.js';
import type { HistoryInput, Kind } from './health-data.input.js';

export interface HealthDataRow {
  id: string; kind: Kind;
  source: { sourceType: string; connectionId: string | null; sourceApp: string | null; sourceDeviceType: number | null };
  event: { time: string | null; startTime: string | null; endTime: string | null };
  observedAt: string | null; summary: Record<string, unknown>; editable: boolean; version: number;
  dataState: 'VALID' | 'LEGACY_INCOMPLETE'; detailPath: string;
}
const point = (at: bigint) => ({ time: instant(at), startTime: null, endTime: null });
export function manualMeasurement(row: HealthHistoryRow, vital: boolean): HealthDataRow {
  const values = Object.values(row.values);
  return { id: row.id, kind: vital ? 'VITAL_SIGN' : 'BODY_METRIC',
    source: { sourceType: row.sourceType, sourceApp: row.sourceApp, connectionId: null, sourceDeviceType: null },
    event: point(row.at), observedAt: instant(row.at), summary: row.values, editable: row.sourceType === 'USER_INPUT', version: row.version,
    dataState: (vital ? values.every(value => value === null) : values.some(value => value === null)) ? 'LEGACY_INCOMPLETE' : 'VALID',
    detailPath: `/api/v1/${vital ? 'vital-signs' : 'body-metrics'}/${row.id}` };
}
export function manualWorkout(row: Workout): HealthDataRow {
  return { id: row.id, kind: 'WORKOUT',
    source: { sourceType: row.sourceType, sourceApp: row.sourceApp, connectionId: null, sourceDeviceType: null },
    event: { time: null, startTime: instant(row.startNs), endTime: row.endNs === null ? null : instant(row.endNs) },
    observedAt: instant(row.startNs), summary: { activityType: row.activityType, durationSeconds: row.durationSeconds,
      steps: row.steps, distanceMeters: row.distanceMeters, caloriesBurnedKcal: row.caloriesBurnedKcal },
    editable: row.sourceType === 'USER_INPUT', version: row.version,
    dataState: row.contractVersion === 1 && row.endNs !== null && row.endNs > row.startNs ? 'VALID' : 'LEGACY_INCOMPLETE',
    detailPath: `/api/v1/workouts/${row.id}` };
}
export function manualSleep(row: ManualSleepRow): HealthDataRow {
  return { id: row.id, kind: 'SLEEP_SESSION',
    source: { sourceType: 'USER_INPUT', sourceApp: null, connectionId: null, sourceDeviceType: null },
    event: { time: null, startTime: instant(row.startNs), endTime: instant(row.endNs) },
    observedAt: instant(row.endNs), summary: { durationMinutes: row.durationMinutes, quality: row.quality },
    editable: true, version: row.version, dataState: 'VALID',
    detailPath: `/api/v1/sleep-sessions/${row.id}` };
}
export function importedObservation(row: ImportedRecord, query: HistoryInput, now: bigint): HealthDataRow | null {
  if (!row.payload || row.eventStartNs === null) return null;
  const payload = row.payload;
  const isPoint = ['WEIGHT','HEIGHT'].includes(row.recordType);
  let observedAt = instant(row.eventStartNs);
  let summary: Record<string, unknown>;
  if (row.recordType === 'HEART_RATE') {
    if (!Array.isArray(payload.samples)) return null;
    const selected = (payload.samples as { time: string; bpm: number }[]).filter(sample => {
      const at = nanos(sample.time); return at >= query.from && at < query.to && at <= now;
    });
    if (!selected.length) return null;
    const last = selected.reduce((a,b)=>nanos(a.time)>nanos(b.time)?a:b);
    observedAt = instant(nanos(last.time));
    summary = { sampleCount: payload.samples.length, selectedSampleCount: selected.length, lastBpm: last.bpm, lastSampleTime: observedAt };
  } else if (row.recordType === 'WEIGHT') summary = { weightKg: payload.weightKg };
  else if (row.recordType === 'HEIGHT') summary = { heightCm: payload.heightCm };
  else if (row.recordType === 'STEPS') summary = { count: payload.count };
  else if (row.recordType === 'SLEEP') { if(!Array.isArray(payload.stages))return null;summary = { stageCount: payload.stages.length }; }
  else summary = { exerciseTypeCode: payload.exerciseTypeCode };
  return { id: row.id, kind: `HC_${row.recordType}` as Kind,
    source: { sourceType: 'HEALTH_CONNECT', connectionId: row.connectionId, sourceApp: row.sourceApp, sourceDeviceType: row.sourceDeviceType },
    event: isPoint ? point(row.eventStartNs) : { time: null, startTime: instant(row.eventStartNs), endTime: row.eventEndNs === null ? null : instant(row.eventEndNs) },
    observedAt, summary, editable: false, version: row.version, dataState: 'VALID', detailPath: `/api/v1/health-sync/records/${row.id}` };
}
export function matches(row: HealthDataRow, query: HistoryInput): boolean {
  if (query.sourceType !== null && row.source.sourceType !== query.sourceType) return false;
  if (query.source && (row.source.connectionId !== query.source.connectionId || row.source.sourceApp !== query.source.sourceApp)) return false;
  if (!query.metric) return true;
  const fields: Record<string, string[]> = { WEIGHT: ['weightKg'], HEIGHT: ['heightCm'], BMI: ['bmi'], HEART_RATE: ['heartRateBpm','lastBpm'],
    BLOOD_PRESSURE: ['systolicMmHg','diastolicMmHg'], BODY_TEMPERATURE: ['bodyTemperatureCelsius'], RESPIRATORY_RATE: ['respiratoryRatePerMin'], OXYGEN_SATURATION: ['oxygenSaturationPercent'], STEPS: ['count','steps'] };
  if (query.metric === 'EXERCISE') return row.kind === 'WORKOUT' || row.kind === 'HC_EXERCISE';
  if (query.metric === 'BLOOD_PRESSURE') return fields.BLOOD_PRESSURE!.every(field => row.summary[field] != null);
  return (fields[query.metric] ?? []).some(field => row.summary[field] != null);
}
export function compareRows(left: HealthDataRow, right: HealthDataRow): number {
  const a = left.observedAt === null ? null : nanos(left.observedAt), b = right.observedAt === null ? null : nanos(right.observedAt);
  if (a !== b) return a === null ? 1 : b === null ? -1 : a > b ? -1 : 1;
  return left.kind.localeCompare(right.kind) || left.id.localeCompare(right.id);
}
