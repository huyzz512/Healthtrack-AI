import { Body, Controller, Delete, Get, Headers, HttpCode, Inject, Param, Patch, Post, Query, Req, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiBody, ApiCreatedResponse, ApiExtraModels, ApiHeader, ApiNoContentResponse, ApiOkResponse, ApiParam, ApiResponse, ApiTags } from '@nestjs/swagger';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { MeasurementVersionDto } from '../../common/measurements/measurement.dto.js';
import { AccessGuard } from '../auth/auth.guard.js';
import type { AuthenticatedRequest } from '../auth/auth.guard.js';
import { ApiErrorEnvelopeDto } from '../health/health.dto.js';
import { VitalSignsCreateDto, VitalSignsEnvelopeDto, VitalSignsListDto, VitalSignsPatchDto, VitalSignsQueryDto } from './vital-signs.dto.js';
import { VitalSignsApplicationService } from './vital-signs.service.js';

@ApiTags('vital-signs') @ApiBearerAuth() @ApiExtraModels(VitalSignsQueryDto)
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
@Controller('vital-signs')
export class VitalSignsController {
  constructor(@Inject(VitalSignsApplicationService) private readonly measurements: VitalSignsApplicationService) {}
  @Get() @ApiOkResponse({ type: VitalSignsListDto })
  list(@Req() request: AuthenticatedRequest, @Query() query: VitalSignsQueryDto) { return this.measurements.list(request.principal, query); }
  @Post() @ApiBody({ type: VitalSignsCreateDto }) @ApiCreatedResponse({ type: VitalSignsEnvelopeDto })
  @ApiHeader({ name: 'Idempotency-Key', required: true, schema: { type: 'string', format: 'uuid' } })
  create(@Req() request: AuthenticatedRequest, @Body() body: VitalSignsCreateDto, @Headers('idempotency-key') key: string | undefined) { return this.measurements.create(request.principal, body, key); }
  @Get(':id') @ApiParam({ name: 'id', format: 'uuid' }) @ApiOkResponse({ type: VitalSignsEnvelopeDto })
  get(@Req() request: AuthenticatedRequest, @Param('id') id: string) { return this.measurements.get(request.principal, id); }
  @Patch(':id') @ApiParam({ name: 'id', format: 'uuid' }) @ApiBody({ type: VitalSignsPatchDto }) @ApiOkResponse({ type: VitalSignsEnvelopeDto })
  update(@Req() request: AuthenticatedRequest, @Param('id') id: string, @Body() body: VitalSignsPatchDto) { return this.measurements.update(request.principal, id, body); }
  @Delete(':id') @HttpCode(204) @ApiParam({ name: 'id', format: 'uuid' }) @ApiBody({ type: MeasurementVersionDto }) @ApiNoContentResponse()
  remove(@Req() request: AuthenticatedRequest, @Param('id') id: string, @Body() body: MeasurementVersionDto) { return this.measurements.remove(request.principal, id, body); }
}
