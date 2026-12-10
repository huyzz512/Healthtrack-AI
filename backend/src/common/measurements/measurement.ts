import { createHash } from 'node:crypto';
import { Injectable } from '@nestjs/common';
import { PageResult } from '../http/private-resource.js';
import { database, invalid, member, object, resourceError, uuid } from '../validation/health-input.js';
import type { Principal } from '../../modules/auth/auth.crypto.js';
import type { AuthApplicationService } from '../../modules/auth/auth.service.js';
import type { OwnedObservation, ReadWindow } from '../analytics/source.js';
import type { HealthHistoryRow, HealthHistoryWindow } from './health-history.js';

export const SOURCES = ['USER_INPUT', 'HEALTH_CONNECT', 'IMPORTED', 'SYSTEM_GENERATED'] as const;
export const VITAL_METRICS = ['HEART_RATE', 'BLOOD_PRESSURE', 'BODY_TEMPERATURE', 'RESPIRATORY_RATE', 'OXYGEN_SATURATION'] as const;
export type Source = typeof SOURCES[number];
export type VitalMetric = typeof VITAL_METRICS[number];
export interface HistoryQuery {
  page: number; pageSize: number; from: Date | null; to: Date | null;
  sourceType: Source | null; metric: VitalMetric | null;
}
export interface StoredMeasurement<T> {
  id: string; userId: string; values: T; measuredAt: Date; sourceType: Source;
  sourceApp: string | null; sourceDevice: string | null; sourceRecordId: string | null;
  version: number; createdAt: Date; updatedAt: Date; deletedAt: Date | null;
  idempotencyKey: string | null; creationDigest: string | null;
}
export abstract class MeasurementRepository<T> {
  abstract healthHistory(scope: object, owner: string, window: HealthHistoryWindow): Promise<HealthHistoryRow[]>;
  abstract analyticsRead(scope: object, owner: string, window: ReadWindow): Promise<OwnedObservation[]>;
  abstract find(scope: object, owner: string, id: string): Promise<StoredMeasurement<T> | null>;
  abstract byKey(scope: object, owner: string, key: string): Promise<StoredMeasurement<T> | null>;
  abstract list(scope: object, owner: string, query: HistoryQuery): Promise<{ rows: StoredMeasurement<T>[]; total: number }>;
  abstract create(scope: object, owner: string, values: T, measuredAt: Date, key: string, digest: string): Promise<StoredMeasurement<T>>;
  abstract update(scope: object, owner: string, id: string, version: number, values: T, measuredAt: Date): Promise<StoredMeasurement<T>>;
  abstract remove(scope: object, owner: string, id: string, version: number, now: Date): Promise<void>;
}

@Injectable()
export class MeasurementClock { now(): Date { return new Date(); } }
export function metricInvalid(): never { throw resourceError(422, 'HEALTH_METRIC_INVALID'); }

export function reading(value: unknown, minimum: number, maximum: number, integer = false): number {
  if (typeof value !== 'number' || !Number.isFinite(value)) return invalid();
  // Inspect the canonical decimal representation, avoiding x*100 binary drift.
  if (value < minimum || value > maximum || (integer ? !Number.isInteger(value) : !/^\d+(?:\.\d{1,2})?$/.test(String(value)))) return metricInvalid();
  return value;
}
export function instant(value: unknown): Date {
  if (typeof value !== 'string' || !/^(?!0000)\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{1,3})?Z$/.test(value)) return invalid();
  const date = new Date(value);
  const canonical = value.replace(/(?:\.(\d{1,3}))?Z$/, (_match, fraction: string | undefined) => `.${(fraction ?? '').padEnd(3, '0')}Z`);
  if (!Number.isFinite(date.getTime()) || date.toISOString() !== canonical) return invalid();
  return date;
}
export function expectedVersion(value: unknown): number {
  if (!Number.isInteger(value) || (value as number) < 1 || (value as number) > 2147483646) return invalid();
  return value as number;
}
function pageNumber(value: unknown, fallback: number, maximum: number): number {
  if (value === undefined) return fallback;
  if (typeof value !== 'string' || !/^[1-9]\d{0,6}$/.test(value) || Number(value) > maximum) return invalid();
  return Number(value);
}
function history(input: unknown, vital: boolean): HistoryQuery {
  const raw = object(input, ['page', 'pageSize', 'from', 'to', 'sourceType', ...(vital ? ['metric'] : [])]);
  const from = raw.from === undefined ? null : instant(raw.from), to = raw.to === undefined ? null : instant(raw.to);
  if (from && to && from >= to) return invalid();
  return { page: pageNumber(raw.page, 1, 1000000), pageSize: pageNumber(raw.pageSize, 20, 100), from, to,
    sourceType: raw.sourceType === undefined ? null : member(raw.sourceType, SOURCES),
    metric: raw.metric === undefined ? null : member(raw.metric, VITAL_METRICS) };
}

// Shared application mechanics only. Each feature supplies its own validation
// and repository; this class never reads another module's tables.
export abstract class MeasurementApplicationService<T extends object> {
  protected abstract readonly fields: readonly string[];
  protected readonly vital: boolean = false;
  protected abstract values(raw: Record<string, unknown>, current?: T): T;
  constructor(protected readonly auth: AuthApplicationService, protected readonly repository: MeasurementRepository<T>, protected readonly clock: MeasurementClock) {}
  analyticsRead(principal: Principal, scope: object, window: ReadWindow): Promise<OwnedObservation[]> {
    return this.auth.useAuthorizedScope(principal, scope, () => this.repository.analyticsRead(scope, principal.userId, window));
  }
  healthHistory(principal: Principal, scope: object, window: HealthHistoryWindow): Promise<HealthHistoryRow[]> {
    return this.auth.useAuthorizedScope(principal, scope, () => this.repository.healthHistory(scope, principal.userId, window));
  }

  private view(row: StoredMeasurement<T>) {
    return { ...row.values, id: row.id, measuredAt: row.measuredAt.toISOString(), sourceType: row.sourceType,
      sourceApp: row.sourceApp, sourceDevice: row.sourceDevice, sourceRecordId: row.sourceRecordId,
      version: row.version, createdAt: row.createdAt.toISOString(), updatedAt: row.updatedAt.toISOString() };
  }
  async list(principal: Principal, input: unknown) {
    const query = history(input, this.vital);
    return database(() => this.auth.readAuthorized(principal, async scope => {
      const result = await this.repository.list(scope, principal.userId, query);
      return new PageResult(result.rows.map(row => this.view(row)), { page: query.page, pageSize: query.pageSize, total: result.total });
    }));
  }
  async get(principal: Principal, rawId: unknown) {
    const id = uuid(rawId);
    return database(() => this.auth.readAuthorized(principal, async scope => {
      const row = await this.repository.find(scope, principal.userId, id);
      if (!row || row.deletedAt) throw resourceError(404, 'RESOURCE_NOT_FOUND');
      return this.view(row);
    }));
  }
  async create(principal: Principal, input: unknown, rawKey: unknown) {
    const key = uuid(rawKey), raw = object(input, [...this.fields, 'measuredAt']);
    const measuredAt = instant(raw.measuredAt), values = this.values(raw);
    if (measuredAt > this.clock.now()) return metricInvalid();
    const digest = createHash('sha256').update(JSON.stringify({ values, measuredAt: measuredAt.toISOString() })).digest('hex');
    return database(() => this.auth.runAuthorized(principal, async scope => {
      const previous = await this.repository.byKey(scope, principal.userId, key);
      if (previous) {
        if (previous.creationDigest !== digest) throw resourceError(409, 'IDEMPOTENCY_CONFLICT');
        if (previous.deletedAt) throw resourceError(410, 'RESOURCE_DELETED');
        return this.view(previous);
      }
      return this.view(await this.repository.create(scope, principal.userId, values, measuredAt, key, digest));
    }));
  }
  async update(principal: Principal, rawId: unknown, input: unknown) {
    const id = uuid(rawId), raw = object(input, ['expectedVersion', 'measuredAt', ...this.fields]);
    const version = expectedVersion(raw.expectedVersion);
    if (![...this.fields, 'measuredAt'].some(field => Object.hasOwn(raw, field))) return invalid();
    return database(() => this.auth.runAuthorized(principal, async scope => {
      const row = await this.repository.find(scope, principal.userId, id);
      if (!row || row.deletedAt) throw resourceError(404, 'RESOURCE_NOT_FOUND');
      if (row.sourceType !== 'USER_INPUT') throw resourceError(403, 'FORBIDDEN_RESOURCE');
      if (row.version !== version) throw resourceError(409, 'VERSION_CONFLICT');
      const measuredAt = Object.hasOwn(raw, 'measuredAt') ? instant(raw.measuredAt) : row.measuredAt;
      const values = this.values(raw, row.values);
      if (measuredAt > this.clock.now()) return metricInvalid();
      return this.view(await this.repository.update(scope, principal.userId, id, version, values, measuredAt));
    }));
  }
  async remove(principal: Principal, rawId: unknown, input: unknown): Promise<void> {
    const id = uuid(rawId), raw = object(input, ['expectedVersion']), version = expectedVersion(raw.expectedVersion);
    return database(() => this.auth.runAuthorized(principal, async scope => {
      const row = await this.repository.find(scope, principal.userId, id);
      if (!row) throw resourceError(404, 'RESOURCE_NOT_FOUND');
      if (row.sourceType !== 'USER_INPUT') throw resourceError(403, 'FORBIDDEN_RESOURCE');
      if (row.deletedAt) return;
      if (row.version !== version) throw resourceError(409, 'VERSION_CONFLICT');
      await this.repository.remove(scope, principal.userId, id, version, this.clock.now());
    }));
  }
}
