import { Body, Controller, Get, Post, Put, Delete, HttpCode, Headers, Inject, Injectable, Param, Query, Req, UseGuards } from '@nestjs/common';
import type { CanActivate, ExecutionContext } from '@nestjs/common';
import { ApiBearerAuth, ApiExtraModels, ApiHeader, ApiParam, ApiResponse, ApiTags, ApiOkResponse, ApiCreatedResponse, ApiNoContentResponse } from '@nestjs/swagger';
import { AccessGuard } from '../auth/auth.guard.js';
import type { AuthenticatedRequest } from '../auth/auth.guard.js';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { invalid } from '../../common/validation/health-input.js';
import { ApiErrorEnvelopeDto } from '../health/health.dto.js';
import { ManualActivitySourceDto, ImportedActivitySourceDto } from '../activity/activity.dto.js';
import { AiApplicationService } from './ai.service.js';
import { FoodReferenceService } from './ai.food-reference.js';
import * as D from './ai.dto.js';
@Injectable()
export class AiQueryGuard implements CanActivate {
  canActivate(context: ExecutionContext) {
    const r = context.switchToHttp().getRequest<AuthenticatedRequest>(), path = r.originalUrl.split('?')[0]!;
    const lists = r.method === 'GET' && (/^\/api\/v1\/ai\/conversations\/?$/i.test(path) || /^\/api\/v1\/ai\/conversations\/[^/]+\/messages\/?$/i.test(path));
    if (Object.keys(r.query).some(k => !lists || !['page', 'pageSize'].includes(k)) || Object.values(r.query).some(v => typeof v !== 'string'))
      return invalid();
    return true;
  }
}
const key = () => ApiHeader({ name: 'Idempotency-Key', required: true, schema: { type: 'string', format: 'uuid' } });
const id = () => ApiParam({ name: 'id', format: 'uuid' });
@ApiTags('ai-assistant')
@ApiBearerAuth()
@UseGuards(PrivateResourceGuard, AccessGuard, AiQueryGuard)
@ApiExtraModels(ApiErrorEnvelopeDto, ManualActivitySourceDto, ImportedActivitySourceDto)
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
  headers: { 'Retry-After': { schema: { type: 'integer', minimum: 1 } } }
})
@ApiResponse({ status: 503, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 504, type: ApiErrorEnvelopeDto })
@Controller('ai')
export class AiController {
  constructor(
    @Inject(AiApplicationService)
    private readonly service: AiApplicationService,
    @Inject(FoodReferenceService)
    private readonly foods: FoodReferenceService) { }
  @Get('options')
  @ApiOkResponse({ type: D.AiOptionsEnvelopeDto })
  options(
    @Req()
    r: AuthenticatedRequest) { return this.service.options(r.principal); }
  @Get('consents')
  @ApiOkResponse({ type: D.AiConsentsEnvelopeDto })
  consents(
    @Req()
    r: AuthenticatedRequest) { return this.service.consents(r.principal); }
  @Put('consents/:type')
  @key()
  @ApiParam({ name: 'type', enum: ['AI_HEALTH_CONTEXT', 'AI_MEDICAL_DOCUMENT', 'AI_REPORT_SUMMARY'] })
  @ApiOkResponse({ type: D.AiConsentEnvelopeDto })
  consent(
    @Req()
    r: AuthenticatedRequest,
    @Param('type')
    type: string,
    @Body()
    body: D.AiConsentInputDto,
    @Headers('idempotency-key')
    k: string | undefined) { return this.service.changeConsent(r.principal, type, body, k); }
  @Post('context/preview')
  @HttpCode(200)
  @ApiOkResponse({ type: D.AiPreviewEnvelopeDto })
  preview(
    @Req()
    r: AuthenticatedRequest,
    @Body()
    body: D.AiPreviewInputDto) { return this.service.preview(r.principal, body); }
  @Post('conversations')
  @key()
  @ApiCreatedResponse({ type: D.AiConversationEnvelopeDto })
  create(
    @Req()
    r: AuthenticatedRequest,
    @Body()
    body: D.AiConversationInputDto,
    @Headers('idempotency-key')
    k: string | undefined) { return this.service.createConversation(r.principal, body, k); }
  @Get('conversations')
  @ApiOkResponse({ type: D.AiConversationsEnvelopeDto })
  list(
    @Req()
    r: AuthenticatedRequest,
    @Query()
    q: D.AiPageDto) { return this.service.conversations(r.principal, q); }
  @Get('conversations/:id')
  @id()
  @ApiOkResponse({ type: D.AiConversationEnvelopeDto })
  get(
    @Req()
    r: AuthenticatedRequest,
    @Param('id')
    value: string) { return this.service.conversation(r.principal, value); }
  @Get('conversations/:id/messages')
  @id()
  @ApiOkResponse({ type: D.AiMessagesEnvelopeDto })
  messages(
    @Req()
    r: AuthenticatedRequest,
    @Param('id')
    value: string,
    @Query()
    q: D.AiPageDto) { return this.service.messages(r.principal, value, q); }
  @Delete('conversations/:id')
  @id()
  @key()
  @HttpCode(204)
  @ApiNoContentResponse()
  async remove(
    @Req()
    r: AuthenticatedRequest,
    @Param('id')
    value: string,
    @Body()
    body: D.AiExpectedVersionDto,
    @Headers('idempotency-key')
    k: string | undefined) { await this.service.deleteConversation(r.principal, value, body, k); }
  @Post('turns')
  @key()
  @HttpCode(200)
  @ApiOkResponse({ type: D.AiTurnEnvelopeDto })
  send(
    @Req()
    r: AuthenticatedRequest,
    @Body()
    body: D.AiTurnInputDto,
    @Headers('idempotency-key')
    k: string | undefined) { return this.service.send(r.principal, body, k); }
  @Post('food-reference/search')
  @HttpCode(200)
  @ApiOkResponse({ type: D.AiFoodReferenceEnvelopeDto })
  foodReference(
    @Req()
    r: AuthenticatedRequest,
    @Body()
    body: D.AiFoodReferenceInputDto) { return this.foods.search(r.principal, body); }
  @Get('turns/:id')
  @id()
  @ApiOkResponse({ type: D.AiTurnEnvelopeDto })
  turn(
    @Req()
    r: AuthenticatedRequest,
    @Param('id')
    value: string) { return this.service.getTurn(r.principal, value); }
}
