import {Inject,Injectable,Logger} from '@nestjs/common';
import type {OnApplicationBootstrap,OnModuleDestroy} from '@nestjs/common';
import {AlertRepository,AlertClock} from './alerts.port.js';
import {AlertsApplicationService} from './alerts.service.js';
import {HCAlertsEvaluator} from './hc-alerts.evaluator.js';
@Injectable()
export class AlertsWorker implements OnApplicationBootstrap,OnModuleDestroy {
 private timer:ReturnType<typeof setInterval>|null=null;
 private running:Promise<number>|null=null;
 private readonly logger=new Logger(AlertsWorker.name);
 constructor(@Inject(AlertRepository) private readonly repository:AlertRepository,@Inject(AlertsApplicationService) private readonly service:AlertsApplicationService,@Inject(AlertClock) private readonly clock:AlertClock,@Inject(HCAlertsEvaluator) private readonly hc:HCAlertsEvaluator){}
 onApplicationBootstrap(){this.timer=setInterval(()=>{void this.runOnce().catch(()=>this.logger.warn('SMART_ALERT_WORKER_UNAVAILABLE'));},1000);this.timer.unref();}
 runOnce(){return this.running??=this.tick().finally(()=>{this.running=null;});}
 private async tick(){let count=0;for(const owner of await this.repository.expiringOwners(this.clock.now()))await this.service.expireOwner(owner);
  for(let i=0;i<20;i++){const job=await this.repository.claimScan(this.clock.now());if(!job)break;try{await this.hc.scan(job);count++;}catch{await this.repository.failScan(job,this.clock.now());this.logger.warn('SMART_ALERT_SCAN_FAILED');}}
  for(let i=0;i<20;i++){const job=await this.repository.claim(this.clock.now());if(!job)break;try{if(job.sourceKind==='HC_HEART_RATE')await this.hc.evaluate(job);else await this.service.evaluate(job);count++;}catch{await this.repository.fail(job,this.clock.now());this.logger.warn('SMART_ALERT_EVALUATION_FAILED');}}
  return count;
 }
 async onModuleDestroy(){if(this.timer)clearInterval(this.timer);this.timer=null;if(this.running)await this.running;}
}
