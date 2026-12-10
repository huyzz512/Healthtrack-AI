import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module.js';
import { UsersModule } from '../users/users.module.js';
import { VitalSignsModule } from '../vital-signs/vital-signs.module.js';
import { AlertsCoreModule } from './alerts-core.module.js';
import { AlertsApplicationService } from './alerts.service.js';
import { AlertsController,AlertQueryGuard } from './alerts.controller.js';
import { AlertsWorker } from './alerts.worker.js';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { HealthSyncModule } from '../health-sync/health-sync.module.js';
import { HCAlertsEvaluator } from './hc-alerts.evaluator.js';
import { AlertsV2Controller } from './alerts-v2.controller.js';

@Module({imports:[AuthModule,UsersModule,VitalSignsModule,AlertsCoreModule,HealthSyncModule],controllers:[AlertsController,AlertsV2Controller],providers:[AlertsApplicationService,AlertQueryGuard,PrivateResourceGuard,AlertsWorker,HCAlertsEvaluator]})
export class SmartAlertsModule {}
