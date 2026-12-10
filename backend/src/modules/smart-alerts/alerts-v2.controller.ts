import { Body, Controller, Get, Post, Patch, Delete, HttpCode, Headers, Inject, Param, Query, Req, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiHeader, ApiParam, ApiResponse, ApiTags, ApiOkResponse, ApiCreatedResponse, ApiNoContentResponse, ApiExtraModels } from '@nestjs/swagger';
import { AccessGuard } from '../auth/auth.guard.js';
import type { AuthenticatedRequest } from '../auth/auth.guard.js';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { ApiErrorEnvelopeDto } from '../health/health.dto.js';
import { AlertsApplicationService } from './alerts.service.js';
import { AlertQueryGuard } from './alerts.controller.js';
import * as Base from './alerts.dto.js';
import * as D from './alerts-v2.dto.js';
const key = () => ApiHeader({ name: 'Idempotency-Key', required: true, schema: { type: 'string', format: 'uuid' } });
const id = () => ApiParam({ name: 'id', format: 'uuid' });
@ApiTags('health-data-alerts')
@ApiBearerAuth()
@UseGuards(PrivateResourceGuard, AccessGuard, AlertQueryGuard)
@ApiExtraModels(Base.AlertQueryDto, Base.AlertVersionDto, Base.AlertStatusInputDto)
@ApiResponse({ status: 400, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 401, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 404, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 409, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 422, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 413, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 503, type: ApiErrorEnvelopeDto })
@Controller('health-data')
export class AlertsV2Controller {
  constructor(
    @Inject(AlertsApplicationService)
    private readonly service: AlertsApplicationService) { }
  @Get('smart-alerts/options')
  @ApiOkResponse({ type: D.AlertOptionsV2EnvelopeDto })
  options(
    @Req()
    r: AuthenticatedRequest) { return this.service.optionsV2(r.principal); }
  @Post('smart-alert-rules')
  @key()
  @ApiCreatedResponse({ type: D.AlertRuleV2EnvelopeDto })
  create(
    @Req()
    r: AuthenticatedRequest,
    @Body()
    b: D.AlertRuleCreateV2Dto,
    @Headers('idempotency-key')
    k: string | undefined) { return this.service.createV2(r.principal, b, k); }
  @Get('smart-alert-rules')
  @ApiOkResponse({ type: D.AlertRulesV2EnvelopeDto })
  rules(
    @Req()
    r: AuthenticatedRequest) { return this.service.rules(r.principal, true); }
  @Patch('smart-alert-rules/:id')
  @id()
  @key()
  @ApiOkResponse({ type: D.AlertRuleV2EnvelopeDto })
  patchRule(
    @Req()
    r: AuthenticatedRequest,
    @Param('id')
    v: string,
    @Body()
    b: D.AlertRulePatchV2Dto,
    @Headers('idempotency-key')
    k: string | undefined) { return this.service.patchRule(r.principal, v, b, k, true); }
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
    b: Base.AlertVersionDto,
    @Headers('idempotency-key')
    k: string | undefined) { await this.service.removeRule(r.principal, v, b, k, true); }
  @Get('smart-alerts')
  @ApiOkResponse({ type: D.AlertsV2EnvelopeDto })
  list(
    @Req()
    r: AuthenticatedRequest,
    @Query()
    q: Base.AlertQueryDto) { return this.service.list(r.principal, q, true); }
  @Get('smart-alerts/:id')
  @id()
  @ApiOkResponse({ type: D.AlertV2EnvelopeDto })
  get(
    @Req()
    r: AuthenticatedRequest,
    @Param('id')
    v: string) { return this.service.get(r.principal, v, true); }
  @Patch('smart-alerts/:id')
  @id()
  @key()
  @ApiOkResponse({ type: D.AlertV2EnvelopeDto })
  status(
    @Req()
    r: AuthenticatedRequest,
    @Param('id')
    v: string,
    @Body()
    b: Base.AlertStatusInputDto,
    @Headers('idempotency-key')
    k: string | undefined) { return this.service.status(r.principal, v, b, k, true); }
}
