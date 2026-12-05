import { Inject, Injectable } from '@nestjs/common';
import type { CanActivate, ExecutionContext } from '@nestjs/common';
import type { Response } from 'express';
import type { AuthenticatedRequest } from '../auth/auth.guard.js';
import { resourceError } from '../../common/validation/health-input.js';
import { HealthSyncClock } from './health-sync.port.js';

@Injectable()
export class HealthSyncThrottleGuard implements CanActivate {
  private readonly buckets = new Map<string, { until: number; count: number }>();
  constructor(@Inject(HealthSyncClock) private readonly clock: HealthSyncClock) {}
  canActivate(context: ExecutionContext): boolean {
    const request = context.switchToHttp().getRequest<AuthenticatedRequest>();
    if (request.method === 'GET') return true;
    const response = context.switchToHttp().getResponse<Response>(), now = this.clock.now().getTime();
    for (const [key, value] of this.buckets) if (value.until <= now) this.buckets.delete(key);
    const key = request.principal.userId;
    let bucket = this.buckets.get(key);
    if (!bucket && this.buckets.size < 10_000) { bucket = { until: now + 60_000, count: 0 }; this.buckets.set(key, bucket); }
    if (!bucket || bucket.count >= 60) {
      response.setHeader('Retry-After', bucket ? Math.max(1, Math.ceil((bucket.until - now) / 1000)) : 60);
      throw resourceError(429, 'HEALTH_SYNC_RATE_LIMITED');
    }
    bucket.count++; return true;
  }
}
