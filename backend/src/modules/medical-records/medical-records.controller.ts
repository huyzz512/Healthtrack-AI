import { Body, Controller, Delete, Get, Header, Headers, HttpCode, Inject, Param, Patch, Post, Query, Req, StreamableFile, UploadedFile, UseGuards, UseInterceptors } from '@nestjs/common';
import { ApiBearerAuth, ApiBody, ApiConsumes, ApiCreatedResponse, ApiExtraModels, ApiHeader, ApiNoContentResponse, ApiOkResponse, ApiParam, ApiProduces, ApiResponse, ApiTags } from '@nestjs/swagger';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { AccessGuard } from '../auth/auth.guard.js';
import type { AuthenticatedRequest } from '../auth/auth.guard.js';
import { ApiErrorEnvelopeDto } from '../health/health.dto.js';
import { DocumentEnvelopeDto, DocumentListDto, DocumentPatchDto, DocumentQueryDto, DocumentUploadDto } from './medical-records.dto.js';
import type { UploadedFile as Upload } from './medical-records.port.js';
import { MedicalRecordsApplicationService } from './medical-records.service.js';
import { MedicalMultipartInterceptor, MedicalTransferInterceptor } from './medical-transfer.interceptor.js';

@ApiTags('medical-records') @ApiBearerAuth() @ApiExtraModels(DocumentQueryDto)
@ApiResponse({ status: 400, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 401, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 403, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 404, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 409, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 410, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 413, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 422, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 429, type: ApiErrorEnvelopeDto })
@ApiResponse({ status: 503, type: ApiErrorEnvelopeDto })
@UseGuards(PrivateResourceGuard, AccessGuard)
@Controller('medical-records')
export class MedicalRecordsController {
  constructor(@Inject(MedicalRecordsApplicationService) private readonly records: MedicalRecordsApplicationService) {}
  @Get() @ApiOkResponse({ type: DocumentListDto })
  list(@Req() request: AuthenticatedRequest, @Query() query: DocumentQueryDto) { return this.records.list(request.principal, query); }
  @Post() @ApiConsumes('multipart/form-data') @ApiBody({ type: DocumentUploadDto })
  @ApiHeader({ name: 'Idempotency-Key', required: true, schema: { type: 'string', format: 'uuid' } })
  @ApiCreatedResponse({ type: DocumentEnvelopeDto })
  @UseInterceptors(MedicalTransferInterceptor, MedicalMultipartInterceptor)
  upload(@Req() request: AuthenticatedRequest, @Headers('idempotency-key') key: string, @Body() body: DocumentUploadDto, @UploadedFile() file: Upload | undefined) {
    return this.records.upload(request.principal, key, body, file);
  }
  @Get(':id') @ApiParam({ name: 'id', format: 'uuid' }) @ApiOkResponse({ type: DocumentEnvelopeDto })
  get(@Req() request: AuthenticatedRequest, @Param('id') id: string) { return this.records.get(request.principal, id); }
  @Patch(':id') @ApiParam({ name: 'id', format: 'uuid' }) @ApiBody({ type: DocumentPatchDto }) @ApiOkResponse({ type: DocumentEnvelopeDto })
  update(@Req() request: AuthenticatedRequest, @Param('id') id: string, @Body() body: DocumentPatchDto) { return this.records.update(request.principal, id, body); }
  @Delete(':id') @ApiParam({ name: 'id', format: 'uuid' }) @HttpCode(204) @ApiNoContentResponse()
  remove(@Req() request: AuthenticatedRequest, @Param('id') id: string) { return this.records.remove(request.principal, id); }
  @Get(':id/content') @ApiParam({ name: 'id', format: 'uuid' })
  @ApiProduces('application/pdf', 'image/jpeg', 'image/png')
  @ApiOkResponse({ schema: { type: 'string', format: 'binary' } })
  @Header('X-Content-Type-Options', 'nosniff') @UseInterceptors(MedicalTransferInterceptor)
  async content(@Req() request: AuthenticatedRequest, @Param('id') id: string) {
    const file = await this.records.content(request.principal, id);
    const name = encodeURIComponent(file.originalName).replace(/[!'()*]/g, char => `%${char.charCodeAt(0).toString(16).toUpperCase()}`);
    return new StreamableFile(file.body, { type: file.contentType, length: file.body.length, disposition: `attachment; filename="document"; filename*=UTF-8''${name}` });
  }
}
