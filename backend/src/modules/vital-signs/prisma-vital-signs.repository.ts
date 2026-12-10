import { Inject, Injectable } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { AlertSourceSink } from '../smart-alerts/alerts.port.js';
import type { ReadWindow } from '../../common/analytics/source.js';
import { readOwnedObservations } from '../../infrastructure/database/owned-analytics-read.js';
import { readOwnedHealthHistory } from '../../infrastructure/database/owned-health-history.js';
import type { VitalSign, Prisma } from '../../generated/prisma/client.js';
import type { HistoryQuery, StoredMeasurement } from '../../common/measurements/measurement.js';
import { resourceError } from '../../common/validation/health-input.js';
import { VitalSignsRepository } from './vital-signs.port.js';
import type { VitalValues } from './vital-signs.port.js';

function stored(row: VitalSign): StoredMeasurement<VitalValues> {
  return { ...row, values: { heartRateBpm: row.heartRateBpm, systolicMmHg: row.systolicMmHg, diastolicMmHg: row.diastolicMmHg, bodyTemperatureCelsius: row.bodyTemperatureCelsius?.toNumber() ?? null, respiratoryRatePerMin: row.respiratoryRatePerMin?.toNumber() ?? null, oxygenSaturationPercent: row.oxygenSaturationPercent?.toNumber() ?? null } };
}
function where(owner: string, query: HistoryQuery): Prisma.VitalSignWhereInput {
  return { userId: owner, deletedAt: null,
    ...(query.sourceType ? { sourceType: query.sourceType } : {}),
    measuredAt: { ...(query.from ? { gte: query.from } : {}), ...(query.to ? { lt: query.to } : {}) },
    ...(query.metric === 'HEART_RATE' ? { heartRateBpm: { not: null } } : {}),
    ...(query.metric === 'BLOOD_PRESSURE' ? { systolicMmHg: { not: null }, diastolicMmHg: { not: null } } : {}),
    ...(query.metric === 'BODY_TEMPERATURE' ? { bodyTemperatureCelsius: { not: null } } : {}),
    ...(query.metric === 'RESPIRATORY_RATE' ? { respiratoryRatePerMin: { not: null } } : {}),
    ...(query.metric === 'OXYGEN_SATURATION' ? { oxygenSaturationPercent: { not: null } } : {}),
  };
}
@Injectable()
export class PrismaVitalSignsRepository extends VitalSignsRepository {
  constructor(@Inject(ConfigService) private readonly analyticsConfig: ConfigService, @Inject(AlertSourceSink) private readonly alerts: AlertSourceSink) { super(); }
  healthHistory(scope: object, owner: string, window: ReadWindow) {
    return readOwnedHealthHistory(scope, this.analyticsConfig, 'vital_signs', ['heartRateBpm', 'systolicMmHg', 'diastolicMmHg', 'bodyTemperatureCelsius', 'respiratoryRatePerMin', 'oxygenSaturationPercent'], owner, window);
  }
  analyticsRead(scope: object, owner: string, window: ReadWindow) {
    return readOwnedObservations(scope, this.analyticsConfig, 'vital_signs', 'measuredAt', ["heartRateBpm","systolicMmHg","diastolicMmHg","bodyTemperatureCelsius","respiratoryRatePerMin","oxygenSaturationPercent"], null, window, owner);
  }
  async find(scope: object, owner: string, id: string) {
    const row = await (scope as Prisma.TransactionClient).vitalSign.findFirst({ where: { id, userId: owner } });
    return row ? stored(row) : null;
  }
  async byKey(scope: object, owner: string, key: string) {
    const row = await (scope as Prisma.TransactionClient).vitalSign.findUnique({ where: { userId_idempotencyKey: { userId: owner, idempotencyKey: key } } });
    return row ? stored(row) : null;
  }
  async list(scope: object, owner: string, query: HistoryQuery) {
    const db = (scope as Prisma.TransactionClient).vitalSign, filter = where(owner, query);
    const [rows, total] = await Promise.all([
      db.findMany({ where: filter, orderBy: [{ measuredAt: 'desc' }, { id: 'desc' }], skip: (query.page - 1) * query.pageSize, take: query.pageSize }),
      db.count({ where: filter }),
    ]);
    return { rows: rows.map(stored), total };
  }
  async create(scope: object, owner: string, values: VitalValues, measuredAt: Date, key: string, digest: string) {
    const row = stored(await (scope as Prisma.TransactionClient).vitalSign.create({ data: {
      userId: owner, ...values, measuredAt, sourceType: 'USER_INPUT', idempotencyKey: key, creationDigest: digest,
    } }));
    await this.alerts.changed(scope, owner, row.id, row.version, 'CREATE');
    return row;
  }
  async update(scope: object, owner: string, id: string, version: number, values: VitalValues, measuredAt: Date) {
    const db = (scope as Prisma.TransactionClient).vitalSign;
    const changed = await db.updateMany({ where: { id, userId: owner, sourceType: 'USER_INPUT', version, deletedAt: null }, data: { ...values, measuredAt, version: { increment: 1 } } });
    if (changed.count !== 1) throw resourceError(409, 'VERSION_CONFLICT');
    await this.alerts.changed(scope, owner, id, version + 1, 'UPDATE');
    return stored(await db.findFirstOrThrow({ where: { id, userId: owner } }));
  }
  async remove(scope: object, owner: string, id: string, version: number, now: Date): Promise<void> {
    const changed = await (scope as Prisma.TransactionClient).vitalSign.updateMany({
      where: { id, userId: owner, sourceType: 'USER_INPUT', version, deletedAt: null }, data: { deletedAt: now, version: { increment: 1 } },
    });
    if (changed.count !== 1) throw resourceError(409, 'VERSION_CONFLICT');
    await this.alerts.changed(scope, owner, id, version + 1, 'DELETE');
  }
}
