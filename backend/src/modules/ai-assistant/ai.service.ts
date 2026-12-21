import { Inject, Injectable, HttpException } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { randomUUID } from 'node:crypto';
import { AuthApplicationService } from '../auth/auth.service.js';
import type { Principal } from '../auth/auth.crypto.js';
import { PageResult } from '../../common/http/private-resource.js';
import { database, invalid, member } from '../../common/validation/health-input.js';
import { SECTIONS } from '../analytics/analytics.input.js';
import type { AnalyticsQuery } from '../analytics/analytics.input.js';
import { AI_PROVIDER } from '../../infrastructure/providers/provider.tokens.js';
import type { AIProvider } from '../../infrastructure/providers/ai/ai-provider.js';
import { AiRepository, AiClock } from './ai.port.js';
import type { AiRecords, ConversationRow, ConsentRow, TurnRow, MessageRow } from './ai.port.js';
import { AiCrypto, canonical } from './ai.crypto.js';
import { AiContext } from './ai.context.js';
import { MODES, PURPOSES, MODEL, DISCLAIMER, fail, answerText } from './ai.policy.js';
import { object, uuid, integer, pagination, selection, providerPolicy, turnInput, turnDigestInput } from './ai.input.js';
import { insightInput, validateInsightNumbers } from './ai.insights.js';
import { MEAL_PHOTO_POLICY, MEAL_PHOTO_DISCLOSURE, mealDraft } from './ai.meal-photo.js';
import { quota, reserve, releaseUndispatched, settle } from './ai.budget.js';
const missing = (): never => fail(404, 'RESOURCE_NOT_FOUND');
const aad = (message: MessageRow) => ({
  owner: message.userId,
  conversation: message.conversationId,
  message: message.id,
  role: message.role,
  version: 1
});
@Injectable()
export class AiApplicationService {
  private readonly controllers = new Map<string, AbortController>();
  onModuleDestroy() {
    for (const controller of this.controllers.values())
      controller.abort();
  }
  constructor(
    @Inject(AuthApplicationService)
    private readonly auth: AuthApplicationService,
    @Inject(AiRepository)
    private readonly repository: AiRepository,
    @Inject(AiClock)
    private readonly clock: AiClock,
    @Inject(AiCrypto)
    private readonly crypto: AiCrypto,
    @Inject(AiContext)
    private readonly context: AiContext,
    @Inject(ConfigService)
    private readonly config: ConfigService,
    @Inject(AI_PROVIDER)
    private readonly provider: AIProvider) { }
  private run<T>(principal: Principal, work: (records: AiRecords, scope: object) => Promise<T>) {
    return database(() => this.auth.runReportAuthorized(this.auth.reportGrant(principal), scope => work(this.repository.in(scope), scope)));
  }
  private configured() {
    return this.config.get('AI_PROVIDER') === 'openai' && this.config.get('AI_REAL_ENABLED') === true && !!this.config.get<string>('OPENAI_API_KEY')?.trim() && Buffer.byteLength(this.config.get<string>('AI_IDEMPOTENCY_SECRET') ?? '') >= 32;
  }
  options(principal: Principal) {
    return this.run(principal, async () => ({
      modes: MODES,
      capabilities: {
        realProviderConfigured: this.configured(),
        provider: this.config.get('AI_PROVIDER') ?? 'mock',
        model: this.config.get('AI_PROVIDER') === 'openai' ? MODEL : 'foundation-mock',
        temporary: true,
        savedHistory: true,
        mealPhotos: true,
        insights: true,
        medicalDocuments: false,
        reportSummary: false,
        streaming: false
      },
      limits: {
        requestsPerMinute: 6,
        requestsPerDay: 30,
        activePerAccount: 1,
        activePerProject: 2,
        maxDays: 31,
        maxGoals: 5,
        maxPromptCharacters: 4000,
        maxHistoryPairs: 3,
        maxProviderBytes: 49152,
        maxAnswerCharacters: 8000,
        deadlineSeconds: 30
      },
      mealPhotos: {
        policyVersion: MEAL_PHOTO_POLICY,
        description: MEAL_PHOTO_DISCLOSURE,
        maxImageBytes: 65536,
        maxImageDimension: 512
      },
      policies: {
        provider: {
          version: this.crypto.providerPolicy,
          provider: 'OpenAI',
          model: MODEL,
          endpoint: 'https://api.openai.com/v1/responses',
          description: 'Câu hỏi và dữ liệu bạn chọn được gửi tới OpenAI; store=false không đồng nghĩa không lưu giữ. Theo chính sách mặc định, abuse monitoring có thể giữ dữ liệu tối đa 30 ngày; cache có quy tắc riêng.',
          reference: 'https://developers.openai.com/api/docs/guides/your-data'
        },
        context: {
          version: this.crypto.contextPolicy,
          description: 'Chỉ dùng nhóm, nguồn và khoảng ngày bạn chọn. Không tự gửi hồ sơ y tế, contact, ghi chú hoặc toàn bộ lịch sử.'
        },
        history: {
          version: this.crypto.historyPolicy,
          description: 'Mặc định không lưu nội dung trên Backend. Lưu lịch sử là lựa chọn riêng; xóa khỏi lịch sử là đánh dấu xóa, không hứa xóa ngay bản sao lưu hoặc dữ liệu nhà cung cấp.'
        }
      }
    }));
  }
  private consentView(type: ConsentRow['type'], row: ConsentRow | null) {
    const scope = row?.contractVersion === 1 && Array.isArray(row.allowedSections) ? row.allowedSections as string[] : [];
    const reason = !row ? 'NOT_GRANTED' : row.contractVersion !== 1 ? 'LEGACY_INCOMPLETE' : row.status === 'REVOKED' ? 'REVOKED' : row.version !== this.crypto.contextPolicy || row.providerPolicyVersion !== this.crypto.providerPolicy ? 'POLICY_CHANGED' : null;
    return {
      type,
      status: row?.status ?? null,
      revision: row?.contractVersion === 1 ? row.revision : 0,
      policyVersion: row?.version ?? null,
      providerPolicyVersion: row?.providerPolicyVersion ?? null,
      allowedSections: scope,
      effective: type === 'AI_HEALTH_CONTEXT' && reason === null && scope.length > 0,
      reason,
      grantedAt: row?.grantedAt?.toISOString() ?? null,
      revokedAt: row?.revokedAt?.toISOString() ?? null
    };
  }
  consents(principal: Principal) {
    return this.run(principal, async (records) => {
      const rows = await records.consents(principal.userId);
      return PURPOSES.map(type => this.consentView(type, rows.find(row => row.type === type) ?? null));
    });
  }
  async changeConsent(principal: Principal, rawType: unknown, input: unknown, rawKey: unknown) {
    const type = member(rawType, PURPOSES), raw = object(input, ['status', 'expectedRevision', 'policyVersion', 'providerPolicyVersion', 'allowedSections']), status = member(raw.status, ['GRANTED', 'REVOKED'] as const), expected = integer(raw.expectedRevision, 0, 2147483646), key = uuid(rawKey);
    let sections: string[] = [];
    if (status === 'GRANTED') {
      if (type !== 'AI_HEALTH_CONTEXT')
        return fail(422, 'AI_FEATURE_UNAVAILABLE');
      providerPolicy(raw.providerPolicyVersion, this.crypto.providerPolicy);
      providerPolicy(raw.policyVersion, this.crypto.contextPolicy);
      if (!Array.isArray(raw.allowedSections) || !raw.allowedSections.length || raw.allowedSections.length > 7)
        return invalid();
      sections = raw.allowedSections.map(value => member(value, SECTIONS));
      if (new Set(sections).size !== sections.length)
        return invalid();
      sections = SECTIONS.filter(s => sections.includes(s));
    }
    else
      object(input, ['status', 'expectedRevision']);
    const hash = this.crypto.hmac({ type, status, expected, sections, policy: raw.policyVersion, provider: raw.providerPolicyVersion });
    let changed = false;
    const result = await this.run(principal, async (records) => {
      await records.lockProject();
      const previous = (await records.consents(principal.userId)).find(row => row.type === type) ?? null, receipt = await records.event(principal.userId, type, key);
      if (receipt) {
        if (receipt.requestDigest !== hash)
          return fail(409, 'IDEMPOTENCY_CONFLICT');
        return this.consentView(type, previous);
      }
      if ((previous?.contractVersion === 1 ? previous.revision : 0) !== expected)
        return fail(409, 'RESOURCE_VERSION_CONFLICT');
      const now = this.clock.now(), row: ConsentRow = {
        id: previous?.id ?? randomUUID(),
        userId: principal.userId,
        type,
        status,
        version: this.crypto.contextPolicy,
        providerPolicyVersion: this.crypto.providerPolicy,
        allowedSections: sections,
        contractVersion: 1,
        revision: expected + 1,
        grantedAt: status === 'GRANTED' ? now : previous?.grantedAt ?? null,
        revokedAt: status === 'REVOKED' ? now : null,
        createdAt: previous?.createdAt ?? now,
        updatedAt: now
      };
      await records.saveConsent(row);
      await records.addEvent({
        id: randomUUID(),
        userId: principal.userId,
        consentId: row.id,
        revision: row.revision,
        type,
        status,
        policyVersion: row.version,
        providerPolicyVersion: row.providerPolicyVersion,
        allowedSections: sections,
        requestKey: key,
        requestDigest: hash,
        createdAt: now
      });
      changed = true;
      if (type === 'AI_HEALTH_CONTEXT')
        for (const turn of await records.liveConversationTurns(principal.userId, null)) {
          if (turn.mode === 'GENERAL')
            continue;
          const old = turn.version;
          await releaseUndispatched(records, turn, now);
          turn.status = 'CANCELLED';
          turn.errorCode = 'AI_CONSENT_CHANGED';
          turn.completedAt = now;
          turn.version++;
          await records.changeTurn(turn, old);
        }
      return this.consentView(type, row);
    });
    if (changed && type === 'AI_HEALTH_CONTEXT')
      for (const [owner, controller] of this.controllers)
        if (owner.startsWith(principal.userId + ':') && !owner.includes(':GENERAL:'))
          controller.abort();
    return result;
  }
  private async consent(records: AiRecords, owner: string, q: AnalyticsQuery) {
    const row = await records.consent(owner);
    if (!row || !this.consentView('AI_HEALTH_CONTEXT', row).effective || q.sections.some(s => !(row.allowedSections as string[]).includes(s)))
      return fail(403, 'AI_CONSENT_REQUIRED');
    return row;
  }
  private async ownedConversation(records: AiRecords, owner: string, id: string) {
    const row = await records.conversation(owner, id);
    if (!row || row.deletedAt)
      return missing();
    return row;
  }
  private conversationView(row: ConversationRow) {
    const managed = row.contractVersion === 1;
    return {
      id: row.id,
      title: row.title,
      mode: managed ? row.mode : null,
      version: row.version,
      dataState: managed ? 'VALID' : 'LEGACY_INCOMPLETE',
      saveHistory: managed ? true : null,
      historyPolicyVersion: row.historyPolicyVersion,
      providerPolicyVersion: row.providerPolicyVersion,
      createdAt: row.createdAt.toISOString(),
      updatedAt: row.updatedAt.toISOString()
    };
  }
  preview(principal: Principal, input: unknown) {
    const raw = object(input, ['mode', 'context', 'providerPolicyVersion', 'insight']), mode = member(raw.mode, MODES);
    if (mode === 'GENERAL')
      return fail(422, 'AI_FEATURE_UNAVAILABLE');
    providerPolicy(raw.providerPolicyVersion, this.crypto.providerPolicy);
    const query = selection(raw.context), insight = insightInput(raw.insight);
    return this.run(principal, async (records, scope) => {
      const consent = await this.consent(records, principal.userId, query), data = await this.context.prepare(principal, scope, query, insight), expiresAt = new Date(this.clock.now().getTime() + 300000), previewToken = this.crypto.pack({
        owner: principal.userId,
        mode,
        selection: this.crypto.hmac(query),
        insight: insight ? this.crypto.hmac(insight) : null,
        revision: consent.revision,
        consent: consent.id,
        policy: this.crypto.providerPolicy,
        facts: data.factDigest,
        expires: expiresAt.getTime()
      });
      return {
        mode,
        context: query,
        ...(insight ? { insight } : {}),
        asOf: data.asOf,
        coverage: data.coverage,
        facts: data.facts,
        previewToken,
        expiresAt: expiresAt.toISOString()
      };
    });
  }
  createConversation(principal: Principal, input: unknown, rawKey: unknown) {
    const raw = object(input, ['mode', 'saveHistory', 'historyPolicyVersion', 'providerPolicyVersion']), mode = member(raw.mode, MODES);
    if (raw.saveHistory !== true)
      return invalid();
    providerPolicy(raw.providerPolicyVersion, this.crypto.providerPolicy);
    providerPolicy(raw.historyPolicyVersion, this.crypto.historyPolicy);
    this.crypto.historyReady();
    const key = uuid(rawKey), hash = this.crypto.hmac(raw);
    return this.run(principal, async (records) => {
      const old = await records.conversationKey(principal.userId, key);
      if (old) {
        if (old.creationDigest !== hash)
          return fail(409, 'IDEMPOTENCY_CONFLICT');
        if (old.deletedAt)
          return missing();
        return this.conversationView(old);
      }
      const now = this.clock.now(), row: ConversationRow = {
        id: randomUUID(),
        userId: principal.userId,
        title: 'Cuộc hội thoại AI',
        createdAt: now,
        updatedAt: now,
        deletedAt: null,
        contractVersion: 1,
        version: 1,
        mode,
        historyPolicyVersion: this.crypto.historyPolicy,
        historyGrantedAt: now,
        providerPolicyVersion: this.crypto.providerPolicy,
        creationKey: key,
        creationDigest: hash,
        deletionKey: null,
        deletionDigest: null
      };
      await records.addConversation(row);
      return this.conversationView(row);
    });
  }
  conversations(principal: Principal, input: unknown) {
    const raw = object(input, ['page', 'pageSize']), page = pagination(raw);
    return this.run(principal, async (records) => {
      const data = await records.conversations(principal.userId, page.page, page.pageSize);
      return new PageResult(data.rows.map(row => this.conversationView(row)), { ...page, total: data.total });
    });
  }
  conversation(principal: Principal, rawId: unknown) {
    const id = uuid(rawId);
    return this.run(principal, async (records) => this.conversationView(await this.ownedConversation(records, principal.userId, id)));
  }
  private plaintext(row: MessageRow) {
    return row.contentFormat === 'AES_256_GCM_V1' ? this.crypto.open(row.content, row.contentKeyId, aad(row)) : row.content;
  }
  messages(principal: Principal, rawId: unknown, input: unknown) {
    const id = uuid(rawId), raw = object(input, ['page', 'pageSize']), page = pagination(raw);
    return this.run(principal, async (records) => {
      await this.ownedConversation(records, principal.userId, id);
      const data = await records.messages(principal.userId, id, page.page, page.pageSize), rows = [];
      for (const row of data.rows) {
        const turn = row.turnId ? await records.turn(principal.userId, row.turnId) : null;
        rows.push({
          id: row.id,
          conversationId: row.conversationId,
          turnId: row.turnId,
          role: row.role,
          content: this.plaintext(row),
          createdAt: row.createdAt.toISOString(),
          dataState: row.contentFormat ? 'VALID' : 'LEGACY_INCOMPLETE',
          isAiGenerated: row.contentFormat ? row.role === 'ASSISTANT' : null,
          isMock: turn ? turn.provider === 'mock' : null,
          provider: turn?.provider ?? null,
          model: turn?.model ?? null,
          contextCategories: row.contextCategories
        });
      }
      return new PageResult(rows, { ...page, total: data.total });
    });
  }
  async deleteConversation(principal: Principal, rawId: unknown, input: unknown, rawKey: unknown) {
    const id = uuid(rawId), raw = object(input, ['expectedVersion']), expected = integer(raw.expectedVersion, 1, 2147483646), key = uuid(rawKey), hash = this.crypto.hmac({ id, expected });
    await this.run(principal, async (records) => {
      await records.lockProject();
      const row = await records.conversation(principal.userId, id);
      if (!row)
        return missing();
      if (row.deletedAt) {
        if (row.deletionKey === key && row.deletionDigest === hash)
          return;
        if (row.deletionKey === key)
          return fail(409, 'IDEMPOTENCY_CONFLICT');
        return missing();
      }
      if (row.version !== expected)
        return fail(409, 'RESOURCE_VERSION_CONFLICT');
      const now = this.clock.now();
      row.deletedAt = now;
      row.updatedAt = now;
      row.version++;
      row.deletionKey = key;
      row.deletionDigest = hash;
      if (!await records.changeConversation(row, expected))
        return fail(409, 'RESOURCE_VERSION_CONFLICT');
      for (const turn of await records.liveConversationTurns(principal.userId, id)) {
        const old = turn.version;
        await releaseUndispatched(records, turn, now);
        turn.status = 'CANCELLED';
        turn.errorCode = 'AI_TURN_CANCELLED';
        turn.completedAt = now;
        turn.version++;
        await records.changeTurn(turn, old);
      }
    });
    for (const [owner, controller] of this.controllers)
      if (owner.startsWith(principal.userId + ':' + id + ':'))
        controller.abort();
  }
  private turnView(row: TurnRow, answer: string | null = null) {
    return {
      turnId: row.id,
      conversationId: row.conversationId,
      mode: row.mode,
      status: row.status,
      version: row.version,
      answer,
      isAiGenerated: true,
      isMock: row.provider === 'mock',
      provider: row.provider,
      model: row.model,
      disclaimer: DISCLAIMER,
      contextAsOf: row.contextAsOf?.toISOString() ?? null,
      contextSummary: row.contextSelection ? {
        sections: row.contextSelection.sections,
        startDate: row.contextSelection.startDate,
        endDate: row.contextSelection.endDate,
        timezone: row.contextSelection.timezone
      } : null,
      usage: row.inputTokens === null || row.outputTokens === null ? null : { inputTokens: row.inputTokens, outputTokens: row.outputTokens },
      errorCode: row.errorCode,
      createdAt: row.createdAt.toISOString(),
      completedAt: row.completedAt?.toISOString() ?? null
    };
  }
  private async savedAnswer(records: AiRecords, row: TurnRow) {
    if (!row.saveHistory || row.status !== 'SUCCEEDED')
      return null;
    const messages = await records.turnMessages(row.userId, row.id), answer = messages.find(m => m.role === 'ASSISTANT');
    if (!answer)
      return fail(503, 'AI_HISTORY_UNAVAILABLE');
    return this.plaintext(answer);
  }
  getTurn(principal: Principal, rawId: unknown) {
    const id = uuid(rawId);
    return this.run(principal, async (records) => {
      const row = await records.turn(principal.userId, id) ?? missing();
      if (row.conversationId)
        await this.ownedConversation(records, principal.userId, row.conversationId);
      return this.turnView(row, await this.savedAnswer(records, row));
    });
  }
  private async verifyTurn(records: AiRecords, principal: Principal, job: TurnRow) {
    const row = await records.turn(principal.userId, job.id) ?? missing();
    if (!['REQUESTED', 'GENERATING'].includes(row.status) || row.generationNonce !== job.generationNonce || row.expiresAt <= this.clock.now())
      return fail(409, 'AI_TURN_FAILED');
    if (row.providerPolicyVersion !== this.crypto.providerPolicy)
      return fail(409, 'AI_CONSENT_CHANGED');
    if (row.contextSelection) {
      const consent = await this.consent(records, principal.userId, row.contextSelection);
      if (consent.id !== row.consentId || consent.revision !== row.consentRevision)
        return fail(409, 'AI_CONSENT_CHANGED');
    }
    if (row.conversationId) {
      const conversation = await this.ownedConversation(records, principal.userId, row.conversationId);
      if (conversation.version !== row.conversationVersion || conversation.historyPolicyVersion !== this.crypto.historyPolicy)
        return fail(409, 'AI_CONTEXT_CHANGED');
    }
    return row;
  }
  async send(principal: Principal, input: unknown, rawKey: unknown) {
    const request = turnInput(input), key = uuid(rawKey), hash = this.crypto.hmac(turnDigestInput(request)), expandedHash = this.crypto.hmac(request), grant = this.auth.reportGrant(principal);
    await this.run(principal, async (records) => { await records.lockProject(); await quota(records, principal.userId, this.clock.now()); });
    const accepted = await this.run(principal, async (records, scope) => {
      await records.lockProject();
      const replay = await records.turnKey(principal.userId, key);
      if (replay) {
        if (replay.requestDigest !== hash && replay.requestDigest !== expandedHash)
          return fail(409, 'IDEMPOTENCY_CONFLICT');
        if (replay.conversationId)
          await this.ownedConversation(records, principal.userId, replay.conversationId);
        if (['REQUESTED', 'GENERATING'].includes(replay.status))
          throw new HttpException({ code: 'AI_REQUEST_IN_PROGRESS', details: { turnId: replay.id, retryAfterSeconds: 1 } }, 409);
        if (replay.status !== 'SUCCEEDED')
          throw new HttpException({ code: 'AI_TURN_FAILED', details: { turnId: replay.id, errorCode: replay.errorCode } }, 409);
        if (!replay.saveHistory)
          throw new HttpException({ code: 'AI_EPHEMERAL_RESULT_UNAVAILABLE', details: { turnId: replay.id } }, 409);
        return { replay: this.turnView(replay, await this.savedAnswer(records, replay)) };
      }
      providerPolicy(request.providerPolicyVersion, this.crypto.providerPolicy);
      const real = this.config.get('AI_PROVIDER') === 'openai';
      if (real && !this.configured())
        return fail(503, 'AI_PROVIDER_UNAVAILABLE');
      let conversation: ConversationRow | null = null;
      if (request.conversationId) {
        conversation = await this.ownedConversation(records, principal.userId, request.conversationId);
        if (conversation.contractVersion !== 1)
          return fail(422, 'AI_FEATURE_UNAVAILABLE');
        if (conversation.mode !== request.mode || conversation.version !== request.expectedConversationVersion || conversation.version >= 2147483646)
          return fail(409, 'RESOURCE_VERSION_CONFLICT');
        if (conversation.historyPolicyVersion !== this.crypto.historyPolicy || conversation.providerPolicyVersion !== this.crypto.providerPolicy)
          return fail(409, 'AI_CONSENT_CHANGED');
        this.crypto.historyReady();
      }
      let consent: ConsentRow | null = null, prepared: Awaited<ReturnType<AiContext['prepare']>> | null = null;
      if (request.context) {
        consent = await this.consent(records, principal.userId, request.context);
        prepared = await this.context.prepare(principal, scope, request.context, request.insight);
        const token = this.crypto.unpack(request.previewToken);
        if ((token.insight ?? null) !== (request.insight ? this.crypto.hmac(request.insight) : null) || token.owner !== principal.userId || token.mode !== request.mode || token.selection !== this.crypto.hmac(request.context) || token.revision !== consent.revision || token.consent !== consent.id || token.policy !== this.crypto.providerPolicy || token.facts !== prepared.factDigest || typeof token.expires !== 'number' || token.expires <= this.clock.now().getTime())
          return fail(409, 'AI_CONTEXT_CHANGED');
      }
      const messages: {
        role: 'user' | 'assistant';
        content: string;
      }[] = [];
      if (request.includeHistory && conversation) {
        for (const previous of (await records.recent(principal.userId, conversation.id)).reverse()) {
          if (previous.mode !== request.mode || previous.providerPolicyVersion !== this.crypto.providerPolicy || previous.factDigest !== (prepared?.factDigest ?? null) || previous.consentRevision !== (consent?.revision ?? null) || previous.consentId !== (consent?.id ?? null))
            return fail(409, 'AI_CONTEXT_CHANGED');
          const stored = await records.turnMessages(principal.userId, previous.id);
          if (stored.length !== 2)
            return fail(503, 'AI_HISTORY_UNAVAILABLE');
          for (const role of ['USER', 'ASSISTANT'] as const) {
            const message = stored.find(m => m.role === role);
            if (!message)
              return fail(503, 'AI_HISTORY_UNAVAILABLE');
            messages.push({ role: role === 'USER' ? 'user' : 'assistant', content: this.plaintext(message) });
          }
        }
      }
      if (Buffer.byteLength(JSON.stringify({ question: request.prompt, messages, facts: prepared?.facts ?? null })) > 44 * 1024)
        return fail(422, 'AI_CONTEXT_TOO_LARGE');
      let retryNumber = 1;
      if (request.retryOfTurnId) {
        const previous = await records.turn(principal.userId, request.retryOfTurnId) ?? missing();
        if (await records.retryChild(principal.userId, previous.id) || !['FAILED', 'CANCELLED'].includes(previous.status) || previous.retryNumber >= 3 || previous.promptDigest !== this.crypto.hmac(request.prompt) || previous.mode !== request.mode || previous.conversationId !== request.conversationId || canonical(previous.contextSelection) !== canonical(request.context))
          return fail(409, 'RESOURCE_VERSION_CONFLICT');
        retryNumber = previous.retryNumber + 1;
      }
      const now = this.clock.now(), reserved = real ? 250000n : 0n;
      await reserve(records, principal.userId, now, reserved, BigInt(Math.floor((this.config.get<number>('AI_PROJECT_DAY_BUDGET_USD') ?? 1) * 1000000)), BigInt(Math.floor((this.config.get<number>('AI_PROJECT_MONTH_BUDGET_USD') ?? 10) * 1000000)));
      if (conversation) {
        const old = conversation.version;
        conversation.version++;
        conversation.updatedAt = now;
        if (!await records.changeConversation(conversation, old))
          return fail(409, 'RESOURCE_VERSION_CONFLICT');
      }
      const row: TurnRow = {
        id: randomUUID(),
        userId: principal.userId,
        conversationId: request.conversationId,
        retryOfTurnId: request.retryOfTurnId,
        retryNumber,
        contractVersion: 1,
        version: 1,
        requestKey: key,
        requestDigest: hash,
        promptDigest: this.crypto.hmac(request.prompt),
        digestKeyId: 'hmac-v1',
        mode: request.mode,
        saveHistory: request.saveHistory,
        includeHistory: request.includeHistory,
        contextSelection: request.context,
        factDigest: prepared?.factDigest ?? null,
        contextAsOf: prepared ? new Date(prepared.asOf) : null,
        consentId: consent?.id ?? null,
        consentRevision: consent?.revision ?? null,
        providerPolicyVersion: this.crypto.providerPolicy,
        historyPolicyVersion: conversation?.historyPolicyVersion ?? null,
        status: 'REQUESTED',
        generationNonce: randomUUID(),
        conversationVersion: conversation?.version ?? null,
        requestedFamilyId: grant.familyId,
        authorizedUntil: new Date(grant.accessExpiresAt),
        expiresAt: new Date(Math.min(now.getTime() + 30000, grant.accessExpiresAt)),
        createdAt: now,
        startedAt: null,
        completedAt: null,
        dispatchedAt: null,
        errorCode: null,
        provider: real ? 'openai' : 'mock',
        model: real ? MODEL : 'foundation-mock',
        rateVersion: 'openai-terra-standard-v1',
        inputTokens: null,
        outputTokens: null,
        reservedMicroUsd: reserved,
        settledMicroUsd: 0n,
        usageCertain: false,
        dayWindow: now.toISOString().slice(0, 10),
        monthWindow: now.toISOString().slice(0, 7)
      };
      await records.addTurn(row);
      return { job: row, messages, prepared };
    });
    if ('replay' in accepted)
      return accepted.replay;
    const job = accepted.job, controller = new AbortController(), signal = AbortSignal.any([
      controller.signal,
      AbortSignal.timeout(Math.max(1, job.expiresAt.getTime() - this.clock.now().getTime()))
    ]), controllerKey = principal.userId + ':' + (job.conversationId ?? 'temporary') + ':' + job.mode + ':' + job.id;
    this.controllers.set(controllerKey, controller);
    try {
      const completion = {
        prompt: request.prompt,
        mode: request.mode,
        ...(request.mealPhoto ? { mealPhoto: request.mealPhoto } : {}),
        messages: accepted.messages,
        signal,
        ...(accepted.prepared ? {
          minimizedContext: { ...accepted.prepared.facts, asOf: accepted.prepared.asOf },
          consentReference: `${job.consentId}:${job.consentRevision}`
        } : {})
      };
      this.provider.validate?.(completion);
      await this.run(principal, async (records) => {
        await records.lockProject();
        const row = await this.verifyTurn(records, principal, job), old = row.version;
        row.status = 'GENERATING';
        row.startedAt = this.clock.now();
        row.dispatchedAt = this.clock.now();
        row.version++;
        if (!await records.changeTurn(row, old))
          return fail(409, 'AI_TURN_FAILED');
      });
      const result = await this.provider.complete(completion);
      const answer = answerText(result.content);
      if (request.mealPhoto)
        mealDraft(answer);
      if (request.insight && accepted.prepared)
        validateInsightNumbers(answer, { ...accepted.prepared.facts, asOf: accepted.prepared.asOf });
      if (signal.aborted)
        return fail(504, 'AI_PROVIDER_TIMEOUT');
      if (result.provider !== job.provider)
        return fail(503, 'AI_PROVIDER_UNAVAILABLE');
      return await this.run(principal, async (records) => {
        await records.lockProject();
        const row = await this.verifyTurn(records, principal, job), old = row.version, now = this.clock.now();
        if (row.saveHistory && row.conversationId) {
          const messages: MessageRow[] = [];
          for (const role of ['USER', 'ASSISTANT'] as const) {
            const ordinal = row.conversationVersion! * 2 + (role === 'ASSISTANT' ? 1 : 0), id = ordinal.toString(16).padStart(8, '0') + randomUUID().slice(8), message: MessageRow = {
              id,
              userId: row.userId,
              conversationId: row.conversationId,
              turnId: row.id,
              role,
              content: '',
              contextCategories: row.contextSelection?.sections ?? [],
              providerMessageId: null,
              createdAt: now,
              contentFormat: 'AES_256_GCM_V1',
              contentKeyId: this.crypto.keyId
            };
            message.content = this.crypto.seal(role === 'USER' ? request.prompt : answer, aad(message));
            messages.push(message);
          }
          await records.addMessages(messages);
          const conversation = await this.ownedConversation(records, row.userId, row.conversationId);
          const oldVersion = conversation.version;
          conversation.version++;
          conversation.updatedAt = now;
          if (!await records.changeConversation(conversation, oldVersion))
            return fail(409, 'AI_TURN_FAILED');
        }
        row.status = 'SUCCEEDED';
        row.version++;
        row.completedAt = now;
        row.model = result.model;
        row.inputTokens = result.usage?.inputTokens ?? null;
        row.outputTokens = result.usage?.outputTokens ?? null;
        await settle(
          records,
          row,
          result.usage,
          now,
          this.config.get<number>('AI_INPUT_USD_PER_1M') ?? 2.0,
          this.config.get<number>('AI_OUTPUT_USD_PER_1M') ?? 8.0,
        );
        if (!await records.changeTurn(row, old))
          return fail(409, 'AI_TURN_FAILED');
        return this.turnView(row, answer);
      });
    }
    catch (error) {
      let code = 'AI_PROVIDER_UNAVAILABLE';
      if (error instanceof HttpException) {
        const response = error.getResponse() as {
          code?: string;
        };
        code = response.code ?? code;
        if ([401, 403].includes(error.getStatus()))
          code = 'AI_AUTHORIZATION_EXPIRED';
      }
      await this.repository.fail(job.id, job.userId, job.generationNonce, this.clock.now(), code);
      if (error instanceof HttpException)
        throw error;
      return fail(503, code);
    }
    finally {
      this.controllers.delete(controllerKey);
    }
  }
}
