import { Inject, Injectable } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import type { ReadWindow } from '../../common/analytics/source.js';
import { readOwnedObservations } from '../../infrastructure/database/owned-analytics-read.js';
import type { MoodEntry, Prisma } from '../../generated/prisma/client.js';
import type { JournalQuery, JournalRow } from '../../common/journals/journal.js';
import { resourceError } from '../../common/validation/health-input.js';
import { MoodRepository } from './mood.port.js';
import type { MoodValues } from './mood.port.js';
function stored(row: MoodEntry): JournalRow<MoodValues> {
  return { id: row.id, values: { mood: row.mood, note: row.note }, eventAt: row.recordedAt, version: row.version,
    createdAt: row.createdAt, updatedAt: row.updatedAt, deletedAt: row.deletedAt, creationDigest: row.creationDigest };
}
function where(owner: string, query: JournalQuery): Prisma.MoodEntryWhereInput {
  return { userId: owner, deletedAt: null, ...(query.category ? { mood: query.category as NonNullable<Prisma.MoodEntryWhereInput['mood']> } : {}),
    recordedAt: { ...(query.from ? { gte: query.from } : {}), ...(query.to ? { lt: query.to } : {}) } };
}
@Injectable()
export class PrismaMoodRepository extends MoodRepository {
  constructor(@Inject(ConfigService) private readonly analyticsConfig: ConfigService) { super(); }
  analyticsRead(scope: object, owner: string, window: ReadWindow) {
    return readOwnedObservations(scope, this.analyticsConfig, 'mood_entries', 'recordedAt', [], 'mood', window, owner);
  }
  async find(scope: object, owner: string, id: string) {
    const row = await (scope as Prisma.TransactionClient).moodEntry.findFirst({ where: { id, userId: owner } }); return row ? stored(row) : null;
  }
  async byKey(scope: object, owner: string, key: string) {
    const row = await (scope as Prisma.TransactionClient).moodEntry.findUnique({ where: { userId_idempotencyKey: { userId: owner, idempotencyKey: key } } }); return row ? stored(row) : null;
  }
  async list(scope: object, owner: string, query: JournalQuery) {
    const db = (scope as Prisma.TransactionClient).moodEntry, filter = where(owner, query);
    const [rows, total] = await Promise.all([
      db.findMany({ where: filter, orderBy: [{ recordedAt: 'desc' }, { id: 'desc' }], skip: (query.page - 1) * query.pageSize, take: query.pageSize }),
      db.count({ where: filter }),
    ]); return { rows: rows.map(stored), total };
  }
  async scan(scope: object, owner: string, query: JournalQuery, visit: (row: JournalRow<MoodValues>) => void): Promise<void> {
    const db = (scope as Prisma.TransactionClient).moodEntry; let cursor: string | undefined;
    for (;;) {
      const rows: MoodEntry[] = await db.findMany({ where: where(owner, query), orderBy: [{ recordedAt: 'desc' }, { id: 'desc' }], take: 1000,
        ...(cursor ? { cursor: { id: cursor }, skip: 1 } : {}) });
      for (const row of rows) visit(stored(row));
      if (rows.length < 1000) return; cursor = rows[rows.length - 1]!.id;
    }
  }
  async create(scope: object, owner: string, values: MoodValues, eventAt: Date, key: string, digest: string) {
    return stored(await (scope as Prisma.TransactionClient).moodEntry.create({ data: { userId: owner, ...values, recordedAt: eventAt, idempotencyKey: key, creationDigest: digest } }));
  }
  async update(scope: object, owner: string, id: string, version: number, values: MoodValues, eventAt: Date | undefined) {
    const db = (scope as Prisma.TransactionClient).moodEntry;
    const result = await db.updateMany({ where: { id, userId: owner, version, deletedAt: null }, data: { ...values, ...(eventAt ? { recordedAt: eventAt } : {}), version: { increment: 1 } } });
    if (result.count !== 1) throw resourceError(409, 'VERSION_CONFLICT');
    return stored(await db.findFirstOrThrow({ where: { id, userId: owner } }));
  }
  async remove(scope: object, owner: string, id: string, version: number, now: Date): Promise<void> {
    const result = await (scope as Prisma.TransactionClient).moodEntry.updateMany({ where: { id, userId: owner, version, deletedAt: null }, data: { deletedAt: now, version: { increment: 1 } } });
    if (result.count !== 1) throw resourceError(409, 'VERSION_CONFLICT');
  }
}
