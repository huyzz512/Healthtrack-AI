import { createHash } from 'node:crypto';
import { calendar, invalid, member, nullableText, object, resourceError, text, uuid } from '../../common/validation/health-input.js';
import { instant } from '../../common/measurements/measurement.js';
import { scheduleInvalid, timezone } from './reminder-time.js';
import { OCCURRENCE_STATUSES, REMINDER_STATUSES, REMINDER_TYPES } from './reminders.port.js';
import type { AppointmentData, ListQuery, Medication, ReminderConfig, Schedule } from './reminders.port.js';

export const CONFIG_FIELDS = ['title', 'notes', 'timezone', 'schedule', 'startDate', 'endDate', 'targetAmountMl', 'medication', 'appointment', 'status'] as const;
export function digest(value: unknown): string { return createHash('sha256').update(JSON.stringify(value)).digest('hex'); }
export function waterInvalid(): never { throw resourceError(422, 'WATER_INTAKE_INVALID'); }
export function integer(value: unknown, min: number, max: number, error: () => never = scheduleInvalid): number {
  if (typeof value !== 'number' || !Number.isFinite(value)) return invalid();
  if (!Number.isInteger(value) || value < min || value > max) return error();
  return value;
}
function time(value: unknown): string {
  if (typeof value !== 'string') return invalid();
  if (!/^([01]\d|2[0-3]):[0-5]\d$/.test(value)) return scheduleInvalid();
  return value;
}
function weekdays(value: unknown): number[] {
  if (!Array.isArray(value)) return invalid();
  if (value.length < 1 || value.length > 7) return scheduleInvalid();
  const result = value.map(v => integer(v, 1, 7));
  if (new Set(result).size !== result.length) return scheduleInvalid();
  return result.sort((a, b) => a - b);
}
export function configuration(raw: Record<string, unknown>): ReminderConfig {
  const type = member(raw.type, REMINDER_TYPES), title = text(raw.title, 150, true), notes = nullableText(raw.notes, 1000);
  if (typeof raw.timezone !== 'string' || raw.schedule === undefined) return invalid();
  const zone = timezone(raw.timezone), status = raw.status === undefined ? 'ACTIVE' : member(raw.status, REMINDER_STATUSES);
  const startDate = calendar(raw.startDate), endDate = calendar(raw.endDate);
  let schedule: Schedule, medication: Medication | null = null, appointment: AppointmentData | null = null, targetAmountMl: number | null = null;
  if (type === 'APPOINTMENT') {
    const s = object(raw.schedule, ['kind', 'remindBeforeMinutes']);
    if (s.kind !== 'APPOINTMENT_ONCE' || startDate || endDate) return scheduleInvalid();
    schedule = { kind: 'APPOINTMENT_ONCE', remindBeforeMinutes: integer(s.remindBeforeMinutes, 0, 1439) };
    const a = object(raw.appointment, ['scheduledAt', 'healthcareProvider', 'location']);
    appointment = { scheduledAt: instant(a.scheduledAt).toISOString(), healthcareProvider: nullableText(a.healthcareProvider, 150), location: nullableText(a.location, 255) };
  } else {
    if (raw.startDate === undefined) return invalid();
    if (!startDate || (endDate && endDate < startDate)) return scheduleInvalid();
    if (type === 'WATER') {
      const s = object(raw.schedule, ['kind', 'weekdays', 'startTime', 'endTime', 'intervalMinutes']);
      if (s.kind !== 'WATER_INTERVAL') return scheduleInvalid();
      const startTime = time(s.startTime), endTime = time(s.endTime);
      if (startTime >= endTime) return scheduleInvalid();
      schedule = { kind: 'WATER_INTERVAL', weekdays: weekdays(s.weekdays), startTime, endTime, intervalMinutes: integer(s.intervalMinutes, 1, 1440) };
      targetAmountMl = integer(raw.targetAmountMl, 1, 2147483647);
    } else if (type === 'SLEEP') {
      const s = object(raw.schedule, ['kind', 'weekdays', 'bedtime', 'wakeTime', 'remindBeforeMinutes']);
      if (s.kind !== 'SLEEP_DAILY') return scheduleInvalid();
      schedule = { kind: 'SLEEP_DAILY', weekdays: weekdays(s.weekdays), bedtime: time(s.bedtime), wakeTime: time(s.wakeTime), remindBeforeMinutes: integer(s.remindBeforeMinutes, 0, 1439) };
    } else {
      const s = object(raw.schedule, ['kind', 'weekdays', 'times']);
      if (s.kind !== 'MEDICATION_TIMES') return scheduleInvalid();
      if (!Array.isArray(s.times)) return invalid();
      const times = s.times.map(time).sort();
      if (times.length < 1 || times.length > 24 || new Set(times).size !== times.length) return scheduleInvalid();
      schedule = { kind: 'MEDICATION_TIMES', weekdays: weekdays(s.weekdays), times };
      const m = object(raw.medication, ['medicationName', 'dosage', 'instructions']);
      const dosage = nullableText(m.dosage, 120);
      if (dosage !== null && dosage.trim().length === 0) return invalid();
      medication = { medicationName: text(m.medicationName, 150, true), dosage, instructions: nullableText(m.instructions, 1000) };
    }
  }
  if ((type !== 'WATER' && raw.targetAmountMl != null) || (type !== 'MEDICATION' && raw.medication != null) || (type !== 'APPOINTMENT' && raw.appointment != null)) return scheduleInvalid();
  return { type, title, notes, timezone: zone, schedule, startDate, endDate, targetAmountMl, status, medication, appointment };
}
export function listQuery(input: unknown, kind: 'reminder' | 'outcome' | 'water'): ListQuery {
  const raw = object(input, ['page', 'pageSize', ...(kind === 'reminder' ? ['type', 'status'] : kind === 'outcome' ? ['type', 'status', 'reminderId', 'from', 'to'] : ['from', 'to'])]);
  function page(value: unknown, fallback: number, maximum: number): number {
    if (value === undefined) return fallback;
    if (typeof value !== 'string' || !/^[1-9]\d{0,6}$/.test(value) || Number(value) > maximum) return invalid();
    return Number(value);
  }
  const from = raw.from === undefined ? undefined : instant(raw.from), to = raw.to === undefined ? undefined : instant(raw.to);
  if (from && to && from >= to) return invalid();
  return { page: page(raw.page, 1, 1000000), pageSize: page(raw.pageSize, 20, 100),
    ...(from ? { from } : {}), ...(to ? { to } : {}),
    ...(raw.type === undefined ? {} : { type: member(raw.type, REMINDER_TYPES) }),
    ...(raw.status === undefined ? {} : { status: kind === 'reminder' ? member(raw.status, REMINDER_STATUSES) : member(raw.status, OCCURRENCE_STATUSES) }),
    ...(raw.reminderId === undefined ? {} : { reminderId: uuid(raw.reminderId) }),
  };
}
