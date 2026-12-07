import {Module} from '@nestjs/common';
import {AlertClock,AlertRepository,AlertSourceSink} from './alerts.port.js';
import {PrismaAlertRepository} from './prisma-alerts.repository.js';
import {AlertsSourceService} from './alerts-source.service.js';
@Module({providers:[AlertClock,{provide:AlertRepository,useClass:PrismaAlertRepository},{provide:AlertSourceSink,useClass:AlertsSourceService}],exports:[AlertRepository,AlertSourceSink,AlertClock]})
export class AlertsCoreModule {}
