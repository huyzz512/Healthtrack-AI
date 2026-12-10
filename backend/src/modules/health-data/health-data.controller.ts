import { Controller, Get, Inject, Injectable, Query, Req, UseGuards } from '@nestjs/common';
import type { CanActivate, ExecutionContext } from '@nestjs/common';
import { ApiBearerAuth, ApiExtraModels, ApiOkResponse, ApiResponse, ApiTags } from '@nestjs/swagger';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { invalid } from '../../common/validation/health-input.js';
import { ApiErrorEnvelopeDto } from '../health/health.dto.js';
import { AccessGuard } from '../auth/auth.guard.js';
import type { AuthenticatedRequest } from '../auth/auth.guard.js';
import { HealthDataApplicationService } from './health-data.service.js';
import * as D from './health-data.dto.js';

@Injectable()
export class HealthDataQueryGuard implements CanActivate {
  canActivate(context: ExecutionContext) {
    const r = context.switchToHttp().getRequest<AuthenticatedRequest>();
    if (Object.values(r.query).some(value => typeof value !== 'string')) return invalid();
    if (r.originalUrl.split('?')[0]!.endsWith('/options') && Object.keys(r.query).length) return invalid();
    return true;
  }
}
@ApiTags('health-data') @ApiBearerAuth()
@UseGuards(PrivateResourceGuard, AccessGuard, HealthDataQueryGuard)
@ApiExtraModels(...D.HEALTH_ROW_DTOS)
@ApiResponse({ status: 400, type: ApiErrorEnvelopeDto }) @ApiResponse({ status: 401, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 404, type: ApiErrorEnvelopeDto }) @ApiResponse({ status: 422, type: ApiErrorEnvelopeDto }) @ApiResponse({ status: 503, type: ApiErrorEnvelopeDto })
@Controller('health-data')
export class HealthDataController {
  constructor(@Inject(HealthDataApplicationService) private readonly service: HealthDataApplicationService) {}
  @Get('options') @ApiOkResponse({ type: D.HealthDataOptionsEnvelopeDto })
  options(@Req() r: AuthenticatedRequest) { return this.service.options(r.principal); }
  @Get('body-metrics') @ApiOkResponse({ type: D.HealthHistoryEnvelopeDto })
  body(@Req() r: AuthenticatedRequest, @Query() query: D.BodyHistoryQueryDto) { return this.service.history(r.principal, 'body-metrics', query); }
  @Get('vital-signs') @ApiOkResponse({ type: D.HealthHistoryEnvelopeDto })
  vitals(@Req() r: AuthenticatedRequest, @Query() query: D.VitalHistoryQueryDto) { return this.service.history(r.principal, 'vital-signs', query); }
  @Get('activity') @ApiOkResponse({ type: D.HealthHistoryEnvelopeDto })
  activity(@Req() r: AuthenticatedRequest, @Query() query: D.ActivityHealthQueryDto) { return this.service.history(r.principal, 'activity', query); }
  @Get('sleep') @ApiOkResponse({ type: D.HealthHistoryEnvelopeDto })
  sleep(@Req() r: AuthenticatedRequest, @Query() query: D.HealthHistoryQueryDto) { return this.service.history(r.principal, 'sleep', query); }
}
