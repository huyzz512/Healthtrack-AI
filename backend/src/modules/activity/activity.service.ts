import { randomUUID } from 'node:crypto';
import { Inject, Injectable } from '@nestjs/common';
import { AuthApplicationService } from '../auth/auth.service.js';
import type { Principal } from '../auth/auth.crypto.js';
import { HealthSyncApplicationService } from '../health-sync/health-sync.service.js';
import { PageResult } from '../../common/http/private-resource.js';
import { database, invalid, member, object, resourceError, text, uuid } from '../../common/validation/health-input.js';
import { expectedVersion, SOURCES } from '../../common/measurements/measurement.js';
import { localTime } from '../../common/time/local-day.js';
import { ActivityClock, ActivityRepository } from './activity.port.js';
import type { ActivityRecords, Goal, Observation, Suggestion, Workout } from './activity.port.js';
import { conflict, date, dayStart, digest, error, goalConfig, GOALS, instant, integer, LIMIT, manualInstant, missing, nanos, nsNow, pagination, periodStart, range, shift, source, WORKOUT_FIELDS, workoutInput } from './activity.input.js';
import type { GoalConfig, GoalType, SourcePolicy } from './activity.input.js';
import { achievement, metric } from './activity.progress.js';
import type { Metric, Quantity } from './activity.progress.js';
import type { QueryBudget } from '../../common/analytics/source.js';
const emptyQuantity = (state: string): Quantity => ({
  state,
  value: null,
  exactValue: null,
  observationCount: 0,
  excludedCount: 0,
  conflictingCount: 0,
  crossingBoundaryCount: 0,
  missingValueCount: 0
});
const min = (a: bigint, b: bigint) => a < b ? a : b;
const max = (a: bigint, b: bigint) => a > b ? a : b;
function metadata(now: Date, userId: string, key: string, hash: string) {
  return {
    id: randomUUID(),
    userId,
    version: 1,
    idempotencyKey: key,
    creationDigest: hash,
    contractVersion: 1,
    createdAt: now,
    updatedAt: now
  };
}
function publicMeta(row: Goal | Workout | Suggestion) {
  return {
    id: row.id,
    version: row.version,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString()
  };
}
function workoutView(row: Workout) {
  return {
    ...publicMeta(row),
    activityType: row.activityType,
    startedAt: row.startedAt.toISOString(),
    endedAt: row.endedAt?.toISOString() ?? null,
    durationSeconds: row.durationSeconds,
    distanceMeters: row.distanceMeters,
    caloriesBurnedKcal: row.caloriesBurnedKcal,
    caloriesBurnedSource: row.caloriesBurnedKcal === null ? null : row.contractVersion === 1 ? 'USER_REPORTED' : 'UNKNOWN',
    steps: row.steps,
    note: row.note,
    sourceType: row.sourceType,
    sourceApp: row.sourceApp,
    sourceDevice: row.sourceDevice,
    sourceRecordId: row.sourceRecordId,
    dataState: row.endedAt && row.durationSeconds && row.endedAt > row.startedAt ? 'VALID' : 'LEGACY_INCOMPLETE'
  };
}
function goalView(row: Goal) {
  return {
    ...publicMeta(row),
    type: row.type,
    targetValue: row.targetValue,
    unit: row.unit,
    period: row.period,
    timezone: row.timezone,
    startDate: row.startDate,
    endDate: row.endDate,
    source: row.sourcePolicy,
    status: row.status,
    endedAt: row.endedAt?.toISOString() ?? null,
    dataState: row.contractVersion === 1 ? 'VALID' : 'LEGACY_INCOMPLETE'
  };
}
function configOf(row: Goal): GoalConfig { return goalConfig({ ...row, source: row.sourcePolicy }); }
function suggestionView(row: Suggestion) {
  return {
    ...publicMeta(row),
    activityGoalId: row.activityGoalId,
    goalVersion: row.choice?.goalVersion ?? null,
    activityType: row.choice?.activityType ?? null,
    durationMinutes: row.choice?.durationMinutes ?? null,
    intensity: row.choice?.intensity ?? null,
    title: row.title,
    description: row.description,
    rationale: row.rationale,
    rationaleCode: row.choice?.rationaleCode ?? null,
    contextState: row.choice?.contextState ?? null,
    mode: row.choice?.mode ?? 'LEGACY_UNKNOWN',
    isMock: row.choice?.isMock ?? null,
    catalogVersion: row.choice?.catalogVersion ?? null,
    status: row.status,
    generatedAt: row.generatedAt.toISOString(),
    expiresAt: row.expiresAt?.toISOString() ?? null
  };
}
function observation(row: Workout): Observation {
  return {
    id: row.id,
    start: row.startNs,
    end: row.endNs,
    valid: row.contractVersion === 1 && row.sourceType === 'USER_INPUT',
    steps: row.steps,
    distance: row.distanceMeters,
    kcal: row.caloriesBurnedKcal
  };
}
function workoutValues(row: Workout) {
  return {
    activityType: row.activityType,
    startedAt: row.startedAt.toISOString(),
    durationSeconds: row.durationSeconds,
    note: row.note,
    distanceMeters: row.distanceMeters,
    caloriesBurnedKcal: row.caloriesBurnedKcal,
    steps: row.steps
  };
}
@Injectable()
export class ActivityApplicationService {
  constructor(
    @Inject(AuthApplicationService)
    private readonly auth: AuthApplicationService,
    @Inject(ActivityRepository)
    private readonly repository: ActivityRepository,
    @Inject(HealthSyncApplicationService)
    private readonly sync: HealthSyncApplicationService,
    @Inject(ActivityClock)
    private readonly clock: ActivityClock) { }
  private run<T>(principal: Principal, work: (records: ActivityRecords, scope: object) => Promise<T>) {
    return database(() => this.auth.runAuthorized(principal, scope => work(this.repository.in(scope), scope)));
  }
  private async ownGoal(records: ActivityRecords, principal: Principal, id: string) { return await records.goal(principal.userId, id) ?? missing(); }
  createWorkout(principal: Principal, input: unknown, rawKey: unknown) {
    const raw = object(input, WORKOUT_FIELDS), key = uuid(rawKey);
    return this.run(principal, async (records) => {
      const now = this.clock.now(), values = this.parseWorkout(raw, new Date('9999-12-31T23:59:59.999Z')), hash = digest({ ...values, startedAt: values.startedAt.toISOString(), endedAt: values.endedAt.toISOString() });
      const prior = await records.workoutByKey(principal.userId, key);
      if (prior) {
        if (prior.creationDigest !== hash)
          throw resourceError(409, 'IDEMPOTENCY_CONFLICT');
        if (prior.deletedAt)
          throw resourceError(410, 'RESOURCE_DELETED');
        return workoutView(prior);
      }
      if (values.endedAt > now)
        return error();
      const row: Workout = {
        ...metadata(now, principal.userId, key, hash),
        ...values,
        startNs: nsNow(values.startedAt),
        endNs: nsNow(values.endedAt),
        sourceType: 'USER_INPUT',
        sourceApp: null,
        sourceDevice: null,
        sourceRecordId: null,
        deletedAt: null
      };
      await records.saveWorkout(row, true);
      return workoutView(row);
    });
  }
  private parseWorkout(raw: Record<string, unknown>, now: Date) { return workoutInput(raw, now); }
  workouts(principal: Principal, input: unknown) {
    const raw = object(input, ['page', 'pageSize', 'from', 'to', 'activityType', 'sourceType']), pages = pagination(raw), from = raw.from === undefined ? null : manualInstant(raw.from), to = raw.to === undefined ? null : manualInstant(raw.to);
    if (from && to && from >= to)
      return invalid();
    const activityType = raw.activityType === undefined ? null : text(raw.activityType, 100), sourceType = raw.sourceType === undefined ? null : member(raw.sourceType, SOURCES);
    return this.run(principal, async (records) => {
      const result = await records.workouts(principal.userId, { ...pages, from, to, activityType, sourceType });
      return new PageResult(result.rows.map(workoutView), { ...pages, total: result.total });
    });
  }
  getWorkout(principal: Principal, rawId: unknown) {
    const id = uuid(rawId);
    return this.run(principal, async (records) => {
      const row = await records.workout(principal.userId, id);
      if (!row || row.deletedAt)
        return missing();
      return workoutView(row);
    });
  }
  patchWorkout(principal: Principal, rawId: unknown, input: unknown) {
    const id = uuid(rawId), raw = object(input, ['expectedVersion', ...WORKOUT_FIELDS]), version = expectedVersion(raw.expectedVersion);
    if (!WORKOUT_FIELDS.some(key => Object.hasOwn(raw, key)))
      return invalid();
    return this.run(principal, async (records) => {
      const row = await records.workout(principal.userId, id);
      if (!row || row.deletedAt)
        return missing();
      if (row.sourceType !== 'USER_INPUT')
        throw resourceError(403, 'FORBIDDEN_RESOURCE');
      if (row.version !== version)
        conflict();
      const now = this.clock.now(), values = this.parseWorkout({ ...workoutValues(row), ...raw }, now), timeChanged = Object.hasOwn(raw, 'startedAt') || Object.hasOwn(raw, 'durationSeconds');
      if (!timeChanged && (row.endNs === null || row.endNs - row.startNs !== BigInt(values.durationSeconds) * 1000000000n))
        return error();
      const updated = {
        ...row,
        ...values,
        startNs: timeChanged ? nsNow(values.startedAt) : row.startNs,
        endNs: timeChanged ? nsNow(values.endedAt) : row.endNs,
        contractVersion: 1,
        version: version + 1,
        updatedAt: now
      };
      if (row.contractVersion === 1 && digest(workoutValues(row)) === digest(workoutValues(updated)))
        return workoutView(row);
      await records.saveWorkout(updated, timeChanged);
      return workoutView(updated);
    });
  }
  deleteWorkout(principal: Principal, rawId: unknown, input: unknown) {
    const id = uuid(rawId), raw = object(input, ['expectedVersion']), version = expectedVersion(raw.expectedVersion);
    return this.run(principal, async (records) => {
      const row = await records.workout(principal.userId, id);
      if (!row)
        return missing();
      if (row.sourceType !== 'USER_INPUT')
        throw resourceError(403, 'FORBIDDEN_RESOURCE');
      if (row.deletedAt)
        return;
      if (row.version !== version)
        conflict();
      const now = this.clock.now();
      await records.saveWorkout({ ...row, version: version + 1, deletedAt: now, updatedAt: now }, false);
    });
  }
  sources(principal: Principal) {
    return this.run(principal, async (_records, scope) => ({
      sources: [
        {
          sourceType: 'USER_INPUT',
          connectionId: null,
          sourceApp: null,
          connectionStatus: null,
          supportedGoalTypes: [...GOALS],
          syncCoverage: null
        },
        ...(await this.sync.activitySources(principal, scope)).map(item => ({
          sourceType: 'HEALTH_CONNECT',
          connectionId: item.connectionId,
          sourceApp: item.sourceApp,
          connectionStatus: item.connection.status,
          supportedGoalTypes: item.streams.flatMap(stream => stream.recordType === 'STEPS' ? ['STEPS'] : stream.recordType === 'EXERCISE' ? ['ACTIVE_MINUTES', 'WORKOUT_SESSIONS'] : []),
          syncCoverage: item.streams.filter(stream => ['STEPS', 'EXERCISE'].includes(stream.recordType)).map(stream => ({ recordType: stream.recordType, state: stream.coverageState }))
        }))
      ]
    }));
  }
  private async checkSource(principal: Principal, scope: object, cfg: GoalConfig) {
    if (cfg.source.sourceType === 'USER_INPUT')
      return;
    const policy = cfg.source, choice = (await this.sync.activitySources(principal, scope)).find(item => item.connectionId === policy.connectionId && item.sourceApp === policy.sourceApp);
    if (!choice) {
      await this.sync.activityRead(principal, scope, cfg.type === 'STEPS' ? 'STEPS' : 'EXERCISE', 0n, 1n, false, policy);
      return error('ACTIVITY_SOURCE_UNAVAILABLE');
    }
    if (choice.connection.status !== 'ACTIVE' || !choice.connection.allowedDataTypes.includes(cfg.type === 'STEPS' ? 'STEPS' : 'EXERCISE'))
      return error('ACTIVITY_SOURCE_UNAVAILABLE');
  }
  createGoal(principal: Principal, input: unknown, rawKey: unknown) {
    const raw = object(input, [
      'type',
      'targetValue',
      'unit',
      'period',
      'timezone',
      'startDate',
      'endDate',
      'source',
      'allowOverlap'
    ]), cfg = goalConfig(raw), key = uuid(rawKey);
    if (raw.allowOverlap !== undefined && typeof raw.allowOverlap !== 'boolean')
      return invalid();
    const allowOverlap = raw.allowOverlap ?? false, hash = digest({ cfg, allowOverlap });
    return this.run(principal, async (records, scope) => {
      const prior = await records.goalByKey(principal.userId, key);
      if (prior) {
        if (prior.creationDigest !== hash)
          throw resourceError(409, 'IDEMPOTENCY_CONFLICT');
        return goalView(prior);
      }
      await this.checkSource(principal, scope, cfg);
      if (!allowOverlap && await records.overlappingGoals(cfg, principal.userId))
        throw resourceError(409, 'ACTIVITY_GOAL_CONFLICT');
      const { source: policy, ...fields } = cfg;
      const now = this.clock.now(), row: Goal = {
        ...metadata(now, principal.userId, key, hash),
        ...fields,
        active: true,
        sourcePolicy: policy,
        endedAt: null
      };
      await records.saveGoal(row);
      await records.appendRevision({
        id: randomUUID(),
        userId: principal.userId,
        goalId: row.id,
        version: 1,
        effectiveDate: cfg.startDate,
        configuration: cfg,
        createdAt: now
      });
      return goalView(row);
    });
  }
  goals(principal: Principal, input: unknown) {
    const raw = object(input, ['page', 'pageSize', 'type', 'status']), pages = pagination(raw), type = raw.type === undefined ? null : member(raw.type, GOALS), status = raw.status === undefined ? null : member(raw.status, ['ACTIVE', 'PAUSED', 'ENDED']);
    return this.run(principal, async (records) => {
      const result = await records.goals(principal.userId, pages.page, pages.pageSize, type, status);
      return new PageResult(result.rows.map(goalView), { ...pages, total: result.total });
    });
  }
  getGoal(principal: Principal, rawId: unknown) {
    const id = uuid(rawId);
    return this.run(principal, async (records) => goalView(await this.ownGoal(records, principal, id)));
  }
  patchGoal(principal: Principal, rawId: unknown, input: unknown) {
    const id = uuid(rawId), raw = object(input, ['expectedVersion', 'targetValue', 'endDate', 'status']), version = expectedVersion(raw.expectedVersion);
    if (Object.keys(raw).length < 2)
      return invalid();
    return this.run(principal, async (records) => {
      const row = await this.ownGoal(records, principal, id);
      if (row.version !== version)
        conflict();
      if (row.contractVersion !== 1)
        return error();
      const old = configOf(row), cfg = goalConfig({ ...old, ...raw });
      if (digest(old) === digest(cfg))
        return goalView(row);
      if (old.status === 'ENDED')
        return error();
      const now = this.clock.now(), today = localTime(now, cfg.timezone).date;
      if (Object.hasOwn(raw, 'endDate') && cfg.endDate !== null && cfg.endDate < today)
        return error();
      if (Object.hasOwn(raw, 'targetValue') && old.endDate !== null && old.endDate < today)
        return error();
      const effectiveDate = [cfg.startDate, periodStart(today, cfg.period)].sort().at(-1)!;
      const updated: Goal = {
        ...row,
        targetValue: cfg.targetValue,
        endDate: cfg.endDate,
        status: cfg.status,
        active: cfg.status === 'ACTIVE',
        endedAt: cfg.status === 'ENDED' ? now : null,
        version: version + 1,
        updatedAt: now
      };
      await records.saveGoal(updated);
      await records.appendRevision({
        id: randomUUID(),
        userId: principal.userId,
        goalId: id,
        version: updated.version,
        effectiveDate,
        configuration: cfg,
        createdAt: now
      });
      return goalView(updated);
    });
  }
  revisions(principal: Principal, rawId: unknown, input: unknown) {
    const id = uuid(rawId), pages = pagination(object(input, ['page', 'pageSize']));
    return this.run(principal, async (records) => {
      await this.ownGoal(records, principal, id);
      const result = await records.revisions(principal.userId, id, pages.page, pages.pageSize);
      return new PageResult(result.rows.map(row => ({
        version: row.version,
        effectiveDate: row.effectiveDate,
        configuration: row.configuration,
        createdAt: row.createdAt.toISOString()
      })), { ...pages, total: result.total });
    });
  }
  private async observations(principal: Principal, records: ActivityRecords, scope: object, policy: SourcePolicy, type: GoalType, from: bigint, to: bigint, activityType: string | null = null) {
    if (policy.sourceType === 'USER_INPUT')
      return {
        rows: (await records.scan(principal.userId, { from, to, overlap: true, sourceType: 'USER_INPUT', activityType })).map(observation),
        complete: true,
        coverage: null,
        authorized: true
      };
    const data = await this.sync.activityRead(principal, scope, type === 'STEPS' ? 'STEPS' : 'EXERCISE', from, to, true, policy);
    const stream = data.stream;
    const complete = data.connection?.status === 'ACTIVE' && data.connection.allowedDataTypes.includes(type === 'STEPS' ? 'STEPS' : 'EXERCISE') && !data.open && stream?.coverageState === 'COMPLETE_WITHIN_WINDOW'
      && stream.verifiedFromNs !== null && stream.verifiedToNs !== null && stream.verifiedFromNs <= from && stream.verifiedToNs >= to;
    return {
      rows: data.rows.map(row => ({
        id: row.id,
        start: row.eventStartNs!,
        end: row.eventEndNs,
        valid: true,
        steps: type === 'STEPS' ? Number(row.payload?.count) : null,
        distance: null,
        kcal: null
      })),
      complete: !!complete,
      authorized: !!(data.connection?.status === 'ACTIVE' && data.connection.allowedDataTypes.includes(type === 'STEPS' ? 'STEPS' : 'EXERCISE') && !data.open),
      coverage: {
        connectionStatus: data.connection?.status ?? null,
        state: stream?.coverageState ?? 'NEVER_SYNCED',
        verifiedFrom: stream?.verifiedFromNs == null ? null : instant(stream.verifiedFromNs),
        verifiedTo: stream?.verifiedToNs == null ? null : instant(stream.verifiedToNs),
        lastCompletedSnapshotAt: stream?.lastCompletedSnapshotAt?.toISOString() ?? null
      }
    };
  }
  progress(principal: Principal, rawId: unknown, input: unknown) {
    const id = uuid(rawId), day = date(object(input, ['date']).date);
    return this.run(principal, async (records, scope) => this.progressIn(principal, records, scope, await this.ownGoal(records, principal, id), day, this.clock.now()));
  }
  private async progressIn(principal: Principal, records: ActivityRecords, scope: object, goal: Goal, day: string, now: Date, read?: (policy: SourcePolicy, type: GoalType, from: bigint, to: bigint) => Promise<{
    rows: Observation[];
    complete: boolean;
    coverage: unknown;
  }>) {
    const id = goal.id, managed = goal.contractVersion === 1;
    const timezone = goal.timezone, period = goal.period, anchor = periodStart(day, period), applicable = [anchor, goal.startDate].sort().at(-1)!;
    const revision = managed ? await records.effectiveRevision(principal.userId, id, applicable) : null;
    const cfg = revision?.configuration ?? (managed ? configOf(goal) : null);
    let from: bigint | null = null, to: bigint | null = null, observedTo: bigint | null = null, quantity = emptyQuantity('LEGACY_UNSUPPORTED'), coverage: unknown = null;
    if (cfg && timezone) {
      const endDay = shift(anchor, period === 'DAILY' ? 1 : 7), startDay = [anchor, cfg.startDate].sort().at(-1)!, lastDay = cfg.endDate ? [endDay, shift(cfg.endDate, 1)].sort()[0]! : endDay;
      // Reject skipped queried dates even when the enclosing week exists.
      dayStart(day, timezone);
      const fullFrom = dayStart(anchor, timezone), fullTo = dayStart(endDay, timezone);
      if (startDay >= lastDay || day < cfg.startDate || (cfg.endDate !== null && day > cfg.endDate)) {
        from = fullFrom;
        to = fullTo;
        quantity = emptyQuantity('OUTSIDE_RANGE');
      }
      else {
        from = dayStart(startDay, timezone);
        to = dayStart(lastDay, timezone);
        if (goal.endedAt)
          to = min(to, nsNow(goal.endedAt));
        const cut = min(to, nsNow(now));
        if (cut <= from)
          quantity = emptyQuantity('OUTSIDE_RANGE');
        else {
          observedTo = cut;
          const data = await (read ? read(cfg.source, cfg.type, from, cut) : this.observations(principal, records, scope, cfg.source, cfg.type, from, cut));
          coverage = data.coverage;
          quantity = metric(data.rows, cfg.type, from, cut, data.complete);
        }
      }
    }
    const { value: _value, exactValue: _exact, ...counts } = quantity;
    void _value;
    void _exact;
    return {
      goalId: id,
      goalVersion: goal.version,
      effectiveRevisionVersion: revision?.version ?? null,
      date: day,
      period,
      timezone,
      from: from === null ? null : instant(from),
      to: to === null ? null : instant(to),
      observedTo: observedTo === null ? null : instant(observedTo),
      source: cfg?.source ?? null,
      unit: goal.unit,
      targetValue: cfg?.targetValue ?? goal.targetValue,
      ...counts,
      ...achievement(quantity, cfg?.targetValue ?? goal.targetValue),
      coverage,
      asOf: now.toISOString()
    };
  }
  analyticsWorkouts(principal: Principal, scope: object, from: bigint, to: bigint) {
    return this.auth.useAuthorizedScope(principal, scope, async () => (await this.repository.in(scope).scan(principal.userId, { from, to, overlap: true, sourceType: 'USER_INPUT', activityType: null })).map(observation));
  }
  healthHistory(principal: Principal, scope: object, from: bigint, to: bigint) {
    return this.auth.useAuthorizedScope(principal, scope, () => this.repository.in(scope).scan(principal.userId, { from, to, overlap: true, sourceType: null, activityType: null }));
  }
  analyticsGoalSelection(principal: Principal, scope: object) {
    return this.auth.useAuthorizedScope(principal, scope, () => this.repository.in(scope).activeManagedGoals(principal.userId));
  }
  analyticsValidateGoals(principal: Principal, scope: object, ids: string[]) {
    return this.auth.useAuthorizedScope(principal, scope, async () => {
      for (const id of ids)
        await this.ownGoal(this.repository.in(scope), principal, id);
    });
  }
  analyticsGoalPeriods(principal: Principal, scope: object, ids: string[], startDate: string, endDate: string, now: Date, budget: QueryBudget) {
    return this.auth.useAuthorizedScope(principal, scope, async () => {
      const records = this.repository.in(scope), result: Awaited<ReturnType<ActivityApplicationService['progressIn']>>[] = [];
      const cache = new Map<string, Awaited<ReturnType<ActivityApplicationService['observations']>>>();
      for (const id of ids) {
        const goal = await this.ownGoal(records, principal, id), days: string[] = [];
        let previous = '';
        for (let day = startDate; day <= endDate;) {
          const anchor = periodStart(day, goal.period);
          if (anchor !== previous) {
            days.push(goal.startDate > day && goal.startDate <= endDate && goal.startDate < shift(anchor, goal.period === 'DAILY' ? 1 : 7) ? goal.startDate : day);
            previous = anchor;
          }
          if (day === endDate)
            break;
          day = shift(day, 1);
        }
        let wideFrom: bigint | null = null, wideTo: bigint | null = null;
        if (goal.contractVersion === 1 && goal.timezone) {
          wideFrom = dayStart(periodStart(startDate, goal.period), goal.timezone);
          wideTo = min(dayStart(shift(periodStart(endDate, goal.period), goal.period === 'DAILY' ? 1 : 7), goal.timezone), nsNow(now));
        }
        const read = async (policy: SourcePolicy, type: GoalType, from: bigint, to: bigint) => {
          const left = wideFrom === null ? from : min(wideFrom, from), right = wideTo === null ? to : max(wideTo, to), key = digest({
            policy,
            type: policy.sourceType === 'USER_INPUT' ? 'MANUAL' : type === 'STEPS' ? 'STEPS' : 'EXERCISE',
            left: left.toString(),
            right: right.toString()
          });
          let data = cache.get(key);
          if (!data) {
            data = await this.observations(principal, records, scope, policy, type, left, right);
            cache.set(key, data);
            for (const row of data.rows) {
              budget.addRecord(policy.sourceType === 'USER_INPUT' ? 'workout' : 'hc', row.id);
              budget.addSample(policy.sourceType === 'USER_INPUT' ? 'workout' : 'hc', row.id);
            }
          }
          // Coverage must be evaluated for the requested period, not the widened cache window.
          if (policy.sourceType === 'HEALTH_CONNECT') {
            const c = data.coverage;
            const coverage = c as {
              connectionStatus: string | null;
              state: string;
              verifiedFrom: string | null;
              verifiedTo: string | null;
            } | null;
            return {
              ...data,
              complete: data.authorized && !!coverage && coverage.state === 'COMPLETE_WITHIN_WINDOW' && coverage.verifiedFrom !== null && coverage.verifiedTo !== null && nanos(coverage.verifiedFrom) <= from && nanos(coverage.verifiedTo) >= to
            };
          }
          return data;
        };
        for (const day of days) {
          if (result.length >= 3660)
            throw resourceError(422, 'ANALYTICS_QUERY_LIMIT_EXCEEDED');
          result.push(await this.progressIn(principal, records, scope, goal, day, now, read));
        }
      }
      return result;
    });
  }
  summary(principal: Principal, input: unknown) {
    const raw = object(input, ['from', 'to', 'sourceType', 'connectionId', 'sourceApp', 'activityType']), bounds = range(raw);
    const policy = source(Object.fromEntries(['sourceType', 'connectionId', 'sourceApp'].filter(key => Object.hasOwn(raw, key)).map(key => [key, raw[key]])));
    const activityType = raw.activityType === undefined ? null : text(raw.activityType, 100);
    if (activityType && policy.sourceType !== 'USER_INPUT')
      return invalid();
    return this.run(principal, async (records, scope) => {
      const data = await this.observations(principal, records, scope, policy, 'ACTIVE_MINUTES', bounds.from, bounds.to, activityType);
      const metrics = Object.fromEntries([
        ['sessionCount', 'WORKOUT_SESSIONS'],
        ['elapsedMinutes', 'ACTIVE_MINUTES'],
        ['distanceMeters', 'DISTANCE'],
        ['caloriesBurnedKcal', 'CALORIES_BURNED'],
        ['steps', 'STEPS']
      ].map(([key, kind]) => {
        const quantity = policy.sourceType === 'HEALTH_CONNECT' && ['DISTANCE', 'CALORIES_BURNED', 'STEPS'].includes(kind!) ? emptyQuantity('SOURCE_UNAVAILABLE') : metric(data.rows, kind as Metric, bounds.from, bounds.to, data.complete);
        return [key, { state: quantity.state, value: quantity.value, exactValue: quantity.exactValue }];
      }));
      return {
        from: instant(bounds.from),
        to: instant(bounds.to),
        source: policy,
        asOf: this.clock.now().toISOString(),
        observationCount: data.rows.length,
        excludedCount: data.rows.filter(row => !row.valid).length,
        metrics
      };
    });
  }
  history(principal: Principal, input: unknown) {
    const raw = object(input, ['from', 'to', 'page', 'pageSize', 'activityType', 'sourceType']), bounds = range(raw), pages = pagination(raw), filter = raw.sourceType === undefined ? null : member(raw.sourceType, ['USER_INPUT', 'HEALTH_CONNECT']);
    const activityType = raw.activityType === undefined ? null : text(raw.activityType, 100);
    return this.run(principal, async (records, scope) => {
      const manual = await records.scan(principal.userId, { ...bounds, overlap: false, sourceType: filter, activityType });
      const rows = manual.filter(row => ['USER_INPUT', 'HEALTH_CONNECT'].includes(row.sourceType)).map(row => ({
        order: row.startNs,
        kind: 'WORKOUT',
        id: row.id,
        connectionId: null,
        activityType: row.activityType,
        exerciseTypeCode: null,
        startedAt: row.startedAt.toISOString(),
        endedAt: row.endedAt?.toISOString() ?? null,
        durationSeconds: row.durationSeconds,
        distanceMeters: row.distanceMeters,
        caloriesBurnedKcal: row.caloriesBurnedKcal,
        caloriesBurnedSource: workoutView(row).caloriesBurnedSource,
        steps: row.steps,
        sourceType: row.sourceType,
        sourceApp: row.sourceApp,
        sourceDevice: row.sourceDevice,
        sourceDeviceType: null,
        sourceRecordId: row.sourceRecordId,
        editable: row.sourceType === 'USER_INPUT',
        dataState: workoutView(row).dataState,
        detailPath: `/api/v1/workouts/${row.id}`
      }));
      const imported = filter === 'USER_INPUT' || activityType !== null ? [] : (await this.sync.activityRead(principal, scope, 'EXERCISE', bounds.from, bounds.to, false, null)).rows;
      const combined = [
        ...rows,
        ...imported.map(row => ({
          order: row.eventStartNs!,
          kind: 'HEALTH_SYNC',
          id: row.id,
          connectionId: row.connectionId,
          activityType: null,
          exerciseTypeCode: row.payload?.exerciseTypeCode ?? null,
          startedAt: instant(row.eventStartNs!),
          endedAt: instant(row.eventEndNs!),
          durationSeconds: Number(row.eventEndNs! - row.eventStartNs!) / 1e9,
          distanceMeters: null,
          caloriesBurnedKcal: null,
          caloriesBurnedSource: null,
          steps: null,
          sourceType: 'HEALTH_CONNECT',
          sourceApp: row.sourceApp,
          sourceDevice: null,
          sourceDeviceType: row.sourceDeviceType,
          sourceRecordId: row.sourceRecordId,
          editable: false,
          dataState: 'VALID',
          detailPath: `/api/v1/health-sync/records/${row.id}`
        }))
      ];
      if (combined.length > LIMIT)
        return error('ACTIVITY_QUERY_LIMIT_EXCEEDED');
      combined.sort((a, b) => a.order === b.order ? b.kind.localeCompare(a.kind) || b.id.localeCompare(a.id) : a.order > b.order ? -1 : 1);
      return new PageResult(combined.slice((pages.page - 1) * pages.pageSize, pages.page * pages.pageSize).map(({ order: _order, ...item }) => { void _order; return item; }), { ...pages, total: combined.length });
    });
  }
  createSuggestion(principal: Principal, input: unknown, rawKey: unknown) {
    const raw = object(input, [
      'preferredActivityType',
      'requestedDurationMinutes',
      'intensity',
      'needsProfessionalGuidance',
      'activityGoalId'
    ]), activityType = member(raw.preferredActivityType, ['WALKING', 'CYCLING', 'YOGA']);
    const durationMinutes = integer(raw.requestedDurationMinutes, 1, 1440), intensity = member(raw.intensity, ['LOW', 'MODERATE']), goalId = raw.activityGoalId == null ? null : uuid(raw.activityGoalId), key = uuid(rawKey);
    if (typeof raw.needsProfessionalGuidance !== 'boolean')
      return invalid();
    const hash = digest({
      activityType,
      durationMinutes,
      intensity,
      goalId,
      needsProfessionalGuidance: raw.needsProfessionalGuidance
    });
    return this.run(principal, async (records, scope) => {
      const prior = await records.suggestionByKey(principal.userId, key);
      if (prior) {
        if (prior.creationDigest !== hash)
          throw resourceError(409, 'IDEMPOTENCY_CONFLICT');
        return suggestionView(prior);
      }
      const goal = goalId ? await this.ownGoal(records, principal, goalId) : null;
      if (raw.needsProfessionalGuidance || (goal && (goal.contractVersion !== 1 || goal.status !== 'ACTIVE')))
        return error('ACTIVITY_NO_RECOMMENDATION');
      const now = this.clock.now(), end = nsNow(now), policy = goal?.sourcePolicy ?? { sourceType: 'USER_INPUT' as const }, type = goal?.type as GoalType ?? 'ACTIVE_MINUTES';
      const data = await this.observations(principal, records, scope, policy, type, max(nanos('0001-01-01T00:00:00Z'), end - 30n * 86400000000000n), end);
      const contextState = !data.complete || data.rows.some(row => !row.valid) ? 'PARTIAL' : data.rows.length ? 'HAS_HISTORY' : 'NO_HISTORY';
      const matches = goal && (['ACTIVE_MINUTES', 'WORKOUT_SESSIONS'].includes(goal.type) || (activityType === 'WALKING' && ['STEPS', 'DISTANCE'].includes(goal.type)) || (activityType === 'CYCLING' && goal.type === 'DISTANCE'));
      const rationaleCode = matches ? 'MATCHES_GOAL_TYPE' : 'USER_CHOICE';
      const choice = {
        activityType,
        durationMinutes,
        intensity,
        goalVersion: goal?.version ?? null,
        rationaleCode,
        contextState,
        mode: 'MOCK',
        isMock: true,
        catalogVersion: 'activity-demo-v1'
      };
      const row: Suggestion = {
        ...metadata(now, principal.userId, key, hash),
        activityGoalId: goalId,
        title: 'Mẫu vận động đã chọn',
        description: 'Dữ liệu minh họa để kiểm tra luồng ứng dụng; không phải gợi ý cá nhân.',
        rationale: matches ? 'Mẫu khớp loại mục tiêu và lựa chọn của bạn; chưa đánh giá phù hợp sức khỏe.' : 'Mẫu theo lựa chọn của bạn; chưa đánh giá phù hợp sức khỏe.',
        status: 'SUGGESTED',
        generatedAt: now,
        expiresAt: null,
        choice
      };
      await records.saveSuggestion(row);
      return suggestionView(row);
    });
  }
  suggestions(principal: Principal, input: unknown) {
    const raw = object(input, ['page', 'pageSize', 'status']), pages = pagination(raw), status = raw.status === undefined ? null : member(raw.status, ['SUGGESTED', 'ACCEPTED', 'DISMISSED']);
    return this.run(principal, async (records) => {
      const result = await records.suggestions(principal.userId, pages.page, pages.pageSize, status);
      return new PageResult(result.rows.map(suggestionView), { ...pages, total: result.total });
    });
  }
  getSuggestion(principal: Principal, rawId: unknown) {
    const id = uuid(rawId);
    return this.run(principal, async (records) => suggestionView(await records.suggestion(principal.userId, id) ?? missing()));
  }
  patchSuggestion(principal: Principal, rawId: unknown, input: unknown) {
    const id = uuid(rawId), raw = object(input, ['expectedVersion', 'status']), version = expectedVersion(raw.expectedVersion), status = member(raw.status, ['ACCEPTED', 'DISMISSED']);
    return this.run(principal, async (records) => {
      const row = await records.suggestion(principal.userId, id) ?? missing();
      if (row.version !== version)
        conflict();
      if (row.status === status)
        return suggestionView(row);
      if (row.status !== 'SUGGESTED')
        conflict();
      const updated = { ...row, status, version: version + 1, updatedAt: this.clock.now() };
      await records.saveSuggestion(updated);
      return suggestionView(updated);
    });
  }
}
