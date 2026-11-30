import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module.js';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { HealthProfileController } from './health-profile.controller.js';
import { HealthProfileApplicationService } from './health-profile.service.js';
import { HealthProfileRepository } from './health-profile.port.js';
import { PrismaHealthProfileRepository } from './prisma-health-profile.repository.js';

@Module({
  imports: [AuthModule], controllers: [HealthProfileController],
  providers: [PrivateResourceGuard, HealthProfileApplicationService, { provide: HealthProfileRepository, useClass: PrismaHealthProfileRepository }],
  exports: [HealthProfileApplicationService],
})
export class HealthProfileModule {}
