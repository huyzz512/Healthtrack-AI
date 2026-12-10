import { Body, Controller, Get, Headers, HttpCode, Inject, Param, Patch, Post, Query, Req, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiBody, ApiCreatedResponse, ApiExtraModels, ApiHeader, ApiOkResponse, ApiParam, ApiResponse, ApiTags } from '@nestjs/swagger';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { AccessGuard } from '../auth/auth.guard.js';
import type { AuthenticatedRequest } from '../auth/auth.guard.js';
import { ApiErrorEnvelopeDto } from '../health/health.dto.js';
import { HealthSyncApplicationService } from './health-sync.service.js';
import { HealthSyncThrottleGuard } from './health-sync.guard.js';
import { SYNC_PAYLOADS, SyncUpsertDto, SyncDeleteDto, SyncSkipDto, SyncBatchDto, SyncConnectionCreateDto, SyncConnectionPatchDto, SyncPageDto, SyncRecordQueryDto, SyncSnapshotCreateDto, SyncSnapshotCompleteDto, SyncConnectionEnvelopeDto, SyncConnectionListDto, SyncStatusEnvelopeDto, SyncReceiptEnvelopeDto, SyncSnapshotEnvelopeDto, SyncSnapshotResultEnvelopeDto, SyncRecordListDto, SyncRecordEnvelopeDto } from './health-sync.dto.js';
@ApiTags('health-sync')
@ApiBearerAuth()
@ApiExtraModels(...SYNC_PAYLOADS, SyncUpsertDto, SyncDeleteDto, SyncSkipDto, SyncRecordQueryDto, SyncPageDto)
@ApiResponse({ status: 400, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 401, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 403, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 404, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 409, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 413, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 422, type: ApiErrorEnvelopeDto })
@ApiResponse({
  status: 429,
  type: ApiErrorEnvelopeDto,
  headers: {
    'Retry-After': {
      description: 'Seconds before retry; no sequence consumed.',
      schema: { type: 'integer', minimum: 1 }
    }
  }
})
@ApiResponse({ status: 503, type: ApiErrorEnvelopeDto })
@UseGuards(PrivateResourceGuard, AccessGuard, HealthSyncThrottleGuard)
@Controller('health-sync')
export class HealthSyncController {
  constructor(
    @Inject(HealthSyncApplicationService)
    private readonly sync: HealthSyncApplicationService) { }
  @Post('connections')
  @ApiBody({ type: SyncConnectionCreateDto })
  @ApiCreatedResponse({ type: SyncConnectionEnvelopeDto })
  @ApiHeader({ name: 'Idempotency-Key', required: true, schema: { type: 'string', format: 'uuid' } })
  create(
    @Req()
    request: AuthenticatedRequest,
    @Body()
    body: SyncConnectionCreateDto,
    @Headers('idempotency-key')
    key: string | undefined) { return this.sync.createConnection(request.principal, body, key); }
  @Get('connections')
  @ApiOkResponse({ type: SyncConnectionListDto })
  connections(
    @Req()
    request: AuthenticatedRequest,
    @Query()
    query: SyncPageDto) { return this.sync.connections(request.principal, query); }
  @Patch('connections/:id')
  @ApiParam({ name: 'id', format: 'uuid' })
  @ApiBody({ type: SyncConnectionPatchDto })
  @ApiOkResponse({ type: SyncConnectionEnvelopeDto })
  patch(
    @Req()
    request: AuthenticatedRequest,
    @Param('id')
    id: string,
    @Body()
    body: SyncConnectionPatchDto) { return this.sync.patchConnection(request.principal, id, body); }
  @Get('connections/:id/status')
  @ApiParam({ name: 'id', format: 'uuid' })
  @ApiOkResponse({ type: SyncStatusEnvelopeDto })
  status(
    @Req()
    request: AuthenticatedRequest,
    @Param('id')
    id: string) { return this.sync.status(request.principal, id); }
  @Post('connections/:id/batches')
  @HttpCode(200)
  @ApiParam({ name: 'id', format: 'uuid' })
  @ApiBody({ type: SyncBatchDto })
  @ApiOkResponse({ type: SyncReceiptEnvelopeDto })
  @ApiHeader({ name: 'Idempotency-Key', required: true, schema: { type: 'string', format: 'uuid' } })
  batch(
    @Req()
    request: AuthenticatedRequest,
    @Param('id')
    id: string,
    @Body()
    body: SyncBatchDto,
    @Headers('idempotency-key')
    key: string | undefined) { return this.sync.batch(request.principal, id, body, key); }
  @Post('connections/:id/reconciliations')
  @ApiParam({ name: 'id', format: 'uuid' })
  @ApiBody({ type: SyncSnapshotCreateDto })
  @ApiCreatedResponse({ type: SyncSnapshotEnvelopeDto })
  @ApiHeader({ name: 'Idempotency-Key', required: true, schema: { type: 'string', format: 'uuid' } })
  start(
    @Req()
    request: AuthenticatedRequest,
    @Param('id')
    id: string,
    @Body()
    body: SyncSnapshotCreateDto,
    @Headers('idempotency-key')
    key: string | undefined) { return this.sync.startSnapshot(request.principal, id, body, key); }
  @Post('connections/:id/reconciliations/:snapshotId/complete')
  @HttpCode(200)
  @ApiParam({ name: 'id', format: 'uuid' })
  @ApiParam({ name: 'snapshotId', format: 'uuid' })
  @ApiBody({ type: SyncSnapshotCompleteDto })
  @ApiOkResponse({ type: SyncSnapshotResultEnvelopeDto })
  @ApiHeader({ name: 'Idempotency-Key', required: true, schema: { type: 'string', format: 'uuid' } })
  complete(
    @Req()
    request: AuthenticatedRequest,
    @Param('id')
    id: string,
    @Param('snapshotId')
    snapshotId: string,
    @Body()
    body: SyncSnapshotCompleteDto,
    @Headers('idempotency-key')
    key: string | undefined) { return this.sync.completeSnapshot(request.principal, id, snapshotId, body, key); }
  @Get('records')
  @ApiOkResponse({ type: SyncRecordListDto })
  records(
    @Req()
    request: AuthenticatedRequest,
    @Query()
    query: SyncRecordQueryDto) { return this.sync.records(request.principal, query); }
  @Get('records/:id')
  @ApiParam({ name: 'id', format: 'uuid' })
  @ApiOkResponse({ type: SyncRecordEnvelopeDto })
  record(
    @Req()
    request: AuthenticatedRequest,
    @Param('id')
    id: string) { return this.sync.getRecord(request.principal, id); }
}
