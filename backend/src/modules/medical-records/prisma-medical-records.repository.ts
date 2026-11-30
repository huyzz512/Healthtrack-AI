import { Injectable } from '@nestjs/common';
import { randomUUID } from 'node:crypto';
import { dateValue, resourceError } from '../../common/validation/health-input.js';
import type { Prisma } from '../../generated/prisma/client.js';
import { MedicalRecordsRepository } from './medical-records.port.js';
import type { DocumentChange, DocumentQuery, UploadInput } from './medical-records.port.js';

@Injectable()
export class PrismaMedicalRecordsRepository extends MedicalRecordsRepository {
  async list(scope: object, userId: string, query: DocumentQuery) {
    const db = scope as Prisma.TransactionClient;
    const where: Prisma.MedicalDocumentWhereInput = {
      userId, deletedAt: null,
      ...(query.type ? { type: query.type } : {}),
      // PostgreSQL LIKE metacharacters are escaped: q is a literal substring.
      ...(query.q ? { title: { contains: query.q.replace(/[\\%_]/g, '\\$&'), mode: 'insensitive' as const } } : {}),
      ...(query.dateFrom || query.dateTo ? { documentDate: { ...(query.dateFrom ? { gte: dateValue(query.dateFrom)! } : {}), ...(query.dateTo ? { lte: dateValue(query.dateTo)! } : {}) } } : {}),
    };
    const [documents, total] = await Promise.all([
      db.medicalDocument.findMany({ where, orderBy: [{ createdAt: 'desc' }, { id: 'desc' }], skip: (query.page - 1) * query.pageSize, take: query.pageSize }),
      db.medicalDocument.count({ where }),
    ]);
    return { documents, total };
  }
  get(scope: object, userId: string, id: string, includeDeleted = false) {
    return (scope as Prisma.TransactionClient).medicalDocument.findFirst({ where: { id, userId, ...(includeDeleted ? {} : { deletedAt: null }) } });
  }
  async update(scope: object, userId: string, id: string, change: DocumentChange) {
    const db = scope as Prisma.TransactionClient;
    const result = await db.medicalDocument.updateMany({ where: { id, userId, deletedAt: null }, data: {
      ...(change.title !== undefined ? { title: change.title } : {}),
      ...(change.type !== undefined ? { type: change.type } : {}),
      ...(change.documentDate !== undefined ? { documentDate: dateValue(change.documentDate) } : {}),
    } });
    return result.count === 1 ? this.get(scope, userId, id) : null;
  }
  async softDelete(scope: object, userId: string, id: string) {
    if (!await this.get(scope, userId, id, true)) return false;
    await (scope as Prisma.TransactionClient).medicalDocument.updateMany({ where: { id, userId, deletedAt: null }, data: { deletedAt: new Date() } });
    return true;
  }
  upload(scope: object, userId: string, idempotencyKey: string) {
    return (scope as Prisma.TransactionClient).medicalUploadOperation.findUnique({ where: { userId_idempotencyKey: { userId, idempotencyKey } } });
  }
  reserve(scope: object, input: UploadInput) {
    return (scope as Prisma.TransactionClient).medicalUploadOperation.create({ data: { ...input, documentDate: dateValue(input.documentDate) } });
  }
  async mark(scope: object, userId: string, id: string, state: 'WRITING' | 'UNCERTAIN' | 'RETRYABLE') {
    await (scope as Prisma.TransactionClient).medicalUploadOperation.updateMany({ where: { id, userId, state: { not: 'COMPLETED' } }, data: { state } });
  }
  async complete(scope: object, userId: string, id: string) {
    const db = scope as Prisma.TransactionClient;
    const op = await db.medicalUploadOperation.findFirst({ where: { id, userId } });
    if (!op) throw resourceError(409, 'UPLOAD_IN_PROGRESS');
    if (op.documentId) {
      const document = await this.get(scope, userId, op.documentId, true);
      if (!document || document.deletedAt) throw resourceError(410, 'RESOURCE_DELETED');
      return document;
    }
    const document = await db.medicalDocument.create({ data: {
      id: randomUUID(), userId, title: op.title, type: op.type, documentDate: op.documentDate,
      originalName: op.originalName, contentType: op.contentType, sizeBytes: op.sizeBytes, storageKey: op.storageKey,
    } });
    await db.medicalUploadOperation.update({ where: { id: op.id }, data: { state: 'COMPLETED', documentId: document.id } });
    return document;
  }
}
