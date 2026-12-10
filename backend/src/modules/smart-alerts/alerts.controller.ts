import { Body, Controller, Get, Post, Patch, Delete, HttpCode, Headers, Inject, Injectable, Param, Query, Req, UseGuards } from '@nestjs/common';
import type { CanActivate, ExecutionContext } from '@nestjs/common';
import { ApiBearerAuth, ApiHeader, ApiParam, ApiResponse, ApiTags, ApiOkResponse, ApiCreatedResponse, ApiNoContentResponse } from '@nestjs/swagger';
import { AccessGuard } from '../auth/auth.guard.js';
import type { AuthenticatedRequest } from '../auth/auth.guard.js';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { invalid } from '../../common/validation/health-input.js';
import { ApiErrorEnvelopeDto } from '../health/health.dto.js';
import { AlertsApplicationService } from './alerts.service.js';
import * as D from './alerts.dto.js';
@Injectable()
export class AlertQueryGuard implements CanActivate {
  canActivate(c: ExecutionContext) {
    const r = c.switchToHttp().getRequest<AuthenticatedRequest>();
    const list = r.method === 'GET' && /^\/api\/v1\/(?:health-data\/)?smart-alerts\/?$/i.test(r.originalUrl.split('?')[0]!);
    if (Object.keys(r.query).some(k => !list || !['page', 'pageSize', 'status', 'validity'].includes(k)) || Object.values(r.query).some(v => typeof v !== 'string'))
      return invalid();
    return true;
  }
}
const key = () => ApiHeader({ name: 'Idempotency-Key', required: true, schema: { type: 'string', format: 'uuid' } });
const id = () => ApiParam({ name: 'id', format: 'uuid' });
@ApiTags('smart-alerts')
@ApiBearerAuth()
@UseGuards(PrivateResourceGuard, AccessGuard, AlertQueryGuard)
@ApiResponse({ status: 400, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 401, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 404, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 409, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 413, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 503, type: ApiErrorEnvelopeDto })
@Controller()
export class AlertsController {
  constructor(
    @Inject(AlertsApplicationService)
    private readonly service: AlertsApplicationService) { }
  @Get('smart-alerts/options')
  @ApiOkResponse({ type: D.AlertOptionsEnvelopeDto })
  options(
    @Req()
    r: AuthenticatedRequest) { return this.service.options(r.principal); }
  @Post('smart-alert-rules')
  @key()
  @ApiCreatedResponse({ type: D.AlertRuleEnvelopeDto })
  create(
    @Req()
    r: AuthenticatedRequest,
    @Body()
    b: D.AlertRuleCreateDto,
    @Headers('idempotency-key')
    k: string | undefined) { return this.service.create(r.principal, b, k); }
  @Get('smart-alert-rules')
  @ApiOkResponse({ type: D.AlertRulesEnvelopeDto })
  rules(
    @Req()
    r: AuthenticatedRequest) { return this.service.rules(r.principal); }
  @Patch('smart-alert-rules/:id')
  @id()
  @key()
  @ApiOkResponse({ type: D.AlertRuleEnvelopeDto })
  patchRule(
    @Req()
    r: AuthenticatedRequest,
    @Param('id')
    v: string,
    @Body()
    b: D.AlertRulePatchDto,
    @Headers('idempotency-key')
    k: string | undefined) { return this.service.patchRule(r.principal, v, b, k); }
  @Delete('smart-alert-rules/:id')
  @id()
  @key()
  @HttpCode(204)
  @ApiNoContentResponse()
  async remove(
    @Req()
    r: AuthenticatedRequest,
    @Param('id')
    v: string,
    @Body()
    b: D.AlertVersionDto,
    @Headers('idempotency-key')
    k: string | undefined) { await this.service.removeRule(r.principal, v, b, k); }
  @Get('smart-alerts')
  @ApiOkResponse({ type: D.AlertsEnvelopeDto })
  list(
    @Req()
    r: AuthenticatedRequest,
    @Query()
    q: D.AlertQueryDto) { return this.service.list(r.principal, q); }
  @Get('smart-alerts/:id')
  @id()
  @ApiOkResponse({ type: D.AlertEnvelopeDto })
  get(
    @Req()
    r: AuthenticatedRequest,
    @Param('id')
    v: string) { return this.service.get(r.principal, v); }
  @Patch('smart-alerts/:id')
  @id()
  @key()
  @ApiOkResponse({ type: D.AlertEnvelopeDto })
  status(
    @Req()
    r: AuthenticatedRequest,
    @Param('id')
    v: string,
    @Body()
    b: D.AlertStatusInputDto,
    @Headers('idempotency-key')
    k: string | undefined) { return this.service.status(r.principal, v, b, k); }
}
