import { Injectable } from '@nestjs/common';
import type { AlertMetric } from './alerts.policy.js';
export interface SourceBinding {
  sourceType: 'USER_INPUT' | 'HEALTH_CONNECT';
  connectionId?: string | null;
  sourceApp?: string | null;
}
export interface Rule {
  id: string;
  userId: string;
  metric: AlertMetric;
  lower: number | null;
  upper: number | null;
  enabled: boolean;
  notificationsEnabled: boolean;
  policyVersion: string;
  version: number;
  effectiveAt: Date;
  createdAt: Date;
  updatedAt: Date;
  deletedAt: Date | null;
  sourceType?: string;
  connectionId?: string | null;
  sourceApp?: string | null;
  sourceScopeKey?: string;
}
export interface Evidence {
  metric: AlertMetric;
  value: number;
  unit: string;
  lower: number | null;
  upper: number | null;
  measuredAt: string;
  sourceType: 'USER_INPUT' | 'HEALTH_CONNECT';
  sourceId: string;
  sourceVersion: number;
  connectionId?: string | null;
  sourceApp?: string | null;
  sampleKey?: string | null;
}
export interface AlertRow {
  id: string;
  userId: string;
  ruleId: string;
  ruleRevision: number;
  ruleVersion: string;
  sourceId: string;
  sourceVersion: number;
  metric: AlertMetric;
  severity: 'INFO';
  status: 'ACTIVE' | 'ACKNOWLEDGED' | 'DISMISSED';
  validity: string;
  invalidationReason: string | null;
  title: string;
  message: string;
  evidence: Evidence | null;
  triggeredAt: Date;
  evaluatedAt: Date;
  lastObservedAt: Date;
  expiresAt: Date;
  notificationEligibleAt: Date | null;
  version: number;
  contractVersion?: number;
  sourceKind?: string | null;
  connectionId?: string | null;
  sourceApp?: string | null;
  sampleKey?: string | null;
  measuredAtNs?: bigint | null;
}
export interface Change {
  id: string;
  userId: string;
  sourceId: string;
  sourceVersion: number;
  changeType: string;
  occurredAt: Date;
  status: string;
  attempts: number;
  leaseToken: string | null;
  leaseUntil: Date | null;
  completedAt: Date | null;
  errorCode: string | null;
  sourceKind?: string;
  nextSampleIndex?: number;
}
export interface Evaluation {
  id: string;
  userId: string;
  ruleId: string;
  ruleVersion: number;
  sourceId: string;
  sourceVersion: number;
  outcome: string;
  alertId: string | null;
  evaluatedAt: Date;
  sourceKind?: string;
  sampleKey?: string;
}
export interface HCScan {
  id: string;
  userId: string;
  connectionId: string;
  streamId: string;
  snapshotId: string;
  recordType: string;
  afterRecordId: string | null;
  status: string;
  attempts: number;
  leaseToken: string | null;
  leaseUntil: Date | null;
  completedAt: Date | null;
  errorCode: string | null;
  createdAt: Date;
}
export interface AlertRecords {
  rules(owner: string, allSources?: boolean): Promise<Rule[]>;
  rule(owner: string, id: string, allSources?: boolean): Promise<Rule | null>;
  saveRule(row: Rule, create: boolean): Promise<void>;
  revision(row: Rule): Promise<void>;
  receipt(owner: string, operation: string, key: string): Promise<{
    digest: string;
    result: unknown;
  } | null>;
  saveReceipt(owner: string, operation: string, key: string, digest: string, result: unknown, now: Date): Promise<void>;
  audit(owner: string, id: string, action: string, version: number, now: Date): Promise<void>;
  invalidate(owner: string, filter: {
    sourceId?: string;
    sourceIds?: string[];
    ruleId?: string;
    sourceKind?: string;
    connectionId?: string;
  }, reason: string, now: Date): Promise<void>;
  suppressNotifications(owner: string, ruleId: string, now: Date): Promise<void>;
  expire(owner: string, now: Date): Promise<void>;
  alert(owner: string, id: string, allSources?: boolean): Promise<AlertRow | null>;
  alerts(owner: string, q: {
    page: number;
    pageSize: number;
    status: string | null;
    validity: string | null;
  }, allSources?: boolean): Promise<{
    rows: AlertRow[];
    total: number;
  }>;
  saveAlert(row: AlertRow, create: boolean): Promise<void>;
  enqueue(row: Change): Promise<void>;
  job(owner: string, id: string): Promise<Change | null>;
  finish(row: Change): Promise<void>;
  evaluated(row: Evaluation): Promise<boolean>;
  evaluation(row: Evaluation): Promise<void>;
  cooldown(owner: string, rule: string): Promise<{
    lastTriggeredAt: Date;
    alertId: string;
  } | null>;
  setCooldown(owner: string, rule: string, id: string, now: Date): Promise<void>;
  scan(owner: string, id: string): Promise<HCScan | null>;
  saveScan(row: HCScan, create: boolean): Promise<void>;
}
export abstract class AlertRepository {
  abstract in(scope: object): AlertRecords;
  abstract claim(now: Date): Promise<Change | null>;
  abstract fail(job: Change, now: Date): Promise<void>;
  abstract expiringOwners(now: Date): Promise<string[]>;
  abstract claimScan(now: Date): Promise<HCScan | null>;
  abstract failScan(job: HCScan, now: Date): Promise<void>;
}
// Invoked only by the source owner inside its existing account-locked transaction.
export abstract class AlertSourceSink {
  abstract changed(scope: object, owner: string, id: string, version: number, type: 'CREATE' | 'UPDATE' | 'DELETE'): Promise<void>;
  abstract importChanged(scope: object, owner: string, id: string, version: number, type: 'CREATE' | 'UPDATE' | 'DELETE', eligible: boolean): Promise<void>;
  abstract importsAbsent(scope: object, owner: string, ids: string[]): Promise<void>;
  abstract connectionChanged(scope: object, owner: string, connectionId: string): Promise<void>;
  abstract snapshotCompleted(scope: object, owner: string, connectionId: string, streamId: string, snapshotId: string): Promise<void>;
}
@Injectable()
export class AlertClock {
  now() { return new Date(); }
}
