export const REMINDER_TYPES = ['WATER', 'SLEEP', 'MEDICATION', 'APPOINTMENT'] as const;
export const REMINDER_STATUSES = ['ACTIVE', 'PAUSED', 'ARCHIVED'] as const;
export const OCCURRENCE_STATUSES = ['SCHEDULED', 'COMPLETED', 'SKIPPED', 'MISSED'] as const;
export type ReminderType = typeof REMINDER_TYPES[number];
export type ReminderStatus = typeof REMINDER_STATUSES[number];
export type OutcomeStatus = typeof OCCURRENCE_STATUSES[number];
export type Schedule =
  | { kind: 'WATER_INTERVAL'; weekdays: number[]; startTime: string; endTime: string; intervalMinutes: number }
  | { kind: 'SLEEP_DAILY'; weekdays: number[]; bedtime: string; wakeTime: string; remindBeforeMinutes: number }
  | { kind: 'MEDICATION_TIMES'; weekdays: number[]; times: string[] }
  | { kind: 'APPOINTMENT_ONCE'; remindBeforeMinutes: number };
export interface Medication { medicationName: string; dosage: string | null; instructions: string | null }
export interface AppointmentData { scheduledAt: string; healthcareProvider: string | null; location: string | null }
export interface ReminderData {
  type: ReminderType; title: string; notes: string | null; timezone: string; schedule: unknown;
  startDate: string | null; endDate: string | null; targetAmountMl: number | null;
  status: ReminderStatus; medication: Medication | null; appointment: AppointmentData | null;
}
export interface ReminderConfig extends ReminderData { schedule: Schedule }
export interface ResourceMetadata {
  id: string; userId: string; version: number; deletedAt: Date | null;
  idempotencyKey: string | null; creationDigest: string | null; createdAt: Date; updatedAt: Date;
}
export interface StoredReminder extends ReminderData, ResourceMetadata { scheduleContractVersion: number | null }
export interface StoredWater extends ResourceMetadata { amountMl: number; consumedAt: Date }
export interface Revision {
  reminderId: string; version: number; type: ReminderType; status: ReminderStatus; timezone: string;
  schedule: Schedule & { appointmentScheduledAt?: string }; startDate: string | null; endDate: string | null;
  effectiveFrom: Date; effectiveTo: Date | null;
}
export interface Outcome {
  id: string; userId: string; reminderId: string; reminderVersion: number | null; scheduledAt: Date;
  status: OutcomeStatus; actedAt: Date | null; completedAt: Date | null; createdAt: Date; actionDigest: string | null;
}
export interface OutcomeInput {
  reminderVersion: number; scheduledAt: Date; status: Exclude<OutcomeStatus, 'SCHEDULED'>; actedAt: Date;
}
export interface ListQuery {
  page: number; pageSize: number; from?: Date; to?: Date; type?: ReminderType;
  status?: ReminderStatus | OutcomeStatus; reminderId?: string;
}
export abstract class ReminderClock { abstract now(): Date }
export class SystemReminderClock extends ReminderClock { now(): Date { return new Date(); } }
export abstract class RemindersRepository {
  abstract reminder(scope: object, owner: string, id: string): Promise<StoredReminder | null>;
  abstract reminderKey(scope: object, owner: string, key: string): Promise<StoredReminder | null>;
  abstract reminderList(scope: object, owner: string, query: ListQuery): Promise<{ rows: StoredReminder[]; total: number }>;
  abstract createReminder(scope: object, owner: string, config: ReminderConfig, key: string, digest: string, now: Date): Promise<StoredReminder>;
  abstract updateReminder(scope: object, owner: string, id: string, version: number, config: ReminderConfig, now: Date): Promise<StoredReminder>;
  abstract deleteReminder(scope: object, owner: string, id: string, version: number, now: Date): Promise<void>;
  abstract revision(scope: object, owner: string, id: string, version: number): Promise<Revision | null>;
  abstract outcome(scope: object, owner: string, id: string, scheduledAt: Date): Promise<Outcome | null>;
  abstract createOutcome(scope: object, owner: string, id: string, input: OutcomeInput, digest: string, now: Date): Promise<Outcome>;
  abstract outcomeList(scope: object, owner: string, query: ListQuery): Promise<{ rows: Outcome[]; total: number }>;
  abstract water(scope: object, owner: string, id: string): Promise<StoredWater | null>;
  abstract waterKey(scope: object, owner: string, key: string): Promise<StoredWater | null>;
  abstract waterList(scope: object, owner: string, query: ListQuery): Promise<{ rows: StoredWater[]; total: number }>;
  abstract createWater(scope: object, owner: string, amountMl: number, consumedAt: Date, key: string, digest: string, now: Date): Promise<StoredWater>;
  abstract updateWater(scope: object, owner: string, id: string, version: number, amountMl: number, consumedAt: Date, now: Date): Promise<StoredWater>;
  abstract deleteWater(scope: object, owner: string, id: string, version: number, now: Date): Promise<void>;
  abstract waterTotal(scope: object, owner: string, date: string, zone: string): Promise<{ exists: boolean; total: string; count: string }>;
}
