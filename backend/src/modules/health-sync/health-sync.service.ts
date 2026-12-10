import { randomUUID } from 'node:crypto';
import { HttpException, Inject, Injectable } from '@nestjs/common';
import { PageResult } from '../../common/http/private-resource.js';
import { database, invalid, member, object, resourceError, uuid } from '../../common/validation/health-input.js';
import { AuthApplicationService } from '../auth/auth.service.js';
import type { Principal } from '../auth/auth.crypto.js';
import { batchDigest, changes, conflict, DAY_NS, digest, instant, integer, MAX_SEQUENCE, nanos, observation, pagination, POLICY, RECORD_BYTES, recordType, rejected, types } from './health-sync.input.js';
import type { Change, SyncType } from './health-sync.input.js';
import type { QueryBudget } from '../../common/analytics/source.js';
import { HealthSyncClock, HealthSyncRepository } from './health-sync.port.js';
import type { Connection, ImportedRecord, Snapshot, Stream, SyncRecords } from './health-sync.port.js';
import { AlertSourceSink } from '../smart-alerts/alerts.port.js';
const missing = (): never => { throw resourceError(404, 'RESOURCE_NOT_FOUND'); };
const jsonSize = (value: unknown) => Buffer.byteLength(JSON.stringify(value));
const nowNs = (date: Date) => BigInt(date.getTime()) * 1000000n;
function nextVersion(value: number) {
  if (value >= 2147483647)
    throw resourceError(503, 'DATABASE_UNAVAILABLE');
  return value + 1;
}
function connectionView(row: Connection) {
  return {
    id: row.id,
    installationId: row.installationId,
    status: row.status,
    version: row.version,
    allowedDataTypes: row.allowedDataTypes,
    consentPolicyVersion: row.consentPolicyVersion,
    consentRecordedAt: row.consentRecordedAt.toISOString(),
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString()
  };
}
function snapshotView(row: Snapshot) {
  return {
    snapshotId: row.id,
    recordType: row.recordType,
    connectionVersion: row.scopeConnectionVersion,
    from: instant(row.fromNs),
    to: instant(row.toNs),
    startSequence: Number(row.startSequence),
    createdAt: row.createdAt.toISOString()
  };
}
function recordView(row: ImportedRecord, detail: boolean) {
  const payload = row.payload!;
  const result = {
    id: row.id,
    connectionId: row.connectionId,
    recordType: row.recordType,
    sourceType: 'HEALTH_CONNECT',
    sourceApp: row.sourceApp,
    sourceDeviceType: row.sourceDeviceType,
    sourceRecordId: row.sourceRecordId,
    sourceModifiedAt: instant(row.sourceModifiedNs!),
    version: row.version,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
    lastVerifiedAt: row.lastVerifiedAt?.toISOString() ?? null
  };
  const { samples, stages, ...values } = payload;
  const summary = {
    ...result,
    ...values,
    ...(Array.isArray(samples) ? { sampleCount: samples.length } : {}),
    ...(Array.isArray(stages) ? { stageCount: stages.length } : {})
  };
  return detail ? { ...summary, payload } : summary;
}
type Outcome = 'APPLIED' | 'UNCHANGED' | 'DELETED' | 'ALREADY_DELETED' | 'STALE' | 'REJECTED';
const countKey: Record<Outcome, string> = {
  APPLIED: 'applied',
  UNCHANGED: 'unchanged',
  DELETED: 'deleted',
  ALREADY_DELETED: 'alreadyDeleted',
  STALE: 'stale',
  REJECTED: 'rejected'
};
@Injectable()
export class HealthSyncApplicationService {
  constructor(
    @Inject(AuthApplicationService)
    private readonly auth: AuthApplicationService,
    @Inject(HealthSyncRepository)
    private readonly repository: HealthSyncRepository,
    @Inject(HealthSyncClock)
    private readonly clock: HealthSyncClock,
    @Inject(AlertSourceSink)
    private readonly alertSink: AlertSourceSink) { }
  private run<T>(principal: Principal, work: (records: SyncRecords, scope: object) => Promise<T>) {
    return database(() => this.auth.runAuthorized(principal, scope => work(this.repository.in(scope), scope)));
  }
  private read<T>(principal: Principal, work: (records: SyncRecords) => Promise<T>) {
    return database(() => this.auth.readAuthorized(principal, scope => work(this.repository.in(scope))));
  }
  private async own(records: SyncRecords, principal: Principal, id: string) { return await records.connection(principal.userId, id) ?? missing(); }
  private allow(row: Connection, type: SyncType, version: number) {
    if (row.status !== 'ACTIVE' || !row.allowedDataTypes.includes(type))
      throw resourceError(403, 'HEALTH_CONNECT_CONSENT_REQUIRED');
    if (row.version !== version)
      conflict();
  }
  private async stream(records: SyncRecords, connection: Connection, type: SyncType) {
    return (await records.streams(connection.userId, connection.id)).find(item => item.recordType === type) ?? missing();
  }
  private async ensureStreams(records: SyncRecords, connection: Connection) {
    const existing = await records.streams(connection.userId, connection.id);
    for (const type of connection.allowedDataTypes)
      if (!existing.some(item => item.recordType === type))
        await records.saveStream({
          id: randomUUID(),
          userId: connection.userId,
          connectionId: connection.id,
          recordType: type,
          nextSequence: 1n,
          latestOutcomes: null,
          lastAcknowledgedBatchAt: null,
          lastCompletedSnapshotAt: null,
          coverageState: 'NEVER_SYNCED',
          verifiedFromNs: null,
          verifiedToNs: null,
        });
  }
  activitySources(principal: Principal, scope: object) {
    return this.auth.useAuthorizedScope(principal, scope, async () => {
      const records = this.repository.in(scope), apps = await records.activityApps(principal.userId);
      const connections = await records.connections(principal.userId, 1, 100000);
      if (connections.total > 100000)
        throw resourceError(422, 'ACTIVITY_QUERY_LIMIT_EXCEEDED');
      return Promise.all(apps.map(async (item) => {
        const connection = connections.rows.find(row => row.id === item.connectionId)!;
        return { ...item, connection, streams: await records.streams(principal.userId, item.connectionId) };
      }));
    });
  }
  analyticsSources(principal: Principal, scope: object) {
    return this.auth.useAuthorizedScope(principal, scope, async () => {
      const records = this.repository.in(scope), apps = await records.activityApps(principal.userId, ['STEPS', 'EXERCISE', 'WEIGHT', 'HEIGHT', 'HEART_RATE', 'SLEEP']);
      const connections = await records.connections(principal.userId, 1, 100000);
      if (connections.total > 100000)
        throw resourceError(422, 'ANALYTICS_QUERY_LIMIT_EXCEEDED');
      return Promise.all(apps.map(async (item) => ({
        ...item,
        connection: connections.rows.find(row => row.id === item.connectionId)!,
        streams: await records.streams(principal.userId, item.connectionId)
      })));
    });
  }
  analyticsConnection(principal: Principal, scope: object, id: string) {
    return this.auth.useAuthorizedScope(principal, scope, () => this.own(this.repository.in(scope), principal, id));
  }
  analyticsRead(principal: Principal, scope: object, type: SyncType, from: bigint, to: bigint, policy: {
    connectionId: string;
    sourceApp: string;
  }, budget?: QueryBudget) {
    return this.auth.useAuthorizedScope(principal, scope, async () => {
      const records = this.repository.in(scope), connection = await this.own(records, principal, policy.connectionId);
      const streams = await records.streams(principal.userId, connection.id), stream = streams.find(row => row.recordType === type) ?? null;
      const rows = await records.activityRows(principal.userId, type, from, to, !['HEIGHT', 'WEIGHT'].includes(type), policy, type === 'HEART_RATE', budget ? row => {
        budget.addRecord('hc', row.id);
        if (type === 'HEART_RATE') {
          const samples = row.payload?.samples as {
            time: string;
          }[] ?? [];
          for (let i = 0; i < samples.length; i++) {
            const at = nanos(samples[i]!.time);
            if (at >= from && at < to)
              budget.addSample('hc', `${row.id}:${i}`);
          }
        }
        else
          budget.addSample('hc', row.id);
      } : undefined);
      return { connection, stream, open: stream ? (await records.openSnapshot(stream)) !== null : false, rows };
    });
  }
  activityRead(principal: Principal, scope: object, type: 'STEPS' | 'EXERCISE', from: bigint, to: bigint, overlap: boolean, source: {
    connectionId: string;
    sourceApp: string;
  } | null) {
    return this.auth.useAuthorizedScope(principal, scope, async () => {
      const records = this.repository.in(scope), connection = source ? await this.own(records, principal, source.connectionId) : null;
      const stream = connection ? (await records.streams(principal.userId, connection.id)).find(row => row.recordType === type) ?? null : null;
      const open = stream ? await records.openSnapshot(stream) : null;
      return {
        connection,
        stream,
        open: open !== null,
        rows: await records.activityRows(principal.userId, type, from, to, overlap, source)
      };
    });
  }
  healthHistory(principal: Principal, scope: object, type: SyncType, from: bigint, to: bigint, source: {
    connectionId: string;
    sourceApp: string;
  } | null, budget: QueryBudget) {
    return this.auth.useAuthorizedScope(principal, scope, async () => {
      const records = this.repository.in(scope);
      if (source) {
        await this.own(records, principal, source.connectionId);
        if (!(await records.activityApps(principal.userId, [type])).some(row => row.connectionId === source.connectionId && row.sourceApp === source.sourceApp)) {
          // A known app may have no records for this type; validate against all six.
          if (!(await records.activityApps(principal.userId, ['WEIGHT', 'HEIGHT', 'HEART_RATE', 'STEPS', 'SLEEP', 'EXERCISE'])).some(row => row.connectionId === source.connectionId && row.sourceApp === source.sourceApp))
            throw resourceError(422, 'HEALTH_DATA_SOURCE_UNAVAILABLE');
        }
      }
      return records.activityRows(principal.userId, type, from, to, !['WEIGHT', 'HEIGHT'].includes(type), source, type === 'HEART_RATE', row => {
        budget.addRecord('hc', row.id);
        if (type === 'HEART_RATE' && Array.isArray(row.payload?.samples)) {
          for (let index = 0; index < row.payload.samples.length; index++)
            budget.addSample('hc', `${row.id}:${index}`);
        }
        else
          budget.addSample('hc', row.id);
      });
    });
  }
  createConnection(principal: Principal, input: unknown, rawKey: unknown) {
    const raw = object(input, ['installationId', 'allowedDataTypes', 'consentPolicyVersion']), installationId = uuid(raw.installationId);
    const allowedDataTypes = types(raw.allowedDataTypes), key = uuid(rawKey);
    if (!allowedDataTypes.length || raw.consentPolicyVersion !== POLICY)
      return invalid();
    const hash = digest({ installationId, allowedDataTypes, consentPolicyVersion: POLICY });
    return this.run(principal, async (records) => {
      const prior = await records.connectionByKey(principal.userId, key);
      if (prior) {
        if (prior.creationDigest !== hash)
          throw resourceError(409, 'IDEMPOTENCY_CONFLICT');
        return connectionView(prior);
      }
      if (await records.activeConnection(principal.userId))
        conflict();
      const now = this.clock.now(), row: Connection = {
        id: randomUUID(),
        userId: principal.userId,
        installationId,
        status: 'ACTIVE',
        version: 1,
        allowedDataTypes,
        consentPolicyVersion: POLICY,
        consentRecordedAt: now,
        creationKey: key,
        creationDigest: hash,
        createdAt: now,
        updatedAt: now
      };
      await records.saveConnection(row);
      await records.consent(row);
      await this.ensureStreams(records, row);
      return connectionView(row);
    });
  }
  connections(principal: Principal, input: unknown) {
    const raw = object(input, ['page', 'pageSize']), query = pagination(raw);
    return this.read(principal, async (records) => {
      const result = await records.connections(principal.userId, query.page, query.pageSize);
      return new PageResult(result.rows.map(connectionView), { ...query, total: result.total });
    });
  }
  patchConnection(principal: Principal, rawId: unknown, input: unknown) {
    const id = uuid(rawId), raw = object(input, ['expectedVersion', 'status', 'allowedDataTypes']), version = integer(raw.expectedVersion, 1);
    if (raw.status === undefined && raw.allowedDataTypes === undefined)
      return invalid();
    const status = raw.status === undefined ? undefined : member(raw.status, ['ACTIVE', 'DISCONNECTED']);
    const scope = raw.allowedDataTypes === undefined ? undefined : types(raw.allowedDataTypes);
    return this.run(principal, async (records, tx) => {
      const old = await this.own(records, principal, id);
      if (old.version !== version)
        conflict();
      const allowedDataTypes = scope ?? old.allowedDataTypes, nextStatus = status ?? old.status;
      if (old.status === 'DISCONNECTED' && nextStatus === 'ACTIVE') {
        if (!scope?.length)
          return invalid();
        const active = await records.activeConnection(principal.userId);
        if (active && active.id !== id)
          conflict();
      }
      if (nextStatus === old.status && digest(allowedDataTypes) === digest(old.allowedDataTypes))
        return connectionView(old);
      const now = this.clock.now(), row = {
        ...old,
        allowedDataTypes,
        status: nextStatus,
        version: nextVersion(old.version),
        consentRecordedAt: now,
        updatedAt: now
      };
      for (const stream of await records.streams(principal.userId, id)) {
        const open = await records.openSnapshot(stream);
        if (open)
          await records.saveSnapshot({ ...open, state: 'ABORTED', finalizedAt: now });
        await records.saveStream({ ...stream, coverageState: 'REBASE_REQUIRED' });
      }
      await records.saveConnection(row);
      await records.consent(row);
      await this.ensureStreams(records, row);
      await this.alertSink.connectionChanged(tx, principal.userId, id);
      return connectionView(row);
    });
  }
  status(principal: Principal, rawId: unknown) {
    const id = uuid(rawId);
    return this.read(principal, async (records) => {
      const connection = await this.own(records, principal, id), streams = await records.streams(principal.userId, id);
      return {
        connection: connectionView(connection),
        streams: await Promise.all(streams.map(async (stream) => {
          const open = await records.openSnapshot(stream);
          return {
            recordType: stream.recordType,
            nextSequence: Number(stream.nextSequence),
            openSnapshot: open ? snapshotView(open) : null,
            latestOutcomes: stream.latestOutcomes,
            lastAcknowledgedBatchAt: stream.lastAcknowledgedBatchAt?.toISOString() ?? null,
            lastCompletedSnapshotAt: stream.lastCompletedSnapshotAt?.toISOString() ?? null,
            coverageState: stream.coverageState,
            verifiedFrom: stream.verifiedFromNs === null ? null : instant(stream.verifiedFromNs),
            verifiedTo: stream.verifiedToNs === null ? null : instant(stream.verifiedToNs)
          };
        }))
      };
    });
  }
  batch(principal: Principal, rawId: unknown, input: unknown, rawKey: unknown) {
    const id = uuid(rawId), key = uuid(rawKey), raw = object(input, ['recordType', 'connectionVersion', 'sequence', 'snapshotId', 'changes']);
    const type = recordType(raw.recordType), version = integer(raw.connectionVersion, 1), sequence = integer(raw.sequence, 1, MAX_SEQUENCE);
    const snapshotId = raw.snapshotId === null ? null : uuid(raw.snapshotId), entries = changes(raw.changes), hash = batchDigest(raw);
    if (snapshotId !== null && entries.some(change => change.operation === 'DELETE'))
      return invalid();
    return this.run(principal, async (records, scope) => {
      const connection = await this.own(records, principal, id);
      this.allow(connection, type, version);
      const prior = await records.receipt(principal.userId, id, key);
      if (prior) {
        if (prior.digest !== hash)
          throw resourceError(409, 'IDEMPOTENCY_CONFLICT');
        return prior.value;
      }
      const stream = await this.stream(records, connection, type);
      if (stream.nextSequence !== BigInt(sequence))
        conflict();
      const open = await records.openSnapshot(stream);
      if ((open?.id ?? null) !== snapshotId)
        conflict();
      const now = this.clock.now(), counts: Record<string, number> = { applied: 0, unchanged: 0, deleted: 0, alreadyDeleted: 0, stale: 0, rejected: 0 };
      const results = [];
      for (const change of entries) {
        const result = await this.apply(records, stream, open, change, now, scope);
        counts[countKey[result.outcome]]!++;
        results.push({
          changeId: change.changeId,
          ...result,
          errorCode: result.outcome === 'REJECTED' ? 'HEALTH_SYNC_REJECTED' : null
        });
      }
      if (open) {
        const seenCount = await records.seen(open);
        if (seenCount > 100000)
          return rejected();
        await records.saveSnapshot({ ...open, seenCount, rejectedCount: open.rejectedCount + counts.rejected! + counts.stale! });
      }
      const receipt = {
        batchId: randomUUID(),
        sequence,
        nextSequence: sequence + 1,
        processedAt: now.toISOString(),
        counts,
        results
      };
      await records.saveBatch(stream, key, hash, version, snapshotId, receipt, now);
      await records.saveStream({
        ...stream,
        nextSequence: BigInt(sequence + 1),
        latestOutcomes: counts,
        lastAcknowledgedBatchAt: now,
        coverageState: counts.rejected! > 0 || (open && counts.stale! > 0) ? 'PARTIAL' : stream.coverageState
      });
      return receipt;
    });
  }
  private async apply(records: SyncRecords, stream: Stream, snapshot: Snapshot | null, change: Change, now: Date, scope: object): Promise<{
    outcome: Outcome;
    resourceId: string | null;
  }> {
    if (change.operation === 'SKIP' || jsonSize(change.raw) > RECORD_BYTES)
      return { outcome: 'REJECTED', resourceId: null };
    let parsed: ReturnType<typeof observation> | null = null;
    if (change.operation === 'UPSERT') {
      try {
        parsed = observation(stream.recordType, change.raw, nowNs(now));
        if (snapshot && (parsed.eventStartNs < snapshot.fromNs || parsed.eventStartNs >= snapshot.toNs))
          return { outcome: 'REJECTED', resourceId: null };
      }
      catch (error) {
        if (error instanceof HttpException && [400, 422].includes(error.getStatus()))
          return { outcome: 'REJECTED', resourceId: null };
        throw error;
      }
    }
    const old = await records.bySource(stream, change.sourceRecordId);
    if (change.operation === 'DELETE') {
      if (old?.deletedAt && old.deleteReason === 'SOURCE_DELETED')
        return { outcome: 'ALREADY_DELETED', resourceId: old.id };
      const value: ImportedRecord = old ?? {
        id: randomUUID(),
        userId: stream.userId,
        connectionId: stream.connectionId,
        streamId: stream.id,
        recordType: stream.recordType,
        sourceRecordId: change.sourceRecordId,
        sourceApp: null,
        sourceDeviceType: null,
        sourceModifiedNs: null,
        eventStartNs: null,
        eventEndNs: null,
        payload: null,
        payloadDigest: null,
        version: 1,
        lastAppliedSequence: stream.nextSequence,
        lastSeenSnapshotId: null,
        createdAt: now,
        updatedAt: now,
        lastVerifiedAt: null,
        deletedAt: now,
        deleteReason: 'SOURCE_DELETED'
      };
      await records.saveRecord({
        ...value,
        version: old ? nextVersion(old.version) : 1,
        deletedAt: now,
        updatedAt: now,
        deleteReason: 'SOURCE_DELETED',
        lastAppliedSequence: stream.nextSequence
      });
      if (stream.recordType === 'HEART_RATE')
        await this.alertSink.importChanged(scope, stream.userId, value.id, old ? nextVersion(old.version) : 1, 'DELETE', false);
      return { outcome: old && !old.deletedAt ? 'DELETED' : 'ALREADY_DELETED', resourceId: old?.id ?? null };
    }
    const value = parsed!;
    if (old?.sourceApp && old.sourceApp !== value.sourceApp)
      return { outcome: 'REJECTED', resourceId: null };
    if (old?.sourceModifiedNs !== null && old?.sourceModifiedNs !== undefined) {
      if (old.sourceModifiedNs > value.sourceModifiedNs)
        return { outcome: 'STALE', resourceId: old.id };
      if (old.sourceModifiedNs === value.sourceModifiedNs && old.payloadDigest !== value.payloadDigest)
        return { outcome: 'REJECTED', resourceId: null };
    }
    if (old?.deletedAt && old.deleteReason === 'SOURCE_DELETED' && (!snapshot || (old.sourceModifiedNs !== null && value.sourceModifiedNs <= old.sourceModifiedNs)))
      return { outcome: 'STALE', resourceId: old.id };
    const unchanged = old && !old.deletedAt && old.sourceModifiedNs === value.sourceModifiedNs && old.payloadDigest === value.payloadDigest;
    const row: ImportedRecord = {
      id: old?.id ?? randomUUID(),
      userId: stream.userId,
      connectionId: stream.connectionId,
      streamId: stream.id,
      recordType: stream.recordType,
      ...value,
      version: old ? unchanged ? old.version : nextVersion(old.version) : 1,
      lastAppliedSequence: stream.nextSequence,
      lastSeenSnapshotId: snapshot?.id ?? old?.lastSeenSnapshotId ?? null,
      createdAt: old?.createdAt ?? now,
      updatedAt: unchanged ? old.updatedAt : now,
      lastVerifiedAt: now,
      deletedAt: null,
      deleteReason: null
    };
    await records.saveRecord(row);
    if (stream.recordType === 'HEART_RATE' && !unchanged)
      await this.alertSink.importChanged(scope, stream.userId, row.id, row.version, old ? 'UPDATE' : 'CREATE', !snapshot && stream.coverageState === 'COMPLETE_WITHIN_WINDOW');
    return { outcome: unchanged ? 'UNCHANGED' : 'APPLIED', resourceId: row.id };
  }
  startSnapshot(principal: Principal, rawId: unknown, input: unknown, rawKey: unknown) {
    const id = uuid(rawId), key = uuid(rawKey), raw = object(input, ['recordType', 'connectionVersion', 'from', 'to']);
    const type = recordType(raw.recordType), version = integer(raw.connectionVersion, 1), from = nanos(raw.from), to = nanos(raw.to);
    if (from >= to || to - from > 30n * DAY_NS)
      return rejected();
    const hash = digest({ type, version, from: from.toString(), to: to.toString() });
    return this.run(principal, async (records) => {
      const connection = await this.own(records, principal, id);
      this.allow(connection, type, version);
      const prior = await records.snapshotByKey(principal.userId, id, key);
      if (prior) {
        if (prior.creationDigest !== hash)
          throw resourceError(409, 'IDEMPOTENCY_CONFLICT');
        return snapshotView(prior);
      }
      const now = this.clock.now();
      if (to > nowNs(now))
        return rejected();
      const stream = await this.stream(records, connection, type);
      if (await records.openSnapshot(stream))
        conflict();
      const row: Snapshot = {
        id: randomUUID(),
        userId: principal.userId,
        connectionId: id,
        streamId: stream.id,
        recordType: type,
        scopeConnectionVersion: version,
        fromNs: from,
        toNs: to,
        state: 'OPEN',
        seenCount: 0,
        rejectedCount: 0,
        startSequence: stream.nextSequence,
        creationKey: key,
        creationDigest: hash,
        finalizationKey: null,
        finalizationDigest: null,
        completionReceipt: null,
        createdAt: now,
        finalizedAt: null
      };
      await records.saveSnapshot(row);
      return snapshotView(row);
    });
  }
  completeSnapshot(principal: Principal, rawId: unknown, rawSnapshot: unknown, input: unknown, rawKey: unknown) {
    const id = uuid(rawId), snapshotId = uuid(rawSnapshot), key = uuid(rawKey), raw = object(input, ['connectionVersion', 'expectedNextSequence', 'action', 'observedRecordCount']);
    const version = integer(raw.connectionVersion, 1), expected = integer(raw.expectedNextSequence, 1, Number.MAX_SAFE_INTEGER);
    const action = member(raw.action, ['COMPLETE', 'ABORT'] as const), count = integer(raw.observedRecordCount, 0, 100000), hash = digest(raw);
    return this.run(principal, async (records, scope) => {
      const connection = await this.own(records, principal, id), snapshot = await records.snapshot(principal.userId, id, snapshotId) ?? missing();
      this.allow(connection, snapshot.recordType, version);
      const prior = await records.snapshotByKey(principal.userId, id, key, true);
      if (prior) {
        if (prior.id !== snapshotId || prior.finalizationDigest !== hash)
          throw resourceError(409, 'IDEMPOTENCY_CONFLICT');
        return prior.completionReceipt!;
      }
      const stream = await this.stream(records, connection, snapshot.recordType);
      if (snapshot.state !== 'OPEN' || snapshot.scopeConnectionVersion !== version || stream.nextSequence !== BigInt(expected))
        conflict();
      if (action === 'COMPLETE' && (snapshot.rejectedCount !== 0 || snapshot.seenCount !== count))
        return rejected();
      const absentIds = action === 'COMPLETE' && snapshot.recordType === 'HEART_RATE' ? await records.absentIds(snapshot) : [];
      if (absentIds.length > 100000)
        return rejected();
      const now = this.clock.now(), absentCount = action === 'COMPLETE' ? await records.markAbsent(snapshot, stream.nextSequence, now) : 0;
      if (absentIds.length)
        await this.alertSink.importsAbsent(scope, principal.userId, absentIds);
      const receipt = {
        snapshotId,
        state: action === 'COMPLETE' ? 'COMPLETED' : 'ABORTED',
        observedRecordCount: snapshot.seenCount,
        absentCount,
        finalizedAt: now.toISOString()
      };
      await records.saveSnapshot({
        ...snapshot,
        state: receipt.state,
        finalizationKey: key,
        finalizationDigest: hash,
        completionReceipt: receipt,
        finalizedAt: now
      });
      await records.saveStream({
        ...stream,
        coverageState: action === 'COMPLETE' ? 'COMPLETE_WITHIN_WINDOW' : 'PARTIAL',
        ...(action === 'COMPLETE' ? {
          lastCompletedSnapshotAt: now,
          lastCompletedSnapshotId: snapshotId,
          verifiedFromNs: snapshot.fromNs,
          verifiedToNs: snapshot.toNs
        } : {})
      });
      if (action === 'COMPLETE' && snapshot.recordType === 'HEART_RATE')
        await this.alertSink.snapshotCompleted(scope, principal.userId, id, stream.id, snapshotId);
      return receipt;
    });
  }
  records(principal: Principal, input: unknown) {
    const raw = object(input, ['connectionId', 'recordType', 'page', 'pageSize', 'from', 'to']);
    const connectionId = uuid(raw.connectionId), type = recordType(raw.recordType), pages = pagination(raw);
    const from = raw.from === undefined ? null : nanos(raw.from), to = raw.to === undefined ? null : nanos(raw.to);
    if (from !== null && to !== null && from >= to)
      return invalid();
    return this.read(principal, async (records) => {
      await this.own(records, principal, connectionId);
      const result = await records.records(principal.userId, { connectionId, recordType: type, ...pages, from, to });
      return new PageResult(result.rows.map(row => recordView(row, false)), { ...pages, total: result.total });
    });
  }
  getRecord(principal: Principal, rawId: unknown) {
    const id = uuid(rawId);
    return this.read(principal, async (records) => {
      const row = await records.record(principal.userId, id);
      if (!row || row.deletedAt || !row.payload)
        return missing();
      return recordView(row, true);
    });
  }
  // Internal owning-module interfaces. Callers hold the account unit-of-work lock.
  async alertBinding(scope: object, owner: string, connectionId: string, sourceApp: string) {
    const records = this.repository.in(scope), connection = await records.connection(owner, connectionId);
    if (!connection)
      throw resourceError(404, 'RESOURCE_NOT_FOUND');
    if (connection.status !== 'ACTIVE' || !connection.allowedDataTypes.includes('HEART_RATE') || !(await records.activityApps(owner, ['HEART_RATE'])).some(row => row.connectionId === connectionId && row.sourceApp === sourceApp))
      throw resourceError(422, 'HEALTH_DATA_SOURCE_UNAVAILABLE');
    return connection;
  }
  alertSources(principal: Principal, scope: object) {
    return this.auth.useAuthorizedScope(principal, scope, async () => {
      const records = this.repository.in(scope), sources = [];
      for (const row of await records.activityApps(principal.userId, ['HEART_RATE'])) {
        const connection = await records.connection(principal.userId, row.connectionId);
        if (connection?.status === 'ACTIVE' && connection.allowedDataTypes.includes('HEART_RATE'))
          sources.push({ sourceType: 'HEALTH_CONNECT', ...row });
      }
      return sources;
    });
  }
  async alertSource(scope: object, owner: string, id: string) {
    const records = this.repository.in(scope), row = await records.record(owner, id);
    if (!row || row.recordType !== 'HEART_RATE' || row.deletedAt || !row.payload)
      return null;
    const connection = await records.connection(owner, row.connectionId), stream = (await records.streams(owner, row.connectionId)).find(s => s.id === row.streamId);
    if (!connection || connection.status !== 'ACTIVE' || !connection.allowedDataTypes.includes('HEART_RATE') || !stream || stream.coverageState !== 'COMPLETE_WITHIN_WINDOW' || !stream.lastCompletedSnapshotId || await records.openSnapshot(stream))
      return null;
    if (stream.verifiedFromNs === null || stream.verifiedToNs === null || row.eventStartNs === null || row.eventStartNs < stream.verifiedFromNs || row.eventStartNs >= stream.verifiedToNs)
      return null;
    return { row, stream };
  }
  async alertScanPage(scope: object, owner: string, connectionId: string, streamId: string, snapshotId: string, after: string | null) {
    const records = this.repository.in(scope), connection = await records.connection(owner, connectionId), stream = (await records.streams(owner, connectionId)).find(s => s.id === streamId);
    if (!connection || connection.status !== 'ACTIVE' || !connection.allowedDataTypes.includes('HEART_RATE') || !stream || stream.recordType !== 'HEART_RATE' || stream.lastCompletedSnapshotId !== snapshotId || stream.coverageState !== 'COMPLETE_WITHIN_WINDOW' || stream.verifiedFromNs === null || stream.verifiedToNs === null || await records.openSnapshot(stream))
      return null;
    return records.alertPage(owner, streamId, stream.verifiedFromNs, stream.verifiedToNs, after);
  }
}
