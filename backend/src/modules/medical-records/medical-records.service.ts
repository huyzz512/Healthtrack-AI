import { createHash, randomUUID } from 'node:crypto';
import { Inject, Injectable } from '@nestjs/common';
import { PageResult } from '../../common/http/private-resource.js';
import { calendar, database, invalid, member, object, resourceError, text, uuid } from '../../common/validation/health-input.js';
import { FILE_STORAGE } from '../../infrastructure/providers/provider.tokens.js';
import type { FileStorage } from '../../infrastructure/providers/storage/file-storage.js';
import { AuthApplicationService } from '../auth/auth.service.js';
import type { Principal } from '../auth/auth.crypto.js';
import { DOCUMENT_TYPES, MAX_FILE_BYTES, MAX_METADATA_BYTES, MedicalRecordsRepository, MedicalUploadLock } from './medical-records.port.js';
import type { DocumentChange, DocumentMetadata, DocumentQuery, StoredDocument, UploadedFile, UploadInput } from './medical-records.port.js';
import type { MedicalDocumentDto } from './medical-records.dto.js';
const metadataFields = ['title', 'type', 'documentDate'] as const;
@Injectable()
export class MedicalRecordsApplicationService {
  private storageTimeoutMs = 30000;
  constructor(
    @Inject(AuthApplicationService)
    private readonly auth: AuthApplicationService,
    @Inject(MedicalRecordsRepository)
    private readonly records: MedicalRecordsRepository,
    @Inject(MedicalUploadLock)
    private readonly locks: MedicalUploadLock,
    @Inject(FILE_STORAGE)
    private readonly storage: FileStorage) { }
  private view(document: StoredDocument): MedicalDocumentDto {
    return {
      id: document.id,
      title: document.title,
      type: document.type,
      documentDate: document.documentDate?.toISOString().slice(0, 10) ?? null,
      originalName: document.originalName,
      contentType: document.contentType,
      sizeBytes: Number(document.sizeBytes),
      createdAt: document.createdAt.toISOString(),
      updatedAt: document.updatedAt.toISOString()
    };
  }
  private change(input: unknown): DocumentChange {
    const raw = object(input, metadataFields);
    if (!metadataFields.some(field => Object.hasOwn(raw, field)))
      return invalid();
    return {
      ...(Object.hasOwn(raw, 'title') ? { title: text(raw.title, 150, true) } : {}),
      ...(Object.hasOwn(raw, 'type') ? { type: member(raw.type, DOCUMENT_TYPES) } : {}),
      ...(Object.hasOwn(raw, 'documentDate') ? { documentDate: calendar(raw.documentDate, new Date().toISOString().slice(0, 10)) } : {}),
    };
  }
  private metadata(input: unknown): DocumentMetadata {
    const raw = object(input, metadataFields);
    let bytes = 0;
    for (const [key, value] of Object.entries(raw)) {
      if (typeof value !== 'string')
        return invalid();
      bytes += Buffer.byteLength(key) + Buffer.byteLength(value);
    }
    if (bytes > MAX_METADATA_BYTES)
      throw resourceError(413, 'REQUEST_TOO_LARGE');
    return {
      title: text(raw.title, 150, true),
      type: member(raw.type, DOCUMENT_TYPES),
      documentDate: calendar(raw.documentDate, new Date().toISOString().slice(0, 10))
    };
  }
  private file(file: UploadedFile | undefined) {
    if (!file || !Buffer.isBuffer(file.buffer) || file.size !== file.buffer.length || file.size === 0)
      return invalid();
    if (file.size > MAX_FILE_BYTES)
      throw resourceError(413, 'FILE_TOO_LARGE');
    const name = text(file.originalname, 255, true);
    if (name.includes('/') || name.includes('\\') || [...name].some(char => char.charCodeAt(0) < 32 || char.charCodeAt(0) === 127) || name === '.' || name === '..')
      return invalid();
    const extension = name.slice(name.lastIndexOf('.') + 1).toLowerCase();
    const body = file.buffer;
    const png = body.subarray(0, 8).equals(Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]));
    const jpeg = body[0] === 255 && body[1] === 216 && body[2] === 255;
    const pdf = body.subarray(0, 5).equals(Buffer.from('%PDF-'));
    const contentType = pdf && extension === 'pdf' ? 'application/pdf' : jpeg && ['jpg', 'jpeg'].includes(extension) ? 'image/jpeg' : png && extension === 'png' ? 'image/png' : null;
    if (!contentType || file.mimetype !== contentType)
      throw resourceError(422, 'FILE_TYPE_UNSUPPORTED');
    return { body, originalName: name, contentType, sizeBytes: BigInt(body.length) };
  }
  private async storageCall<T>(work: (signal: AbortSignal) => Promise<T>): Promise<T> {
    const controller = new AbortController();
    let timer: ReturnType<typeof setTimeout> | undefined;
    try {
      return await Promise.race([
        work(controller.signal),
        new Promise<never>((_, reject) => {
          timer = setTimeout(() => { controller.abort(); reject(resourceError(503, 'FILE_STORAGE_UNAVAILABLE')); }, this.storageTimeoutMs);
        })
      ]);
    }
    catch {
      controller.abort();
      throw resourceError(503, 'FILE_STORAGE_UNAVAILABLE');
    }
    finally {
      if (timer)
        clearTimeout(timer);
    }
  }
  private query(input: unknown): DocumentQuery {
    const raw = object(input, ['page', 'pageSize', 'q', 'type', 'dateFrom', 'dateTo']);
    const integer = (value: unknown, fallback: number, max: number) => {
      if (value === undefined)
        return fallback;
      if (typeof value !== 'string' || !/^[1-9][0-9]*$/.test(value))
        return invalid();
      const result = Number(value);
      if (!Number.isSafeInteger(result) || result > max)
        return invalid();
      return result;
    };
    const result: DocumentQuery = { page: integer(raw.page, 1, 1000000), pageSize: integer(raw.pageSize, 20, 100) };
    if (raw.q !== undefined)
      result.q = text(raw.q, 150).trim();
    if (raw.type !== undefined)
      result.type = member(raw.type, DOCUMENT_TYPES);
    if (raw.dateFrom !== undefined)
      result.dateFrom = calendar(raw.dateFrom) ?? invalid();
    if (raw.dateTo !== undefined)
      result.dateTo = calendar(raw.dateTo) ?? invalid();
    if (result.dateFrom && result.dateTo && result.dateFrom > result.dateTo)
      return invalid();
    return result;
  }
  async list(principal: Principal, input: unknown) {
    const query = this.query(input);
    const result = await database(() => this.auth.readAuthorized(principal, scope => this.records.list(scope, principal.userId, query)));
    return new PageResult(result.documents.map(document => this.view(document)), { page: query.page, pageSize: query.pageSize, total: result.total });
  }
  async get(principal: Principal, id: string) {
    const documentId = uuid(id);
    const document = await database(() => this.auth.readAuthorized(principal, scope => this.records.get(scope, principal.userId, documentId)));
    if (!document)
      throw resourceError(404, 'RESOURCE_NOT_FOUND');
    return this.view(document);
  }
  async update(principal: Principal, id: string, input: unknown) {
    const documentId = uuid(id), change = this.change(input);
    const document = await database(() => this.auth.runAuthorized(principal, scope => this.records.update(scope, principal.userId, documentId, change)));
    if (!document)
      throw resourceError(404, 'RESOURCE_NOT_FOUND');
    return this.view(document);
  }
  async remove(principal: Principal, id: string): Promise<void> {
    const documentId = uuid(id);
    const deleted = await database(() => this.auth.runAuthorized(principal, async (scope) => {
      const existing = await this.records.get(scope, principal.userId, documentId, true);
      if (!existing) return null;
      const ok = await this.records.softDelete(scope, principal.userId, documentId);
      return ok ? existing : null;
    }));
    if (!deleted)
      throw resourceError(404, 'RESOURCE_NOT_FOUND');
    if (deleted.storageKey) {
      try {
        await this.storageCall(() => this.storage.deletePrivateObject(deleted.storageKey));
      } catch {
        // Document metadata is already soft-deleted and inaccessible; avoid failing client deletion on transient object-store errors.
      }
    }
  }
  async content(principal: Principal, id: string) {
    const documentId = uuid(id);
    const document = await database(() => this.auth.readAuthorized(principal, scope => this.records.get(scope, principal.userId, documentId)));
    if (!document)
      throw resourceError(404, 'RESOURCE_NOT_FOUND');
    // Check stored length before allocating a provider buffer for legacy records.
    if (document.sizeBytes < 1n || document.sizeBytes > BigInt(MAX_FILE_BYTES))
      throw resourceError(503, 'FILE_STORAGE_UNAVAILABLE');
    const file = await this.storageCall(signal => this.storage.getPrivateObject(document.storageKey, { signal, maxBytes: MAX_FILE_BYTES }));
    if (file.body.length !== Number(document.sizeBytes) || (file.contentType !== undefined && file.contentType !== document.contentType))
      throw resourceError(503, 'FILE_STORAGE_UNAVAILABLE');
    // Recheck deletion and current authorization after the potentially slow read.
    const current = await database(() => this.auth.readAuthorized(principal, scope => this.records.get(scope, principal.userId, documentId)));
    if (!current)
      throw resourceError(404, 'RESOURCE_NOT_FOUND');
    return { body: file.body, contentType: document.contentType, originalName: document.originalName };
  }
  async upload(principal: Principal, key: string, input: unknown, file: UploadedFile | undefined): Promise<MedicalDocumentDto> {
    const idempotencyKey = uuid(key), metadata = this.metadata(input), data = this.file(file);
    const requestDigest = createHash('sha256').update(JSON.stringify({
      ...metadata,
      originalName: data.originalName,
      contentType: data.contentType,
      sizeBytes: Number(data.sizeBytes),
      contentHash: createHash('sha256').update(data.body).digest('hex')
    })).digest('hex');
    return this.locks.run(principal.userId, idempotencyKey, async (lease) => {
      const op = await database(() => this.auth.runAuthorized(principal, async (scope) => {
        const existing = await this.records.upload(scope, principal.userId, idempotencyKey);
        if (existing) {
          if (existing.requestDigest !== requestDigest)
            throw resourceError(409, 'IDEMPOTENCY_CONFLICT');
          return existing;
        }
        const operation: UploadInput = {
          ...metadata,
          id: randomUUID(),
          userId: principal.userId,
          idempotencyKey,
          requestDigest,
          storageKey: `medical/${randomUUID()}`,
          originalName: data.originalName,
          contentType: data.contentType,
          sizeBytes: data.sizeBytes
        };
        return this.records.reserve(scope, operation);
      }));
      if (op.documentId) {
        const document = await database(() => this.auth.readAuthorized(principal, scope => this.records.get(scope, principal.userId, op.documentId!, true)));
        if (!document || document.deletedAt)
          throw resourceError(410, 'RESOURCE_DELETED');
        return this.view(document);
      }
      await database(() => this.auth.runAuthorized(principal, scope => this.records.mark(scope, principal.userId, op.id, 'WRITING')));
      try {
        // Any late writer is restricted to these identical bytes, MIME and key.
        // We never purge an uncertain object while that writer might finish.
        await this.storageCall(signal => this.storage.putPrivateObject({ key: op.storageKey, body: data.body, contentType: data.contentType, signal }));
        lease.assertHeld();
        const document = await database(() => this.auth.runAuthorized(principal, scope => this.records.complete(scope, principal.userId, op.id)));
        return this.view(document);
      }
      catch (error) {
        try {
          await database(() => this.auth.runAuthorized(principal, scope => this.records.mark(scope, principal.userId, op.id, 'UNCERTAIN')));
        }
        catch { /* The previously committed WRITING intent remains recoverable; preserve the original failure. */
        }
        throw error;
      }
    });
  }
}
