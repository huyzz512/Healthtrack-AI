import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module.js';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { SleepController } from './sleep.controller.js';
import { SleepApplicationService } from './sleep.service.js';

@Module({
  imports: [AuthModule],
  controllers: [SleepController],
  providers: [PrivateResourceGuard, SleepApplicationService],
  exports: [SleepApplicationService],
})
export class SleepModule {}
