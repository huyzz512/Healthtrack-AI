import { Inject, Injectable } from '@nestjs/common';
import { createHash, randomUUID } from 'node:crypto';
import { AuthApplicationService } from '../auth/auth.service.js';
import type { Principal } from '../auth/auth.crypto.js';
import { AccountUnitOfWork } from '../users/account.port.js';
import { VitalSignsApplicationService } from '../vital-signs/vital-signs.service.js';
import { database, invalid, member, object, resourceError, uuid } from '../../common/validation/health-input.js';
import { expectedVersion } from '../../common/measurements/measurement.js';
import { PageResult } from '../../common/http/private-resource.js';
import { AlertClock, AlertRepository } from './alerts.port.js';
import type { AlertRecords, AlertRow, Change, Evaluation, Rule } from './alerts.port.js';
import { ALERT_METRICS, ALERT_POLICY, ALERT_UNITS, ALERT_WINDOW, alertQuery, boolean, bounds, createRule, matches, policy } from './alerts.policy.js';
import { HealthSyncApplicationService } from '../health-sync/health-sync.service.js';
import type { SourceBinding } from './alerts.port.js';
import { sourceId } from '../health-sync/health-sync.input.js';
export const HC_ALERT_POLICY = 'personal-threshold-info-hc-v2';
const notFound = () => resourceError(404, 'RESOURCE_NOT_FOUND');
const digest = (raw: Record<string, unknown>) => createHash('sha256').update(JSON.stringify(Object.fromEntries(Object.entries(raw).sort(([a], [b]) => a.localeCompare(b))))).digest('hex');
@Injectable()
export class AlertsApplicationService {
  constructor(
    @Inject(AuthApplicationService)
    private readonly auth: AuthApplicationService,
    @Inject(AlertRepository)
    private readonly repository: AlertRepository,
    @Inject(AlertClock)
    private readonly clock: AlertClock,
    @Inject(AccountUnitOfWork)
    private readonly uow: AccountUnitOfWork,
    @Inject(VitalSignsApplicationService)
    private readonly vitals: VitalSignsApplicationService,
    @Inject(HealthSyncApplicationService)
    private readonly healthSync?: HealthSyncApplicationService) { }
  private ruleView(r: Rule, v2 = false) {
    return {
      id: r.id,
      metric: r.metric,
      lower: r.lower,
      upper: r.upper,
      enabled: r.enabled,
      notificationsEnabled: r.notificationsEnabled,
      policyVersion: r.policyVersion,
      version: r.version,
      effectiveAt: r.effectiveAt,
      createdAt: r.createdAt,
      updatedAt: r.updatedAt,
      sourceType: v2 ? r.sourceType ?? 'USER_INPUT' : 'USER_INPUT',
      unit: ALERT_UNITS[r.metric],
      ...(v2 ? {
        source: {
          sourceType: r.sourceType ?? 'USER_INPUT',
          connectionId: r.connectionId ?? null,
          sourceApp: r.sourceApp ?? null
        }
      } : {})
    };
  }
  private alertView(r: AlertRow, v2 = false) {
    const evidence = r.invalidationReason === 'SOURCE_DELETED' ? null : r.evidence;
    return {
      id: r.id,
      ruleId: r.ruleId,
      ruleVersion: r.ruleRevision,
      severity: r.severity,
      status: r.status,
      validity: r.validity,
      invalidationReason: r.invalidationReason,
      title: r.title,
      message: r.message,
      referenceOnly: true,
      evidence: v2 && evidence ? {
        ...evidence,
        connectionId: evidence.connectionId ?? null,
        sourceApp: evidence.sourceApp ?? null,
        sampleKey: evidence.sampleKey ?? null
      } : evidence,
      triggeredAt: r.triggeredAt,
      evaluatedAt: r.evaluatedAt,
      lastObservedAt: r.lastObservedAt,
      notificationEligibleAt: r.notificationEligibleAt,
      version: r.version
    };
  }
  private async current(r: AlertRecords, owner: string, kind: string, id: string, v2 = false) {
    if (kind === 'DELETE')
      return null;
    if (kind === 'ALERT') {
      const row = await r.alert(owner, id, v2);
      if (!row)
        throw notFound();
      return this.alertView(row, v2);
    }
    const row = await r.rule(owner, id, v2);
    if (!row || row.deletedAt)
      throw notFound();
    return this.ruleView(row, v2);
  }
  private mutation(p: Principal, operation: string, key: unknown, raw: Record<string, unknown>, work: (r: AlertRecords, now: Date, scope: object) => Promise<{
    kind: string;
    id: string;
  }>, v2 = false) {
    if (v2)
      operation = `V2_${operation}`;
    const requestKey = uuid(key), hash = digest(raw);
    return database(() => this.auth.runAuthorized(p, async (scope) => {
      const r = this.repository.in(scope), now = this.clock.now();
      await r.expire(p.userId, now);
      const receipt = await r.receipt(p.userId, operation, requestKey);
      if (receipt) {
        if (receipt.digest !== hash)
          throw resourceError(409, 'IDEMPOTENCY_CONFLICT');
        const saved = receipt.result as {
          kind: string;
          id: string;
        };
        return this.current(r, p.userId, saved.kind, saved.id, v2);
      }
      const result = await work(r, now, scope);
      await r.saveReceipt(p.userId, operation, requestKey, hash, result, now);
      return this.current(r, p.userId, result.kind, result.id, v2);
    }));
  }
  options(p: Principal) {
    return database(() => this.auth.readAuthorized(p, async () => ({
      policyVersion: ALERT_POLICY,
      metrics: ALERT_METRICS.map(metric => ({ metric, unit: ALERT_UNITS[metric], sourceType: 'USER_INPUT' })),
      freshnessSeconds: 86400,
      cooldownSeconds: 86400,
      maxRules: 6,
      defaultEnabled: false,
      severity: 'INFO',
      referenceOnly: true,
      disclosure: 'Ngưỡng cá nhân do bạn cấu hình, không phải ngưỡng y tế được xác nhận. Cảnh báo chỉ tham khảo; không có cảnh báo không có nghĩa sức khỏe bình thường.'
    })));
  }
  rules(p: Principal, v2 = false) {
    return database(() => this.auth.readAuthorized(p, async (scope) => (await this.repository.in(scope).rules(p.userId, v2)).map(r => this.ruleView(r, v2))));
  }
  create(p: Principal, input: unknown, key: unknown) {
    const parsed = createRule(input);
    return this.mutation(p, 'RULE_CREATE', key, parsed, async (r, now) => {
      if ((await r.rules(p.userId)).some(v => v.metric === parsed.metric))
        throw resourceError(409, 'SMART_ALERT_RULE_EXISTS');
      const row: Rule = {
        ...parsed,
        id: randomUUID(),
        userId: p.userId,
        enabled: false,
        version: 1,
        effectiveAt: now,
        createdAt: now,
        updatedAt: now,
        deletedAt: null
      };
      await r.saveRule(row, true);
      await r.revision(row);
      await r.audit(p.userId, row.id, 'RULE_CREATE', 1, now);
      return { kind: 'RULE', id: row.id };
    });
  }
  patchRule(p: Principal, rawId: unknown, input: unknown, key: unknown, v2 = false) {
    const id = uuid(rawId), raw = object(input, ['expectedVersion', 'lower', 'upper', 'enabled', 'notificationsEnabled', 'policyVersion']), version = expectedVersion(raw.expectedVersion);
    const hasBounds = Object.hasOwn(raw, 'lower') || Object.hasOwn(raw, 'upper');
    if (!hasBounds && !Object.hasOwn(raw, 'enabled') && !Object.hasOwn(raw, 'notificationsEnabled'))
      return invalid();
    if (Object.hasOwn(raw, 'enabled'))
      boolean(raw.enabled);
    if (Object.hasOwn(raw, 'notificationsEnabled'))
      boolean(raw.notificationsEnabled);
    return this.mutation(p, `RULE_PATCH:${id}`, key, raw, async (r, now, scope) => {
      const row = await r.rule(p.userId, id, v2);
      if (!row || row.deletedAt)
        throw notFound();
      if (row.version !== version)
        throw resourceError(409, 'VERSION_CONFLICT');
      if (hasBounds)
        Object.assign(row, bounds(row.metric, raw.lower, raw.upper));
      const validatePolicy = (value: unknown) => {
        if (row.sourceType !== 'HEALTH_CONNECT')
          return policy(value);
        if (value !== HC_ALERT_POLICY)
          throw resourceError(409, 'SMART_ALERT_POLICY_CHANGED');
        return HC_ALERT_POLICY;
      };
      if (hasBounds || raw.enabled === true)
        row.policyVersion = validatePolicy(raw.policyVersion);
      else if (raw.policyVersion !== undefined)
        validatePolicy(raw.policyVersion);
      if (row.sourceType === 'HEALTH_CONNECT' && (raw.enabled === true || hasBounds))
        await this.bindingAvailable(scope, p.userId, {
          sourceType: 'HEALTH_CONNECT',
          connectionId: row.connectionId ?? null,
          sourceApp: row.sourceApp ?? null
        });
      const previousEnabled = row.enabled;
      if (Object.hasOwn(raw, 'enabled'))
        row.enabled = boolean(raw.enabled);
      if (Object.hasOwn(raw, 'notificationsEnabled'))
        row.notificationsEnabled = boolean(raw.notificationsEnabled);
      const changed = hasBounds || previousEnabled !== row.enabled;
      row.version++;
      row.updatedAt = now;
      if (changed)
        row.effectiveAt = now;
      await r.saveRule(row, false);
      await r.revision(row);
      if (raw.notificationsEnabled === false)
        await r.suppressNotifications(p.userId, id, now);
      if (changed)
        await r.invalidate(p.userId, { ruleId: id }, row.enabled ? 'RULE_CHANGED' : 'RULE_DISABLED', now);
      await r.audit(p.userId, id, 'RULE_PATCH', row.version, now);
      return { kind: 'RULE', id };
    }, v2);
  }
  removeRule(p: Principal, rawId: unknown, input: unknown, key: unknown, v2 = false) {
    const id = uuid(rawId), raw = object(input, ['expectedVersion']), version = expectedVersion(raw.expectedVersion);
    return this.mutation(p, `RULE_DELETE:${id}`, key, raw, async (r, now) => {
      const row = await r.rule(p.userId, id, v2);
      if (!row || row.deletedAt)
        throw notFound();
      if (row.version !== version)
        throw resourceError(409, 'VERSION_CONFLICT');
      row.deletedAt = now;
      row.enabled = false;
      row.updatedAt = now;
      row.version++;
      await r.saveRule(row, false);
      await r.revision(row);
      await r.invalidate(p.userId, { ruleId: id }, 'RULE_DELETED', now);
      await r.audit(p.userId, id, 'RULE_DELETE', row.version, now);
      return { kind: 'DELETE', id };
    }, v2);
  }
  list(p: Principal, input: unknown, v2 = false) {
    const q = alertQuery(input);
    return database(() => this.auth.runAuthorized(p, async (scope) => {
      const r = this.repository.in(scope);
      await r.expire(p.userId, this.clock.now());
      const found = await r.alerts(p.userId, q, v2);
      return new PageResult(found.rows.map(row => this.alertView(row, v2)), { page: q.page, pageSize: q.pageSize, total: found.total });
    }));
  }
  get(p: Principal, rawId: unknown, v2 = false) {
    const id = uuid(rawId);
    return database(() => this.auth.runAuthorized(p, async (scope) => {
      const r = this.repository.in(scope);
      await r.expire(p.userId, this.clock.now());
      return this.current(r, p.userId, 'ALERT', id, v2);
    }));
  }
  status(p: Principal, rawId: unknown, input: unknown, key: unknown, v2 = false) {
    const id = uuid(rawId), raw = object(input, ['expectedVersion', 'status']), version = expectedVersion(raw.expectedVersion), status = member(raw.status, ['ACKNOWLEDGED', 'DISMISSED']);
    return this.mutation(p, `ALERT_STATUS:${id}`, key, raw, async (r, now) => {
      const row = await r.alert(p.userId, id, v2);
      if (!row)
        throw notFound();
      if (row.version !== version || row.status === 'DISMISSED' && status !== 'DISMISSED')
        throw resourceError(409, 'VERSION_CONFLICT');
      if (row.status !== status) {
        row.status = status;
        row.version++;
        await r.saveAlert(row, false);
        await r.audit(p.userId, id, status, row.version, now);
      }
      return { kind: 'ALERT', id };
    }, v2);
  }
  private async bindingAvailable(scope: object, owner: string, source: SourceBinding) {
    if (source.sourceType === 'HEALTH_CONNECT') {
      if (!this.healthSync)
        throw resourceError(503, 'DATABASE_UNAVAILABLE');
      await this.healthSync.alertBinding(scope, owner, source.connectionId!, source.sourceApp!);
    }
  }
  optionsV2(p: Principal) {
    return database(() => this.auth.runAuthorized(p, async (scope) => ({
      policies: [ALERT_POLICY, HC_ALERT_POLICY],
      metrics: ALERT_METRICS.map(metric => ({ metric, unit: ALERT_UNITS[metric], sourceType: 'USER_INPUT' })).concat([{ metric: 'heartRateBpm', unit: 'bpm', sourceType: 'HEALTH_CONNECT' }]),
      sources: await this.healthSync!.alertSources(p, scope),
      freshnessSeconds: 86400,
      cooldownSeconds: 86400,
      maxManualRules: 6,
      maxHealthConnectRules: 6,
      defaultEnabled: false,
      severity: 'INFO',
      referenceOnly: true,
      disclosure: 'Ngưỡng cá nhân do bạn cấu hình, chưa phải ngưỡng y tế được kiểm chứng. Cảnh báo chỉ tham khảo.'
    })));
  }
  createV2(p: Principal, input: unknown, key: unknown) {
    const raw = object(input, ['metric', 'lower', 'upper', 'policyVersion', 'notificationsEnabled', 'source']), binding = object(raw.source, ['sourceType', 'connectionId', 'sourceApp']), sourceType = member(binding.sourceType, ['USER_INPUT', 'HEALTH_CONNECT']);
    let source: SourceBinding = { sourceType };
    if (sourceType === 'USER_INPUT') {
      if (binding.connectionId !== undefined || binding.sourceApp !== undefined)
        return invalid();
    }
    else {
      source = { sourceType, connectionId: uuid(binding.connectionId), sourceApp: sourceId(binding.sourceApp) };
    }
    const metric = member(raw.metric, sourceType === 'HEALTH_CONNECT' ? ['heartRateBpm'] as const : ALERT_METRICS), threshold = bounds(metric, raw.lower, raw.upper);
    const policyVersion = sourceType === 'USER_INPUT' ? policy(raw.policyVersion) : raw.policyVersion === HC_ALERT_POLICY ? HC_ALERT_POLICY : (() => { throw resourceError(409, 'SMART_ALERT_POLICY_CHANGED'); })();
    const parsed = {
      metric,
      ...threshold,
      policyVersion,
      notificationsEnabled: boolean(raw.notificationsEnabled),
      source
    }, sourceScopeKey = sourceType === 'USER_INPUT' ? 'manual' : digest({ connectionId: source.connectionId, sourceApp: source.sourceApp });
    return this.mutation(p, 'RULE_CREATE', key, parsed, async (r, now, scope) => {
      await this.bindingAvailable(scope, p.userId, source);
      const rules = await r.rules(p.userId, true);
      if (rules.filter(row => (row.sourceType ?? 'USER_INPUT') === sourceType).length >= 6 || rules.some(row => row.metric === metric && (row.sourceScopeKey ?? 'manual') === sourceScopeKey))
        throw resourceError(409, 'SMART_ALERT_RULE_EXISTS');
      const row: Rule = {
        id: randomUUID(),
        userId: p.userId,
        metric,
        ...threshold,
        policyVersion,
        notificationsEnabled: parsed.notificationsEnabled,
        enabled: false,
        version: 1,
        effectiveAt: now,
        createdAt: now,
        updatedAt: now,
        deletedAt: null,
        sourceType,
        sourceScopeKey,
        connectionId: source.connectionId ?? null,
        sourceApp: source.sourceApp ?? null
      };
      await r.saveRule(row, true);
      await r.revision(row);
      await r.audit(p.userId, row.id, 'RULE_CREATE', 1, now);
      return { kind: 'RULE', id: row.id };
    }, true);
  }
  async expireOwner(owner: string) {
    await this.uow.run(`account:${owner}`, async (_a, scope) => this.repository.in(scope).expire(owner, this.clock.now()));
  }
  async evaluate(claim: Change) {
    return this.uow.run(`account:${claim.userId}`, async (accounts, scope) => {
      const r = this.repository.in(scope), now = this.clock.now(), job = await r.job(claim.userId, claim.id);
      if (!job || job.status !== 'RUNNING' || job.leaseToken !== claim.leaseToken || !job.leaseUntil || job.leaseUntil <= now)
        return;
      const account = await accounts.get(job.userId);
      if (account?.status === 'ACTIVE' && !account.deletedAt) {
        const source = await this.vitals.alertSource(scope, job.userId, job.sourceId);
        await r.expire(job.userId, now);
        for (const rule of await r.rules(job.userId)) {
          if (!rule.enabled || rule.policyVersion !== ALERT_POLICY)
            continue;
          const ev: Evaluation = {
            id: randomUUID(),
            userId: job.userId,
            ruleId: rule.id,
            ruleVersion: rule.version,
            sourceId: job.sourceId,
            sourceVersion: job.sourceVersion,
            outcome: 'SKIPPED',
            alertId: null,
            evaluatedAt: now
          };
          if (await r.evaluated(ev))
            continue;
          if (!source || source.deletedAt || source.version !== job.sourceVersion || source.sourceType !== 'USER_INPUT')
            ev.outcome = 'SOURCE_CHANGED';
          else if (source.measuredAt > now || now.getTime() - source.measuredAt.getTime() > ALERT_WINDOW)
            ev.outcome = 'STALE_OR_FUTURE';
          else if (source.measuredAt < rule.effectiveAt || job.occurredAt < rule.effectiveAt)
            ev.outcome = 'BEFORE_RULE';
          else {
            const value = source.values[rule.metric];
            if (value === null)
              ev.outcome = 'MISSING';
            else if (!matches(value, rule.lower, rule.upper))
              ev.outcome = 'WITHIN_BOUNDS';
            else {
              const cooldown = await r.cooldown(job.userId, rule.id);
              if (cooldown && now.getTime() - cooldown.lastTriggeredAt.getTime() < ALERT_WINDOW) {
                ev.outcome = 'COOLDOWN';
                ev.alertId = cooldown.alertId;
                const prior = await r.alert(job.userId, cooldown.alertId);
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
                  ruleId: rule.id,
                  ruleRevision: rule.version,
                  ruleVersion: String(rule.version),
                  sourceId: source.id,
                  sourceVersion: source.version,
                  metric: rule.metric,
                  severity: 'INFO',
                  status: 'ACTIVE',
                  validity: 'VALID',
                  invalidationReason: null,
                  title: 'Ngoài ngưỡng theo dõi cá nhân',
                  message: 'Giá trị bạn ghi nhận nằm ngoài ngưỡng theo dõi đã cấu hình. Thông tin tham khảo, không phải kết luận y tế.',
                  evidence: {
                    metric: rule.metric,
                    value,
                    unit: ALERT_UNITS[rule.metric],
                    lower: rule.lower,
                    upper: rule.upper,
                    measuredAt: source.measuredAt.toISOString(),
                    sourceType: 'USER_INPUT',
                    sourceId: source.id,
                    sourceVersion: source.version
                  },
                  triggeredAt: now,
                  evaluatedAt: now,
                  lastObservedAt: now,
                  expiresAt: new Date(source.measuredAt.getTime() + ALERT_WINDOW),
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
          }
          await r.evaluation(ev);
        }
      }
      job.status = 'DONE';
      job.completedAt = now;
      job.leaseToken = null;
      job.leaseUntil = null;
      job.errorCode = null;
      await r.finish(job);
    });
  }
}
