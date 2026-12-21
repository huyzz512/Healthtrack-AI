import { ValidationPipe } from '@nestjs/common';
import type { ConsoleLogger, INestApplication } from '@nestjs/common';
import { DocumentBuilder, SwaggerModule } from '@nestjs/swagger';
import type { OpenAPIObject } from '@nestjs/swagger';
import type { ExpressAdapter } from '@nestjs/platform-express';
import { API_PREFIX } from './common/constants/api.constants.js';
import { addSwaggerExamples } from './documentation/swagger-examples.js';
import { ApiExceptionFilter } from './common/filters/api-exception.filter.js';
import { ResponseEnvelopeInterceptor } from './common/interceptors/response-envelope.interceptor.js';
import { healthSyncIngress } from './modules/health-sync/health-sync.ingress.js';
export function configureApplication(app: INestApplication, logger: ConsoleLogger): OpenAPIObject {
  app.setGlobalPrefix(API_PREFIX);
  // Register route-specific sync/profile parsers before the pre-existing
  // 100 KiB JSON cap. The adapter skips bodies already
  // parsed by the matching parser. No new direct Express dependency is needed.
  const adapter = app.getHttpAdapter() as ExpressAdapter;
  const trustProxyRaw = (process.env.APP_TRUST_PROXY ?? '').trim().toLowerCase();
  if (trustProxyRaw === 'true') {
    adapter.getInstance().set('trust proxy', true);
  } else if (/^\d+$/.test(trustProxyRaw) && Number(trustProxyRaw) > 0) {
    adapter.getInstance().set('trust proxy', Number(trustProxyRaw));
  }
  app.use(healthSyncIngress());
  adapter.useBodyParser('json', false, {
    limit: 1048576,
    type: request => /^\/api\/v1\/health-sync(?:\/|\?|$)/i.test(request.url ?? '') && /^application\/json(?:;|$)/i.test(request.headers['content-type'] ?? ''),
  });
  adapter.useBodyParser('json', false, {
    limit: 256 * 1024,
    type: request => /^\/api\/v1\/health-profile\/?(?:\?|$)/.test(request.url ?? '') && /^application\/json(?:;|$)/i.test(request.headers['content-type'] ?? ''),
  });
  adapter.useBodyParser('json', false, { limit: 100 * 1024 });
  app.useGlobalPipes(new ValidationPipe({
    forbidNonWhitelisted: true,
    transform: true,
    whitelist: true,
    validationError: { target: false, value: false },
  }));
  app.useGlobalFilters(new ApiExceptionFilter(logger));
  app.useGlobalInterceptors(new ResponseEnvelopeInterceptor());
  const origins = (process.env.APP_CORS_ORIGINS ?? 'http://localhost:3000')
    .split(',')
    .map((origin) => origin.trim())
    .filter(Boolean);
  app.enableCors({ credentials: false, origin: origins });
  const swaggerConfig = new DocumentBuilder()
    .setTitle('HealthTrack AI API')
    .setDescription('Foundation health; Backend Phase 1 Auth/Users and Phase 2 Health Profile/Medical Records: Android review pending (CCR-002/CCR-003). Phase 3 Body Metrics/Vital Signs: CCR-004 and DB-P3-001 approved by Backend and Android. Phase 4 Reminders/Water: CCR-005 and DB-P4-001 approved by Backend and Android; runtime integration pending. Phase 5 Nutrition/Mood: CCR-006 and DB-P5-001 approved by Backend and Android; runtime integration pending. CCR-007 optional registration and voluntary Account contact verification approved by both owners; real OTP delivery remains mock-only. Phase 6 Health Connect: CCR-008, DB-P6-001 and ADR-009 approved by Backend and Android; nine private sync/import operations, nanosecond source instants and separate typed records; Android/device acceptance pending. Activity & Goals: CCR-009, DB-ACT-001 and ADR-010 approved by Backend and Android; eighteen private operations, single-source observed progress, versioned goals and labeled MOCK suggestions; joint acceptance pending. Phase 8 Dashboard/Analytics/Reports: CCR-010, DB-P8-001, ADR-011 and DR-002 approved; eight private APIs, source-scoped daily aggregates and local private PDF generation; Android/device and joint acceptance pending. Phase 9 AI Assistant: CCR-011, DB-P9-001, ADR-012 and DR-003 approved; eleven private APIs, explicit scoped consent, temporary or encrypted opt-in history, and capped real OpenAI Responses calls; Android/device and joint acceptance pending. Phase 10 Smart Alerts: Backend implementation authorized under CCR-012/DB-P10-001/ADR-013; eight private APIs for configured personal INFO thresholds and source evidence; Android review/joint acceptance pending.')
    .setVersion(process.env.APP_VERSION ?? 'foundation-v0.1')
    .addBearerAuth()
    .build();
  const document = SwaggerModule.createDocument(app, swaggerConfig);
  addSwaggerExamples(document);
  const swaggerEnabled =
    process.env.APP_SWAGGER_ENABLED === 'true' ||
    (process.env.APP_SWAGGER_ENABLED !== 'false' &&
      process.env.NODE_ENV !== 'production' &&
      process.env.APP_ENV !== 'production');
  if (swaggerEnabled) {
    SwaggerModule.setup('api/docs', app, document);
  }
  return document;
}
