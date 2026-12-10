import { Injectable } from '@nestjs/common';
import { dateValue, resourceError } from '../../common/validation/health-input.js';
import type { Prisma } from '../../generated/prisma/client.js';
import { localDayExists, localTime } from './reminder-time.js';
import { RemindersRepository } from './reminders.port.js';
import type { ListQuery, Outcome, OutcomeInput, ReminderConfig, ReminderStatus, Revision, Schedule, StoredReminder } from './reminders.port.js';
const include = { medication: true, appointment: true } as const;
type ReminderRow = Prisma.ReminderGetPayload<{
  include: typeof include;
}>;
const day = (value: Date | null) => value?.toISOString().slice(0, 10) ?? null;
function stored(row: ReminderRow): StoredReminder {
  if ((row.medication && row.medication.userId !== row.userId) || (row.appointment && row.appointment.userId !== row.userId))
    throw resourceError(503, 'DATABASE_UNAVAILABLE');
  return {
    ...row,
    startDate: day(row.startDate),
    endDate: day(row.endDate),
    medication: row.medication ? {
      medicationName: row.medication.medicationName,
      dosage: row.medication.dosage,
      instructions: row.medication.instructions
    } : null,
    appointment: row.appointment ? {
      scheduledAt: row.appointment.scheduledAt.toISOString(),
      healthcareProvider: row.appointment.healthcareProvider,
      location: row.appointment.location
    } : null
  };
}
function data(config: ReminderConfig) {
  return {
    type: config.type,
    title: config.title,
    notes: config.notes,
    timezone: config.timezone,
    schedule: config.schedule,
    targetAmountMl: config.targetAmountMl,
    status: config.status,
    startDate: dateValue(config.startDate),
    endDate: dateValue(config.endDate),
    scheduleContractVersion: 1
  };
}
const eventRange = (query: ListQuery) => ({ ...(query.from ? { gte: query.from } : {}), ...(query.to ? { lt: query.to } : {}) });
@Injectable()
export class PrismaRemindersRepository extends RemindersRepository {
  async reminder(scope: object, owner: string, id: string) {
    const row = await (scope as Prisma.TransactionClient).reminder.findFirst({ where: { id, userId: owner }, include });
    return row ? stored(row) : null;
  }
  async reminderKey(scope: object, owner: string, key: string) {
    const row = await (scope as Prisma.TransactionClient).reminder.findUnique({ where: { userId_idempotencyKey: { userId: owner, idempotencyKey: key } }, include });
    return row ? stored(row) : null;
  }
  async reminderList(scope: object, owner: string, query: ListQuery) {
    const db = (scope as Prisma.TransactionClient).reminder;
    const where = {
      userId: owner,
      deletedAt: null,
      ...(query.type ? { type: query.type } : {}),
      ...(query.status ? { status: query.status as ReminderStatus } : {})
    };
    const [rows, total] = await Promise.all([
      db.findMany({
        where,
        include,
        orderBy: [{ createdAt: 'desc' }, { id: 'desc' }],
        skip: (query.page - 1) * query.pageSize,
        take: query.pageSize
      }),
      db.count({ where })
    ]);
    return { rows: rows.map(stored), total };
  }
  private async children(db: Prisma.TransactionClient, owner: string, id: string, config: ReminderConfig, now: Date): Promise<void> {
    if (config.medication) {
      const previous = await db.medicationSchedule.findUnique({ where: { reminderId: id } });
      if (previous && previous.userId !== owner)
        throw resourceError(503, 'DATABASE_UNAVAILABLE');
      if (previous) {
        const changed = await db.medicationSchedule.updateMany({ where: { reminderId: id, userId: owner }, data: { ...config.medication, updatedAt: now } });
        if (changed.count !== 1)
          throw resourceError(503, 'DATABASE_UNAVAILABLE');
      }
      else
        await db.medicationSchedule.create({ data: { reminderId: id, userId: owner, ...config.medication, createdAt: now, updatedAt: now } });
    }
    if (config.appointment) {
      const previous = await db.appointment.findUnique({ where: { reminderId: id } });
      if (previous && previous.userId !== owner)
        throw resourceError(503, 'DATABASE_UNAVAILABLE');
      const appointment = {
        ...config.appointment,
        scheduledAt: new Date(config.appointment.scheduledAt),
        title: config.title,
        notes: config.notes,
        updatedAt: now
      };
      if (previous) {
        const changed = await db.appointment.updateMany({ where: { reminderId: id, userId: owner }, data: appointment });
        if (changed.count !== 1)
          throw resourceError(503, 'DATABASE_UNAVAILABLE');
      }
      else
        await db.appointment.create({ data: { reminderId: id, userId: owner, ...appointment, createdAt: now } });
    }
  }
  private async snapshot(db: Prisma.TransactionClient, id: string, version: number, config: ReminderConfig, now: Date): Promise<void> {
    await db.reminderScheduleRevision.create({
      data: {
        reminderId: id,
        version,
        type: config.type,
        status: config.status,
        timezone: config.timezone,
        schedule: {
          ...config.schedule,
          ...(config.appointment ? { appointmentScheduledAt: config.appointment.scheduledAt } : {})
        },
        startDate: dateValue(config.startDate),
        endDate: dateValue(config.endDate),
        effectiveFrom: now
      }
    });
  }
  async createReminder(scope: object, owner: string, config: ReminderConfig, key: string, digest: string, now: Date) {
    const db = scope as Prisma.TransactionClient;
    const row = await db.reminder.create({
      data: {
        ...data(config),
        userId: owner,
        idempotencyKey: key,
        creationDigest: digest,
        createdAt: now,
        updatedAt: now
      }
    });
    await this.children(db, owner, row.id, config, now);
    await this.snapshot(db, row.id, 1, config, now);
    return stored(await db.reminder.findFirstOrThrow({ where: { id: row.id, userId: owner }, include }));
  }
  async updateReminder(scope: object, owner: string, id: string, version: number, config: ReminderConfig, now: Date) {
    const db = scope as Prisma.TransactionClient;
    const changed = await db.reminder.updateMany({
      where: { id, userId: owner, version, deletedAt: null },
      data: { ...data(config), version: { increment: 1 }, updatedAt: now }
    });
    if (changed.count !== 1)
      throw resourceError(409, 'VERSION_CONFLICT');
    await db.reminderScheduleRevision.updateMany({ where: { reminderId: id, effectiveTo: null }, data: { effectiveTo: now } });
    await this.children(db, owner, id, config, now);
    await this.snapshot(db, id, version + 1, config, now);
    return stored(await db.reminder.findFirstOrThrow({ where: { id, userId: owner }, include }));
  }
  async deleteReminder(scope: object, owner: string, id: string, version: number, now: Date): Promise<void> {
    const db = scope as Prisma.TransactionClient;
    const changed = await db.reminder.updateMany({
      where: { id, userId: owner, version, deletedAt: null },
      data: { version: { increment: 1 }, deletedAt: now, updatedAt: now }
    });
    if (changed.count !== 1)
      throw resourceError(409, 'VERSION_CONFLICT');
    await db.reminderScheduleRevision.updateMany({ where: { reminderId: id, effectiveTo: null }, data: { effectiveTo: now } });
  }
  async revision(scope: object, owner: string, id: string, version: number): Promise<Revision | null> {
    const row = await (scope as Prisma.TransactionClient).reminderScheduleRevision.findFirst({ where: { reminderId: id, version, reminder: { userId: owner } } });
    return row ? {
      ...row,
      schedule: row.schedule as Schedule & {
        appointmentScheduledAt?: string;
      },
      startDate: day(row.startDate),
      endDate: day(row.endDate)
    } : null;
  }
  outcome(scope: object, owner: string, id: string, scheduledAt: Date) {
    return (scope as Prisma.TransactionClient).reminderOccurrence.findFirst({ where: { reminderId: id, userId: owner, scheduledAt, reminder: { userId: owner } } });
  }
  createOutcome(scope: object, owner: string, id: string, input: OutcomeInput, digest: string, now: Date) {
    return (scope as Prisma.TransactionClient).reminderOccurrence.create({
      data: {
        ...input,
        reminderId: id,
        userId: owner,
        actionDigest: digest,
        createdAt: now,
        completedAt: input.status === 'COMPLETED' ? input.actedAt : null
      }
    });
  }
  async outcomeList(scope: object, owner: string, query: ListQuery) {
    const db = (scope as Prisma.TransactionClient).reminderOccurrence;
    const where = {
      userId: owner,
      reminder: { userId: owner, ...(query.type ? { type: query.type } : {}) },
      scheduledAt: eventRange(query),
      ...(query.reminderId ? { reminderId: query.reminderId } : {}),
      ...(query.status ? { status: query.status as Outcome['status'] } : {})
    };
    const [rows, total] = await Promise.all([
      db.findMany({
        where,
        orderBy: [{ scheduledAt: 'desc' }, { id: 'desc' }],
        skip: (query.page - 1) * query.pageSize,
        take: query.pageSize
      }),
      db.count({ where })
    ]);
    return { rows, total };
  }
  water(scope: object, owner: string, id: string) {
    return (scope as Prisma.TransactionClient).waterIntakeLog.findFirst({ where: { id, userId: owner } });
  }
  waterKey(scope: object, owner: string, key: string) {
    return (scope as Prisma.TransactionClient).waterIntakeLog.findUnique({ where: { userId_idempotencyKey: { userId: owner, idempotencyKey: key } } });
  }
  async waterList(scope: object, owner: string, query: ListQuery) {
    const db = (scope as Prisma.TransactionClient).waterIntakeLog, where = { userId: owner, deletedAt: null, consumedAt: eventRange(query) };
    const [rows, total] = await Promise.all([
      db.findMany({
        where,
        orderBy: [{ consumedAt: 'desc' }, { id: 'desc' }],
        skip: (query.page - 1) * query.pageSize,
        take: query.pageSize
      }),
      db.count({ where })
    ]);
    return { rows, total };
  }
  createWater(scope: object, owner: string, amountMl: number, consumedAt: Date, key: string, digest: string, now: Date) {
    return (scope as Prisma.TransactionClient).waterIntakeLog.create({
      data: {
        userId: owner,
        amountMl,
        consumedAt,
        idempotencyKey: key,
        creationDigest: digest,
        createdAt: now,
        updatedAt: now
      }
    });
  }
  async updateWater(scope: object, owner: string, id: string, version: number, amountMl: number, consumedAt: Date, now: Date) {
    const db = (scope as Prisma.TransactionClient).waterIntakeLog;
    const changed = await db.updateMany({
      where: { id, userId: owner, version, deletedAt: null },
      data: { amountMl, consumedAt, version: { increment: 1 }, updatedAt: now }
    });
    if (changed.count !== 1)
      throw resourceError(409, 'VERSION_CONFLICT');
    return db.findFirstOrThrow({ where: { id, userId: owner } });
  }
  async deleteWater(scope: object, owner: string, id: string, version: number, now: Date): Promise<void> {
    const changed = await (scope as Prisma.TransactionClient).waterIntakeLog.updateMany({
      where: { id, userId: owner, version, deletedAt: null },
      data: { version: { increment: 1 }, deletedAt: now, updatedAt: now }
    });
    if (changed.count !== 1)
      throw resourceError(409, 'VERSION_CONFLICT');
  }
  async waterTotal(scope: object, owner: string, date: string, zone: string) {
    if (!localDayExists(date, zone))
      return { exists: false, total: '0', count: '0' };
    const base = Date.parse(`${date}T00:00:00Z`);
    const lower = new Date(base - 48 * 3600000), upper = new Date(base + 72 * 3600000);
    const db = (scope as Prisma.TransactionClient).waterIntakeLog;
    // A bounded UTC search window plus exact local date matching includes folds
    // and midnight gaps, without assuming a 24-hour day. Cursor batches bound
    // memory; BigInt keeps integer totals exact. The caller holds the account lock.
    let cursor: string | undefined, total = 0n, count = 0n;
    for (; ;) {
      // The PG driver cannot encode astronomical year zero as a SQL bound.
      // At the wire's lower year edge omit that bound; exact local-date matching
      // still excludes every unrelated row without manufacturing a different day.
      const rows = await db.findMany({
        where: {
          userId: owner,
          deletedAt: null,
          consumedAt: { ...(lower.getUTCFullYear() >= 1 ? { gte: lower } : {}), lt: upper }
        },
        orderBy: { id: 'asc' },
        take: 1000,
        ...(cursor ? { cursor: { id: cursor }, skip: 1 } : {}),
        select: { id: true, amountMl: true, consumedAt: true }
      });
      for (const row of rows)
        if (localTime(row.consumedAt, zone).date === date) {
          if (row.amountMl <= 0)
            throw resourceError(503, 'DATABASE_UNAVAILABLE');
          total += BigInt(row.amountMl);
          count++;
        }
      if (rows.length < 1000)
        break;
      cursor = rows.at(-1)!.id;
    }
    return { exists: true, total: total.toString(), count: count.toString() };
  }
}
