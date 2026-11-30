import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module.js';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { RemindersController } from './reminders.controller.js';
import { WaterIntakeController } from './water-intake.controller.js';
import { ReminderOccurrencesController } from './reminder-occurrences.controller.js';
import { RemindersApplicationService } from './reminders.service.js';
import { WaterIntakeApplicationService } from './water-intake.service.js';
import { RemindersRepository, ReminderClock, SystemReminderClock } from './reminders.port.js';
import { PrismaRemindersRepository } from './prisma-reminders.repository.js';

@Module({
  imports: [AuthModule], controllers: [RemindersController, WaterIntakeController, ReminderOccurrencesController],
  providers: [PrivateResourceGuard, RemindersApplicationService, WaterIntakeApplicationService,
    { provide: RemindersRepository, useClass: PrismaRemindersRepository }, { provide: ReminderClock, useClass: SystemReminderClock }],
  exports: [RemindersApplicationService, WaterIntakeApplicationService],
})
export class RemindersModule {}
