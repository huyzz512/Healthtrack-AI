import { Inject, Injectable } from '@nestjs/common';
import { PrismaService } from '../../infrastructure/database/prisma.service.js';
import { Prisma } from '../../generated/prisma/client.js';
import type { AiTurn } from '../../generated/prisma/client.js';
import { AiRepository } from './ai.port.js';
import type { AiRecords, TurnRow } from './ai.port.js';
import { releaseUndispatched } from './ai.budget.js';
const json = (value: unknown) => value === null ? Prisma.DbNull : value as Prisma.InputJsonValue;
const turn = (row: AiTurn): TurnRow => ({ ...row, contextSelection: row.contextSelection as unknown as TurnRow['contextSelection'] });
@Injectable()
export class PrismaAiRepository extends AiRepository {
  constructor(
    @Inject(PrismaService)
    private readonly prisma: PrismaService) { super(); }
  in(scope: object): AiRecords {
    const db = scope as Prisma.TransactionClient;
    return {
      async lockProject() { await db.$executeRaw`SELECT pg_advisory_xact_lock(hashtextextended('ai-project-budget-v1',0))`; },
      consents: owner => db.userConsent.findMany({ where: { userId: owner }, orderBy: { type: 'asc' } }),
      consent: owner => db.userConsent.findUnique({ where: { userId_type: { userId: owner, type: 'AI_HEALTH_CONTEXT' } } }),
      async saveConsent(row) {
        const data = { ...row, allowedSections: json(row.allowedSections) };
        await db.userConsent.upsert({ where: { id: row.id }, create: data, update: data });
      },
      event: (owner, type, key) => db.aiConsentEvent.findUnique({ where: { userId_type_requestKey: { userId: owner, type, requestKey: key } } }),
      async addEvent(row) {
        await db.aiConsentEvent.create({ data: { ...row, allowedSections: json(row.allowedSections) } });
      },
      conversation: (owner, id) => db.aIConversation.findFirst({ where: { userId: owner, id } }),
      conversationKey: (owner, key) => db.aIConversation.findUnique({ where: { userId_creationKey: { userId: owner, creationKey: key } } }),
      async addConversation(row) { await db.aIConversation.create({ data: row }); },
      async changeConversation(row, expected) {
        return (await db.aIConversation.updateMany({ where: { id: row.id, userId: row.userId, version: expected, deletedAt: null }, data: row })).count === 1;
      },
      async conversations(owner, page, size) {
        const where = { userId: owner, deletedAt: null };
        const [rows, total] = await Promise.all([
          db.aIConversation.findMany({ where, orderBy: [{ updatedAt: 'desc' }, { id: 'desc' }], skip: (page - 1) * size, take: size }),
          db.aIConversation.count({ where })
        ]);
        return { rows, total };
      },
      async messages(owner, id, page, size) {
        const where = { conversationId: id, conversation: { userId: owner, deletedAt: null } };
        const [rows, total] = await Promise.all([
          db.aIMessage.findMany({ where, orderBy: [{ createdAt: 'asc' }, { id: 'asc' }], skip: (page - 1) * size, take: size }),
          db.aIMessage.count({ where })
        ]);
        return { rows, total };
      },
      turnMessages: (owner, id) => db.aIMessage.findMany({ where: { userId: owner, turnId: id }, orderBy: [{ role: 'asc' }, { id: 'asc' }] }),
      async addMessages(rows) { await db.aIMessage.createMany({ data: rows }); },
      async turn(owner, id) {
        const row = await db.aiTurn.findFirst({ where: { userId: owner, id } });
        return row ? turn(row) : null;
      },
      async turnKey(owner, key) {
        const row = await db.aiTurn.findUnique({ where: { userId_requestKey: { userId: owner, requestKey: key } } });
        return row ? turn(row) : null;
      },
      async addTurn(row) { await db.aiTurn.create({ data: { ...row, contextSelection: json(row.contextSelection) } }); },
      async changeTurn(row, expected) {
        return (await db.aiTurn.updateMany({
          where: { id: row.id, userId: row.userId, version: expected, generationNonce: row.generationNonce },
          data: { ...row, contextSelection: json(row.contextSelection) }
        })).count === 1;
      },
      async recent(owner, conversation) {
        return (await db.aiTurn.findMany({
          where: { userId: owner, conversationId: conversation, status: 'SUCCEEDED', saveHistory: true },
          orderBy: [{ conversationVersion: 'desc' }, { id: 'desc' }],
          take: 3
        })).map(turn);
      },
      active: (owner, now) => db.aiTurn.count({
        where: {
          ...(owner ? { userId: owner } : {}),
          status: { in: ['REQUESTED', 'GENERATING'] },
          expiresAt: { gt: now }
        }
      }),
      async stale(now) {
        return (await db.aiTurn.findMany({
          where: { status: { in: ['REQUESTED', 'GENERATING'] }, expiresAt: { lte: now } },
          orderBy: { expiresAt: 'asc' },
          take: 100
        })).map(turn);
      },
      async liveConversationTurns(owner, id) {
        return (await db.aiTurn.findMany({
          where: {
            userId: owner,
            ...(id === null ? {} : { conversationId: id }),
            status: { in: ['REQUESTED', 'GENERATING'] }
          }
        })).map(turn);
      },
      async retryChild(owner, id) {
        const row = await db.aiTurn.findFirst({ where: { userId: owner, retryOfTurnId: id } });
        return row ? turn(row) : null;
      },
      usage: id => db.aiUsageWindow.findUnique({ where: { id } }),
      async saveUsage(row) { await db.aiUsageWindow.upsert({ where: { id: row.id }, create: row, update: row }); },
    };
  }
  async fail(id: string, owner: string, nonce: string, now: Date, code: string) {
    await this.prisma.$transaction(async (db) => {
      const records = this.in(db);
      await records.lockProject();
      const row = await records.turn(owner, id);
      if (!row || row.generationNonce !== nonce || !['REQUESTED', 'GENERATING'].includes(row.status))
        return;
      const version = row.version;
      await releaseUndispatched(records, row, now);
      row.status = code === 'AI_TURN_CANCELLED' ? 'CANCELLED' : 'FAILED';
      row.errorCode = code;
      row.completedAt = now;
      row.version++;
      await records.changeTurn(row, version);
    });
  }
  async maintenance(now: Date) {
    const rows = await this.prisma.$transaction(async (db) => { const records = this.in(db); await records.lockProject(); return records.stale(now); });
    for (const row of rows)
      await this.fail(row.id, row.userId, row.generationNonce, now, row.authorizedUntil <= now ? 'AI_AUTHORIZATION_EXPIRED' : 'AI_PROVIDER_TIMEOUT');
  }
}
