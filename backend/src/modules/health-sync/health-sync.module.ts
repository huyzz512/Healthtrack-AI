import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module.js';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { HealthSyncController } from './health-sync.controller.js';
import { HealthSyncApplicationService } from './health-sync.service.js';
import { HealthSyncClock, HealthSyncRepository } from './health-sync.port.js';
import { PrismaHealthSyncRepository } from './prisma-health-sync.repository.js';
import { HealthSyncThrottleGuard } from './health-sync.guard.js';
import { AlertsCoreModule } from '../smart-alerts/alerts-core.module.js';

@Module({ imports: [AuthModule,AlertsCoreModule], controllers: [HealthSyncController],
  providers: [HealthSyncApplicationService, HealthSyncClock, PrivateResourceGuard, HealthSyncThrottleGuard,
    { provide: HealthSyncRepository, useClass: PrismaHealthSyncRepository }],
  exports: [HealthSyncApplicationService],
})
export class HealthSyncModule {}
