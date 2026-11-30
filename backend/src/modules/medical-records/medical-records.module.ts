import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module.js';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { MedicalRecordsController } from './medical-records.controller.js';
import { MedicalRecordsApplicationService } from './medical-records.service.js';
import { MedicalRecordsRepository, MedicalUploadLock } from './medical-records.port.js';
import { PrismaMedicalRecordsRepository } from './prisma-medical-records.repository.js';
import { PgMedicalUploadLock } from './pg-medical-upload.lock.js';
import { MedicalMultipartInterceptor, MedicalTransferInterceptor } from './medical-transfer.interceptor.js';

@Module({
  imports: [AuthModule], controllers: [MedicalRecordsController],
  providers: [PrivateResourceGuard, MedicalRecordsApplicationService, MedicalTransferInterceptor, MedicalMultipartInterceptor,
    { provide: MedicalRecordsRepository, useClass: PrismaMedicalRecordsRepository },
    { provide: MedicalUploadLock, useClass: PgMedicalUploadLock },
  ], exports: [MedicalRecordsApplicationService],
})
export class MedicalRecordsModule {}
