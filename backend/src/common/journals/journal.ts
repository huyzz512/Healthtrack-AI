import { createHash } from 'node:crypto';
import { Injectable } from '@nestjs/common';
import type { AuthApplicationService } from '../../modules/auth/auth.service.js';
import type { Principal } from '../../modules/auth/auth.crypto.js';
import { PageResult } from '../http/private-resource.js';
import { expectedVersion, instant } from '../measurements/measurement.js';
import { calendar, database, invalid, object, resourceError, uuid } from '../validation/health-input.js';
import { localDayExists, localTime } from '../time/local-day.js';
import type { OwnedObservation, ReadWindow } from '../analytics/source.js';

export const MEALS = ['BREAKFAST', 'LUNCH', 'DINNER', 'SNACK'] as const;
export const MOODS = ['HAPPY', 'NORMAL', 'SAD', 'STRESSED', 'ANXIOUS'] as const;
export type Meal = typeof MEALS[number];
export type Mood = typeof MOODS[number];
export interface JournalRow<T> {
  id: string; values: T; eventAt: Date; version: number; createdAt: Date; updatedAt: Date;
  deletedAt: Date | null; creationDigest: string | null;
}
export interface JournalQuery {
  page: number; pageSize: number; from: Date | null; to: Date | null;
  date: string | null; timezone: string | null; category: string | null;
}
export abstract class JournalRepository<T> {
  abstract analyticsRead(scope: object, owner: string, window: ReadWindow): Promise<OwnedObservation[]>;
  abstract find(scope: object, owner: string, id: string): Promise<JournalRow<T> | null>;
  abstract byKey(scope: object, owner: string, key: string): Promise<JournalRow<T> | null>;
  abstract list(scope: object, owner: string, query: JournalQuery): Promise<{ rows: JournalRow<T>[]; total: number }>;
  abstract scan(scope: object, owner: string, query: JournalQuery, visit: (row: JournalRow<T>) => void): Promise<void>;
  abstract create(scope: object, owner: string, values: T, eventAt: Date, key: string, digest: string): Promise<JournalRow<T>>;
  abstract update(scope: object, owner: string, id: string, version: number, values: T, eventAt: Date | undefined): Promise<JournalRow<T>>;
  abstract remove(scope: object, owner: string, id: string, version: number, now: Date): Promise<void>;
}
@Injectable()
export class JournalClock { now(): Date { return new Date(); } }
export function domainError(kind: 'food' | 'mood'): never {
  throw resourceError(422, kind === 'food' ? 'NUTRITION_ENTRY_INVALID' : 'MOOD_ENTRY_INVALID');
}
export function zone(value: unknown, kind: 'food' | 'mood'): string {
  if (typeof value !== 'string') return invalid();
  if (value.length > 100 || (value.toUpperCase() !== 'UTC' && !value.includes('/'))) return domainError(kind);
  try { return new Intl.DateTimeFormat('en', { timeZone: value }).resolvedOptions().timeZone; }
  catch { return domainError(kind); }
}
export function day(value: unknown): string { return calendar(value) ?? invalid(); }
export function requireDay(date: string, timezone: string, kind: 'food' | 'mood'): void {
  if (!localDayExists(date, timezone)) domainError(kind);
}
export function dayWindow(start: string, end = start): { from: Date | null; to: Date } {
  const from = new Date(Date.parse(`${start}T00:00:00Z`) - 2 * 86400000);
  return { from: from.getUTCFullYear() < 1 ? null : from, to: new Date(Date.parse(`${end}T00:00:00Z`) + 3 * 86400000) };
}
function pageNumber(value: unknown, fallback: number, maximum: number): number {
  if (value === undefined) return fallback;
  if (typeof value !== 'string' || !/^[1-9][0-9]*$/.test(value)) return invalid();
  const n = Number(value); if (!Number.isInteger(n) || n > maximum) return invalid(); return n;
}
export function queryInput(input: unknown, kind: 'food' | 'mood'): JournalQuery {
  const categoryField = kind === 'food' ? 'mealType' : 'mood';
  const raw = object(input, ['page', 'pageSize', 'from', 'to', 'date', 'timezone', categoryField]);
  const query: JournalQuery = { page: pageNumber(raw.page, 1, 1000000), pageSize: pageNumber(raw.pageSize, 20, 100),
    from: raw.from === undefined ? null : instant(raw.from), to: raw.to === undefined ? null : instant(raw.to),
    date: null, timezone: null, category: null };
  if (raw[categoryField] !== undefined) {
    const values: readonly string[] = kind === 'food' ? MEALS : MOODS;
    if (typeof raw[categoryField] !== 'string' || !values.includes(raw[categoryField])) return invalid();
    query.category = raw[categoryField];
  }
  if (raw.date !== undefined || raw.timezone !== undefined) {
    if (raw.from !== undefined || raw.to !== undefined) return invalid();
    query.date = day(raw.date); query.timezone = zone(raw.timezone, kind);
    requireDay(query.date, query.timezone, kind); Object.assign(query, dayWindow(query.date));
  }
  if (query.from && query.to && query.from >= query.to) return invalid();
  return query;
}
export function metadata<T>(row: JournalRow<T>) {
  return { id: row.id, version: row.version, createdAt: row.createdAt.toISOString(), updatedAt: row.updatedAt.toISOString() };
}
export abstract class JournalService<T, V> {
  protected abstract readonly kind: 'food' | 'mood';
  protected abstract readonly fields: readonly string[];
  protected abstract readonly eventField: 'consumedAt' | 'recordedAt';
  protected abstract parse(raw: Record<string, unknown>): T;
  protected abstract view(row: JournalRow<T>): V;
  constructor(protected readonly auth: AuthApplicationService, protected readonly repo: JournalRepository<T>, protected readonly clock: JournalClock) {}
  analyticsRead(principal: Principal, scope: object, window: ReadWindow): Promise<OwnedObservation[]> {
    return this.auth.useAuthorizedScope(principal, scope, () => this.repo.analyticsRead(scope, principal.userId, window));
  }
  async list(principal: Principal, input: unknown) {
    const query = queryInput(input, this.kind);
    return database(() => this.auth.runAuthorized(principal, async scope => {
      if (!query.date) {
        const result = await this.repo.list(scope, principal.userId, query);
        return new PageResult(result.rows.map(row => this.view(row)), { page: query.page, pageSize: query.pageSize, total: result.total });
      }
      const rows: V[] = []; let total = 0; const skip = (query.page - 1) * query.pageSize;
      await this.repo.scan(scope, principal.userId, query, row => {
        if (localTime(row.eventAt, query.timezone!).date !== query.date) return;
        if (total >= skip && rows.length < query.pageSize) rows.push(this.view(row)); total++;
      });
      return new PageResult(rows, { page: query.page, pageSize: query.pageSize, total });
    }));
  }
  async get(principal: Principal, rawId: unknown) {
    const id = uuid(rawId);
    return database(() => this.auth.readAuthorized(principal, async scope => this.view(await this.active(scope, principal.userId, id))));
  }
  protected async active(scope: object, owner: string, id: string) {
    const row = await this.repo.find(scope, owner, id);
    if (!row || row.deletedAt) throw resourceError(404, 'RESOURCE_NOT_FOUND'); return row;
  }
  async create(principal: Principal, input: unknown, rawKey: unknown) {
    const key = uuid(rawKey), raw = object(input, [...this.fields, this.eventField]);
    const values = this.parse(raw), eventAt = instant(raw[this.eventField]);
    const digest = createHash('sha256').update(JSON.stringify({ values, eventAt: eventAt.toISOString() })).digest('hex');
    return database(() => this.auth.runAuthorized(principal, async scope => {
      const prior = await this.repo.byKey(scope, principal.userId, key);
      if (prior) {
        if (prior.creationDigest !== digest) throw resourceError(409, 'IDEMPOTENCY_CONFLICT');
        if (prior.deletedAt) throw resourceError(410, 'RESOURCE_DELETED'); return this.view(prior);
      }
      if (eventAt > this.clock.now()) return domainError(this.kind);
      return this.view(await this.repo.create(scope, principal.userId, values, eventAt, key, digest));
    }));
  }
  async update(principal: Principal, rawId: unknown, input: unknown) {
    const id = uuid(rawId), editable = [...this.fields, ...(this.kind === 'food' ? [this.eventField] : [])];
    const raw = object(input, ['expectedVersion', ...editable]), version = expectedVersion(raw.expectedVersion);
    if (!editable.some(field => Object.hasOwn(raw, field))) return invalid();
    return database(() => this.auth.runAuthorized(principal, async scope => {
      const row = await this.active(scope, principal.userId, id);
      if (row.version !== version) throw resourceError(409, 'VERSION_CONFLICT');
      const values = this.parse({ ...row.values, ...raw });
      const eventAt = Object.hasOwn(raw, this.eventField) ? instant(raw[this.eventField]) : row.eventAt;
      if (eventAt > this.clock.now()) return domainError(this.kind);
      return this.view(await this.repo.update(scope, principal.userId, id, version, values, Object.hasOwn(raw, this.eventField) ? eventAt : undefined));
    }));
  }
  async remove(principal: Principal, rawId: unknown, input: unknown): Promise<void> {
    const id = uuid(rawId), raw = object(input, ['expectedVersion']), version = expectedVersion(raw.expectedVersion);
    return database(() => this.auth.runAuthorized(principal, async scope => {
      const row = await this.repo.find(scope, principal.userId, id);
      if (!row) throw resourceError(404, 'RESOURCE_NOT_FOUND'); if (row.deletedAt) return;
      if (row.version !== version) throw resourceError(409, 'VERSION_CONFLICT');
      await this.repo.remove(scope, principal.userId, id, version, this.clock.now());
    }));
  }
}
