import { Module } from '@nestjs/common';
import {AuthModule} from '../auth/auth.module.js';
import {AnalyticsModule} from '../analytics/analytics.module.js';
import {PrivateResourceGuard} from '../../common/http/private-resource.js';
import {AiController,AiQueryGuard} from './ai.controller.js';
import {AiApplicationService} from './ai.service.js';
import {AiCrypto} from './ai.crypto.js';
import {AiContext} from './ai.context.js';
import {AiClock,AiRepository} from './ai.port.js';
import {PrismaAiRepository} from './prisma-ai.repository.js';
import {AiMaintenance} from './ai.maintenance.js';

@Module({imports:[AuthModule,AnalyticsModule],controllers:[AiController],providers:[PrivateResourceGuard,AiQueryGuard,AiApplicationService,AiCrypto,AiContext,AiClock,AiMaintenance,{provide:AiRepository,useClass:PrismaAiRepository}]})
export class AiAssistantModule {}
