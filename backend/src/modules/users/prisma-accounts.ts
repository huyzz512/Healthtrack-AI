import { Inject, Injectable } from '@nestjs/common';
import type { Prisma } from '../../generated/prisma/client.js';
import { PrismaService } from '../../infrastructure/database/prisma.service.js';
import { AccountUnitOfWork } from './account.port.js';
import type { Accounts, Identity } from './account.port.js';

class PrismaAccounts implements Accounts {
  constructor(private readonly db: Prisma.TransactionClient) {}
  find(identity: Identity) {
    return this.db.user.findFirst({ where: identity, include: { credential: true } });
  }
  get(id: string) {
    return this.db.user.findUnique({ where: { id }, include: { credential: true } });
  }
  create(input: Identity & { fullName: string; passwordHash: string; status: 'PENDING_VERIFICATION' | 'ACTIVE' }) {
    const { passwordHash, ...identity } = input;
    return this.db.user.create({ data: { ...identity, credential: { create: { passwordHash } } }, include: { credential: true } });
  }
  async activate(id: string, channel: 'EMAIL' | 'SMS', now: Date) {
    await this.db.user.update({ where: { id }, data: { status: 'ACTIVE', ...(channel === 'EMAIL' ? { emailVerifiedAt: now } : { phoneVerifiedAt: now }) } });
  }
  async verifyContact(id: string, channel: 'EMAIL' | 'SMS', now: Date) {
    await this.db.user.update({ where: { id }, data: channel === 'EMAIL' ? { emailVerifiedAt: now } : { phoneVerifiedAt: now } });
  }
  async failures(userId: string, failedLoginCount: number, failedLoginWindowAt: Date | null, lockedUntil: Date | null) {
    await this.db.userCredential.update({ where: { userId }, data: { failedLoginCount, failedLoginWindowAt, lockedUntil } });
  }
  async password(userId: string, passwordHash: string, passwordChangedAt: Date) {
    await this.db.userCredential.update({ where: { userId }, data: { passwordHash, passwordChangedAt, failedLoginCount: 0, failedLoginWindowAt: null, lockedUntil: null } });
  }
  rename(id: string, fullName: string) {
    return this.db.user.update({ where: { id }, data: { fullName }, include: { credential: true } });
  }
  async softDelete(id: string, now: Date): Promise<string[]> {
    const [docs, reports] = await Promise.all([
      this.db.medicalDocument.findMany({ where: { userId: id }, select: { storageKey: true } }),
      this.db.report.findMany({ where: { userId: id, storageKey: { not: null } }, select: { storageKey: true } }),
    ]);
    await this.db.medicalDocument.updateMany({ where: { userId: id, deletedAt: null }, data: { deletedAt: now } });
    await this.db.user.update({ where: { id }, data: { status: 'DISABLED', deletedAt: now } });
    return [
      ...docs.map((d) => d.storageKey),
      ...reports.map((r) => r.storageKey).filter((k): k is string => Boolean(k)),
    ];
  }
  async exportPersonalData(id: string): Promise<Record<string, unknown>> {
    const limit = 500;
    const [healthProfile, bodyMetrics, vitalSigns, foodEntries, moodEntries, workouts, goals, reminders, waterIntakes, medicalDocuments] = await Promise.all([
      this.db.healthProfile.findUnique({ where: { userId: id }, include: { entries: { orderBy: { position: 'asc' } } } }),
      this.db.bodyMetric.findMany({ where: { userId: id, deletedAt: null }, orderBy: { measuredAt: 'desc' }, take: limit }),
      this.db.vitalSign.findMany({ where: { userId: id, deletedAt: null }, orderBy: { measuredAt: 'desc' }, take: limit }),
      this.db.foodEntry.findMany({ where: { userId: id, deletedAt: null }, orderBy: { consumedAt: 'desc' }, take: limit }),
      this.db.moodEntry.findMany({ where: { userId: id, deletedAt: null }, orderBy: { recordedAt: 'desc' }, take: limit }),
      this.db.workoutSession.findMany({ where: { userId: id, deletedAt: null }, orderBy: { startedAt: 'desc' }, take: limit }),
      this.db.activityGoal.findMany({ where: { userId: id }, orderBy: { createdAt: 'desc' }, take: 100 }),
      this.db.reminder.findMany({ where: { userId: id, deletedAt: null }, orderBy: { createdAt: 'desc' }, take: 100 }),
      this.db.waterIntakeLog.findMany({ where: { userId: id, deletedAt: null }, orderBy: { consumedAt: 'desc' }, take: limit }),
      this.db.medicalDocument.findMany({
        where: { userId: id, deletedAt: null },
        orderBy: { createdAt: 'desc' },
        take: limit,
        select: { id: true, title: true, type: true, documentDate: true, originalName: true, contentType: true, sizeBytes: true, createdAt: true },
      }),
    ]);
    return JSON.parse(
      JSON.stringify(
        {
          healthProfile,
          bodyMetrics,
          vitalSigns,
          foodEntries,
          moodEntries,
          workouts,
          goals,
          reminders,
          waterIntakes,
          medicalDocuments,
        },
        (_key, value: unknown) => (typeof value === 'bigint' ? Number(value) : value),
      ),
    ) as Record<string, unknown>;
  }
}

@Injectable()
export class PrismaAccountUnitOfWork extends AccountUnitOfWork {
  constructor(@Inject(PrismaService) private readonly prisma: PrismaService) { super(); }
  async readSection<T>(scope: object, work: () => Promise<T>): Promise<T> {
    const tx = scope as Prisma.TransactionClient;
    // Fixed name: authorized section reads are sequential, never nested/concurrent.
    await tx.$executeRawUnsafe('SAVEPOINT analytics_section');
    try { const value = await work(); await tx.$executeRawUnsafe('RELEASE SAVEPOINT analytics_section'); return value; }
    catch (error) { await tx.$executeRawUnsafe('ROLLBACK TO SAVEPOINT analytics_section'); await tx.$executeRawUnsafe('RELEASE SAVEPOINT analytics_section'); throw error; }
  }
  read<T>(work: (accounts: Accounts, scope: object) => Promise<T>): Promise<T> {
    return work(new PrismaAccounts(this.prisma), this.prisma);
  }
  run<T>(key: string, work: (accounts: Accounts, scope: object) => Promise<T>): Promise<T> {
    return this.prisma.$transaction(async (tx) => {
      // READ COMMITTED queries after this lock see the latest committed state.
      // Every auth mutation for one account uses the same server-derived key.
      await tx.$executeRaw`SELECT pg_advisory_xact_lock(hashtextextended(${key}, 0))`;
      return work(new PrismaAccounts(tx), tx);
    }, { isolationLevel: 'ReadCommitted', maxWait: 5_000, timeout: 15_000 });
  }
}
