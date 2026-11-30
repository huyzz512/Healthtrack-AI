import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module.js';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { JournalClock } from '../../common/journals/journal.js';
import { NutritionController } from './nutrition.controller.js';
import { NutritionApplicationService } from './nutrition.service.js';
import { NutritionRepository } from './nutrition.port.js';
import { PrismaNutritionRepository } from './prisma-nutrition.repository.js';
@Module({
  imports: [AuthModule], controllers: [NutritionController],
  providers: [PrivateResourceGuard, JournalClock, NutritionApplicationService, { provide: NutritionRepository, useClass: PrismaNutritionRepository }],
  exports: [NutritionApplicationService],
})
export class NutritionModule {}
