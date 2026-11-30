import { Body, Controller, Delete, Get, Headers, HttpCode, Inject, Param, Patch, Post, Query, Req, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiBody, ApiCreatedResponse, ApiExtraModels, ApiHeader, ApiNoContentResponse, ApiOkResponse, ApiParam, ApiResponse, ApiTags } from '@nestjs/swagger';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { MeasurementVersionDto } from '../../common/measurements/measurement.dto.js';
import { AccessGuard } from '../auth/auth.guard.js';
import type { AuthenticatedRequest } from '../auth/auth.guard.js';
import { ApiErrorEnvelopeDto } from '../health/health.dto.js';

import { MoodApplicationService } from './mood.service.js';
import { MoodCreateDto, MoodPatchDto, MoodEnvelopeDto, MoodListDto, MoodQueryDto, MoodTrendsEnvelopeDto, MoodTrendsQueryDto } from './mood.dto.js';

@ApiTags('mood-entries') @ApiBearerAuth() @ApiExtraModels(MoodQueryDto, MoodTrendsQueryDto)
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
@Controller('mood-entries')
export class MoodController {
  constructor(@Inject(MoodApplicationService) private readonly service: MoodApplicationService) {}
  @Get() @ApiOkResponse({ type: MoodListDto })
  list(@Req() request: AuthenticatedRequest, @Query() query: MoodQueryDto) { return this.service.list(request.principal, query); }
  @Post() @ApiBody({ type: MoodCreateDto }) @ApiCreatedResponse({ type: MoodEnvelopeDto })
  @ApiHeader({ name: 'Idempotency-Key', required: true, schema: { type: 'string', format: 'uuid' } })
  create(@Req() request: AuthenticatedRequest, @Body() body: MoodCreateDto, @Headers('idempotency-key') key: string | undefined) { return this.service.create(request.principal, body, key); }
  @Get('trends') @ApiOkResponse({ type: MoodTrendsEnvelopeDto })
  trends(@Req() request: AuthenticatedRequest, @Query() query: MoodTrendsQueryDto) { return this.service.trends(request.principal, query); }
  @Get(':id') @ApiParam({ name: 'id', format: 'uuid' }) @ApiOkResponse({ type: MoodEnvelopeDto })
  get(@Req() request: AuthenticatedRequest, @Param('id') id: string) { return this.service.get(request.principal, id); }
  @Patch(':id') @ApiParam({ name: 'id', format: 'uuid' }) @ApiBody({ type: MoodPatchDto }) @ApiOkResponse({ type: MoodEnvelopeDto })
  update(@Req() request: AuthenticatedRequest, @Param('id') id: string, @Body() body: MoodPatchDto) { return this.service.update(request.principal, id, body); }
  @Delete(':id') @HttpCode(204) @ApiParam({ name: 'id', format: 'uuid' }) @ApiBody({ type: MeasurementVersionDto }) @ApiNoContentResponse()
  remove(@Req() request: AuthenticatedRequest, @Param('id') id: string, @Body() body: MeasurementVersionDto) { return this.service.remove(request.principal, id, body); }
}
