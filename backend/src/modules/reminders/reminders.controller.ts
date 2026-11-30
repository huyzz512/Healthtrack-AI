import { Body, Controller, Delete, Get, Headers, HttpCode, Inject, Param, Patch, Post, Query, Req, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiBody, ApiCreatedResponse, ApiExtraModels, ApiHeader, ApiNoContentResponse, ApiOkResponse, ApiParam, ApiResponse, ApiTags } from '@nestjs/swagger';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { MeasurementVersionDto } from '../../common/measurements/measurement.dto.js';
import { AccessGuard } from '../auth/auth.guard.js';
import type { AuthenticatedRequest } from '../auth/auth.guard.js';
import { ApiErrorEnvelopeDto } from '../health/health.dto.js';

import { RemindersApplicationService } from './reminders.service.js';
import { ReminderCreateDto, ReminderPatchDto, ReminderEnvelopeDto, ReminderListDto, ReminderQueryDto, OccurrenceReportDto, OccurrenceEnvelopeDto } from './reminders.dto.js';

@ApiTags('reminders') @ApiBearerAuth() @ApiExtraModels(ReminderQueryDto)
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
@Controller('reminders')
export class RemindersController {
  constructor(@Inject(RemindersApplicationService) private readonly service: RemindersApplicationService) {}
  @Get() @ApiOkResponse({ type: ReminderListDto })
  list(@Req() request: AuthenticatedRequest, @Query() query: ReminderQueryDto) { return this.service.list(request.principal, query); }
  @Post() @ApiBody({ type: ReminderCreateDto }) @ApiCreatedResponse({ type: ReminderEnvelopeDto })
  @ApiHeader({ name: 'Idempotency-Key', required: true, schema: { type: 'string', format: 'uuid' } })
  create(@Req() request: AuthenticatedRequest, @Body() body: ReminderCreateDto, @Headers('idempotency-key') key: string | undefined) { return this.service.create(request.principal, body, key); }

  @Get(':id') @ApiParam({ name: 'id', format: 'uuid' }) @ApiOkResponse({ type: ReminderEnvelopeDto })
  get(@Req() request: AuthenticatedRequest, @Param('id') id: string) { return this.service.get(request.principal, id); }
  @Patch(':id') @ApiParam({ name: 'id', format: 'uuid' }) @ApiBody({ type: ReminderPatchDto }) @ApiOkResponse({ type: ReminderEnvelopeDto })
  update(@Req() request: AuthenticatedRequest, @Param('id') id: string, @Body() body: ReminderPatchDto) { return this.service.update(request.principal, id, body); }
  @Delete(':id') @HttpCode(204) @ApiParam({ name: 'id', format: 'uuid' }) @ApiBody({ type: MeasurementVersionDto }) @ApiNoContentResponse()
  remove(@Req() request: AuthenticatedRequest, @Param('id') id: string, @Body() body: MeasurementVersionDto) { return this.service.remove(request.principal, id, body); }
  @Post(':id/occurrences') @ApiParam({ name: 'id', format: 'uuid' }) @ApiBody({ type: OccurrenceReportDto }) @ApiCreatedResponse({ type: OccurrenceEnvelopeDto })
  report(@Req() request: AuthenticatedRequest, @Param('id') id: string, @Body() body: OccurrenceReportDto) { return this.service.report(request.principal, id, body); }
}
