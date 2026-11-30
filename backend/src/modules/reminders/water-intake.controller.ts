import { Body, Controller, Delete, Get, Headers, HttpCode, Inject, Param, Patch, Post, Query, Req, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiBody, ApiCreatedResponse, ApiExtraModels, ApiHeader, ApiNoContentResponse, ApiOkResponse, ApiParam, ApiResponse, ApiTags } from '@nestjs/swagger';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { MeasurementVersionDto } from '../../common/measurements/measurement.dto.js';
import { AccessGuard } from '../auth/auth.guard.js';
import type { AuthenticatedRequest } from '../auth/auth.guard.js';
import { ApiErrorEnvelopeDto } from '../health/health.dto.js';

import { WaterIntakeApplicationService } from './water-intake.service.js';
import { WaterIntakeCreateDto, WaterIntakePatchDto, WaterIntakeEnvelopeDto, WaterIntakeListDto, ReminderEventQueryDto, WaterSummaryQueryDto, WaterSummaryEnvelopeDto } from './reminders.dto.js';

@ApiTags('water-intakes') @ApiBearerAuth() @ApiExtraModels(ReminderEventQueryDto, WaterSummaryQueryDto)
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
@Controller('water-intakes')
export class WaterIntakeController {
  constructor(@Inject(WaterIntakeApplicationService) private readonly service: WaterIntakeApplicationService) {}
  @Get() @ApiOkResponse({ type: WaterIntakeListDto })
  list(@Req() request: AuthenticatedRequest, @Query() query: ReminderEventQueryDto) { return this.service.list(request.principal, query); }
  @Post() @ApiBody({ type: WaterIntakeCreateDto }) @ApiCreatedResponse({ type: WaterIntakeEnvelopeDto })
  @ApiHeader({ name: 'Idempotency-Key', required: true, schema: { type: 'string', format: 'uuid' } })
  create(@Req() request: AuthenticatedRequest, @Body() body: WaterIntakeCreateDto, @Headers('idempotency-key') key: string | undefined) { return this.service.create(request.principal, body, key); }
  @Get('summary') @ApiOkResponse({ type: WaterSummaryEnvelopeDto })
  summary(@Req() request: AuthenticatedRequest, @Query() query: WaterSummaryQueryDto) { return this.service.summary(request.principal, query); }
  @Get(':id') @ApiParam({ name: 'id', format: 'uuid' }) @ApiOkResponse({ type: WaterIntakeEnvelopeDto })
  get(@Req() request: AuthenticatedRequest, @Param('id') id: string) { return this.service.get(request.principal, id); }
  @Patch(':id') @ApiParam({ name: 'id', format: 'uuid' }) @ApiBody({ type: WaterIntakePatchDto }) @ApiOkResponse({ type: WaterIntakeEnvelopeDto })
  update(@Req() request: AuthenticatedRequest, @Param('id') id: string, @Body() body: WaterIntakePatchDto) { return this.service.update(request.principal, id, body); }
  @Delete(':id') @HttpCode(204) @ApiParam({ name: 'id', format: 'uuid' }) @ApiBody({ type: MeasurementVersionDto }) @ApiNoContentResponse()
  remove(@Req() request: AuthenticatedRequest, @Param('id') id: string, @Body() body: MeasurementVersionDto) { return this.service.remove(request.principal, id, body); }
}
