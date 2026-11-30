import { ApiProperty, ApiPropertyOptional } from '@nestjs/swagger';
import { Allow } from 'class-validator';
import { DOCUMENT_TYPES, MAX_FILE_BYTES } from './medical-records.port.js';
import type { DocumentType } from './medical-records.port.js';

export class DocumentPatchDto {
  @Allow() @ApiPropertyOptional({ maxLength: 150 }) title?: string;
  @Allow() @ApiPropertyOptional({ enum: DOCUMENT_TYPES }) type?: DocumentType;
  @Allow() @ApiPropertyOptional({ type: String, format: 'date', nullable: true }) documentDate?: string | null;
}
export class DocumentUploadDto {
  @Allow() @ApiProperty({ maxLength: 150 }) title!: string;
  @Allow() @ApiProperty({ enum: DOCUMENT_TYPES }) type!: DocumentType;
  @Allow() @ApiPropertyOptional({ type: String, format: 'date' }) documentDate?: string;
  @ApiProperty({ type: 'string', format: 'binary', description: `One PDF/JPG/JPEG/PNG, 1 to ${MAX_FILE_BYTES} bytes.` }) file!: unknown;
}
export class DocumentQueryDto {
  @Allow() @ApiPropertyOptional({ type: 'integer', minimum: 1, maximum: 1000000, default: 1 }) page?: string;
  @Allow() @ApiPropertyOptional({ type: 'integer', minimum: 1, maximum: 100, default: 20 }) pageSize?: string;
  @Allow() @ApiPropertyOptional({ maxLength: 150 }) q?: string;
  @Allow() @ApiPropertyOptional({ enum: DOCUMENT_TYPES }) type?: DocumentType;
  @Allow() @ApiPropertyOptional({ type: String, format: 'date' }) dateFrom?: string;
  @Allow() @ApiPropertyOptional({ type: String, format: 'date' }) dateTo?: string;
}
export class MedicalDocumentDto {
  @ApiProperty({ format: 'uuid' }) id!: string;
  @ApiProperty({ maxLength: 150 }) title!: string;
  @ApiProperty({ enum: DOCUMENT_TYPES }) type!: DocumentType;
  @ApiProperty({ type: String, format: 'date', nullable: true }) documentDate!: string | null;
  @ApiProperty() originalName!: string;
  @ApiProperty({ enum: ['application/pdf', 'image/jpeg', 'image/png'] }) contentType!: string;
  @ApiProperty({ type: 'integer', minimum: 1, maximum: MAX_FILE_BYTES }) sizeBytes!: number;
  @ApiProperty({ format: 'date-time' }) createdAt!: string;
  @ApiProperty({ format: 'date-time' }) updatedAt!: string;
}
export class DocumentEnvelopeDto {
  @ApiProperty({ type: MedicalDocumentDto }) data!: MedicalDocumentDto;
}
export class PageMetaDto {
  @ApiProperty({ type: 'integer', minimum: 1 }) page!: number;
  @ApiProperty({ type: 'integer', minimum: 1 }) pageSize!: number;
  @ApiProperty({ type: 'integer', minimum: 0 }) total!: number;
}
export class DocumentListDto {
  @ApiProperty({ type: [MedicalDocumentDto] }) data!: MedicalDocumentDto[];
  @ApiProperty({ type: PageMetaDto }) meta!: PageMetaDto;
}
