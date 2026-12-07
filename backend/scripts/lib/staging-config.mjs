import { validateEnvironment } from '../../dist/config/environment.js';

// Offline deployment gate. Never returns configuration values or makes network calls.
export function checkStagingConfig(raw) {
  const errors = [];
  const require = (ok, key) => { if (!ok) errors.push(key); };
  try { validateEnvironment(raw); } catch { errors.push('ENVIRONMENT_INVALID'); }
  require(raw.APP_ENV === 'staging', 'APP_ENV');
  require(raw.APP_HOST === '127.0.0.1', 'APP_HOST');
  require(Boolean(raw.APP_VERSION?.trim()), 'APP_VERSION');
  const origins = String(raw.APP_CORS_ORIGINS ?? '').split(',');
  require(origins.length > 0 && origins.every(value => {
    try { const url = new URL(value.trim()); return url.protocol === 'https:' && url.origin === value.trim() && !url.username && !url.password; }
    catch { return false; }
  }), 'APP_CORS_ORIGINS');
  const strong = value => typeof value === 'string' && Buffer.byteLength(value) >= 32 && !/replace|change-me|example|local-only/i.test(value);
  const secrets = ['JWT_ACCESS_SECRET', 'JWT_REFRESH_SECRET', 'AI_IDEMPOTENCY_SECRET'];
  for (const name of secrets) require(strong(raw[name]), name);
  require(new Set(secrets.map(name => raw[name])).size === secrets.length, 'SECRET_SEPARATION');
  const history = String(raw.AI_HISTORY_KEY_BASE64 ?? ''), bytes = Buffer.from(history, 'base64');
  require(bytes.length === 32 && bytes.toString('base64') === history && new Set(bytes).size > 1, 'AI_HISTORY_KEY_BASE64');
  require(/^[a-zA-Z0-9_-]{1,50}$/.test(raw.AI_HISTORY_KEY_ID ?? ''), 'AI_HISTORY_KEY_ID');
  // Phase 11 staging preparation is synthetic and cannot spend provider credit.
  require(raw.AI_PROVIDER === 'mock' && String(raw.AI_REAL_ENABLED) === 'false' && !raw.OPENAI_API_KEY, 'AI_OFFLINE_ONLY');
  require(Number(raw.AI_PROJECT_DAY_BUDGET_USD) === 0 && Number(raw.AI_PROJECT_MONTH_BUDGET_USD) === 0, 'AI_ZERO_BUDGET');
  require(raw.OTP_PROVIDER === 'mock' && raw.REGISTRATION_VERIFICATION_MODE === 'optional', 'SYNTHETIC_REGISTRATION');
  require(raw.NOTIFICATION_PROVIDER === 'mock', 'NOTIFICATION_PROVIDER');
  require(raw.PDF_PROVIDER === 'pdfkit', 'PDF_PROVIDER');
  try {
    const url = new URL(raw.DATABASE_URL);
    const local = ['localhost', '127.0.0.1', '[::1]'].includes(url.hostname);
    require(['postgres:', 'postgresql:'].includes(url.protocol) && Boolean(url.username) && strong(decodeURIComponent(url.password)), 'DATABASE_CREDENTIALS');
    require(local || url.searchParams.get('sslmode') === 'verify-full', 'DATABASE_TLS');
  } catch { errors.push('DATABASE_URL'); }
  require(Boolean(raw.MINIO_ROOT_USER) && !/healthtrack-local|replace/i.test(raw.MINIO_ROOT_USER), 'MINIO_ROOT_USER');
  require(strong(raw.MINIO_ROOT_PASSWORD), 'MINIO_ROOT_PASSWORD');
  const localStorage = ['localhost', '127.0.0.1', '::1'].includes(raw.MINIO_ENDPOINT);
  require(Boolean(raw.MINIO_ENDPOINT) && (localStorage || String(raw.MINIO_USE_SSL) === 'true'), 'STORAGE_TLS');
  require(Boolean(raw.MINIO_BUCKET) && raw.MINIO_BUCKET !== 'healthtrack-private', 'DEDICATED_STAGING_BUCKET');
  return [...new Set(errors)];
}
