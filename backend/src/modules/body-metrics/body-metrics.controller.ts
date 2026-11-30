import { Body, Controller, Delete, Get, Headers, HttpCode, Inject, Param, Patch, Post, Query, Req, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiBody, ApiCreatedResponse, ApiExtraModels, ApiHeader, ApiNoContentResponse, ApiOkResponse, ApiParam, ApiResponse, ApiTags } from '@nestjs/swagger';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { MeasurementVersionDto } from '../../common/measurements/measurement.dto.js';
import { AccessGuard } from '../auth/auth.guard.js';
import type { AuthenticatedRequest } from '../auth/auth.guard.js';
import { ApiErrorEnvelopeDto } from '../health/health.dto.js';
import { BodyMetricsCreateDto, BodyMetricsEnvelopeDto, BodyMetricsListDto, BodyMetricsPatchDto, BodyMetricsQueryDto } from './body-metrics.dto.js';
import { BodyMetricsApplicationService } from './body-metrics.service.js';

@ApiTags('body-metrics') @ApiBearerAuth() @ApiExtraModels(BodyMetricsQueryDto)
@ApiResponse({ status: 400, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 401, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 403, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 404, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 409, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 410, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 413, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 422, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 503, type: ApiErrorEnvelopeDto })
@UseGuards(PrivateResourceGuard, AccessGuard)
@Controller('body-metrics')
export class BodyMetricsController {
  constructor(@Inject(BodyMetricsApplicationService) private readonly measurements: BodyMetricsApplicationService) {}
  @Get() @ApiOkResponse({ type: BodyMetricsListDto })
  list(@Req() request: AuthenticatedRequest, @Query() query: BodyMetricsQueryDto) { return this.measurements.list(request.principal, query); }
  @Post() @ApiBody({ type: BodyMetricsCreateDto }) @ApiCreatedResponse({ type: BodyMetricsEnvelopeDto })
  @ApiHeader({ name: 'Idempotency-Key', required: true, schema: { type: 'string', format: 'uuid' } })
  create(@Req() request: AuthenticatedRequest, @Body() body: BodyMetricsCreateDto, @Headers('idempotency-key') key: string | undefined) { return this.measurements.create(request.principal, body, key); }
  @Get(':id') @ApiParam({ name: 'id', format: 'uuid' }) @ApiOkResponse({ type: BodyMetricsEnvelopeDto })
  get(@Req() request: AuthenticatedRequest, @Param('id') id: string) { return this.measurements.get(request.principal, id); }
  @Patch(':id') @ApiParam({ name: 'id', format: 'uuid' }) @ApiBody({ type: BodyMetricsPatchDto }) @ApiOkResponse({ type: BodyMetricsEnvelopeDto })
  update(@Req() request: AuthenticatedRequest, @Param('id') id: string, @Body() body: BodyMetricsPatchDto) { return this.measurements.update(request.principal, id, body); }
  @Delete(':id') @HttpCode(204) @ApiParam({ name: 'id', format: 'uuid' }) @ApiBody({ type: MeasurementVersionDto }) @ApiNoContentResponse()
  remove(@Req() request: AuthenticatedRequest, @Param('id') id: string, @Body() body: MeasurementVersionDto) { return this.measurements.remove(request.principal, id, body); }
}
