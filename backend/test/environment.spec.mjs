import 'reflect-metadata';
import { randomBytes } from 'node:crypto';
import { mkdtemp, writeFile, unlink, rmdir } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { jest } from '@jest/globals';
import { Test } from '@nestjs/testing';
import { ConfigModule, ConfigService } from '@nestjs/config';
import { validateEnvironment } from '../dist/config/environment.js';
import { AuthCrypto } from '../dist/modules/auth/auth.crypto.js';

const access = randomBytes(48).toString('hex');
const refresh = randomBytes(48).toString('hex');
let directory, envFile, module;

beforeEach(async () => {
  jest.replaceProperty(process, 'env', { ...process.env });
  delete process.env.JWT_ACCESS_SECRET;
  delete process.env.JWT_REFRESH_SECRET;
  directory = await mkdtemp(join(tmpdir(), 'healthtrack-config-'));
  envFile = join(directory, '.env');
});

afterEach(async () => {
  await module?.close();
  module = undefined;
  await unlink(envFile);
  await rmdir(directory);
  jest.restoreAllMocks();
});

async function loadConfig(secrets) {
  await writeFile(envFile, [
    'DATABASE_URL=postgresql://example.invalid/synthetic',
    ...Object.entries(secrets).map(([key, value]) => `${key}=${value}`),
  ].join('\n'));
  module = await Test.createTestingModule({
    imports: [ConfigModule.forRoot({
      cache: true,
      envFilePath: [envFile],
      isGlobal: true,
      validate: validateEnvironment,
    })],
    providers: [AuthCrypto],
  }).compile();
  return module.get(AuthCrypto);
}

describe('JWT configuration loaded from an env file', () => {
  it('makes both file-only secrets available to AuthCrypto', async () => {
    const crypto = await loadConfig({ JWT_ACCESS_SECRET: access, JWT_REFRESH_SECRET: refresh });
    const config = module.get(ConfigService);
    expect(config.get('JWT_ACCESS_SECRET') === access).toBe(true);
    expect(config.get('JWT_REFRESH_SECRET') === refresh).toBe(true);
    expect(() => crypto.ready()).not.toThrow();
    const principal = {
      userId: '11111111-1111-4111-8111-111111111111',
      familyId: '22222222-2222-4222-8222-222222222222',
    };
    const now = new Date('2026-12-04T00:00:00Z');
    expect(crypto.verifyAccess(crypto.access(principal, now), now)).toEqual(principal);
  });

  it.each([
    ['missing', {}],
    ['short access secret', { JWT_ACCESS_SECRET: 'short', JWT_REFRESH_SECRET: refresh }],
    ['short refresh secret', { JWT_ACCESS_SECRET: access, JWT_REFRESH_SECRET: 'short' }],
    ['placeholder', { JWT_ACCESS_SECRET: 'replace-with-at-least-32-random-characters', JWT_REFRESH_SECRET: refresh }],
    ['identical', { JWT_ACCESS_SECRET: access, JWT_REFRESH_SECRET: access }],
  ])('retains the existing 503 rejection for %s secrets', async (_label, secrets) => {
    const crypto = await loadConfig(secrets);
    expect(() => crypto.ready()).toThrow(expect.objectContaining({
      status: 503,
      response: expect.objectContaining({ code: 'AUTH_CONFIGURATION_UNAVAILABLE' }),
    }));
  });
});
