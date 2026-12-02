import { randomBytes, randomUUID } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import { jest } from '@jest/globals';
import { Test } from '@nestjs/testing';
import { ConfigService } from '@nestjs/config';
import { memoryAuth } from './support/memory-auth.mjs';
import { configureApplication } from '../dist/app.setup.js';
import { validateEnvironment } from '../dist/config/environment.js';
import { AuthApplicationService } from '../dist/modules/auth/auth.service.js';
import { AuthCrypto } from '../dist/modules/auth/auth.crypto.js';
import { AuthClock, AuthRepository } from '../dist/modules/auth/auth.port.js';
import { AccountUnitOfWork } from '../dist/modules/users/account.port.js';
import { AuthController, UsersController } from '../dist/modules/auth/auth.controller.js';
import { AccessGuard, AuthThrottleGuard } from '../dist/modules/auth/auth.guard.js';
import { OTP_PROVIDER } from '../dist/infrastructure/providers/provider.tokens.js';

const password = 'Testing!234';
let app, auth, memory, clock, crypto, config, sent, failDelivery, base, logger;
const errorCode = code => expect.objectContaining({ response: expect.objectContaining({ code }) });
async function http(path, body, token, method = 'POST') {
  const r = await fetch(`${base}/api/v1/${path}`, { method, headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) }, ...(body !== undefined ? { body: JSON.stringify(body) } : {}) });
  return { status: r.status, headers: r.headers, body: r.status === 204 ? null : await r.json() };
}
async function active(identity = { email: `optional-${randomUUID()}@example.test` }) {
  const registration = await auth.register({ ...identity, fullName: 'Optional Person', password, confirmPassword: password });
  const session = await auth.login({ ...identity, password });
  return { ...identity, registration, session, principal: await auth.authenticate(session.accessToken) };
}
beforeEach(async () => {
  let instant = Date.parse('2026-12-02T03:00:00Z');
  clock = { now: () => new Date(instant), advance: ms => { instant += ms; } };
  config = new ConfigService({ REGISTRATION_VERIFICATION_MODE: 'optional', JWT_ACCESS_SECRET: randomBytes(48).toString('hex'), JWT_REFRESH_SECRET: randomBytes(48).toString('hex') });
  memory = memoryAuth(clock); sent = []; failDelivery = false; crypto = new AuthCrypto(config); logger = { error: jest.fn() };
  const module = await Test.createTestingModule({
    controllers: [AuthController, UsersController],
    providers: [AuthApplicationService, AccessGuard, AuthThrottleGuard,
      { provide: ConfigService, useValue: config }, { provide: AccountUnitOfWork, useValue: memory.uow },
      { provide: AuthRepository, useValue: memory.repository }, { provide: AuthClock, useValue: clock },
      { provide: AuthCrypto, useValue: crypto },
      { provide: OTP_PROVIDER, useValue: { async deliver(request) { sent.push(request); if (failDelivery) throw new Error('provider-secret'); return { accepted: true, provider: 'test-only', messageId: 'test' }; } } },
    ],
  }).compile();
  app = module.createNestApplication({ logger: false }); configureApplication(app, logger);
  await app.listen(0, '127.0.0.1'); base = await app.getUrl(); auth = module.get(AuthApplicationService);
});
afterEach(async () => { await app?.close(); });

describe('CCR-007 optional registration and owner-scoped contact verification', () => {
  it.each([{ email: 'optional@example.test' }, { phone: '0912345678' }])('registers %j without OTP or a session and preserves honest contact status', async identity => {
    failDelivery = true;
    const result = await http('auth/register', { ...identity, fullName: 'Optional User', password, confirmPassword: password });
    expect(result.status).toBe(201);
    expect(result.body).toEqual({ data: { verificationRequired: false, challenge: null } });
    expect(result.headers.get('cache-control')).toBe('no-store');
    expect(sent).toHaveLength(0); expect(memory.state.challenges.size).toBe(0); expect(memory.state.tokens.size).toBe(0);
    const account = [...memory.state.accounts.values()][0];
    expect(account).toMatchObject({ status: 'ACTIVE', emailVerifiedAt: null, phoneVerifiedAt: null });
    expect(account.credential.passwordHash).toMatch(/^\$argon2id\$/);
    const login = await auth.login({ ...identity, password });
    const rotated = await auth.refresh(login.refreshToken);
    const me = await http('users/me', undefined, rotated.accessToken, 'GET');
    expect(me.status).toBe(200); expect(me.body.data.emailVerifiedAt).toBeNull(); expect(me.body.data.phoneVerifiedAt).toBeNull();
  });
  it('defaults to required and rejects invalid configuration values', () => {
    const input = { DATABASE_URL: 'postgresql://example.invalid/synthetic' };
    expect(validateEnvironment(input).REGISTRATION_VERIFICATION_MODE).toBe('required');
    expect(validateEnvironment({ ...input, REGISTRATION_VERIFICATION_MODE: 'optional' }).REGISTRATION_VERIFICATION_MODE).toBe('optional');
    for (const value of ['', 'false', true, 'OPTIONAL', 'anything']) expect(() => validateEnvironment({ ...input, REGISTRATION_VERIFICATION_MODE: value })).toThrow('REGISTRATION_VERIFICATION_MODE');
  });
  it('restores required mode for new accounts only and does not promote old pending accounts', async () => {
    const old = await active();
    config.set('REGISTRATION_VERIFICATION_MODE', 'required');
    const email = 'pending@example.test';
    const result = await auth.register({ email, fullName: 'Pending User', password, confirmPassword: password });
    expect(result.verificationRequired).toBe(true); expect(result.challenge.challengeId).toBeDefined();
    config.set('REGISTRATION_VERIFICATION_MODE', 'optional');
    await expect(auth.login({ email, password })).rejects.toEqual(errorCode('AUTH_ACCOUNT_UNVERIFIED'));
    await expect(auth.register({ email, fullName: 'Overwrite User', password, confirmPassword: password })).rejects.toEqual(errorCode('AUTH_IDENTITY_UNAVAILABLE'));
    expect((await auth.login({ email: old.email, password })).tokenType).toBe('Bearer');
    await auth.verifyOtp(result.challenge.challengeId, sent.at(-1).code);
    expect((await auth.login({ email, password })).tokenType).toBe('Bearer');
  });
  it('retains validation, uniqueness and login lockout in optional mode', async () => {
    expect((await http('auth/register', { email: 'bad', fullName: 'N', password: 'weak', confirmPassword: 'weak' })).status).toBe(400);
    const u = await active();
    await expect(auth.register({ email: u.email, fullName: 'Other Name', password, confirmPassword: password })).rejects.toEqual(errorCode('AUTH_IDENTITY_UNAVAILABLE'));
    for (let i = 0; i < 4; i++) await expect(auth.login({ email: u.email, password: 'Wrong!234' })).rejects.toEqual(errorCode('AUTH_INVALID_CREDENTIALS'));
    await expect(auth.login({ email: u.email, password: 'Wrong!234' })).rejects.toEqual(errorCode('AUTH_ACCOUNT_LOCKED'));
    await expect(auth.login({ email: u.email, password })).rejects.toEqual(errorCode('AUTH_ACCOUNT_LOCKED'));
    expect(memory.state.challenges.size).toBe(0);
  });
  it.each([{ email: 'verify@example.test' }, { phone: '0912345678' }])('verifies %j without changing credentials or sessions', async identity => {
    const u = await active(identity); const before = structuredClone(memory.state.accounts.get(u.principal.userId));
    const c = await auth.requestContactVerification(u.principal); const code = sent.at(-1).code;
    expect(await auth.requestContactVerification(u.principal)).toEqual(c); expect(sent).toHaveLength(1);
    await expect(auth.verifyOtp(c.challengeId, code)).rejects.toEqual(errorCode('AUTH_OTP_INVALID'));
    await expect(auth.resendOtp(c.challengeId)).rejects.toEqual(errorCode('AUTH_OTP_INVALID'));
    expect(await auth.confirmContactVerification(u.principal, c.challengeId, code)).toEqual({ verified: true });
    const account = memory.state.accounts.get(u.principal.userId);
    expect(account.credential).toEqual(before.credential); expect(account.status).toBe('ACTIVE');
    expect(account[identity.email ? 'emailVerifiedAt' : 'phoneVerifiedAt']).toEqual(clock.now());
    expect(account[identity.email ? 'phoneVerifiedAt' : 'emailVerifiedAt']).toBeNull();
    expect((await auth.authenticate(u.session.accessToken)).userId).toBe(account.id);
    expect((await auth.refresh(u.session.refreshToken)).tokenType).toBe('Bearer');
    await expect(auth.confirmContactVerification(u.principal, c.challengeId, code)).rejects.toEqual(errorCode('AUTH_CONTACT_ALREADY_VERIFIED'));
    await expect(auth.requestContactVerification(u.principal)).rejects.toEqual(errorCode('AUTH_CONTACT_ALREADY_VERIFIED'));
    await expect(auth.resendContactVerification(u.principal, c.challengeId)).rejects.toEqual(errorCode('AUTH_CONTACT_ALREADY_VERIFIED'));
  });
  it('checks HTTP authentication, extra fields, ownership, purpose and no-store responses', async () => {
    const a = await active(); const b = await active();
    expect((await http('auth/contact-verification/request', {})).status).toBe(401);
    for (const body of [{ userId: b.principal.userId }, { email: b.email }, { channel: 'EMAIL' }]) expect((await http('auth/contact-verification/request', body, a.session.accessToken)).status).toBe(400);
    const requested = await http('auth/contact-verification/request', {}, a.session.accessToken);
    expect(requested.status).toBe(200); expect(requested.headers.get('cache-control')).toBe('no-store');
    const c = requested.body.data; const code = sent.at(-1).code;
    for (const endpoint of ['resend', 'confirm']) {
      const result = await http(`auth/contact-verification/${endpoint}`, { challengeId: c.challengeId, ...(endpoint === 'confirm' ? { code } : {}) }, b.session.accessToken);
      expect(result).toMatchObject({ status: 422, body: { error: { code: 'AUTH_OTP_INVALID', details: null } } });
    }
    expect(memory.state.challenges.get(c.challengeId).failedAttempts).toBe(0);
    const wrongPurpose = { ...structuredClone(memory.state.challenges.get(c.challengeId)), id: randomUUID(), purpose: 'PASSWORD_RESET' };
    memory.state.challenges.set(wrongPurpose.id, wrongPurpose);
    await expect(auth.confirmContactVerification(a.principal, wrongPurpose.id, code)).rejects.toEqual(errorCode('AUTH_OTP_INVALID'));
    expect((await http('auth/contact-verification/confirm', { challengeId: c.challengeId, code, userId: a.principal.userId }, a.session.accessToken)).status).toBe(400);
    expect((await http('auth/contact-verification/confirm', { challengeId: c.challengeId, code }, a.session.accessToken)).status).toBe(200);
    expect((await http('users/me', undefined, a.session.accessToken, 'GET')).body.data.emailVerifiedAt).toBe(clock.now().toISOString());
    expect(logger.error.mock.calls.length).toBeGreaterThan(0);
    const logged = JSON.stringify(logger.error.mock.calls);
    for (const secret of [password, code, a.email, b.email, a.session.accessToken, c.challengeId]) expect(logged).not.toContain(secret);
    for (const [entry] of logger.error.mock.calls) expect(Object.keys(entry).sort()).toEqual(['code', 'method', 'path', 'status', 'traceId']);
  });
  it('enforces failed attempts, expiry, cooldown and persistent resend budgets', async () => {
    const u = await active(); const c = await auth.requestContactVerification(u.principal);
    const originalCode = sent.at(-1).code; const wrong = originalCode === '000000' ? '000001' : '000000';
    for (let i = 0; i < 5; i++) await expect(auth.confirmContactVerification(u.principal, c.challengeId, wrong)).rejects.toEqual(errorCode('AUTH_OTP_INVALID'));
    expect(memory.state.challenges.get(c.challengeId).failedAttempts).toBe(5);
    await expect(auth.confirmContactVerification(u.principal, c.challengeId, originalCode)).rejects.toEqual(errorCode('AUTH_OTP_ATTEMPTS_EXCEEDED'));
    expect(await auth.requestContactVerification(u.principal)).toEqual(c);
    const cooldown = await http('auth/contact-verification/resend', { challengeId: c.challengeId }, u.session.accessToken);
    expect(cooldown.status).toBe(429); expect(cooldown.headers.get('retry-after')).toBe('60');
    for (let i = 0; i < 3; i++) { clock.advance(60_000); await auth.resendContactVerification(u.principal, c.challengeId); }
    expect(memory.state.challenges.get(c.challengeId).failedAttempts).toBe(0);
    await expect(auth.resendContactVerification(u.principal, c.challengeId)).rejects.toEqual(errorCode('AUTH_OTP_RESEND_LIMIT'));
    if (originalCode !== sent.at(-1).code) await expect(auth.confirmContactVerification(u.principal, c.challengeId, originalCode)).rejects.toEqual(errorCode('AUTH_OTP_INVALID'));
    clock.advance(300_000);
    await expect(auth.confirmContactVerification(u.principal, c.challengeId, sent.at(-1).code)).rejects.toEqual(errorCode('AUTH_OTP_EXPIRED'));
    clock.advance(599_999);
    expect((await auth.requestContactVerification(u.principal)).challengeId).toBe(c.challengeId);
    clock.advance(1);
    const fresh = await auth.requestContactVerification(u.principal);
    expect(fresh.challengeId).not.toBe(c.challengeId); expect(fresh.resendsRemaining).toBe(3);
    await expect(auth.resendContactVerification(u.principal, c.challengeId)).rejects.toEqual(errorCode('AUTH_OTP_INVALID'));
    expect(memory.state.accounts.get(u.principal.userId).status).toBe('ACTIVE');
  });
  it('keeps the account usable after failed delivery and allows a controlled resend', async () => {
    const u = await active(); failDelivery = true;
    const result = await http('auth/contact-verification/request', {}, u.session.accessToken);
    expect(result.status).toBe(503); const id = result.body.error.details.challengeId;
    expect(memory.state.challenges.get(id).invalidatedAt).toEqual(clock.now());
    expect((await auth.requestContactVerification(u.principal)).challengeId).toBe(id); expect(sent).toHaveLength(1);
    await expect(auth.confirmContactVerification(u.principal, id, sent.at(-1).code)).rejects.toEqual(errorCode('AUTH_OTP_INVALID'));
    clock.advance(60_000);
    await expect(auth.resendContactVerification(u.principal, id)).rejects.toEqual(errorCode('AUTH_OTP_UNAVAILABLE'));
    expect(memory.state.challenges.get(id).resendCount).toBe(1);
    failDelivery = false; clock.advance(60_000);
    await auth.resendContactVerification(u.principal, id);
    await auth.confirmContactVerification(u.principal, id, sent.at(-1).code);
    expect((await auth.getMe(u.principal)).emailVerifiedAt).toBe(clock.now().toISOString());
    expect(JSON.stringify(logger.error.mock.calls)).not.toContain('provider-secret');
  });
  it('serializes repeated requests and confirmations', async () => {
    const u = await active();
    const requests = await Promise.all([auth.requestContactVerification(u.principal), auth.requestContactVerification(u.principal)]);
    expect(requests[0]).toEqual(requests[1]); expect(sent).toHaveLength(1);
    const id = requests[0].challengeId; const code = sent.at(-1).code;
    const results = await Promise.allSettled([auth.confirmContactVerification(u.principal, id, code), auth.confirmContactVerification(u.principal, id, code)]);
    expect(results.filter(r => r.status === 'fulfilled')).toHaveLength(1);
    expect(results.find(r => r.status === 'rejected').reason).toEqual(errorCode('AUTH_CONTACT_ALREADY_VERIFIED'));
  });
  it.each(['LOCKED', 'DISABLED', 'DELETED', 'REVOKED'])('rechecks %s inside each verification operation', async state => {
    const u = await active(); const c = await auth.requestContactVerification(u.principal); const code = sent.at(-1).code;
    const account = memory.state.accounts.get(u.principal.userId);
    if (state === 'DELETED') account.deletedAt = clock.now();
    else if (state === 'REVOKED') await auth.logout(u.principal, 'ALL');
    else account.status = state;
    for (const action of [() => auth.requestContactVerification(u.principal), () => auth.resendContactVerification(u.principal, c.challengeId), () => auth.confirmContactVerification(u.principal, c.challengeId, code)]) await expect(action()).rejects.toBeDefined();
    expect(account.emailVerifiedAt).toBeNull(); expect(memory.state.challenges.get(c.challengeId).consumedAt).toBeNull();
  });
  it('blocks recovery until verified, including an already-issued valid recovery handle', async () => {
    const u = await active(); const decoy = await auth.forgotPassword({ email: u.email }); expect(sent).toHaveLength(0);
    await expect(auth.resetPassword({ challengeId: decoy.challengeId, code: '123456', password, confirmPassword: password })).rejects.toEqual(errorCode('AUTH_OTP_INVALID'));
    const c = await auth.requestContactVerification(u.principal); await auth.confirmContactVerification(u.principal, c.challengeId, sent.at(-1).code);
    const real = await auth.forgotPassword({ email: u.email }); const code = sent.at(-1).code;
    memory.state.accounts.get(u.principal.userId).emailVerifiedAt = null;
    await expect(auth.resetPassword({ challengeId: real.challengeId, code, password, confirmPassword: password })).rejects.toEqual(errorCode('AUTH_OTP_INVALID'));
    memory.state.accounts.get(u.principal.userId).emailVerifiedAt = clock.now();
    await auth.resetPassword({ challengeId: real.challengeId, code, password: 'Changed!234', confirmPassword: 'Changed!234' });
    await expect(auth.authenticate(u.session.accessToken)).rejects.toEqual(errorCode('AUTH_TOKEN_INVALID'));
    expect((await auth.login({ email: u.email, password: 'Changed!234' })).tokenType).toBe('Bearer');
  });
  it('documents the response and protected operations in OpenAPI and fixtures', async () => {
    const spec = await (await fetch(`${base}/api/docs-json`)).json();
    const fixtures = JSON.parse(await readFile(new URL('./fixtures/auth-contract.json', import.meta.url), 'utf8'));
    expect(spec.paths['/api/v1/auth/register'].post.responses['201'].content['application/json'].schema.$ref).toBe('#/components/schemas/RegistrationEnvelopeDto');
    for (const suffix of ['request', 'resend', 'confirm']) expect(spec.paths[`/api/v1/auth/contact-verification/${suffix}`].post.security).toEqual([{ bearer: [] }]);
    expect(spec.components.schemas.RegistrationResponseDto.required.sort()).toEqual(['challenge', 'verificationRequired']);
    const u = await active(); expect({ data: u.registration }).toEqual(fixtures.optionalRegistrationResponse);
    expect(Object.keys(await auth.requestContactVerification(u.principal)).sort()).toEqual(Object.keys(fixtures.contactVerificationResponse.data).sort());
  });
});
