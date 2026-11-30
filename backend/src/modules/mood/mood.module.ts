import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module.js';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { JournalClock } from '../../common/journals/journal.js';
import { MoodController } from './mood.controller.js';
import { MoodApplicationService } from './mood.service.js';
import { MoodRepository } from './mood.port.js';
import { PrismaMoodRepository } from './prisma-mood.repository.js';
@Module({
  imports: [AuthModule], controllers: [MoodController],
  providers: [PrivateResourceGuard, JournalClock, MoodApplicationService, { provide: MoodRepository, useClass: PrismaMoodRepository }],
  exports: [MoodApplicationService],
})
export class MoodModule {}
