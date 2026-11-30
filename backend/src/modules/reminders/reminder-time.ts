import { resourceError } from '../../common/validation/health-input.js';
import type { Revision } from './reminders.port.js';

export function scheduleInvalid(): never { throw resourceError(422, 'REMINDER_INVALID_SCHEDULE'); }
export function timezone(value: unknown): string {
  if (typeof value !== 'string' || value.length > 100 || (value.toUpperCase() !== 'UTC' && !value.includes('/'))) return scheduleInvalid();
  try { return new Intl.DateTimeFormat('en', { timeZone: value }).resolvedOptions().timeZone; }
  catch { return scheduleInvalid(); }
}
export { localTime, firstWallInstant, localDayExists } from '../../common/time/local-day.js';
import { localTime, firstWallInstant } from '../../common/time/local-day.js';
export function eligible(revision: Revision, due: Date): boolean {
  if (revision.status !== 'ACTIVE' || due < revision.effectiveFrom || (revision.effectiveTo && due >= revision.effectiveTo)) return false;
  const schedule = revision.schedule;
  if (schedule.kind === 'APPOINTMENT_ONCE') return due.toISOString() === schedule.appointmentScheduledAt;
  if (due.getUTCMilliseconds() !== 0) return false;
  const local = localTime(due, revision.timezone);
  if (local.second !== 0 || !revision.startDate || local.date < revision.startDate || (revision.endDate && local.date > revision.endDate)) return false;
  const day = new Date(`${local.date}T00:00:00Z`).getUTCDay() || 7;
  if (!schedule.weekdays.includes(day)) return false;
  let matches: boolean;
  if (schedule.kind === 'WATER_INTERVAL') {
    const minute = (value: string) => Number(value.slice(0, 2)) * 60 + Number(value.slice(3));
    const delta = minute(local.time) - minute(schedule.startTime);
    matches = delta >= 0 && local.time < schedule.endTime && delta % schedule.intervalMinutes === 0;
  } else if (schedule.kind === 'SLEEP_DAILY') matches = local.time === schedule.bedtime;
  else matches = schedule.times.includes(local.time);
  return matches && firstWallInstant(local.date, local.time, revision.timezone)?.getTime() === due.getTime();
}
