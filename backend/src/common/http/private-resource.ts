import { Injectable } from '@nestjs/common';
import type { CanActivate, ExecutionContext } from '@nestjs/common';
import type { Response } from 'express';

@Injectable()
export class PrivateResourceGuard implements CanActivate {
  canActivate(context: ExecutionContext): boolean {
    context.switchToHttp().getResponse<Response>().setHeader('Cache-Control', 'no-store');
    return true;
  }
}

export class PageResult<T> {
  constructor(readonly data: T[], readonly meta: { page: number; pageSize: number; total: number }) {}
}
