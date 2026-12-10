import { Injectable } from '@nestjs/common';
import { Prisma } from '../../generated/prisma/client.js';
import type { HealthSyncConnection, HealthSyncImportedRecord, HealthSyncStream, HealthSyncReconciliation } from '../../generated/prisma/client.js';
import { HealthSyncRepository } from './health-sync.port.js';
import type { Connection, ImportedRecord, Snapshot, Stream, SyncRecords } from './health-sync.port.js';
import type { SyncType } from './health-sync.input.js';
import { resourceError } from '../../common/validation/health-input.js';
const ns = (value: Prisma.Decimal | null) => value === null ? null : BigInt(value.toFixed(0));
const storedNs = (value: bigint | null) => value === null ? null : value.toString();
const json = (value: unknown) => value as Prisma.InputJsonValue;
const nullableJson = (value: unknown) => value === null ? Prisma.DbNull : json(value);
function connection(row: HealthSyncConnection): Connection { return { ...row, allowedDataTypes: row.allowedDataTypes as SyncType[] }; }
function stream(row: HealthSyncStream): Stream {
  return {
    ...row,
    recordType: row.recordType as SyncType,
    latestOutcomes: row.latestOutcomes as Record<string, unknown> | null,
    verifiedFromNs: ns(row.verifiedFromNs),
    verifiedToNs: ns(row.verifiedToNs)
  };
}
function record(row: HealthSyncImportedRecord): ImportedRecord {
  return {
    ...row,
    recordType: row.recordType as SyncType,
    sourceModifiedNs: ns(row.sourceModifiedNs),
    eventStartNs: ns(row.eventStartNs),
    eventEndNs: ns(row.eventEndNs),
    payload: row.payload as Record<string, unknown> | null
  };
}
function snapshot(row: HealthSyncReconciliation): Snapshot {
  return {
    ...row,
    recordType: row.recordType as SyncType,
    fromNs: ns(row.fromNs)!,
    toNs: ns(row.toNs)!,
    completionReceipt: row.completionReceipt as Record<string, unknown> | null
  };
}
@Injectable()
export class PrismaHealthSyncRepository extends HealthSyncRepository {
  in(scope: object): SyncRecords {
    const db = scope as Prisma.TransactionClient;
    return {
      async activityApps(owner, types) {
        const rows = await db.healthSyncImportedRecord.findMany({
          where: {
            userId: owner,
            sourceApp: { not: null },
            recordType: { in: [...(types ?? ['STEPS', 'EXERCISE'])] }
          },
          select: { connectionId: true, sourceApp: true },
          distinct: ['connectionId', 'sourceApp'],
          take: 100001
        });
        if (rows.length > 100000)
          throw resourceError(422, 'ACTIVITY_QUERY_LIMIT_EXCEEDED');
        return rows.map(row => ({ connectionId: row.connectionId, sourceApp: row.sourceApp! }));
      },
      async activityRows(owner, type, from, to, overlap, source, inclusiveEnd, visit) {
        const where: Prisma.HealthSyncImportedRecordWhereInput = {
          userId: owner,
          recordType: type,
          deletedAt: null,
          ...(source ? { connectionId: source.connectionId, sourceApp: source.sourceApp } : {}),
          eventStartNs: { lt: to.toString(), ...(overlap ? {} : { gte: from.toString() }) },
          ...(overlap ? { eventEndNs: inclusiveEnd ? { gte: from.toString() } : { gt: from.toString() } } : {})
        };
        const result: ImportedRecord[] = [];
        let cursor: string | null = null;
        if (await db.healthSyncImportedRecord.count({ where }) > 100000)
          throw resourceError(422, 'ACTIVITY_QUERY_LIMIT_EXCEEDED');
        const pageSize = visit && type === 'HEART_RATE' ? 100 : 500;
        for (; ;) {
          const rows: HealthSyncImportedRecord[] = await db.healthSyncImportedRecord.findMany({
            where,
            orderBy: { id: 'asc' },
            take: pageSize,
            ...(cursor ? { cursor: { id: cursor }, skip: 1 } : {})
          });
          for (const row of rows) {
            if (result.length >= 100000)
              throw resourceError(422, 'ACTIVITY_QUERY_LIMIT_EXCEEDED');
            const value = record(row);
            visit?.(value);
            result.push(value);
          }
          if (rows.length < pageSize)
            return result;
          cursor = rows.at(-1)!.id;
        }
      },
      async connection(owner, id) {
        const row = await db.healthSyncConnection.findFirst({ where: { id, userId: owner } });
        return row ? connection(row) : null;
      },
      async connectionByKey(owner, key) {
        const row = await db.healthSyncConnection.findUnique({ where: { userId_creationKey: { userId: owner, creationKey: key } } });
        return row ? connection(row) : null;
      },
      async activeConnection(owner) {
        const row = await db.healthSyncConnection.findFirst({ where: { userId: owner, status: 'ACTIVE' } });
        return row ? connection(row) : null;
      },
      async connections(owner, page, pageSize) {
        const where = { userId: owner };
        const [rows, total] = await Promise.all([
          db.healthSyncConnection.findMany({
            where,
            orderBy: [{ createdAt: 'desc' }, { id: 'desc' }],
            skip: (page - 1) * pageSize,
            take: pageSize
          }),
          db.healthSyncConnection.count({ where })
        ]);
        return { rows: rows.map(connection), total };
      },
      async saveConnection(value) {
        const data = { ...value, allowedDataTypes: json(value.allowedDataTypes) };
        await db.healthSyncConnection.upsert({ where: { id: value.id, userId: value.userId }, create: data, update: data });
      },
      async consent(value) {
        await db.healthSyncConsentEvent.create({
          data: {
            userId: value.userId,
            connectionId: value.id,
            connectionVersion: value.version,
            allowedDataTypes: json(value.allowedDataTypes),
            status: value.status,
            consentPolicyVersion: value.consentPolicyVersion,
            recordedAt: value.updatedAt
          }
        });
      },
      async streams(owner, id) {
        return (await db.healthSyncStream.findMany({ where: { userId: owner, connectionId: id }, orderBy: { recordType: 'asc' } })).map(stream);
      },
      async saveStream(value) {
        const data = {
          ...value,
          latestOutcomes: nullableJson(value.latestOutcomes),
          verifiedFromNs: storedNs(value.verifiedFromNs),
          verifiedToNs: storedNs(value.verifiedToNs)
        };
        await db.healthSyncStream.upsert({ where: { id: value.id, userId: value.userId }, create: data, update: data });
      },
      async receipt(owner, id, key) {
        const row = await db.healthSyncBatch.findFirst({ where: { userId: owner, connectionId: id, idempotencyKey: key } });
        return row ? { id: row.id, digest: row.requestDigest, value: row.receipt as Record<string, unknown> } : null;
      },
      async saveBatch(value, key, digest, version, snapshotId, receipt, now) {
        await db.healthSyncBatch.create({
          data: {
            id: String(receipt.batchId),
            userId: value.userId,
            connectionId: value.connectionId,
            streamId: value.id,
            recordType: value.recordType,
            idempotencyKey: key,
            sequence: value.nextSequence,
            requestDigest: digest,
            connectionVersion: version,
            snapshotId,
            receipt: json(receipt),
            processedAt: now
          }
        });
      },
      async bySource(value, id) {
        const row = await db.healthSyncImportedRecord.findFirst({
          where: {
            userId: value.userId,
            connectionId: value.connectionId,
            recordType: value.recordType,
            sourceRecordId: id
          }
        });
        return row ? record(row) : null;
      },
      async record(owner, id) {
        const row = await db.healthSyncImportedRecord.findFirst({ where: { userId: owner, id } });
        return row ? record(row) : null;
      },
      async records(owner, query) {
        const where: Prisma.HealthSyncImportedRecordWhereInput = {
          userId: owner,
          connectionId: query.connectionId,
          recordType: query.recordType,
          deletedAt: null,
          eventStartNs: {
            ...(query.from === null ? {} : { gte: query.from.toString() }),
            ...(query.to === null ? {} : { lt: query.to.toString() })
          }
        };
        const [rows, total] = await Promise.all([
          db.healthSyncImportedRecord.findMany({
            where,
            orderBy: [{ eventStartNs: 'desc' }, { id: 'desc' }],
            skip: (query.page - 1) * query.pageSize,
            take: query.pageSize
          }),
          db.healthSyncImportedRecord.count({ where })
        ]);
        return { rows: rows.map(record), total };
      },
      async saveRecord(value) {
        const data = {
          ...value,
          payload: nullableJson(value.payload),
          sourceModifiedNs: storedNs(value.sourceModifiedNs),
          eventStartNs: storedNs(value.eventStartNs),
          eventEndNs: storedNs(value.eventEndNs)
        };
        await db.healthSyncImportedRecord.upsert({ where: { id: value.id, userId: value.userId }, create: data, update: data });
      },
      async snapshot(owner, id, snapshotId) {
        const row = await db.healthSyncReconciliation.findFirst({ where: { id: snapshotId, userId: owner, connectionId: id } });
        return row ? snapshot(row) : null;
      },
      async snapshotByKey(owner, id, key, finalization = false) {
        const row = await db.healthSyncReconciliation.findFirst({
          where: {
            userId: owner,
            connectionId: id,
            ...(finalization ? { finalizationKey: key } : { creationKey: key })
          }
        });
        return row ? snapshot(row) : null;
      },
      async openSnapshot(value) {
        const row = await db.healthSyncReconciliation.findFirst({ where: { streamId: value.id, userId: value.userId, state: 'OPEN' } });
        return row ? snapshot(row) : null;
      },
      async saveSnapshot(value) {
        const data = {
          ...value,
          fromNs: value.fromNs.toString(),
          toNs: value.toNs.toString(),
          completionReceipt: nullableJson(value.completionReceipt)
        };
        await db.healthSyncReconciliation.upsert({ where: { id: value.id, userId: value.userId }, create: data, update: data });
      },
      async seen(value) {
        return db.healthSyncImportedRecord.count({
          where: { userId: value.userId, streamId: value.streamId, lastSeenSnapshotId: value.id, deletedAt: null }
        });
      },
      async absentIds(value) {
        return (await db.healthSyncImportedRecord.findMany({
          where: {
            userId: value.userId,
            streamId: value.streamId,
            deletedAt: null,
            eventStartNs: { gte: value.fromNs.toString(), lt: value.toNs.toString() },
            OR: [{ lastSeenSnapshotId: null }, { lastSeenSnapshotId: { not: value.id } }]
          },
          select: { id: true },
          take: 100001
        })).map(row => row.id);
      },
      async alertPage(owner, streamId, from, to, after) {
        return db.healthSyncImportedRecord.findMany({
          where: {
            userId: owner,
            streamId,
            recordType: 'HEART_RATE',
            deletedAt: null,
            eventStartNs: { gte: from.toString(), lt: to.toString() },
            ...(after ? { id: { gt: after } } : {})
          },
          select: { id: true, version: true },
          orderBy: { id: 'asc' },
          take: 100
        });
      },
      async markAbsent(value, sequence, now) {
        const result = await db.healthSyncImportedRecord.updateMany({
          where: {
            userId: value.userId,
            streamId: value.streamId,
            deletedAt: null,
            eventStartNs: { gte: value.fromNs.toString(), lt: value.toNs.toString() },
            OR: [{ lastSeenSnapshotId: null }, { lastSeenSnapshotId: { not: value.id } }]
          },
          data: {
            deletedAt: now,
            deleteReason: 'SNAPSHOT_ABSENT',
            lastAppliedSequence: sequence,
            version: { increment: 1 },
            updatedAt: now
          }
        });
        return result.count;
      },
    };
  }
}
