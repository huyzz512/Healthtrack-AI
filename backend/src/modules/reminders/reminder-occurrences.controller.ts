import { Controller, Get, Inject, Query, Req, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiExtraModels, ApiOkResponse, ApiResponse, ApiTags } from '@nestjs/swagger';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { AccessGuard } from '../auth/auth.guard.js';
import type { AuthenticatedRequest } from '../auth/auth.guard.js';
import { ApiErrorEnvelopeDto } from '../health/health.dto.js';
import { RemindersApplicationService } from './reminders.service.js';
import { OccurrenceListDto, OccurrenceQueryDto } from './reminders.dto.js';

@ApiTags('reminder-occurrences') @ApiBearerAuth() @ApiExtraModels(OccurrenceQueryDto)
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
@Controller('reminder-occurrences')
export class ReminderOccurrencesController {
  constructor(@Inject(RemindersApplicationService) private readonly service: RemindersApplicationService) {}
  @Get() @ApiOkResponse({ type: OccurrenceListDto })
  list(@Req() request: AuthenticatedRequest, @Query() query: OccurrenceQueryDto) { return this.service.history(request.principal, query); }
}
