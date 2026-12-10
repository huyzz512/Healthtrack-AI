import { Inject, Injectable } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import type { ReadWindow } from '../../common/analytics/source.js';
import { readOwnedObservations } from '../../infrastructure/database/owned-analytics-read.js';
import { readOwnedHealthHistory } from '../../infrastructure/database/owned-health-history.js';
import type { BodyMetric, Prisma } from '../../generated/prisma/client.js';
import type { HistoryQuery, StoredMeasurement } from '../../common/measurements/measurement.js';
import { resourceError } from '../../common/validation/health-input.js';
import { BodyMetricsRepository } from './body-metrics.port.js';
import type { BodyValues } from './body-metrics.port.js';

function stored(row: BodyMetric): StoredMeasurement<BodyValues> {
  return { ...row, values: { heightCm: row.heightCm?.toNumber() ?? null, weightKg: row.weightKg?.toNumber() ?? null, bmi: row.bmi?.toNumber() ?? null } };
}
function where(owner: string, query: HistoryQuery): Prisma.BodyMetricWhereInput {
  return { userId: owner, deletedAt: null,
    ...(query.sourceType ? { sourceType: query.sourceType } : {}),
    measuredAt: { ...(query.from ? { gte: query.from } : {}), ...(query.to ? { lt: query.to } : {}) },

  };
}
@Injectable()
export class PrismaBodyMetricsRepository extends BodyMetricsRepository {
  constructor(@Inject(ConfigService) private readonly analyticsConfig: ConfigService) { super(); }
  healthHistory(scope: object, owner: string, window: ReadWindow) {
    return readOwnedHealthHistory(scope, this.analyticsConfig, 'body_metrics', ['heightCm', 'weightKg', 'bmi'], owner, window);
  }
  analyticsRead(scope: object, owner: string, window: ReadWindow) {
    return readOwnedObservations(scope, this.analyticsConfig, 'body_metrics', 'measuredAt', ["heightCm","weightKg","bmi"], null, window, owner);
  }
  async find(scope: object, owner: string, id: string) {
    const row = await (scope as Prisma.TransactionClient).bodyMetric.findFirst({ where: { id, userId: owner } });
    return row ? stored(row) : null;
  }
  async byKey(scope: object, owner: string, key: string) {
    const row = await (scope as Prisma.TransactionClient).bodyMetric.findUnique({ where: { userId_idempotencyKey: { userId: owner, idempotencyKey: key } } });
    return row ? stored(row) : null;
  }
  async list(scope: object, owner: string, query: HistoryQuery) {
    const db = (scope as Prisma.TransactionClient).bodyMetric, filter = where(owner, query);
    const [rows, total] = await Promise.all([
      db.findMany({ where: filter, orderBy: [{ measuredAt: 'desc' }, { id: 'desc' }], skip: (query.page - 1) * query.pageSize, take: query.pageSize }),
      db.count({ where: filter }),
    ]);
    return { rows: rows.map(stored), total };
  }
  async create(scope: object, owner: string, values: BodyValues, measuredAt: Date, key: string, digest: string) {
    return stored(await (scope as Prisma.TransactionClient).bodyMetric.create({ data: {
      userId: owner, ...values, measuredAt, sourceType: 'USER_INPUT', idempotencyKey: key, creationDigest: digest,
    } }));
  }
  async update(scope: object, owner: string, id: string, version: number, values: BodyValues, measuredAt: Date) {
    const db = (scope as Prisma.TransactionClient).bodyMetric;
    const changed = await db.updateMany({ where: { id, userId: owner, sourceType: 'USER_INPUT', version, deletedAt: null }, data: { ...values, measuredAt, version: { increment: 1 } } });
    if (changed.count !== 1) throw resourceError(409, 'VERSION_CONFLICT');
    return stored(await db.findFirstOrThrow({ where: { id, userId: owner } }));
  }
  async remove(scope: object, owner: string, id: string, version: number, now: Date): Promise<void> {
    const changed = await (scope as Prisma.TransactionClient).bodyMetric.updateMany({
      where: { id, userId: owner, sourceType: 'USER_INPUT', version, deletedAt: null }, data: { deletedAt: now, version: { increment: 1 } },
    });
    if (changed.count !== 1) throw resourceError(409, 'VERSION_CONFLICT');
  }
}
