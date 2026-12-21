import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module.js';
import { AnalyticsModule } from '../analytics/analytics.module.js';
import { HealthProfileModule } from '../health-profile/health-profile.module.js';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { Phase8QueryGuard } from '../analytics/analytics.controller.js';
import { ReportsClock,ReportsRepository } from './reports.port.js';
import { PrismaReportsRepository } from './prisma-reports.repository.js';
import { ReportsApplicationService } from './reports.service.js';
import { ReportsController } from './reports.controller.js';
import { ReportsWorker } from './reports.worker.js';

@Module({imports:[AuthModule,AnalyticsModule,HealthProfileModule],controllers:[ReportsController],providers:[PrivateResourceGuard,Phase8QueryGuard,ReportsClock,ReportsApplicationService,ReportsWorker,{provide:ReportsRepository,useClass:PrismaReportsRepository}]})
export class ReportsModule {}
