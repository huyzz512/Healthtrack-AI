import { Module } from '@nestjs/common';
import { AlertsCoreModule } from '../smart-alerts/alerts-core.module.js';
import { AuthModule } from '../auth/auth.module.js';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { MeasurementClock } from '../../common/measurements/measurement.js';
import { VitalSignsController } from './vital-signs.controller.js';
import { VitalSignsApplicationService } from './vital-signs.service.js';
import { VitalSignsRepository } from './vital-signs.port.js';
import { PrismaVitalSignsRepository } from './prisma-vital-signs.repository.js';

@Module({
  imports: [AuthModule, AlertsCoreModule], controllers: [VitalSignsController],
  providers: [PrivateResourceGuard, MeasurementClock, VitalSignsApplicationService, { provide: VitalSignsRepository, useClass: PrismaVitalSignsRepository }],
  exports: [VitalSignsApplicationService],
})
export class VitalSignsModule {}
