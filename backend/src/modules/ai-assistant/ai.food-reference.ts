import { Inject, Injectable } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { AuthApplicationService } from '../auth/auth.service.js';
import type { Principal } from '../auth/auth.crypto.js';
import { invalid, object, text } from '../../common/validation/health-input.js';
import { MEAL_PHOTO_POLICY } from './ai.meal-photo.js';
import { fail, limited } from './ai.policy.js';

export const FOOD_REFERENCE_HTTP = Symbol('FOOD_REFERENCE_HTTP');
@Injectable()
export class FoodReferenceService {
  private readonly windows = new Map<string, { at: number; count: number }>();
  constructor(@Inject(AuthApplicationService) private readonly auth: AuthApplicationService,
    @Inject(ConfigService) private readonly config: ConfigService,
    @Inject(FOOD_REFERENCE_HTTP) private readonly http: typeof fetch) {}

  async search(principal: Principal, input: unknown) {
    const raw = object(input, ['query', 'accepted', 'policyVersion']);
    if (raw.accepted !== true) return fail(403, 'AI_CONSENT_REQUIRED');
    if (raw.policyVersion !== MEAL_PHOTO_POLICY) return fail(409, 'AI_CONSENT_CHANGED');
    const query = text(raw.query, 100, true);
    if ([...query].some(character => character.charCodeAt(0) < 32 || character.charCodeAt(0) === 127)) return invalid();
    const grant = this.auth.reportGrant(principal);
    await this.auth.runReportAuthorized(grant, async () => {});
    const now = Date.now();
    for (const [id, window] of this.windows) if (now - window.at >= 60000) this.windows.delete(id);
    const window = this.windows.get(principal.userId) ?? { at: now, count: 0 };
    if (window.count >= 6 || this.windows.size > 10000) return limited('AI_RATE_LIMITED', 60);
    window.count++; this.windows.set(principal.userId, window);
    try {
      const apiKey = this.config.get<string>('NUTRITION_FDC_API_KEY')?.trim() || 'DEMO_KEY';
      const response = await this.http('https://api.nal.usda.gov/fdc/v1/foods/search?api_key=' + encodeURIComponent(apiKey), {
        method: 'POST', redirect: 'error', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ query, pageSize: 5 }), signal: AbortSignal.timeout(Math.max(1, Math.min(10000, grant.accessExpiresAt - now))),
      });
      if (!response.ok || !response.body) return fail(503, 'FOOD_REFERENCE_UNAVAILABLE');
      const reader = response.body.getReader(); let size = 0; const chunks: Uint8Array[] = [];
      try { for (;;) { const next = await reader.read(); if (next.done) break; size += next.value.length; if (size > 262144) { await reader.cancel(); return fail(503, 'FOOD_REFERENCE_UNAVAILABLE'); } chunks.push(next.value); } } finally { reader.releaseLock(); }
      const data = JSON.parse(Buffer.concat(chunks).toString('utf8')) as { foods?: unknown[] };
      const foods = (Array.isArray(data.foods) ? data.foods : []).slice(0, 5).flatMap(value => {
        if (!value || typeof value !== 'object') return [];
        const food = value as { fdcId?: unknown; description?: unknown; foodNutrients?: { unitName?: string; nutrientId?: number; value?: number }[] };
        const energy = food.foodNutrients?.find(n => n.nutrientId === 1008 && n.unitName?.toUpperCase() === 'KCAL');
        if (!Number.isSafeInteger(food.fdcId) || typeof food.description !== 'string' || food.description.length > 300 || !energy || !Number.isFinite(energy.value) || energy.value! < 0 || energy.value! > 1000) return [];
        return [{ id: String(food.fdcId), description: food.description, kcalPer100g: energy.value!, source: 'USDA FoodData Central' }];
      });
      await this.auth.runReportAuthorized(grant, async () => {});
      return { foods, source: 'USDA FoodData Central', basis: '100 g', estimated: true };
    } catch (error) {
      if (error && typeof error === 'object' && 'getStatus' in error) throw error;
      return fail(503, 'FOOD_REFERENCE_UNAVAILABLE');
    }
  }
}
