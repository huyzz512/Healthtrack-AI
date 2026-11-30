import { Body, Controller, Get, Inject, Patch, Req, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiBody, ApiOkResponse, ApiResponse, ApiTags } from '@nestjs/swagger';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { AccessGuard } from '../auth/auth.guard.js';
import type { AuthenticatedRequest } from '../auth/auth.guard.js';
import { ApiErrorEnvelopeDto } from '../health/health.dto.js';
import { HealthProfileEnvelopeDto, ProfilePatchDto } from './health-profile.dto.js';
import { HealthProfileApplicationService } from './health-profile.service.js';

@ApiTags('health-profile') @ApiBearerAuth()
@ApiResponse({ status: 400, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 401, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 403, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 409, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 413, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 503, type: ApiErrorEnvelopeDto })
@UseGuards(PrivateResourceGuard, AccessGuard)
@Controller('health-profile')
export class HealthProfileController {
  constructor(@Inject(HealthProfileApplicationService) private readonly profiles: HealthProfileApplicationService) {}
  @Get() @ApiOkResponse({ type: HealthProfileEnvelopeDto })
  get(@Req() request: AuthenticatedRequest) { return this.profiles.get(request.principal); }
  @Patch() @ApiBody({ type: ProfilePatchDto }) @ApiOkResponse({ type: HealthProfileEnvelopeDto })
  update(@Req() request: AuthenticatedRequest, @Body() body: ProfilePatchDto) { return this.profiles.update(request.principal, body); }
}
