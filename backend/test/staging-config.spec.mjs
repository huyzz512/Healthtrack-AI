import { randomBytes } from 'node:crypto';
import { checkStagingConfig } from '../scripts/lib/staging-config.mjs';

const valid = () => ({
  APP_ENV: 'staging', APP_HOST: '127.0.0.1', APP_VERSION: 'synthetic', APP_CORS_ORIGINS: 'https://staging.example.test',
  DATABASE_URL: `postgresql://synthetic:${randomBytes(32).toString('hex')}@localhost:5432/synthetic`,
  JWT_ACCESS_SECRET: randomBytes(32).toString('hex'), JWT_REFRESH_SECRET: randomBytes(32).toString('hex'),
  AI_IDEMPOTENCY_SECRET: randomBytes(32).toString('hex'), AI_HISTORY_KEY_BASE64: randomBytes(32).toString('base64'), AI_HISTORY_KEY_ID: 'staging-v1',
  AI_PROVIDER: 'mock', AI_REAL_ENABLED: 'false', AI_PROJECT_DAY_BUDGET_USD: '0', AI_PROJECT_MONTH_BUDGET_USD: '0',
  OTP_PROVIDER: 'mock', REGISTRATION_VERIFICATION_MODE: 'optional', NOTIFICATION_PROVIDER: 'mock', PDF_PROVIDER: 'pdfkit',
  MINIO_ROOT_USER: 'scoped-id', MINIO_ROOT_PASSWORD: randomBytes(32).toString('hex'), MINIO_ENDPOINT: 'localhost', MINIO_BUCKET: 'synthetic-staging',
});
test('valid isolated staging configuration passes without network access', () => expect(checkStagingConfig(valid())).toEqual([]));
test.each([
  ['APP_HOST', '0.0.0.0'], ['APP_CORS_ORIGINS', '*'], ['APP_CORS_ORIGINS', 'http://staging.example.test'],
  ['JWT_ACCESS_SECRET', 'replace-with-a-long-but-unsafe-placeholder'], ['AI_HISTORY_KEY_BASE64', 'bad'],
  ['AI_PROVIDER', 'openai'], ['OPENAI_API_KEY', 'sensitive-marker'], ['AI_PROJECT_DAY_BUDGET_USD', '1'],
  ['PDF_PROVIDER', 'mock'], ['MINIO_ENDPOINT', 'external.example.test'],
])('reject unsafe setting %s without returning its value', (key, value) => {
  const errors = checkStagingConfig({ ...valid(), [key]: value });
  expect(errors.length).toBeGreaterThan(0); expect(JSON.stringify(errors)).not.toContain(value);
});
test('reject secret reuse and remote database without certificate verification', () => {
  const config = valid(); config.JWT_REFRESH_SECRET = config.JWT_ACCESS_SECRET;
  config.DATABASE_URL = config.DATABASE_URL.replace('@localhost', '@db.example.test');
  expect(checkStagingConfig(config)).toEqual(expect.arrayContaining(['SECRET_SEPARATION', 'DATABASE_TLS']));
  config.JWT_REFRESH_SECRET = randomBytes(32).toString('hex'); config.DATABASE_URL += '?sslmode=verify-full';
  expect(checkStagingConfig(config)).toEqual([]);
});
