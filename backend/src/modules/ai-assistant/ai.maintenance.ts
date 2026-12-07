import {Inject,Injectable,Logger} from '@nestjs/common';
import type {OnApplicationBootstrap,OnModuleDestroy} from '@nestjs/common';
import {AiClock,AiRepository} from './ai.port.js';
@Injectable()
export class AiMaintenance implements OnApplicationBootstrap,OnModuleDestroy {
 private timer:ReturnType<typeof setInterval>|null=null;
 private running:Promise<void>|null=null;
 private readonly logger=new Logger(AiMaintenance.name);
 constructor(@Inject(AiRepository) private readonly repository:AiRepository,@Inject(AiClock) private readonly clock:AiClock){}
 onApplicationBootstrap(){this.timer=setInterval(()=>{void this.runOnce().catch(()=>this.logger.warn('AI_MAINTENANCE_UNAVAILABLE'));},1000);this.timer.unref();}
 runOnce(){return this.running??=this.repository.maintenance(this.clock.now()).finally(()=>{this.running=null;});}
 async onModuleDestroy(){if(this.timer)clearInterval(this.timer);this.timer=null;if(this.running)await this.running;}
}
