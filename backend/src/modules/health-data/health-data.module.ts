import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module.js';
import { BodyMetricsModule } from '../body-metrics/body-metrics.module.js';
import { VitalSignsModule } from '../vital-signs/vital-signs.module.js';
import { HealthSyncModule } from '../health-sync/health-sync.module.js';
import { ActivityModule } from '../activity/activity.module.js';
import { SleepModule } from '../sleep/sleep.module.js';
import { AnalyticsModule } from '../analytics/analytics.module.js';
import { MeasurementClock } from '../../common/measurements/measurement.js';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { HealthDataController, HealthDataQueryGuard } from './health-data.controller.js';
import { HealthDataApplicationService } from './health-data.service.js';

@Module({ imports: [AuthModule,BodyMetricsModule,VitalSignsModule,HealthSyncModule,ActivityModule,SleepModule,AnalyticsModule],
  controllers: [HealthDataController], providers: [PrivateResourceGuard,HealthDataQueryGuard,MeasurementClock,HealthDataApplicationService],
  exports: [HealthDataApplicationService] })
export class HealthDataModule {}
