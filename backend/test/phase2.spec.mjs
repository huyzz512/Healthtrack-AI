import { randomUUID } from 'node:crypto';
import { EventEmitter } from 'node:events';
import { firstValueFrom, from, of } from 'rxjs';
import { jest } from '@jest/globals';
import { HealthProfileApplicationService } from '../dist/modules/health-profile/health-profile.service.js';
import { MedicalRecordsApplicationService } from '../dist/modules/medical-records/medical-records.service.js';
import { MAX_FILE_BYTES } from '../dist/modules/medical-records/medical-records.port.js';
import { resourceError } from '../dist/common/validation/health-input.js';
import { MedicalTransferInterceptor } from '../dist/modules/medical-records/medical-transfer.interceptor.js';

const principal = { userId: randomUUID(), familyId: randomUUID() };
const auth = { readAuthorized: (_p, work) => work({}), runAuthorized: (_p, work) => work({}) };
const errorCode = code => expect.objectContaining({ response: expect.objectContaining({ code }) });
const pdf = () => ({ originalname: 'example.pdf', mimetype: 'application/pdf', buffer: Buffer.from('%PDF-1.7\nsynthetic\n%%EOF'), size: 29 });
const uploadFile = () => { const f = pdf(); f.size = f.buffer.length; return f; };
const metadata = { title: 'Example', type: 'OTHER' };

describe('Phase 2 application validation', () => {
  let repo, profiles, documents, storage, locks;
  beforeEach(() => {
    repo = { get: jest.fn(async () => null), update: jest.fn(async () => null), softDelete: jest.fn(async () => false), reserve: jest.fn(), upload: jest.fn(), mark: jest.fn(), complete: jest.fn() };
    storage = { putPrivateObject: jest.fn(), getPrivateObject: jest.fn(), deletePrivateObject: jest.fn(async () => undefined) };
    locks = { run: jest.fn((_owner, _key, work) => work({ assertHeld() {} })) };
    profiles = new HealthProfileApplicationService(auth, repo);
    documents = new MedicalRecordsApplicationService(auth, repo, locks, storage);
  });

  it('returns an unsaved profile without creating data', async () => {
    expect(await profiles.get(principal)).toMatchObject({ version: 0, sex: 'UNSPECIFIED', allergies: [], currentMedications: [], createdAt: null });
    expect(repo.update).not.toHaveBeenCalled();
  });
  it.each([
    {}, { expectedVersion: 0 }, { expectedVersion: null, notes: null }, { expectedVersion: -1, notes: null },
    { expectedVersion: 1.5, notes: null }, { expectedVersion: 0, sex: null },
    { expectedVersion: 0, birthDate: '2025-02-29' }, { expectedVersion: 0, birthDate: '0000-01-01' },
    { expectedVersion: 0, birthDate: '9999-01-01' }, { expectedVersion: 0, bloodType: 'unknown' },
    { expectedVersion: 0, allergies: null }, { expectedVersion: 0, allergies: ['name'] },
    { expectedVersion: 0, allergies: [{ name: ' ' }] }, { expectedVersion: 0, allergies: [{ name: 'Example', verified: true }] },
    { expectedVersion: 0, currentMedications: [{ name: 'Example', startDate: '2026-02-02', endDate: '2026-02-01' }] },
    { expectedVersion: 0, notes: 'x'.repeat(1001) }, { expectedVersion: 0, notes: '\ud800' },
    { expectedVersion: 0, allergies: Array.from({ length: 51 }, () => ({ name: 'Example' })) },
    { expectedVersion: 0, notes: 'Example', userId: randomUUID() },
  ])('rejects invalid profile input without a persistence call: %#', async input => {
    await expect(profiles.update(principal, input)).rejects.toEqual(errorCode('VALIDATION_FAILED'));
    expect(repo.update).not.toHaveBeenCalled();
  });
  it('normalizes names, permits leap days, clears nullable fields and preserves omitted groups', async () => {
    await profiles.update(principal, { expectedVersion: 0, birthDate: '2024-02-29', notes: null, allergies: [{ name: ' Example ' }], currentMedications: [{ name: 'Medication', endDate: '2026-01-01' }] });
    expect(repo.update.mock.calls[0][2]).toEqual({ expectedVersion: 0, birthDate: '2024-02-29', notes: null, allergies: [{ name: 'Example', notes: null }], currentMedications: [{ name: 'Medication', notes: null, startDate: null, endDate: '2026-01-01' }] });
  });
  it.each([
    ['not-uuid', metadata, uploadFile(), 'VALIDATION_FAILED'],
    [randomUUID(), { ...metadata, userId: randomUUID() }, uploadFile(), 'VALIDATION_FAILED'],
    [randomUUID(), { ...metadata, documentDate: '9999-01-01' }, uploadFile(), 'VALIDATION_FAILED'],
    [randomUUID(), metadata, undefined, 'VALIDATION_FAILED'],
    [randomUUID(), metadata, { ...uploadFile(), size: 0, buffer: Buffer.alloc(0) }, 'VALIDATION_FAILED'],
    [randomUUID(), metadata, { ...uploadFile(), originalname: '../example.pdf' }, 'VALIDATION_FAILED'],
    [randomUUID(), metadata, { ...uploadFile(), originalname: 'example\n.pdf' }, 'VALIDATION_FAILED'],
    [randomUUID(), metadata, { ...uploadFile(), originalname: 'example.png' }, 'FILE_TYPE_UNSUPPORTED'],
    [randomUUID(), metadata, { ...uploadFile(), mimetype: 'image/jpeg' }, 'FILE_TYPE_UNSUPPORTED'],
    [randomUUID(), metadata, { ...uploadFile(), size: MAX_FILE_BYTES + 1, buffer: Buffer.alloc(MAX_FILE_BYTES + 1) }, 'FILE_TOO_LARGE'],
  ])('validates upload before taking a lock or writing an object: %#', async (key, input, file, code) => {
    await expect(documents.upload(principal, key, input, file)).rejects.toEqual(errorCode(code));
    expect(locks.run).not.toHaveBeenCalled(); expect(storage.putPrivateObject).not.toHaveBeenCalled();
  });
  it.each([{ page: '0' }, { pageSize: '101' }, { page: ['1','2'] }, { dateFrom: '2026-02-29' }, { dateFrom: '2026-02-02', dateTo: '2026-01-01' }, { owner: randomUUID() }])('rejects malformed list filters: %#', async input => {
    await expect(documents.list(principal, input)).rejects.toEqual(errorCode('VALIDATION_FAILED'));
  });
  it('keeps a durable intent when storage times out; does not publish or delete a possibly late object', async () => {
    const file = uploadFile();
    repo.reserve.mockImplementation(async (_scope, op) => ({ ...op, documentId: null, state: 'WRITING' }));
    storage.putPrivateObject.mockImplementation(() => new Promise(() => {}));
    documents.storageTimeoutMs = 10;
    await expect(documents.upload(principal, randomUUID(), metadata, file)).rejects.toEqual(errorCode('FILE_STORAGE_UNAVAILABLE'));
    expect(repo.reserve).toHaveBeenCalledTimes(1); expect(repo.complete).not.toHaveBeenCalled();
    expect(repo.mark.mock.calls.at(-1)[3]).toBe('UNCERTAIN');
  });
  it('returns fixed dependency errors without internal payloads', async () => {
    repo.get.mockRejectedValue(new Error('private-provider-secret'));
    await expect(profiles.get(principal)).rejects.toEqual(errorCode('DATABASE_UNAVAILABLE'));
    repo.get.mockRejectedValue(resourceError(401, 'AUTH_TOKEN_INVALID'));
    await expect(profiles.get(principal)).rejects.toEqual(errorCode('AUTH_TOKEN_INVALID'));
  });
  it('does not release disconnected-client buffer capacity while application work remains pending', async () => {
    const interceptor = new MedicalTransferInterceptor();
    const responses = [new EventEmitter(), new EventEmitter()];
    const contexts = responses.map(response => ({ switchToHttp: () => ({ getResponse: () => response }) }));
    let releaseOne, releaseTwo;
    const one = new Promise(resolve => { releaseOne = resolve; }), two = new Promise(resolve => { releaseTwo = resolve; });
    const first = firstValueFrom(interceptor.intercept(contexts[0], { handle: () => from(one) }));
    const second = firstValueFrom(interceptor.intercept(contexts[1], { handle: () => from(two) }));
    responses.forEach(response => response.emit('close'));
    expect(() => interceptor.intercept(contexts[0], { handle: () => of('third') })).toThrow(expect.objectContaining({ response: expect.objectContaining({ code: 'FILE_TRANSFER_LIMITED' }) }));
    releaseOne('one'); await first;
    const closed = new EventEmitter(); closed.destroyed = true;
    expect(await firstValueFrom(interceptor.intercept({ switchToHttp: () => ({ getResponse: () => closed }) }, { handle: () => of('accepted') }))).toBe('accepted');
    releaseTwo('two'); await second;
  });
  it('deletes the underlying private storage object when removing a medical document', async () => {
    const docId = randomUUID();
    repo.get.mockResolvedValueOnce({ id: docId, storageKey: 'medical/test-key-123', deletedAt: null });
    repo.softDelete.mockResolvedValueOnce(true);
    await documents.remove(principal, docId);
    expect(repo.softDelete).toHaveBeenCalledTimes(1);
    expect(storage.deletePrivateObject).toHaveBeenCalledWith('medical/test-key-123');
  });
  it('still completes soft-delete cleanly if private object storage purge fails transiently', async () => {
    const docId = randomUUID();
    repo.get.mockResolvedValueOnce({ id: docId, storageKey: 'medical/test-key-456', deletedAt: null });
    repo.softDelete.mockResolvedValueOnce(true);
    storage.deletePrivateObject.mockRejectedValueOnce(new Error('storage-timeout'));
    await expect(documents.remove(principal, docId)).resolves.toBeUndefined();
    expect(storage.deletePrivateObject).toHaveBeenCalledWith('medical/test-key-456');
  });
});
