import { createHash, randomUUID } from 'node:crypto';
import { Inject, Injectable } from '@nestjs/common';
import type { Prisma, SleepSession } from '../../generated/prisma/client.js';
import { AuthApplicationService } from '../auth/auth.service.js';
import type { Principal } from '../auth/auth.crypto.js';
import { PageResult } from '../../common/http/private-resource.js';
import { database, invalid, member, object, resourceError, text, uuid } from '../../common/validation/health-input.js';
import type { Observation } from '../activity/activity.port.js';
import { SLEEP_QUALITIES } from './sleep.dto.js';
import type { SleepQuality } from './sleep.dto.js';

const UTC_INSTANT_RE = /^(?!0000)\d{4}-\d{2}-\d{2}T(?:[01]\d|2[0-3]):[0-5]\d:[0-5]\d(?:\.\d{1,9})?Z$/;

export interface SleepView {
  id: string;
  startedAt: string;
  endedAt: string;
  durationMinutes: number;
  quality: string | null;
  note: string | null;
  sourceType: 'USER_INPUT';
  version: number;
  createdAt: string;
  updatedAt: string;
}

export interface ManualSleepRow {
  id: string;
  startNs: bigint;
  endNs: bigint;
  durationMinutes: number;
  quality: string | null;
  note: string | null;
  sourceType: 'USER_INPUT';
  version: number;
}

function parseInstant(value: unknown): Date {
  if (typeof value !== 'string' || !UTC_INSTANT_RE.test(value)) return invalid();
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return invalid();
  return date;
}

function parseQuality(value: unknown): SleepQuality | null {
  if (value === undefined || value === null || value === '') return null;
  return member(value, SLEEP_QUALITIES);
}

function parseNote(value: unknown): string | null {
  if (value === undefined || value === null) return null;
  const cleaned = text(value, 500).trim();
  return cleaned.length > 0 ? cleaned : null;
}

function computeDurationMinutes(startedAt: Date, endedAt: Date, now: Date): number {
  if (endedAt.getTime() > now.getTime() + 60_000) {
    throw resourceError(422, 'SLEEP_SESSION_INVALID');
  }
  const diffMs = endedAt.getTime() - startedAt.getTime();
  const minutes = Math.round(diffMs / 60_000);
  if (diffMs <= 0 || minutes < 1 || minutes > 1440) {
    throw resourceError(422, 'SLEEP_SESSION_INVALID');
  }
  return minutes;
}

function toView(row: SleepSession): SleepView {
  return {
    id: row.id,
    startedAt: row.startedAt.toISOString(),
    endedAt: row.endedAt.toISOString(),
    durationMinutes: row.durationMinutes,
    quality: row.quality,
    note: row.note,
    sourceType: 'USER_INPUT',
    version: row.version,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
  };
}

function parsePage(value: unknown, fallback: number, max: number): number {
  if (value === undefined) return fallback;
  if (typeof value !== 'string' || !/^[1-9]\d{0,6}$/.test(value)) return invalid();
  const n = Number(value);
  if (n > max) return invalid();
  return n;
}

function parseExpectedVersion(value: unknown): number {
  if (typeof value !== 'number' || !Number.isInteger(value) || value < 1 || value > 2_147_483_646) {
    return invalid();
  }
  return value;
}

@Injectable()
export class SleepApplicationService {
  constructor(
    @Inject(AuthApplicationService)
    private readonly auth: AuthApplicationService,
  ) {}

  list(principal: Principal, queryInput: unknown) {
    const raw = object(queryInput ?? {}, ['from', 'to', 'page', 'pageSize']);
    const page = parsePage(raw.page, 1, 1_000_000);
    const pageSize = parsePage(raw.pageSize, 20, 100);
    const from = raw.from === undefined ? null : parseInstant(raw.from);
    const to = raw.to === undefined ? null : parseInstant(raw.to);
    if (from && to && from.getTime() >= to.getTime()) return invalid();

    return database(() =>
      this.auth.runAuthorized(principal, async (scope) => {
        const db = (scope as Prisma.TransactionClient).sleepSession;
        const where: Prisma.SleepSessionWhereInput = {
          userId: principal.userId,
          deletedAt: null,
          ...(from || to
            ? {
                endedAt: {
                  ...(from ? { gte: from } : {}),
                  ...(to ? { lt: to } : {}),
                },
              }
            : {}),
        };
        const [rows, total] = await Promise.all([
          db.findMany({
            where,
            orderBy: [{ endedAt: 'desc' }, { id: 'desc' }],
            skip: (page - 1) * pageSize,
            take: pageSize,
          }),
          db.count({ where }),
        ]);
        return new PageResult(rows.map(toView), { page, pageSize, total });
      }),
    );
  }

  get(principal: Principal, rawId: string) {
    const id = uuid(rawId);
    return database(() =>
      this.auth.runAuthorized(principal, async (scope) => {
        const row = await (scope as Prisma.TransactionClient).sleepSession.findFirst({
          where: { id, userId: principal.userId, deletedAt: null },
        });
        if (!row) throw resourceError(404, 'RESOURCE_NOT_FOUND');
        return toView(row);
      }),
    );
  }

  create(principal: Principal, body: unknown, rawKey: string | undefined) {
    const key = uuid(rawKey);
    const raw = object(body, ['startedAt', 'endedAt', 'quality', 'note']);
    const startedAt = parseInstant(raw.startedAt);
    const endedAt = parseInstant(raw.endedAt);
    const quality = parseQuality(raw.quality);
    const note = parseNote(raw.note);
    const now = new Date();
    const durationMinutes = computeDurationMinutes(startedAt, endedAt, now);
    const digest = createHash('sha256')
      .update(JSON.stringify({ startedAt: startedAt.toISOString(), endedAt: endedAt.toISOString(), quality, note }))
      .digest('hex');

    return database(() =>
      this.auth.runAuthorized(principal, async (scope) => {
        const db = (scope as Prisma.TransactionClient).sleepSession;
        const existing = await db.findUnique({
          where: { userId_idempotencyKey: { userId: principal.userId, idempotencyKey: key } },
        });
        if (existing) {
          if (existing.creationDigest !== digest) {
            throw resourceError(409, 'IDEMPOTENCY_KEY_REUSED');
          }
          if (existing.deletedAt !== null) {
            throw resourceError(404, 'RESOURCE_NOT_FOUND');
          }
          return toView(existing);
        }
        const created = await db.create({
          data: {
            id: randomUUID(),
            userId: principal.userId,
            startedAt,
            endedAt,
            durationMinutes,
            quality,
            note,
            sourceType: 'USER_INPUT',
            version: 1,
            idempotencyKey: key,
            creationDigest: digest,
          },
        });
        return toView(created);
      }),
    );
  }

  update(principal: Principal, rawId: string, body: unknown) {
    const id = uuid(rawId);
    const raw = object(body, ['expectedVersion', 'startedAt', 'endedAt', 'quality', 'note']);
    const expectedVersion = parseExpectedVersion(raw.expectedVersion);
    const hasStarted = Object.hasOwn(raw, 'startedAt');
    const hasEnded = Object.hasOwn(raw, 'endedAt');
    const hasQuality = Object.hasOwn(raw, 'quality');
    const hasNote = Object.hasOwn(raw, 'note');
    if (!hasStarted && !hasEnded && !hasQuality && !hasNote) return invalid();

    const parsedStart = hasStarted ? parseInstant(raw.startedAt) : null;
    const parsedEnd = hasEnded ? parseInstant(raw.endedAt) : null;
    const parsedQuality = hasQuality ? parseQuality(raw.quality) : undefined;
    const parsedNote = hasNote ? parseNote(raw.note) : undefined;

    return database(() =>
      this.auth.runAuthorized(principal, async (scope) => {
        const db = (scope as Prisma.TransactionClient).sleepSession;
        const current = await db.findFirst({ where: { id, userId: principal.userId, deletedAt: null } });
        if (!current) throw resourceError(404, 'RESOURCE_NOT_FOUND');
        if (current.version !== expectedVersion) throw resourceError(409, 'RESOURCE_VERSION_CONFLICT');

        const nextStart = parsedStart ?? current.startedAt;
        const nextEnd = parsedEnd ?? current.endedAt;
        const durationMinutes = computeDurationMinutes(nextStart, nextEnd, new Date());

        const updated = await db.update({
          where: { id: current.id },
          data: {
            startedAt: nextStart,
            endedAt: nextEnd,
            durationMinutes,
            ...(parsedQuality !== undefined ? { quality: parsedQuality } : {}),
            ...(parsedNote !== undefined ? { note: parsedNote } : {}),
            version: current.version + 1,
          },
        });
        return toView(updated);
      }),
    );
  }

  remove(principal: Principal, rawId: string, body: unknown) {
    const id = uuid(rawId);
    const raw = object(body, ['expectedVersion']);
    const expectedVersion = parseExpectedVersion(raw.expectedVersion);

    return database(() =>
      this.auth.runAuthorized(principal, async (scope) => {
        const db = (scope as Prisma.TransactionClient).sleepSession;
        const current = await db.findFirst({ where: { id, userId: principal.userId, deletedAt: null } });
        if (!current) throw resourceError(404, 'RESOURCE_NOT_FOUND');
        if (current.version !== expectedVersion) throw resourceError(409, 'RESOURCE_VERSION_CONFLICT');

        await db.update({
          where: { id: current.id },
          data: { deletedAt: new Date(), version: current.version + 1 },
        });
      }),
    );
  }

  /** Exported module interface for Analytics (strictly USER_INPUT manual sleep). */
  async analyticsSleep(principal: Principal, scope: object, fromNs: bigint, toNs: bigint): Promise<Observation[]> {
    const db = (scope as Prisma.TransactionClient).sleepSession;
    const fromDate = new Date(Number(fromNs / 1_000_000n) - 86_400_000);
    const toDate = new Date(Number(toNs / 1_000_000n) + 1);
    const rows = await db.findMany({
      where: {
        userId: principal.userId,
        deletedAt: null,
        sourceType: 'USER_INPUT',
        startedAt: { lt: toDate },
        endedAt: { gt: fromDate },
      },
      orderBy: [{ endedAt: 'asc' }, { id: 'asc' }],
      take: 5000,
    });
    return rows.map((row) => ({
      id: row.id,
      start: BigInt(row.startedAt.getTime()) * 1_000_000n,
      end: BigInt(row.endedAt.getTime()) * 1_000_000n,
      valid: row.endedAt.getTime() > row.startedAt.getTime() && row.durationMinutes > 0,
      steps: null,
      distance: null,
      kcal: null,
    }));
  }

  /** Exported module interface for HealthData unified history (strictly USER_INPUT). */
  async healthHistory(principal: Principal, scope: object, fromNs: bigint, toNs: bigint): Promise<ManualSleepRow[]> {
    const db = (scope as Prisma.TransactionClient).sleepSession;
    const fromDate = new Date(Number(fromNs / 1_000_000n));
    const toDate = new Date(Number(toNs / 1_000_000n));
    const rows = await db.findMany({
      where: {
        userId: principal.userId,
        deletedAt: null,
        sourceType: 'USER_INPUT',
        endedAt: { gte: fromDate, lt: toDate },
      },
      orderBy: [{ endedAt: 'desc' }, { id: 'desc' }],
      take: 2000,
    });
    return rows.map((row) => ({
      id: row.id,
      startNs: BigInt(row.startedAt.getTime()) * 1_000_000n,
      endNs: BigInt(row.endedAt.getTime()) * 1_000_000n,
      durationMinutes: row.durationMinutes,
      quality: row.quality,
      note: row.note,
      sourceType: 'USER_INPUT',
      version: row.version,
    }));
  }
}
