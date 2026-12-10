const DEFAULT_APP_PORT = 3000;

export interface Environment {
  APP_ENV: string;
  APP_HOST: string;
  APP_PORT: number;
  APP_VERSION: string;
  DATABASE_URL: string;
  JWT_ACCESS_SECRET: string;
  JWT_REFRESH_SECRET: string;
  AI_PROVIDER: 'mock' | 'openai';
  AI_REAL_ENABLED: boolean;
  OPENAI_API_KEY: string;
  AI_IDEMPOTENCY_SECRET: string;
  AI_HISTORY_KEY_ID: string;
  AI_HISTORY_KEY_BASE64: string;
  AI_PROVIDER_POLICY_VERSION: string;
  AI_CONTEXT_POLICY_VERSION: string;
  AI_HISTORY_POLICY_VERSION: string;
  NUTRITION_FDC_API_KEY: string;
  AI_PROJECT_MONTH_BUDGET_USD: number;
  AI_PROJECT_DAY_BUDGET_USD: number;
  OTP_PROVIDER: 'mock';
  REGISTRATION_VERIFICATION_MODE: 'required' | 'optional';
  NOTIFICATION_PROVIDER: 'mock';
  PDF_PROVIDER: 'mock' | 'pdfkit';
  MINIO_ROOT_USER: string;
  MINIO_ROOT_PASSWORD: string;
  MINIO_ENDPOINT: string;
  MINIO_PORT: number;
  MINIO_USE_SSL: boolean;
  MINIO_BUCKET: string;
}

function requiredString(
  config: Record<string, unknown>,
  key: string,
  fallback: string,
): string {
  const value = String(config[key] ?? fallback).trim();
  if (value.length === 0) {
    throw new Error(`${key} must not be empty.`);
  }
  return value;
}

function mockProvider(
  config: Record<string, unknown>,
  key: string,
): 'mock' {
  const value = String(config[key] ?? 'mock');
  if (value !== 'mock') {
    throw new Error(`${key} only supports mock during Foundation.`);
  }
  return value;
}

export function validateEnvironment(config: Record<string, unknown>): Environment {
  const aiProvider=config.AI_PROVIDER??'mock';
  if(aiProvider!=='mock'&&aiProvider!=='openai')throw new Error('AI_PROVIDER must be mock or openai.');
  const enabled=String(config.AI_REAL_ENABLED??'false');
  if(!['true','false'].includes(enabled))throw new Error('AI_REAL_ENABLED must be true or false.');
  const month=Number(config.AI_PROJECT_MONTH_BUDGET_USD??10),day=Number(config.AI_PROJECT_DAY_BUDGET_USD??1);
  if(!Number.isFinite(month)||month<0||month>10||!Number.isFinite(day)||day<0||day>2)throw new Error('AI budgets exceed approved limits.');
  const pdfProvider=config.PDF_PROVIDER??'mock';
  if(pdfProvider!=='mock'&&pdfProvider!=='pdfkit')throw new Error('PDF_PROVIDER must be mock or pdfkit.');
  const registrationMode = config.REGISTRATION_VERIFICATION_MODE ?? 'required';
  if (registrationMode !== 'required' && registrationMode !== 'optional') {
    throw new Error('REGISTRATION_VERIFICATION_MODE must be required or optional.');
  }
  const databaseUrl = String(config.DATABASE_URL ?? '');
  if (!databaseUrl.startsWith('postgresql://') && !databaseUrl.startsWith('postgres://')) {
    throw new Error('DATABASE_URL must be a PostgreSQL connection URL.');
  }

  const appPort = Number(config.APP_PORT ?? DEFAULT_APP_PORT);
  if (!Number.isInteger(appPort) || appPort < 1 || appPort > 65_535) {
    throw new Error('APP_PORT must be an integer between 1 and 65535.');
  }

  const minioPort = Number(config.MINIO_PORT ?? 9000);
  if (!Number.isInteger(minioPort) || minioPort < 1 || minioPort > 65_535) {
    throw new Error('MINIO_PORT must be an integer between 1 and 65535.');
  }

  const minioUseSsl = String(config.MINIO_USE_SSL ?? 'false').toLowerCase();
  if (minioUseSsl !== 'true' && minioUseSsl !== 'false') {
    throw new Error('MINIO_USE_SSL must be true or false.');
  }

  return {
    APP_ENV: String(config.APP_ENV ?? 'development'),
    APP_HOST: String(config.APP_HOST ?? '0.0.0.0'),
    APP_PORT: appPort,
    APP_VERSION: String(config.APP_VERSION ?? 'foundation-v0.1'),
    DATABASE_URL: databaseUrl,
    // Keep secret values intact; AuthCrypto owns their readiness checks.
    JWT_ACCESS_SECRET: String(config.JWT_ACCESS_SECRET ?? ''),
    JWT_REFRESH_SECRET: String(config.JWT_REFRESH_SECRET ?? ''),
    AI_PROVIDER: aiProvider,
    AI_REAL_ENABLED: enabled==='true',
    OPENAI_API_KEY: String(config.OPENAI_API_KEY??''),
    AI_IDEMPOTENCY_SECRET: String(config.AI_IDEMPOTENCY_SECRET??''),
    AI_HISTORY_KEY_ID: String(config.AI_HISTORY_KEY_ID??'local-v1'),
    AI_HISTORY_KEY_BASE64: String(config.AI_HISTORY_KEY_BASE64??''),
    AI_PROVIDER_POLICY_VERSION: requiredString(config,'AI_PROVIDER_POLICY_VERSION','openai-terra-privacy-v1'),
    AI_CONTEXT_POLICY_VERSION: requiredString(config,'AI_CONTEXT_POLICY_VERSION','ai-health-context-v1'),
    AI_HISTORY_POLICY_VERSION: requiredString(config,'AI_HISTORY_POLICY_VERSION','ai-history-v1'),
    NUTRITION_FDC_API_KEY: String(config.NUTRITION_FDC_API_KEY??'').trim(),
    AI_PROJECT_MONTH_BUDGET_USD: month,
    AI_PROJECT_DAY_BUDGET_USD: day,
    OTP_PROVIDER: mockProvider(config, 'OTP_PROVIDER'),
    REGISTRATION_VERIFICATION_MODE: registrationMode,
    NOTIFICATION_PROVIDER: mockProvider(config, 'NOTIFICATION_PROVIDER'),
    PDF_PROVIDER: pdfProvider,
    MINIO_ROOT_USER: requiredString(
      config,
      'MINIO_ROOT_USER',
      'healthtrack-local',
    ),
    MINIO_ROOT_PASSWORD: requiredString(
      config,
      'MINIO_ROOT_PASSWORD',
      'local-only-change-me',
    ),
    MINIO_ENDPOINT: requiredString(config, 'MINIO_ENDPOINT', 'localhost'),
    MINIO_PORT: minioPort,
    MINIO_USE_SSL: minioUseSsl === 'true',
    MINIO_BUCKET: requiredString(
      config,
      'MINIO_BUCKET',
      'healthtrack-private',
    ),
  };
}
