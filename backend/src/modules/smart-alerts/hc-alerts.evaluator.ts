import { Inject, Injectable } from '@nestjs/common';
import { createHash, randomUUID } from 'node:crypto';
import { AccountUnitOfWork } from '../users/account.port.js';
import { HealthSyncApplicationService } from '../health-sync/health-sync.service.js';
import { instant, nanos } from '../health-sync/health-sync.input.js';
import { AlertClock, AlertRepository } from './alerts.port.js';
import type { AlertRow, Change, Evaluation, HCScan } from './alerts.port.js';
import { ALERT_WINDOW, matches } from './alerts.policy.js';
import { HC_ALERT_POLICY } from './alerts.service.js';
export function heartSampleKey(id: string, version: number, ordinal: number, time: string) {
  return createHash('sha256').update(JSON.stringify([id, version, ordinal, nanos(time).toString()])).digest('hex');
}
@Injectable()
export class HCAlertsEvaluator {
  constructor(
    @Inject(AccountUnitOfWork)
    private readonly uow: AccountUnitOfWork,
    @Inject(AlertRepository)
    private readonly repository: AlertRepository,
    @Inject(AlertClock)
    private readonly clock: AlertClock,
    @Inject(HealthSyncApplicationService)
    private readonly sync: HealthSyncApplicationService) { }
  async scan(claim: HCScan) {
    return this.uow.run(`account:${claim.userId}`, async (accounts, scope) => {
      const r = this.repository.in(scope), now = this.clock.now(), job = await r.scan(claim.userId, claim.id);
      if (!job || job.status !== 'PROCESSING' || job.leaseToken !== claim.leaseToken || !job.leaseUntil || job.leaseUntil <= now)
        return;
      const account = await accounts.get(job.userId), rows = account?.status === 'ACTIVE' && !account.deletedAt ? await this.sync.alertScanPage(scope, job.userId, job.connectionId, job.streamId, job.snapshotId, job.afterRecordId) : null;
      if (rows)
        for (const row of rows)
          await r.enqueue({
            id: randomUUID(),
            userId: job.userId,
            sourceId: row.id,
            sourceVersion: row.version,
            sourceKind: 'HC_HEART_RATE',
            nextSampleIndex: 0,
            changeType: 'SNAPSHOT',
            occurredAt: now,
            status: 'PENDING',
            attempts: 0,
            leaseToken: null,
            leaseUntil: null,
            completedAt: null,
            errorCode: null
          });
      const more = rows?.length === 100;
      await r.saveScan({
        ...job,
        afterRecordId: rows?.at(-1)?.id ?? job.afterRecordId,
        status: rows ? more ? 'PENDING' : 'COMPLETE' : 'SUPERSEDED',
        attempts: 0,
        leaseToken: null,
        leaseUntil: null,
        completedAt: more ? null : now,
        errorCode: null
      }, false);
    });
  }
  async evaluate(claim: Change) {
    return this.uow.run(`account:${claim.userId}`, async (accounts, scope) => {
      const r = this.repository.in(scope), now = this.clock.now(), job = await r.job(claim.userId, claim.id);
      if (!job || job.status !== 'RUNNING' || job.leaseToken !== claim.leaseToken || !job.leaseUntil || job.leaseUntil <= now)
        return;
      const account = await accounts.get(job.userId);
      const source = account?.status === 'ACTIVE' && !account.deletedAt ? await this.sync.alertSource(scope, job.userId, job.sourceId) : null;
      if (!source) {
        await r.finish({
          ...job,
          status: 'DONE',
          completedAt: now,
          leaseToken: null,
          leaseUntil: null,
          errorCode: 'HEALTH_DATA_SOURCE_UNAVAILABLE'
        });
        return;
      }
      if (source.row.version !== job.sourceVersion) {
        await r.finish({ ...job, status: 'DONE', completedAt: now, leaseToken: null, leaseUntil: null, errorCode: null });
        return;
      }
      const all = source.row.payload!.samples as {
        time: string;
        bpm: number;
      }[];
      // The ordinal is from the immutable payload, even when sorting the samples.
      const samples = all.map((sample, ordinal) => ({ ...sample, ordinal, at: nanos(sample.time) })).sort((a, b) => a.at < b.at ? -1 : a.at > b.at ? 1 : a.ordinal - b.ordinal);
      const start = job.nextSampleIndex ?? 0, end = Math.min(start + 100, samples.length), nowNs = BigInt(now.getTime()) * 1000000n;
      const rules = (await r.rules(job.userId, true)).filter(rule => rule.sourceType === 'HEALTH_CONNECT' && rule.enabled && rule.metric === 'heartRateBpm' && rule.policyVersion === HC_ALERT_POLICY && rule.connectionId === source.row.connectionId && rule.sourceApp === source.row.sourceApp);
      await r.expire(job.userId, now);
      for (const sample of samples.slice(start, end))
        for (const rule of rules) {
          const sampleKey = heartSampleKey(source.row.id, source.row.version, sample.ordinal, sample.time), ev: Evaluation = {
            id: randomUUID(),
            userId: job.userId,
            ruleId: rule.id,
            ruleVersion: rule.version,
            sourceKind: 'HC_HEART_RATE',
            sourceId: source.row.id,
            sourceVersion: source.row.version,
            sampleKey,
            outcome: 'SKIPPED',
            alertId: null,
            evaluatedAt: now
          };
          if (await r.evaluated(ev))
            continue;
          if (sample.at > nowNs || nowNs - sample.at > BigInt(ALERT_WINDOW) * 1000000n)
            ev.outcome = 'STALE_OR_FUTURE';
          else if (sample.at < BigInt(rule.effectiveAt.getTime()) * 1000000n || job.occurredAt < rule.effectiveAt)
            ev.outcome = 'BEFORE_RULE';
          else if (sample.at < source.stream.verifiedFromNs! || sample.at >= source.stream.verifiedToNs!)
            ev.outcome = 'STALE_OR_FUTURE';
          else if (!matches(sample.bpm, rule.lower, rule.upper))
            ev.outcome = 'WITHIN_BOUNDS';
          else {
            const cooldown = await r.cooldown(job.userId, rule.id);
            if (cooldown && now.getTime() - cooldown.lastTriggeredAt.getTime() < ALERT_WINDOW) {
              ev.outcome = 'COOLDOWN';
              ev.alertId = cooldown.alertId;
              const prior = await r.alert(job.userId, cooldown.alertId, true);
              if (prior) {
                prior.lastObservedAt = now;
                prior.version++;
                await r.saveAlert(prior, false);
                await r.audit(job.userId, prior.id, 'OBSERVED', prior.version, now);
              }
            }
            else {
              const row: AlertRow = {
                id: randomUUID(),
                userId: job.userId,
                contractVersion: 2,
                ruleId: rule.id,
                ruleRevision: rule.version,
                ruleVersion: String(rule.version),
                sourceKind: 'HC_HEART_RATE',
                sourceId: source.row.id,
                sourceVersion: source.row.version,
                connectionId: source.row.connectionId,
                sourceApp: source.row.sourceApp,
                sampleKey,
                measuredAtNs: sample.at,
                metric: 'heartRateBpm',
                severity: 'INFO',
                status: 'ACTIVE',
                validity: 'VALID',
                invalidationReason: null,
                title: 'Ngoài ngưỡng theo dõi cá nhân',
                message: 'Mẫu nhịp tim nằm ngoài ngưỡng bạn cấu hình. Thông tin tham khảo, không phải kết luận y tế.',
                evidence: {
                  metric: 'heartRateBpm',
                  value: sample.bpm,
                  unit: 'bpm',
                  lower: rule.lower,
                  upper: rule.upper,
                  measuredAt: instant(sample.at),
                  sourceType: 'HEALTH_CONNECT',
                  sourceId: source.row.id,
                  sourceVersion: source.row.version,
                  connectionId: source.row.connectionId,
                  sourceApp: source.row.sourceApp,
                  sampleKey
                },
                triggeredAt: now,
                evaluatedAt: now,
                lastObservedAt: now,
                expiresAt: new Date(Number(sample.at / 1000000n) + ALERT_WINDOW),
                notificationEligibleAt: rule.notificationsEnabled ? now : null,
                version: 1
              };
              await r.saveAlert(row, true);
              await r.setCooldown(job.userId, rule.id, row.id, now);
              await r.audit(job.userId, row.id, 'CREATED', 1, now);
              ev.outcome = 'CREATED';
              ev.alertId = row.id;
            }
          }
          await r.evaluation(ev);
        }
      const more = end < samples.length;
      await r.finish({
        ...job,
        nextSampleIndex: end,
        status: more ? 'PENDING' : 'DONE',
        attempts: 0,
        completedAt: more ? null : now,
        leaseToken: null,
        leaseUntil: null,
        errorCode: null
      });
    });
  }
}
