import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module.js';
import { HealthSyncModule } from '../health-sync/health-sync.module.js';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { ActivityApplicationService } from './activity.service.js';
import { ActivityRepository, ActivityClock } from './activity.port.js';
import { PrismaActivityRepository } from './prisma-activity.repository.js';
import { WorkoutsController, GoalsController, ActivityController, SuggestionsController, ActivityQueryGuard } from './activity.controller.js';

@Module({ imports: [AuthModule, HealthSyncModule], controllers: [WorkoutsController, GoalsController, ActivityController, SuggestionsController],
  providers: [PrivateResourceGuard, ActivityQueryGuard, ActivityApplicationService, ActivityClock, { provide: ActivityRepository, useClass: PrismaActivityRepository }], exports: [ActivityApplicationService] })
export class ActivityModule {}
