import { applyDecorators, Body, Controller, Delete, Get, Headers, HttpCode, Inject, Injectable, Param, Patch, Post, Query, Req, UseGuards } from '@nestjs/common';
import type { CanActivate, ExecutionContext } from '@nestjs/common';
import { invalid } from '../../common/validation/health-input.js';
import { ApiBearerAuth, ApiBody, ApiCreatedResponse, ApiExtraModels, ApiHeader, ApiNoContentResponse, ApiOkResponse, ApiParam, ApiResponse, ApiTags } from '@nestjs/swagger';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { AccessGuard } from '../auth/auth.guard.js';
import type { AuthenticatedRequest } from '../auth/auth.guard.js';
import { ApiErrorEnvelopeDto } from '../health/health.dto.js';
import { ActivityApplicationService } from './activity.service.js';
import * as D from './activity.dto.js';
@Injectable()
export class ActivityQueryGuard implements CanActivate {
  canActivate(context: ExecutionContext): boolean {
    const r = context.switchToHttp().getRequest<AuthenticatedRequest>(), path = r.originalUrl.split('?')[0]!;
    const noQuery = r.method !== 'GET' || /^\/api\/v1\/(?:(?:workouts|activity-goals|exercise-recommendations)\/[^/]+|activity\/sources)\/?$/i.test(path);
    if (noQuery && Object.keys(r.query).length) return invalid(); return true;
  }
}
function privateApi(tag: string) { return applyDecorators(ApiTags(tag), ApiBearerAuth(), UseGuards(PrivateResourceGuard, AccessGuard, ActivityQueryGuard),
  ApiExtraModels(D.ManualActivitySourceDto, D.ImportedActivitySourceDto, D.WorkoutQueryDto, D.GoalQueryDto, D.ActivityHistoryQueryDto, D.ActivitySummaryQueryDto, D.ProgressQueryDto, D.ActivityPageDto, D.SuggestionQueryDto), ...[400, 401, 403, 404, 409, 410, 413, 422, 503].map(status => ApiResponse({ status, type: ApiErrorEnvelopeDto }))); }
const keyHeader = () => ApiHeader({ name: 'Idempotency-Key', required: true, schema: { type: 'string', format: 'uuid' } });
const idParam = () => ApiParam({ name: 'id', format: 'uuid' });
@privateApi('workouts') @Controller('workouts')
export class WorkoutsController {
  constructor(@Inject(ActivityApplicationService) private readonly service: ActivityApplicationService) {}
  @Post() @keyHeader() @ApiBody({ type: D.WorkoutCreateDto }) @ApiCreatedResponse({ type: D.WorkoutEnvelopeDto })
  create(@Req() r: AuthenticatedRequest, @Body() body: D.WorkoutCreateDto, @Headers('idempotency-key') key: string | undefined) { return this.service.createWorkout(r.principal, body, key); }
  @Get() @ApiOkResponse({ type: D.WorkoutListDto })
  list(@Req() r: AuthenticatedRequest, @Query() query: D.WorkoutQueryDto) { return this.service.workouts(r.principal, query); }
  @Get(':id') @idParam() @ApiOkResponse({ type: D.WorkoutEnvelopeDto })
  get(@Req() r: AuthenticatedRequest, @Param('id') id: string) { return this.service.getWorkout(r.principal, id); }
  @Patch(':id') @idParam() @ApiBody({ type: D.WorkoutPatchDto }) @ApiOkResponse({ type: D.WorkoutEnvelopeDto })
  patch(@Req() r: AuthenticatedRequest, @Param('id') id: string, @Body() body: D.WorkoutPatchDto) { return this.service.patchWorkout(r.principal, id, body); }
  @Delete(':id') @HttpCode(204) @idParam() @ApiBody({ type: D.ActivityVersionDto }) @ApiNoContentResponse()
  remove(@Req() r: AuthenticatedRequest, @Param('id') id: string, @Body() body: D.ActivityVersionDto) { return this.service.deleteWorkout(r.principal, id, body); }
}
@privateApi('activity-goals') @Controller('activity-goals')
export class GoalsController {
  constructor(@Inject(ActivityApplicationService) private readonly service: ActivityApplicationService) {}
  @Post() @keyHeader() @ApiBody({ type: D.GoalCreateDto }) @ApiCreatedResponse({ type: D.GoalEnvelopeDto })
  create(@Req() r: AuthenticatedRequest, @Body() body: D.GoalCreateDto, @Headers('idempotency-key') key: string | undefined) { return this.service.createGoal(r.principal, body, key); }
  @Get() @ApiOkResponse({ type: D.GoalListDto })
  list(@Req() r: AuthenticatedRequest, @Query() query: D.GoalQueryDto) { return this.service.goals(r.principal, query); }
  @Get(':id') @idParam() @ApiOkResponse({ type: D.GoalEnvelopeDto })
  get(@Req() r: AuthenticatedRequest, @Param('id') id: string) { return this.service.getGoal(r.principal, id); }
  @Patch(':id') @idParam() @ApiBody({ type: D.GoalPatchDto }) @ApiOkResponse({ type: D.GoalEnvelopeDto })
  patch(@Req() r: AuthenticatedRequest, @Param('id') id: string, @Body() body: D.GoalPatchDto) { return this.service.patchGoal(r.principal, id, body); }
  @Get(':id/progress') @idParam() @ApiOkResponse({ type: D.GoalProgressEnvelopeDto })
  progress(@Req() r: AuthenticatedRequest, @Param('id') id: string, @Query() query: D.ProgressQueryDto) { return this.service.progress(r.principal, id, query); }
  @Get(':id/revisions') @idParam() @ApiOkResponse({ type: D.GoalRevisionListDto })
  revisions(@Req() r: AuthenticatedRequest, @Param('id') id: string, @Query() query: D.ActivityPageDto) { return this.service.revisions(r.principal, id, query); }
}
@privateApi('activity') @Controller('activity')
export class ActivityController {
  constructor(@Inject(ActivityApplicationService) private readonly service: ActivityApplicationService) {}
  @Get('history') @ApiOkResponse({ type: D.ActivityHistoryListDto })
  history(@Req() r: AuthenticatedRequest, @Query() query: D.ActivityHistoryQueryDto) { return this.service.history(r.principal, query); }
  @Get('summary') @ApiOkResponse({ type: D.ActivitySummaryEnvelopeDto })
  summary(@Req() r: AuthenticatedRequest, @Query() query: D.ActivitySummaryQueryDto) { return this.service.summary(r.principal, query); }
  @Get('sources') @ApiOkResponse({ type: D.ActivitySourcesEnvelopeDto })
  sources(@Req() r: AuthenticatedRequest) { return this.service.sources(r.principal); }
}
@privateApi('exercise-recommendations') @Controller('exercise-recommendations')
export class SuggestionsController {
  constructor(@Inject(ActivityApplicationService) private readonly service: ActivityApplicationService) {}
  @Post() @keyHeader() @ApiBody({ type: D.SuggestionCreateDto }) @ApiCreatedResponse({ type: D.SuggestionEnvelopeDto })
  create(@Req() r: AuthenticatedRequest, @Body() body: D.SuggestionCreateDto, @Headers('idempotency-key') key: string | undefined) { return this.service.createSuggestion(r.principal, body, key); }
  @Get() @ApiOkResponse({ type: D.SuggestionListDto })
  list(@Req() r: AuthenticatedRequest, @Query() query: D.SuggestionQueryDto) { return this.service.suggestions(r.principal, query); }
  @Get(':id') @idParam() @ApiOkResponse({ type: D.SuggestionEnvelopeDto })
  get(@Req() r: AuthenticatedRequest, @Param('id') id: string) { return this.service.getSuggestion(r.principal, id); }
  @Patch(':id') @idParam() @ApiBody({ type: D.SuggestionPatchDto }) @ApiOkResponse({ type: D.SuggestionEnvelopeDto })
  patch(@Req() r: AuthenticatedRequest, @Param('id') id: string, @Body() body: D.SuggestionPatchDto) { return this.service.patchSuggestion(r.principal, id, body); }
}
