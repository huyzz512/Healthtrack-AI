import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module.js';
import { UsersModule } from '../users/users.module.js';
import { VitalSignsModule } from '../vital-signs/vital-signs.module.js';
import { AlertsCoreModule } from './alerts-core.module.js';
import { AlertsApplicationService } from './alerts.service.js';
import { AlertsController,AlertQueryGuard } from './alerts.controller.js';
import { AlertsWorker } from './alerts.worker.js';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';

@Module({imports:[AuthModule,UsersModule,VitalSignsModule,AlertsCoreModule],controllers:[AlertsController],providers:[AlertsApplicationService,AlertQueryGuard,PrivateResourceGuard,AlertsWorker]})
export class SmartAlertsModule {}
