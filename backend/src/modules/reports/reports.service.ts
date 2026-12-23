import { createHash, randomUUID } from 'node:crypto';
import { HttpException, Inject, Injectable, Optional } from '@nestjs/common';
import { AuthApplicationService } from '../auth/auth.service.js';
import type { Principal } from '../auth/auth.crypto.js';
import { AnalyticsApplicationService } from '../analytics/analytics.service.js';
import { HealthProfileApplicationService } from '../health-profile/health-profile.service.js';
import { queryInput, windows } from '../analytics/analytics.input.js';
import { goalCompletion } from '../analytics/analytics.math.js';
import { digest, integer, pagination } from '../activity/activity.input.js';
import { PageResult } from '../../common/http/private-resource.js';
import { database, object, resourceError, uuid, member } from '../../common/validation/health-input.js';
import { FILE_STORAGE, PDF_RENDERER } from '../../infrastructure/providers/provider.tokens.js';
import type { FileStorage } from '../../infrastructure/providers/storage/file-storage.js';
import type { PdfRenderer } from '../../infrastructure/providers/pdf/pdf-renderer.js';
import { ReportsClock, ReportsRepository } from './reports.port.js';
import type { ReportRow, Attempt, Status } from './reports.port.js';
const missing = (): never => { throw resourceError(404, 'RESOURCE_NOT_FOUND'); };
const error = (code: string): never => { throw resourceError(422, code); };
export function reportView(row: ReportRow) {
  const managed = row.contractVersion === 1, ready = managed && row.status === 'READY';
  return {
    id: row.id,
    status: row.status,
    version: row.version,
    dataState: managed ? 'VALID' : 'LEGACY_INCOMPLETE',
    query: managed && row.request ? queryInput(row.request, true) : null,
    includeAiSummary: false,
    aiSummaryIncluded: row.aiSummaryIncluded,
    createdAt: row.createdAt.toISOString(),
    updatedAt: row.updatedAt.toISOString(),
    requestedAt: row.requestedAt?.toISOString() ?? null,
    startedAt: row.startedAt?.toISOString() ?? null,
    generatedAt: row.generatedAt?.toISOString() ?? null,
    dataAsOf: row.dataAsOf?.toISOString() ?? null,
    attemptNumber: row.attemptNumber,
    errorCode: row.errorCode,
    contentAvailable: ready,
    contentType: ready ? row.contentType : null,
    byteCount: ready ? row.byteCount : null,
    sha256: ready ? row.sha256 : null,
    downloadPath: ready ? `/api/v1/reports/${row.id}/content` : null
  };
}
const FAILURES = new Set([
  'REPORT_NO_DATA',
  'REPORT_SOURCE_UNAVAILABLE',
  'REPORT_TOO_LARGE',
  'REPORT_AUTHORIZATION_EXPIRED',
  'REPORT_PDF_PROVIDER_UNAVAILABLE',
  'REPORT_GENERATION_FAILED'
]);
@Injectable()
export class ReportsApplicationService {
  private readonly rates = new Map<string, {
    start: number;
    count: number;
  }>();
  constructor(
    @Inject(AuthApplicationService)
    private readonly auth: AuthApplicationService,
    @Inject(ReportsRepository)
    private readonly repository: ReportsRepository,
    @Inject(ReportsClock)
    private readonly clock: ReportsClock,
    @Inject(AnalyticsApplicationService)
    private readonly analytics: AnalyticsApplicationService,
    @Inject(FILE_STORAGE)
    private readonly storage: FileStorage,
    @Inject(PDF_RENDERER)
    private readonly renderer: PdfRenderer,
    @Optional()
    @Inject(HealthProfileApplicationService)
    private readonly healthProfile?: HealthProfileApplicationService) { }
  private throttle(owner: string) {
    const now = this.clock.now().getTime();
    for (const [key, value] of this.rates)
      if (now - value.start >= 60000)
        this.rates.delete(key);
    const old = this.rates.get(owner);
    if (old && old.count >= 3 || !old && this.rates.size >= 10000)
      throw new HttpException({
        code: 'REPORT_RATE_LIMITED',
        message: 'Report request rate limited.',
        details: { retryAfterSeconds: old ? Math.max(1, Math.ceil((old.start + 60000 - now) / 1000)) : 60 }
      }, 429);
    this.rates.set(owner, { start: old?.start ?? now, count: (old?.count ?? 0) + 1 });
  }
  private attempt(row: ReportRow, key: string, hash: string, principal: Principal, operation: 'CREATE' | 'RETRY'): Attempt {
    const grant = this.auth.reportGrant(principal);
    return {
      id: randomUUID(),
      reportId: row.id,
      userId: row.userId,
      number: row.attemptNumber,
      operation,
      requestKey: key,
      requestDigest: hash,
      requestedFamilyId: grant.familyId,
      authorizedUntil: new Date(grant.accessExpiresAt),
      status: 'REQUESTED',
      leaseToken: null,
      leaseExpiresAt: null,
      candidateStorageKey: null,
      errorCode: null,
      createdAt: this.clock.now(),
      startedAt: null,
      finishedAt: null
    };
  }
  create(principal: Principal, input: unknown, rawKey: unknown) {
    const q = queryInput(input, true), key = uuid(rawKey), request = { ...q, includeAiSummary: false as const }, hash = digest(request), now = this.clock.now(), days = windows(q, now), grant = this.auth.reportGrant(principal);
    return database(() => this.auth.runReportAuthorized(grant, async (scope) => {
      this.throttle(principal.userId);
      const records = this.repository.in(scope), old = await records.byKey(principal.userId, key);
      if (old) {
        if (old.creationDigest !== hash)
          throw resourceError(409, 'IDEMPOTENCY_CONFLICT');
        return reportView(old);
      }
      await this.analytics.validateSources(principal, scope, q);
      if (await records.pending(principal.userId) >= 10)
        throw resourceError(409, 'REPORT_QUEUE_FULL');
      const row: ReportRow = {
        id: randomUUID(),
        userId: principal.userId,
        periodFrom: new Date(Number(days[0]!.from / 1000000n)),
        periodTo: new Date(Number(days.at(-1)!.to / 1000000n)),
        selectedSections: q.sections,
        status: 'REQUESTED',
        storageKey: null,
        aiSummaryIncluded: false,
        errorCode: null,
        createdAt: now,
        generatedAt: null,
        version: 1,
        contractVersion: 1,
        idempotencyKey: key,
        creationDigest: hash,
        timezone: q.timezone,
        request,
        updatedAt: now,
        requestedAt: now,
        startedAt: null,
        dataAsOf: null,
        attemptNumber: 1,
        contentType: null,
        byteCount: null,
        sha256: null
      };
      await records.insert(row, this.attempt(row, key, hash, principal, 'CREATE'));
      return reportView(row);
    }));
  }
  list(principal: Principal, input: unknown) {
    const raw = object(input, ['page', 'pageSize', 'status']), pages = pagination(raw), status = raw.status === undefined ? null : member(raw.status, ['REQUESTED', 'GENERATING', 'READY', 'FAILED']) as Status;
    return database(() => this.auth.runAuthorized(principal, async (scope) => {
      const result = await this.repository.in(scope).list(principal.userId, pages.page, pages.pageSize, status);
      return new PageResult(result.rows.map(reportView), { ...pages, total: result.total });
    }));
  }
  get(principal: Principal, rawId: unknown) {
    const id = uuid(rawId);
    return database(() => this.auth.runAuthorized(principal, async (scope) => reportView(await this.repository.in(scope).get(principal.userId, id) ?? missing())));
  }
  retry(principal: Principal, rawId: unknown, input: unknown, rawKey: unknown) {
    const id = uuid(rawId), raw = object(input, ['expectedVersion']), version = integer(raw.expectedVersion, 1, 2147483646), key = uuid(rawKey), hash = digest({ expectedVersion: version }), grant = this.auth.reportGrant(principal);
    return database(() => this.auth.runReportAuthorized(grant, async (scope) => {
      this.throttle(principal.userId);
      const records = this.repository.in(scope), row = await records.get(principal.userId, id) ?? missing(), old = await records.retryByKey(principal.userId, id, key);
      if (old) {
        if (old.requestDigest !== hash)
          throw resourceError(409, 'IDEMPOTENCY_CONFLICT');
        return reportView(row);
      }
      if (row.contractVersion !== 1 || !row.request)
        throw resourceError(409, 'REPORT_NOT_READY');
      if (row.version !== version || row.status !== 'FAILED' || row.attemptNumber >= 2147483647)
        throw resourceError(409, 'RESOURCE_VERSION_CONFLICT');
      if (await records.pending(principal.userId) >= 10)
        throw resourceError(409, 'REPORT_QUEUE_FULL');
      await this.analytics.validateSources(principal, scope, queryInput(row.request, true));
      const now = this.clock.now(), next = {
        ...row,
        status: 'REQUESTED' as const,
        version: version + 1,
        attemptNumber: row.attemptNumber + 1,
        requestedAt: now,
        updatedAt: now,
        startedAt: null,
        generatedAt: null,
        dataAsOf: null,
        errorCode: null,
        storageKey: null,
        contentType: null,
        byteCount: null,
        sha256: null
      };
      await records.retry(next, version, this.attempt(next, key, hash, principal, 'RETRY'));
      return reportView(next);
    }));
  }
  async content(principal: Principal, rawId: unknown) {
    const id = uuid(rawId), grant = this.auth.reportGrant(principal);
    const row = await database(() => this.auth.runReportAuthorized(grant, async (scope) => {
      const r = await this.repository.in(scope).get(principal.userId, id) ?? missing();
      if (r.contractVersion !== 1 || r.status !== 'READY' || !r.storageKey || !r.sha256 || !r.byteCount)
        throw resourceError(409, 'REPORT_NOT_READY');
      return r;
    }));
    let body: Uint8Array;
    try {
      const object = await this.storage.getPrivateObject(row.storageKey!, { maxBytes: 10000000, signal: AbortSignal.timeout(15000) });
      body = object.body;
      if (object.contentType !== 'application/pdf' || body.length !== row.byteCount || createHash('sha256').update(body).digest('hex') !== row.sha256)
        throw new Error('Artifact mismatch');
    }
    catch {
      throw resourceError(503, 'REPORT_CONTENT_UNAVAILABLE');
    }
    await database(() => this.auth.runReportAuthorized(grant, async (scope) => {
      const latest = await this.repository.in(scope).get(principal.userId, id) ?? missing();
      if (latest.status !== 'READY' || latest.sha256 !== row.sha256 || latest.version !== row.version)
        throw resourceError(409, 'REPORT_NOT_READY');
    }));
    return body;
  }
  async generate(job: {
    report: ReportRow;
    attempt: Attempt;
  }, signal: AbortSignal): Promise<void> {
    const { report, attempt } = job, grant = {
      userId: attempt.userId,
      familyId: attempt.requestedFamilyId,
      accessExpiresAt: attempt.authorizedUntil.getTime()
    };
    const check = () => {
      if (signal.aborted || !attempt.leaseExpiresAt || this.clock.now() >= attempt.leaseExpiresAt)
        error('REPORT_GENERATION_FAILED');
    };
    try {
      check();
      const q = queryInput(report.request, true);
      const data = await this.auth.runReportAuthorized(grant, scope => this.analytics.queryIn(grant, scope, q));
      check();
      if (data.sections.some(s => s.errorCode !== null))
        error('REPORT_SOURCE_UNAVAILABLE');
      if (!data.sections.some(s => s.observationCount > 0))
        error('REPORT_NO_DATA');
      const goals = data.sections.find(s => s.section === 'GOALS')?.goalPeriods ?? [];
      const clinicalProfile = this.healthProfile
        ? await this.healthProfile.get(grant).catch(() => null)
        : null;
      const output = await this.renderer.render({
        documentId: report.id,
        title: 'Báo cáo HealthTrack AI',
        model: { ...data, createdAt: report.createdAt.toISOString(), goalCompletion: goalCompletion(goals), clinicalProfile },
        signal
      });
      check();
      if (output.provider !== 'pdfkit')
        error('REPORT_PDF_PROVIDER_UNAVAILABLE');
      const bytes = output.bytes;
      if (bytes.length > 10000000)
        error('REPORT_TOO_LARGE');
      if (output.contentType !== 'application/pdf' || bytes.length < 100 || Buffer.from(bytes).subarray(0, 5).toString() !== '%PDF-' || !Buffer.from(bytes).subarray(-32).toString().includes('%%EOF'))
        error('REPORT_GENERATION_FAILED');
      await this.auth.runReportAuthorized(grant, async () => { check(); });
      await this.storage.putPrivateObject({ key: attempt.candidateStorageKey!, body: bytes, contentType: 'application/pdf', signal });
      check();
      const published = await this.auth.runReportAuthorized(grant, async (scope) => {
        check();
        return this.repository.in(scope).ready(attempt, this.clock.now(), {
          storageKey: attempt.candidateStorageKey!,
          contentType: 'application/pdf',
          byteCount: bytes.length,
          sha256: createHash('sha256').update(bytes).digest('hex'),
          dataAsOf: new Date(data.asOf)
        });
      });
      if (!published)
        error('REPORT_GENERATION_FAILED');
    }
    catch (e) {
      let code = 'REPORT_GENERATION_FAILED';
      if (e instanceof HttpException) {
        const body = e.getResponse() as {
          code?: string;
        };
        if ([401, 403].includes(e.getStatus()))
          code = 'REPORT_AUTHORIZATION_EXPIRED';
        else if (body.code && FAILURES.has(body.code))
          code = body.code;
        else if (body.code?.startsWith('ANALYTICS_'))
          code = 'REPORT_SOURCE_UNAVAILABLE';
      }
      await this.repository.fail(attempt, this.clock.now(), code);
    }
  }
}
