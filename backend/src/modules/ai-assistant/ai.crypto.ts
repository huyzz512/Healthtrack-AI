import { Inject, Injectable } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { createHmac, timingSafeEqual, randomBytes, createCipheriv, createDecipheriv } from 'node:crypto';
import { CONTEXT_POLICY, HISTORY_POLICY, PROVIDER_POLICY, fail } from './ai.policy.js';
export function canonical(value: unknown): string {
  if (Array.isArray(value))
    return '[' + value.map(canonical).join(',') + ']';
  if (value && typeof value === 'object')
    return '{' + Object.entries(value).filter(([, v]) => v !== undefined).sort(([a], [b]) => a.localeCompare(b)).map(([k, v]) => JSON.stringify(k) + ':' + canonical(v)).join(',') + '}';
  return JSON.stringify(value);
}
@Injectable()
export class AiCrypto {
  constructor(
    @Inject(ConfigService)
    private readonly config: ConfigService) { }
  get providerPolicy() { return this.config.get<string>('AI_PROVIDER_POLICY_VERSION') ?? PROVIDER_POLICY; }
  get contextPolicy() { return this.config.get<string>('AI_CONTEXT_POLICY_VERSION') ?? CONTEXT_POLICY; }
  get historyPolicy() { return this.config.get<string>('AI_HISTORY_POLICY_VERSION') ?? HISTORY_POLICY; }
  get keyId() { return this.config.get<string>('AI_HISTORY_KEY_ID') ?? 'local-v1'; }
  private secret() {
    const key = this.config.get<string>('AI_IDEMPOTENCY_SECRET') ?? '';
    if (Buffer.byteLength(key) < 32)
      return fail(503, 'AI_PROVIDER_UNAVAILABLE');
    return key;
  }
  hmac(value: unknown) { return createHmac('sha256', this.secret()).update(canonical(value)).digest('hex'); }
  pack(value: unknown) {
    const data = Buffer.from(canonical(value)).toString('base64url');
    return data + '.' + this.hmac(data);
  }
  unpack(value: unknown): Record<string, unknown> {
    if (typeof value !== 'string' || value.length > 2048)
      return fail(409, 'AI_CONTEXT_CHANGED');
    const [data, signature, ...rest] = value.split('.');
    if (!data || !signature || rest.length || !/^[a-f0-9]{64}$/.test(signature))
      return fail(409, 'AI_CONTEXT_CHANGED');
    if (!timingSafeEqual(Buffer.from(signature, 'hex'), Buffer.from(this.hmac(data), 'hex')))
      return fail(409, 'AI_CONTEXT_CHANGED');
    try {
      const parsed = JSON.parse(Buffer.from(data, 'base64url').toString('utf8')) as unknown;
      if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed))
        return fail(409, 'AI_CONTEXT_CHANGED');
      return parsed as Record<string, unknown>;
    }
    catch {
      return fail(409, 'AI_CONTEXT_CHANGED');
    }
  }
  private historyKey() {
    const value = this.config.get<string>('AI_HISTORY_KEY_BASE64') ?? '', key = Buffer.from(value, 'base64');
    if (key.length !== 32 || key.toString('base64') !== value || !/^[a-zA-Z0-9_-]{1,50}$/.test(this.keyId))
      return fail(503, 'AI_HISTORY_UNAVAILABLE');
    return key;
  }
  historyReady() { this.historyKey(); }
  seal(content: string, aad: unknown) {
    const key = this.historyKey(), nonce = randomBytes(12), cipher = createCipheriv('aes-256-gcm', key, nonce);
    cipher.setAAD(Buffer.from(canonical(aad)));
    const bytes = Buffer.concat([cipher.update(content, 'utf8'), cipher.final()]);
    return [
      'v1',
      nonce.toString('base64url'),
      cipher.getAuthTag().toString('base64url'),
      bytes.toString('base64url')
    ].join('.');
  }
  open(content: string, keyId: string | null, aad: unknown) {
    try {
      if (keyId !== this.keyId)
        return fail(503, 'AI_HISTORY_UNAVAILABLE');
      const [version, n, t, b, ...rest] = content.split('.');
      if (version !== 'v1' || !n || !t || !b || rest.length)
        return fail(503, 'AI_HISTORY_UNAVAILABLE');
      const nonce = Buffer.from(n, 'base64url'), tag = Buffer.from(t, 'base64url');
      if (nonce.length !== 12 || tag.length !== 16)
        return fail(503, 'AI_HISTORY_UNAVAILABLE');
      const cipher = createDecipheriv('aes-256-gcm', this.historyKey(), nonce);
      cipher.setAAD(Buffer.from(canonical(aad)));
      cipher.setAuthTag(tag);
      return Buffer.concat([cipher.update(Buffer.from(b, 'base64url')), cipher.final()]).toString('utf8');
    }
    catch {
      return fail(503, 'AI_HISTORY_UNAVAILABLE');
    }
  }
}
