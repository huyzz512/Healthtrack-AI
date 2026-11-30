export const DOCUMENT_TYPES = ['PRESCRIPTION', 'LAB_RESULT', 'MEDICAL_VISIT', 'MEDICAL_IMAGE', 'OTHER'] as const;
export type DocumentType = typeof DOCUMENT_TYPES[number];
export const MAX_FILE_BYTES = 10_000_000;
export const MAX_METADATA_BYTES = 16_384;
export interface DocumentMetadata { title: string; type: DocumentType; documentDate: string | null }
export interface DocumentChange { title?: string; type?: DocumentType; documentDate?: string | null }
export interface StoredDocument {
  id: string; title: string; type: DocumentType; documentDate: Date | null;
  originalName: string; contentType: string; sizeBytes: bigint; storageKey: string;
  createdAt: Date; updatedAt: Date; deletedAt: Date | null;
}
export interface DocumentQuery { page: number; pageSize: number; q?: string; type?: DocumentType; dateFrom?: string; dateTo?: string }
export interface UploadInput extends DocumentMetadata {
  id: string; userId: string; idempotencyKey: string; requestDigest: string;
  storageKey: string; originalName: string; contentType: string; sizeBytes: bigint;
}
export interface StoredUpload extends Omit<UploadInput, 'documentDate'> {
  documentDate: Date | null;
  state: 'WRITING' | 'UNCERTAIN' | 'RETRYABLE' | 'COMPLETED';
  documentId: string | null;
}
export interface UploadedFile { originalname: string; mimetype: string; size: number; buffer: Buffer }
export abstract class MedicalRecordsRepository {
  abstract list(scope: object, owner: string, query: DocumentQuery): Promise<{ documents: StoredDocument[]; total: number }>;
  abstract get(scope: object, owner: string, id: string, includeDeleted?: boolean): Promise<StoredDocument | null>;
  abstract update(scope: object, owner: string, id: string, change: DocumentChange): Promise<StoredDocument | null>;
  abstract softDelete(scope: object, owner: string, id: string): Promise<boolean>;
  abstract upload(scope: object, owner: string, key: string): Promise<StoredUpload | null>;
  abstract reserve(scope: object, input: UploadInput): Promise<StoredUpload>;
  abstract mark(scope: object, owner: string, id: string, state: 'WRITING' | 'UNCERTAIN' | 'RETRYABLE'): Promise<void>;
  abstract complete(scope: object, owner: string, id: string): Promise<StoredDocument>;
}
export interface UploadLease { assertHeld(): void }
export abstract class MedicalUploadLock {
  abstract run<T>(owner: string, key: string, work: (lease: UploadLease) => Promise<T>): Promise<T>;
}
