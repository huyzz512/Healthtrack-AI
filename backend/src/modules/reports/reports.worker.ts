import { Inject,Injectable,Logger } from '@nestjs/common';
import type { OnApplicationBootstrap,OnModuleDestroy } from '@nestjs/common';
import { ReportsClock,ReportsRepository } from './reports.port.js';
import { ReportsApplicationService } from './reports.service.js';
@Injectable()
export class ReportsWorker implements OnApplicationBootstrap,OnModuleDestroy {
  private timer:ReturnType<typeof setInterval>|null=null;
  private running:Promise<boolean>|null=null;
  private abort:AbortController|null=null;
  private readonly logger=new Logger(ReportsWorker.name);
  constructor(@Inject(ReportsRepository) private readonly repository:ReportsRepository,@Inject(ReportsApplicationService) private readonly reports:ReportsApplicationService,@Inject(ReportsClock) private readonly clock:ReportsClock){}
  onApplicationBootstrap(){this.timer=setInterval(()=>{void this.runOnce().catch(()=>this.logger.warn('REPORT_WORKER_UNAVAILABLE'));},1000);this.timer.unref();}
  runOnce():Promise<boolean>{
    if(this.running)return this.running;
    this.running=this.tick().finally(()=>{this.running=null;});return this.running;
  }
  private async tick(){
    const job=await this.repository.claim(this.clock.now());if(!job)return false;
    const controller=new AbortController();this.abort=controller;
    const timeout=setTimeout(()=>controller.abort(),Math.max(1,job.attempt.leaseExpiresAt!.getTime()-this.clock.now().getTime()));timeout.unref();
    try{await this.reports.generate(job,controller.signal);return true;}finally{clearTimeout(timeout);this.abort=null;}
  }
  async onModuleDestroy(){if(this.timer)clearInterval(this.timer);this.timer=null;this.abort?.abort();if(this.running)await this.running;}
}
