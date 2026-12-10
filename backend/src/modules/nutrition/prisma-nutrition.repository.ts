import { Inject, Injectable } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import type { ReadWindow } from '../../common/analytics/source.js';
import { readOwnedObservations } from '../../infrastructure/database/owned-analytics-read.js';
import type { FoodEntry, Prisma } from '../../generated/prisma/client.js';
import type { JournalQuery, JournalRow } from '../../common/journals/journal.js';
import { resourceError } from '../../common/validation/health-input.js';
import { NutritionRepository } from './nutrition.port.js';
import type { FoodValues } from './nutrition.port.js';
function stored(row: FoodEntry): JournalRow<FoodValues> {
  return {
    id: row.id,
    values: {
      foodName: row.foodName,
      portion: row.portion.toNumber(),
      portionUnit: row.portionUnit,
      caloriesKcal: row.caloriesKcal.toNumber(),
      mealType: row.mealType
    },
    eventAt: row.consumedAt,
    version: row.version,
    createdAt: row.createdAt,
    updatedAt: row.updatedAt,
    deletedAt: row.deletedAt,
    creationDigest: row.creationDigest
  };
}
function where(owner: string, query: JournalQuery): Prisma.FoodEntryWhereInput {
  return {
    userId: owner,
    deletedAt: null,
    ...(query.category ? { mealType: query.category as NonNullable<Prisma.FoodEntryWhereInput['mealType']> } : {}),
    consumedAt: { ...(query.from ? { gte: query.from } : {}), ...(query.to ? { lt: query.to } : {}) }
  };
}
@Injectable()
export class PrismaNutritionRepository extends NutritionRepository {
  constructor(
    @Inject(ConfigService)
    private readonly analyticsConfig: ConfigService) { super(); }
  analyticsRead(scope: object, owner: string, window: ReadWindow) {
    return readOwnedObservations(scope, this.analyticsConfig, 'food_entries', 'consumedAt', ["caloriesKcal"], 'mealType', window, owner);
  }
  async find(scope: object, owner: string, id: string) {
    const row = await (scope as Prisma.TransactionClient).foodEntry.findFirst({ where: { id, userId: owner } });
    return row ? stored(row) : null;
  }
  async byKey(scope: object, owner: string, key: string) {
    const row = await (scope as Prisma.TransactionClient).foodEntry.findUnique({ where: { userId_idempotencyKey: { userId: owner, idempotencyKey: key } } });
    return row ? stored(row) : null;
  }
  async list(scope: object, owner: string, query: JournalQuery) {
    const db = (scope as Prisma.TransactionClient).foodEntry, filter = where(owner, query);
    const [rows, total] = await Promise.all([
      db.findMany({
        where: filter,
        orderBy: [{ consumedAt: 'desc' }, { id: 'desc' }],
        skip: (query.page - 1) * query.pageSize,
        take: query.pageSize
      }),
      db.count({ where: filter }),
    ]);
    return { rows: rows.map(stored), total };
  }
  async scan(scope: object, owner: string, query: JournalQuery, visit: (row: JournalRow<FoodValues>) => void): Promise<void> {
    const db = (scope as Prisma.TransactionClient).foodEntry;
    let cursor: string | undefined;
    for (; ;) {
      const rows: FoodEntry[] = await db.findMany({
        where: where(owner, query),
        orderBy: [{ consumedAt: 'desc' }, { id: 'desc' }],
        take: 1000,
        ...(cursor ? { cursor: { id: cursor }, skip: 1 } : {})
      });
      for (const row of rows)
        visit(stored(row));
      if (rows.length < 1000)
        return;
      cursor = rows[rows.length - 1]!.id;
    }
  }
  async create(scope: object, owner: string, values: FoodValues, eventAt: Date, key: string, digest: string) {
    return stored(await (scope as Prisma.TransactionClient).foodEntry.create({
      data: { userId: owner, ...values, consumedAt: eventAt, idempotencyKey: key, creationDigest: digest }
    }));
  }
  async update(scope: object, owner: string, id: string, version: number, values: FoodValues, eventAt: Date | undefined) {
    const db = (scope as Prisma.TransactionClient).foodEntry;
    const result = await db.updateMany({
      where: { id, userId: owner, version, deletedAt: null },
      data: { ...values, ...(eventAt ? { consumedAt: eventAt } : {}), version: { increment: 1 } }
    });
    if (result.count !== 1)
      throw resourceError(409, 'VERSION_CONFLICT');
    return stored(await db.findFirstOrThrow({ where: { id, userId: owner } }));
  }
  async remove(scope: object, owner: string, id: string, version: number, now: Date): Promise<void> {
    const result = await (scope as Prisma.TransactionClient).foodEntry.updateMany({
      where: { id, userId: owner, version, deletedAt: null },
      data: { deletedAt: now, version: { increment: 1 } }
    });
    if (result.count !== 1)
      throw resourceError(409, 'VERSION_CONFLICT');
  }
}
