import { Inject, Injectable } from '@nestjs/common';
import { randomUUID } from 'node:crypto';
import { Prisma } from '../../generated/prisma/client.js';
import type { SmartAlert, SmartAlertRule } from '../../generated/prisma/client.js';
import { PrismaService } from '../../infrastructure/database/prisma.service.js';
import { AlertRepository } from './alerts.port.js';
import type { Rule, AlertRow, AlertRecords, Change, HCScan } from './alerts.port.js';
const json = (v: unknown) => v === null ? Prisma.JsonNull : v as Prisma.InputJsonValue;
const rule = (r: SmartAlertRule): Rule => ({
  ...r,
  metric: r.metric as Rule['metric'],
  lower: r.lower?.toNumber() ?? null,
  upper: r.upper?.toNumber() ?? null
});
const alert = (r: SmartAlert): AlertRow => ({ ...r, measuredAtNs: r.measuredAtNs === null ? null : BigInt(r.measuredAtNs.toFixed(0)) }) as unknown as AlertRow;
const versions = { in: [1, 2] };
@Injectable()
export class PrismaAlertRepository extends AlertRepository {
  constructor(
    @Inject(PrismaService)
    private readonly prisma: PrismaService) { super(); }
  in(scope: object): AlertRecords {
    const db = scope as Prisma.TransactionClient;
    const audit = async (owner: string, id: string, action: string, version: number, now: Date) => {
      await db.smartAlertAudit.create({ data: { id: randomUUID(), userId: owner, entityId: id, action, version, createdAt: now } });
    };
    const invalidate = async (owner: string, filter: Prisma.SmartAlertWhereInput, reason: string, now: Date) => {
      const rows = await db.smartAlert.findMany({
        where: { userId: owner, contractVersion: versions, ...filter },
        select: { id: true, version: true }
      });
      for (const r of rows) {
        await db.smartAlert.update({
          where: { id: r.id },
          data: {
            validity: 'INVALIDATED',
            invalidationReason: reason,
            notificationEligibleAt: null,
            version: { increment: 1 }
          }
        });
        await audit(owner, r.id, reason, r.version + 1, now);
      }
    };
    return {
      rules: async (owner, allSources = false) => (await db.smartAlertRule.findMany({
        where: { userId: owner, deletedAt: null, ...(!allSources ? { sourceType: 'USER_INPUT' } : {}) },
        orderBy: [{ metric: 'asc' }, { id: 'asc' }]
      })).map(rule),
      rule: async (owner, id, allSources = false) => {
        const r = await db.smartAlertRule.findFirst({ where: { id, userId: owner, ...(!allSources ? { sourceType: 'USER_INPUT' } : {}) } });
        return r ? rule(r) : null;
      },
      async saveRule(r, create) {
        if (create)
          await db.smartAlertRule.create({ data: r });
        else
          await db.smartAlertRule.update({ where: { id: r.id }, data: r });
      },
      async revision(r) {
        await db.smartAlertRuleRevision.create({
          data: {
            id: randomUUID(),
            userId: r.userId,
            ruleId: r.id,
            version: r.version,
            configuration: json({
              ...r,
              effectiveAt: r.effectiveAt.toISOString(),
              createdAt: r.createdAt.toISOString(),
              updatedAt: r.updatedAt.toISOString(),
              deletedAt: r.deletedAt?.toISOString() ?? null
            }),
            createdAt: r.updatedAt
          }
        });
      },
      receipt: (owner, operation, requestKey) => db.smartAlertMutation.findUnique({ where: { userId_operation_requestKey: { userId: owner, operation, requestKey } } }),
      async saveReceipt(owner, operation, requestKey, digest, result, now) {
        await db.smartAlertMutation.create({
          data: {
            id: randomUUID(),
            userId: owner,
            operation,
            requestKey,
            digest,
            result: json(result),
            createdAt: now
          }
        });
      },
      audit,
      async suppressNotifications(owner, ruleId, now) {
        const rows = await db.smartAlert.findMany({
          where: { userId: owner, ruleId, contractVersion: versions, notificationEligibleAt: { not: null } },
          select: { id: true, version: true }
        });
        for (const row of rows) {
          await db.smartAlert.update({ where: { id: row.id }, data: { notificationEligibleAt: null, version: { increment: 1 } } });
          await audit(owner, row.id, 'NOTIFICATIONS_DISABLED', row.version + 1, now);
        }
      },
      invalidate: (owner, filter, reason, now) => {
        const { sourceIds, sourceKind, ...rest } = filter;
        const kind = sourceKind ? { sourceKind } : (rest.sourceId || sourceIds) ? { OR: [{ sourceKind: null }, { sourceKind: 'MANUAL_VITAL' }] } : {};
        return invalidate(owner, {
          AND: [
            rest,
            sourceIds ? { sourceId: { in: sourceIds } } : {},
            kind,
            reason === 'SOURCE_DELETED' ? { OR: [{ invalidationReason: null }, { invalidationReason: { not: 'SOURCE_DELETED' } }] } : { validity: 'VALID' }
          ]
        }, reason, now);
      },
      expire: (owner, now) => invalidate(owner, { validity: 'VALID', expiresAt: { lt: now } }, 'DATA_EXPIRED', now),
      alert: async (owner, id, allSources = false) => {
        const r = await db.smartAlert.findFirst({ where: { id, userId: owner, contractVersion: allSources ? versions : 1 } });
        return r ? alert(r) : null;
      },
      async alerts(owner, q, allSources = false) {
        const where: Prisma.SmartAlertWhereInput = {
          userId: owner,
          contractVersion: allSources ? versions : 1,
          ...(q.status ? { status: q.status as 'ACTIVE' } : {}),
          ...(q.validity ? { validity: q.validity } : {})
        };
        const [rows, total] = await Promise.all([
          db.smartAlert.findMany({
            where,
            orderBy: [{ triggeredAt: 'desc' }, { id: 'desc' }],
            skip: (q.page - 1) * q.pageSize,
            take: q.pageSize
          }),
          db.smartAlert.count({ where })
        ]);
        return { rows: rows.map(alert), total };
      },
      async saveAlert(r, create) {
        const data = {
          ...r,
          measuredAtNs: r.measuredAtNs == null ? null : r.measuredAtNs.toString(),
          evidence: json(r.evidence),
          contractVersion: r.contractVersion ?? 1,
          alertType: 'PERSONAL_THRESHOLD'
        };
        if (create)
          await db.smartAlert.create({ data });
        else
          await db.smartAlert.update({ where: { id: r.id }, data });
      },
      async enqueue(r) {
        await db.smartAlertSourceChange.createMany({
          data: [{ ...r, sourceKind: r.sourceKind ?? 'MANUAL_VITAL', nextSampleIndex: r.nextSampleIndex ?? 0 }],
          skipDuplicates: true
        });
        if (r.sourceKind === 'HC_HEART_RATE')
          await db.smartAlertSourceChange.updateMany({
            where: {
              userId: r.userId,
              sourceId: r.sourceId,
              sourceVersion: r.sourceVersion,
              sourceKind: r.sourceKind,
              status: 'DONE',
              errorCode: 'HEALTH_DATA_SOURCE_UNAVAILABLE'
            },
            data: { status: 'PENDING', attempts: 0, completedAt: null, errorCode: null }
          });
      },
      job: (owner, id) => db.smartAlertSourceChange.findFirst({ where: { id, userId: owner } }),
      async finish(r) { await db.smartAlertSourceChange.update({ where: { id: r.id }, data: r }); },
      evaluated: async (r) => !!await db.smartAlertEvaluation.findUnique({
        where: {
          userId_ruleId_ruleVersion_sourceKind_sourceId_sourceVersion_sampleKey: {
            userId: r.userId,
            ruleId: r.ruleId,
            ruleVersion: r.ruleVersion,
            sourceKind: r.sourceKind ?? 'MANUAL_VITAL',
            sourceId: r.sourceId,
            sourceVersion: r.sourceVersion,
            sampleKey: r.sampleKey ?? ''
          }
        }
      }),
      async evaluation(r) {
        await db.smartAlertEvaluation.create({ data: { ...r, sourceKind: r.sourceKind ?? 'MANUAL_VITAL', sampleKey: r.sampleKey ?? '' } });
      },
      cooldown: (owner, ruleId) => db.smartAlertCooldown.findUnique({ where: { userId_ruleId: { userId: owner, ruleId } } }),
      async setCooldown(owner, ruleId, alertId, now) {
        await db.smartAlertCooldown.upsert({
          where: { userId_ruleId: { userId: owner, ruleId } },
          create: { id: randomUUID(), userId: owner, ruleId, alertId, lastTriggeredAt: now },
          update: { alertId, lastTriggeredAt: now }
        });
      },
      scan: (owner, id) => db.smartAlertHCScan.findFirst({ where: { id, userId: owner } }),
      async saveScan(row, create) {
        if (create)
          await db.smartAlertHCScan.createMany({ data: [row], skipDuplicates: true });
        else
          await db.smartAlertHCScan.update({ where: { id: row.id }, data: row });
      },
    };
  }
  async claim(now: Date) {
    // CAS claim outside account lock; no job-row lock is held while waiting for it.
    const where = { OR: [{ status: 'PENDING' }, { status: 'RUNNING', leaseUntil: { lte: now } }] };
    await this.prisma.smartAlertSourceChange.updateMany({
      where: { ...where, attempts: { gte: 5 } },
      data: {
        status: 'FAILED',
        errorCode: 'SMART_ALERT_EVALUATION_FAILED',
        leaseToken: null,
        leaseUntil: null
      }
    });
    const candidate = await this.prisma.smartAlertSourceChange.findFirst({ where: { ...where, attempts: { lt: 5 } }, orderBy: [{ occurredAt: 'asc' }, { id: 'asc' }] });
    if (!candidate)
      return null;
    const leaseToken = randomUUID(), leaseUntil = new Date(now.getTime() + 30000);
    const r = await this.prisma.smartAlertSourceChange.updateMany({
      where: { id: candidate.id, ...where, attempts: candidate.attempts },
      data: { status: 'RUNNING', leaseToken, leaseUntil, attempts: { increment: 1 } }
    });
    return r.count ? { ...candidate, status: 'RUNNING', leaseToken, leaseUntil, attempts: candidate.attempts + 1 } : null;
  }
  async fail(job: Change, now: Date) {
    await this.prisma.smartAlertSourceChange.updateMany({
      where: { id: job.id, leaseToken: job.leaseToken, status: 'RUNNING' },
      data: {
        status: job.attempts >= 5 ? 'FAILED' : 'RUNNING',
        leaseUntil: new Date(now.getTime() + 5000),
        errorCode: 'SMART_ALERT_EVALUATION_FAILED'
      }
    });
  }
  async expiringOwners(now: Date) {
    return (await this.prisma.smartAlert.findMany({
      where: { contractVersion: versions, validity: 'VALID', expiresAt: { lt: now } },
      select: { userId: true },
      distinct: ['userId'],
      take: 20
    })).map(r => r.userId);
  }
  async claimScan(now: Date) {
    const where = { OR: [{ status: 'PENDING' }, { status: 'PROCESSING', leaseUntil: { lte: now } }] };
    await this.prisma.smartAlertHCScan.updateMany({
      where: { ...where, attempts: { gte: 5 } },
      data: {
        status: 'FAILED',
        completedAt: now,
        errorCode: 'SMART_ALERT_EVALUATION_FAILED',
        leaseToken: null,
        leaseUntil: null
      }
    });
    const candidate = await this.prisma.smartAlertHCScan.findFirst({ where: { ...where, attempts: { lt: 5 } }, orderBy: [{ createdAt: 'asc' }, { id: 'asc' }] });
    if (!candidate)
      return null;
    const leaseToken = randomUUID(), leaseUntil = new Date(now.getTime() + 30000);
    const result = await this.prisma.smartAlertHCScan.updateMany({
      where: { id: candidate.id, ...where, attempts: candidate.attempts },
      data: { status: 'PROCESSING', leaseToken, leaseUntil, attempts: { increment: 1 } }
    });
    return result.count ? { ...candidate, status: 'PROCESSING', leaseToken, leaseUntil, attempts: candidate.attempts + 1 } : null;
  }
  async failScan(job: HCScan, now: Date) {
    await this.prisma.smartAlertHCScan.updateMany({
      where: { id: job.id, leaseToken: job.leaseToken, status: 'PROCESSING' },
      data: job.attempts >= 5 ? {
        status: 'FAILED',
        completedAt: now,
        leaseToken: null,
        leaseUntil: null,
        errorCode: 'SMART_ALERT_EVALUATION_FAILED'
      } : { leaseUntil: new Date(now.getTime() + 5000), errorCode: 'SMART_ALERT_EVALUATION_FAILED' }
    });
  }
}
