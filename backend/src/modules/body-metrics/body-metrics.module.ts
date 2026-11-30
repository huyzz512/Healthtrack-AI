import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module.js';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { MeasurementClock } from '../../common/measurements/measurement.js';
import { BodyMetricsController } from './body-metrics.controller.js';
import { BodyMetricsApplicationService } from './body-metrics.service.js';
import { BodyMetricsRepository } from './body-metrics.port.js';
import { PrismaBodyMetricsRepository } from './prisma-body-metrics.repository.js';

@Module({
  imports: [AuthModule], controllers: [BodyMetricsController],
  providers: [PrivateResourceGuard, MeasurementClock, BodyMetricsApplicationService, { provide: BodyMetricsRepository, useClass: PrismaBodyMetricsRepository }],
  exports: [BodyMetricsApplicationService],
})
export class BodyMetricsModule {}
