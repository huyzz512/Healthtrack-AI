import { randomUUID } from 'node:crypto';
import type { NextFunction, Request, Response } from 'express';

// Admission runs before JSON parsing, including for unauthenticated requests.
// The separate authenticated guard applies the per-account mutation quota.
export function healthSyncIngress() {
  let active = 0;
  return (request: Request, response: Response, next: NextFunction): void => {
    if (!/^\/api\/v1\/health-sync(?:\/|\?|$)/i.test(request.url)) { next(); return; }
    response.setHeader('Cache-Control', 'no-store');
    if (active >= 16) {
      const traceId = randomUUID(); response.setHeader('Retry-After', '1'); response.setHeader('x-request-id', traceId);
      response.status(429).json({ error: { code: 'HEALTH_SYNC_RATE_LIMITED', message: 'health sync rate limited', details: null, traceId } });
      return;
    }
    active++; let released = false;
    const release = () => { if (!released) { released = true; active--; } };
    response.once('finish', release); response.once('close', release); next();
  };
}
