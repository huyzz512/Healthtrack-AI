import { Global, Module } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { PdfFontAssets,PdfKitRenderer } from './pdf/pdfkit.renderer.js';

import { MockAIProvider } from './ai/mock-ai.provider.js';
import { OpenAiProvider,AI_HTTP } from './ai/openai.provider.js';
import { MockNotificationProvider } from './notifications/mock-notification.provider.js';
import { MockOTPProvider } from './otp/mock-otp.provider.js';
import { MockPdfRenderer } from './pdf/mock-pdf.renderer.js';
import {
  AI_PROVIDER,
  FILE_STORAGE,
  NOTIFICATION_PROVIDER,
  OTP_PROVIDER,
  PDF_RENDERER,
} from './provider.tokens.js';
import { S3FileStorage } from './storage/s3-file.storage.js';

const providerBindings = [
  { provide: AI_PROVIDER, inject:[ConfigService,MockAIProvider,OpenAiProvider],useFactory:(config:ConfigService,mock:MockAIProvider,real:OpenAiProvider)=>config.get('AI_PROVIDER')==='openai'?real:mock },
  { provide: FILE_STORAGE, useExisting: S3FileStorage },
  { provide: OTP_PROVIDER, useExisting: MockOTPProvider },
  { provide: NOTIFICATION_PROVIDER, useExisting: MockNotificationProvider },
  { provide: PDF_RENDERER, inject:[ConfigService,MockPdfRenderer,PdfKitRenderer], useFactory:(config:ConfigService,mock:MockPdfRenderer,pdf:PdfKitRenderer)=>config.get('PDF_PROVIDER')==='pdfkit'?pdf:mock },
];

@Global()
@Module({
  exports: [
    AI_PROVIDER,
    FILE_STORAGE,
    OTP_PROVIDER,
    NOTIFICATION_PROVIDER,
    PDF_RENDERER,
  ],
  providers: [
    PdfFontAssets,
    PdfKitRenderer,
    MockAIProvider,
    OpenAiProvider,
    {provide:AI_HTTP,useValue:globalThis.fetch},
    S3FileStorage,
    MockOTPProvider,
    MockNotificationProvider,
    MockPdfRenderer,
    ...providerBindings,
  ],
})
export class ProviderModule {}
