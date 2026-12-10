import { Injectable } from '@nestjs/common';
import type { SyncType } from './health-sync.input.js';

export interface Connection {
  id: string; userId: string; installationId: string; status: string; version: number;
  allowedDataTypes: SyncType[]; consentPolicyVersion: string; consentRecordedAt: Date;
  creationKey: string; creationDigest: string; createdAt: Date; updatedAt: Date;
}
export interface Stream {
  id: string; userId: string; connectionId: string; recordType: SyncType; nextSequence: bigint;
  latestOutcomes: Record<string, unknown> | null; lastAcknowledgedBatchAt: Date | null;
  lastCompletedSnapshotAt: Date | null; lastCompletedSnapshotId?: string | null; coverageState: string; verifiedFromNs: bigint | null; verifiedToNs: bigint | null;
}
export interface ImportedRecord {
  id: string; userId: string; connectionId: string; streamId: string; recordType: SyncType;
  sourceRecordId: string; sourceApp: string | null; sourceDeviceType: number | null;
  sourceModifiedNs: bigint | null; eventStartNs: bigint | null; eventEndNs: bigint | null;
  payload: Record<string, unknown> | null; payloadDigest: string | null; version: number;
  lastAppliedSequence: bigint; lastSeenSnapshotId: string | null; createdAt: Date; updatedAt: Date;
  lastVerifiedAt: Date | null; deletedAt: Date | null; deleteReason: string | null;
}
export interface Snapshot {
  id: string; userId: string; connectionId: string; streamId: string; recordType: SyncType;
  scopeConnectionVersion: number; fromNs: bigint; toNs: bigint; state: string; seenCount: number;
  rejectedCount: number; startSequence: bigint; creationKey: string; creationDigest: string;
  finalizationKey: string | null; finalizationDigest: string | null;
  completionReceipt: Record<string, unknown> | null; createdAt: Date; finalizedAt: Date | null;
}
export interface Receipt { id: string; digest: string; value: Record<string, unknown> }
export interface RecordQuery { connectionId: string; recordType: SyncType; page: number; pageSize: number; from: bigint | null; to: bigint | null }

export interface SyncRecords {
  activityApps(owner: string, types?: readonly SyncType[]): Promise<{ connectionId: string; sourceApp: string }[]>;
  activityRows(owner: string, type: SyncType, from: bigint, to: bigint, overlap: boolean, source: { connectionId: string; sourceApp: string } | null, inclusiveEnd?: boolean, visit?: (row:ImportedRecord)=>void): Promise<ImportedRecord[]>;
  connection(owner: string, id: string): Promise<Connection | null>;
  connectionByKey(owner: string, key: string): Promise<Connection | null>;
  activeConnection(owner: string): Promise<Connection | null>;
  connections(owner: string, page: number, pageSize: number): Promise<{ rows: Connection[]; total: number }>;
  saveConnection(value: Connection): Promise<void>;
  consent(value: Connection): Promise<void>;
  streams(owner: string, connection: string): Promise<Stream[]>;
  saveStream(value: Stream): Promise<void>;
  receipt(owner: string, connection: string, key: string): Promise<Receipt | null>;
  saveBatch(stream: Stream, key: string, digest: string, version: number, snapshotId: string | null, receipt: Record<string, unknown>, now: Date): Promise<void>;
  bySource(stream: Stream, sourceId: string): Promise<ImportedRecord | null>;
  record(owner: string, id: string): Promise<ImportedRecord | null>;
  records(owner: string, query: RecordQuery): Promise<{ rows: ImportedRecord[]; total: number }>;
  saveRecord(value: ImportedRecord): Promise<void>;
  snapshot(owner: string, connection: string, id: string): Promise<Snapshot | null>;
  snapshotByKey(owner: string, connection: string, key: string, finalization?: boolean): Promise<Snapshot | null>;
  openSnapshot(stream: Stream): Promise<Snapshot | null>;
  saveSnapshot(value: Snapshot): Promise<void>;
  seen(snapshot: Snapshot): Promise<number>;
  markAbsent(snapshot: Snapshot, sequence: bigint, now: Date): Promise<number>;
  absentIds(snapshot: Snapshot): Promise<string[]>;
  alertPage(owner: string, streamId: string, from: bigint, to: bigint, after: string | null): Promise<{id:string;version:number}[]>;
}
export abstract class HealthSyncRepository { abstract in(scope: object): SyncRecords }
@Injectable()
export class HealthSyncClock { now(): Date { return new Date(); } }
