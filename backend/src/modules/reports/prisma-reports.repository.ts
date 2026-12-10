import { Inject, Injectable } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { randomUUID } from 'node:crypto';
import type { Prisma } from '../../generated/prisma/client.js';
import type { Report } from '../../generated/prisma/client.js';
import { PrismaService } from '../../infrastructure/database/prisma.service.js';
import { resourceError } from '../../common/validation/health-input.js';
import { ReportsRepository } from './reports.port.js';
import type { Artifact, Attempt, ReportRow, ReportRecords } from './reports.port.js';
const report = (row: Report): ReportRow => ({ ...row, request: row.request as unknown as ReportRow['request'] });
const json = (value: unknown) => value as Prisma.InputJsonValue;
@Injectable()
export class PrismaReportsRepository extends ReportsRepository {
  constructor(
    @Inject(PrismaService)
    private readonly prisma: PrismaService,
    @Inject(ConfigService)
    private readonly config: ConfigService) { super(); }
  private table(name: string) {
    const schema = new URL(this.config.getOrThrow<string>('DATABASE_URL')).searchParams.get('schema') ?? 'public';
    if (!/^[A-Za-z_][A-Za-z0-9_]*$/.test(schema))
      throw new Error('Invalid namespace');
    return `"${schema}"."${name}"`;
  }
  in(scope: object): ReportRecords {
    const db = scope as Prisma.TransactionClient;
    return {
      async get(owner, id) {
        const r = await db.report.findFirst({ where: { id, userId: owner } });
        return r ? report(r) : null;
      },
      async byKey(owner, key) {
        const r = await db.report.findUnique({ where: { userId_idempotencyKey: { userId: owner, idempotencyKey: key } } });
        return r ? report(r) : null;
      },
      async retryByKey(owner, id, key) {
        return db.reportGenerationAttempt.findFirst({ where: { userId: owner, reportId: id, operation: 'RETRY', requestKey: key } });
      },
      async list(owner, page, pageSize, status) {
        const where = { userId: owner, ...(status ? { status } : {}) };
        const [rows, total] = await Promise.all([
          db.report.findMany({
            where,
            orderBy: [{ createdAt: 'desc' }, { id: 'desc' }],
            skip: (page - 1) * pageSize,
            take: pageSize
          }),
          db.report.count({ where })
        ]);
        return { rows: rows.map(report), total };
      },
      async pending(owner) {
        return db.report.count({ where: { userId: owner, contractVersion: 1, status: { in: ['REQUESTED', 'GENERATING'] } } });
      },
      async insert(row, attempt) {
        await db.report.create({ data: { ...row, request: json(row.request) } });
        await db.reportGenerationAttempt.create({ data: attempt });
      },
      async retry(row, expected, attempt) {
        const changed = await db.report.updateMany({
          where: { id: row.id, userId: row.userId, version: expected, status: 'FAILED', contractVersion: 1 },
          data: {
            status: 'REQUESTED',
            version: row.version,
            attemptNumber: row.attemptNumber,
            requestedAt: row.requestedAt,
            startedAt: null,
            generatedAt: null,
            dataAsOf: null,
            errorCode: null,
            storageKey: null,
            contentType: null,
            byteCount: null,
            sha256: null,
            updatedAt: row.updatedAt
          }
        });
        if (changed.count !== 1)
          throw resourceError(409, 'RESOURCE_VERSION_CONFLICT');
        await db.reportGenerationAttempt.create({ data: attempt });
      },
      ready: (attempt, now, artifact) => this.finish(db, attempt, now, null, artifact),
    };
  }
  async claim(now: Date) {
    return this.prisma.$transaction(async (db) => {
      const attempts = this.table('report_generation_attempts'), reports = this.table('reports');
      const expired = await db.$queryRawUnsafe<Attempt[]>(`SELECT * FROM ${attempts} WHERE status IN ('REQUESTED','GENERATING') AND ("authorizedUntil"<=$1 OR (status='GENERATING' AND "leaseExpiresAt"<=$1)) ORDER BY "createdAt",id LIMIT 100 FOR UPDATE SKIP LOCKED`, now);
      for (const old of expired)
        await this.finish(db, old, now, old.authorizedUntil <= now ? 'REPORT_AUTHORIZATION_EXPIRED' : 'REPORT_GENERATION_FAILED');
      const selected = await db.$queryRawUnsafe<Attempt[]>(`SELECT a.* FROM ${attempts} a JOIN ${reports} r ON r.id=a."reportId" AND r."userId"=a."userId" AND r."attemptNumber"=a.number WHERE a.status='REQUESTED' AND r.status='REQUESTED' AND r."contractVersion"=1 AND a."authorizedUntil">$1 ORDER BY a."createdAt",a.id LIMIT 1 FOR UPDATE OF a,r SKIP LOCKED`, now);
      const old = selected[0];
      if (!old)
        return null;
      const deadline = new Date(Math.min(now.getTime() + 60000, old.authorizedUntil.getTime())), nonce = randomUUID(), key = `reports/${old.userId}/${old.reportId}/${old.id}/report.pdf`;
      const attempt = await db.reportGenerationAttempt.update({
        where: { id: old.id },
        data: {
          status: 'GENERATING',
          leaseToken: nonce,
          leaseExpiresAt: deadline,
          startedAt: now,
          candidateStorageKey: key
        }
      });
      const changed = await db.report.updateMany({
        where: {
          id: old.reportId,
          userId: old.userId,
          status: 'REQUESTED',
          attemptNumber: old.number,
          version: { lt: 2147483647 }
        },
        data: { status: 'GENERATING', version: { increment: 1 }, startedAt: now, updatedAt: now }
      });
      if (changed.count !== 1)
        throw new Error('Report claim CAS failed');
      return {
        attempt,
        report: report(await db.report.findFirstOrThrow({ where: { id: old.reportId, userId: old.userId } }))
      };
    });
  }
  private async finish(db: Prisma.TransactionClient, attempt: Attempt, now: Date, error: string | null, artifact?: Artifact): Promise<boolean> {
    const row = await db.report.findFirst({
      where: {
        id: attempt.reportId,
        userId: attempt.userId,
        attemptNumber: attempt.number,
        contractVersion: 1,
        status: { in: ['REQUESTED', 'GENERATING'] }
      }
    });
    if (!row || row.version >= 2147483647)
      return false;
    const state = await db.reportGenerationAttempt.findFirst({
      where: {
        id: attempt.id,
        userId: attempt.userId,
        reportId: attempt.reportId,
        number: attempt.number,
        status: { in: ['REQUESTED', 'GENERATING'] },
        leaseToken: attempt.leaseToken
      }
    });
    if (!state)
      return false;
    if (!error && (!artifact || state.status !== 'GENERATING' || !state.leaseExpiresAt || state.leaseExpiresAt <= now || state.authorizedUntil <= now))
      return false;
    const changed = await db.report.updateMany({
      where: {
        id: row.id,
        userId: row.userId,
        version: row.version,
        attemptNumber: attempt.number,
        status: row.status
      },
      data: {
        status: error ? 'FAILED' : 'READY',
        version: { increment: 1 },
        updatedAt: now,
        errorCode: error,
        ...(artifact ? { ...artifact, generatedAt: now } : {})
      }
    });
    if (changed.count !== 1)
      return false;
    const receipt = await db.reportGenerationAttempt.updateMany({
      where: { id: state.id, status: state.status, leaseToken: state.leaseToken },
      data: { status: error ? 'FAILED' : 'READY', finishedAt: now, errorCode: error }
    });
    if (receipt.count !== 1)
      throw new Error('Report publication CAS failed');
    return true;
  }
  async fail(attempt: Attempt, now: Date, error: string): Promise<void> { await this.prisma.$transaction(db => this.finish(db, attempt, now, error)); }
}
