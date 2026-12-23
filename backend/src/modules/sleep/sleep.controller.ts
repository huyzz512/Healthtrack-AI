import { Body, Controller, Delete, Get, Headers, HttpCode, Inject, Param, Patch, Post, Query, Req, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiCreatedResponse, ApiHeader, ApiNoContentResponse, ApiOkResponse, ApiParam, ApiResponse, ApiTags } from '@nestjs/swagger';
import { AccessGuard } from '../auth/auth.guard.js';
import type { AuthenticatedRequest } from '../auth/auth.guard.js';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { ApiErrorEnvelopeDto } from '../health/health.dto.js';
import { SleepApplicationService } from './sleep.service.js';
import * as D from './sleep.dto.js';

@ApiTags('sleep-sessions')
@ApiBearerAuth()
@UseGuards(PrivateResourceGuard, AccessGuard)
@ApiResponse({ status: 400, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 401, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 404, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 409, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 422, type: ApiErrorEnvelopeDto })
@Controller('sleep-sessions')
export class SleepController {
  constructor(
    @Inject(SleepApplicationService)
    private readonly service: SleepApplicationService,
  ) {}

  @Get()
  @ApiOkResponse({ type: D.SleepSessionsPageDto })
  list(@Req() req: AuthenticatedRequest, @Query() query: D.SleepListQueryDto) {
    return this.service.list(req.principal, query);
  }

  @Get(':id')
  @ApiParam({ name: 'id', format: 'uuid' })
  @ApiOkResponse({ type: D.SleepSessionEnvelopeDto })
  get(@Req() req: AuthenticatedRequest, @Param('id') id: string) {
    return this.service.get(req.principal, id);
  }

  @Post()
  @ApiHeader({ name: 'Idempotency-Key', required: true, schema: { type: 'string', format: 'uuid' } })
  @ApiCreatedResponse({ type: D.SleepSessionEnvelopeDto })
  create(
    @Req() req: AuthenticatedRequest,
    @Body() body: D.SleepSessionCreateDto,
    @Headers('idempotency-key') key: string | undefined,
  ) {
    return this.service.create(req.principal, body, key);
  }

  @Patch(':id')
  @ApiParam({ name: 'id', format: 'uuid' })
  @ApiOkResponse({ type: D.SleepSessionEnvelopeDto })
  update(
    @Req() req: AuthenticatedRequest,
    @Param('id') id: string,
    @Body() body: D.SleepSessionPatchDto,
  ) {
    return this.service.update(req.principal, id, body);
  }

  @Delete(':id')
  @ApiParam({ name: 'id', format: 'uuid' })
  @HttpCode(204)
  @ApiNoContentResponse()
  async remove(
    @Req() req: AuthenticatedRequest,
    @Param('id') id: string,
    @Body() body: D.SleepSessionDeleteDto,
  ) {
    await this.service.remove(req.principal, id, body);
  }
}
