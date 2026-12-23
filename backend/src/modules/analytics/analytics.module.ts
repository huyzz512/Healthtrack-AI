import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module.js';
import { BodyMetricsModule } from '../body-metrics/body-metrics.module.js';
import { VitalSignsModule } from '../vital-signs/vital-signs.module.js';
import { NutritionModule } from '../nutrition/nutrition.module.js';
import { MoodModule } from '../mood/mood.module.js';
import { ActivityModule } from '../activity/activity.module.js';
import { SleepModule } from '../sleep/sleep.module.js';
import { HealthSyncModule } from '../health-sync/health-sync.module.js';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { AnalyticsController,DashboardController,Phase8QueryGuard } from './analytics.controller.js';
import { AnalyticsApplicationService } from './analytics.service.js';
import { AnalyticsClock } from './analytics.port.js';

@Module({imports:[AuthModule,BodyMetricsModule,VitalSignsModule,NutritionModule,MoodModule,ActivityModule,SleepModule,HealthSyncModule],controllers:[AnalyticsController,DashboardController],providers:[PrivateResourceGuard,Phase8QueryGuard,AnalyticsApplicationService,AnalyticsClock],exports:[AnalyticsApplicationService]})
export class AnalyticsModule {}
