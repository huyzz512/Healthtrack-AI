import type {
  CallHandler,
  ExecutionContext,
  NestInterceptor,
} from '@nestjs/common';
import { Injectable, StreamableFile } from '@nestjs/common';
import type { Observable } from 'rxjs';
import { map } from 'rxjs/operators';
import { PageResult } from '../http/private-resource.js';

export interface SuccessEnvelope<T> {
  data: T;
}

@Injectable()
export class ResponseEnvelopeInterceptor
  implements NestInterceptor<unknown, unknown>
{
  intercept(
    _context: ExecutionContext,
    next: CallHandler<unknown>,
  ): Observable<unknown> {
    return next.handle().pipe(map((data) => {
      if (data instanceof StreamableFile) return data;
      if (data instanceof PageResult) return { data: data.data, meta: data.meta };
      return { data };
    }));
  }
}
