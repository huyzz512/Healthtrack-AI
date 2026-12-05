import { applyDecorators,Body,Controller,Get,Inject,Injectable,Post,Query,Req,UseGuards,HttpCode } from '@nestjs/common';
import type { CanActivate,ExecutionContext } from '@nestjs/common';
import { ApiBearerAuth,ApiBody,ApiExtraModels,ApiOkResponse,ApiResponse,ApiTags,getSchemaPath } from '@nestjs/swagger';
import { AccessGuard } from '../auth/auth.guard.js';
import type { AuthenticatedRequest } from '../auth/auth.guard.js';
import { PrivateResourceGuard } from '../../common/http/private-resource.js';
import { invalid } from '../../common/validation/health-input.js';
import { ApiErrorEnvelopeDto } from '../health/health.dto.js';
import { ManualActivitySourceDto,ImportedActivitySourceDto } from '../activity/activity.dto.js';
import { AnalyticsApplicationService } from './analytics.service.js';
import * as D from './analytics.dto.js';
@Injectable()
export class Phase8QueryGuard implements CanActivate {
  canActivate(context:ExecutionContext){
    const r=context.switchToHttp().getRequest<AuthenticatedRequest>(),path=r.originalUrl.split('?')[0]!;
    const accepts=r.method==='GET'&&/^\/api\/v1\/(?:dashboard|reports)\/?$/i.test(path);
    if(!accepts&&Object.keys(r.query).length)return invalid();
    if(accepts&&Object.values(r.query).some(v=>typeof v!=='string'))return invalid();return true;
  }
}
export function phase8Api(tag:string){return applyDecorators(ApiTags(tag),ApiBearerAuth(),UseGuards(PrivateResourceGuard,AccessGuard,Phase8QueryGuard),
  ApiExtraModels(ApiErrorEnvelopeDto,ManualActivitySourceDto,ImportedActivitySourceDto,D.DashboardQueryDto),
  ...[400,401,403,404,409,413,422,429,503].map(status=>ApiResponse({status,content:{'application/json':{schema:{$ref:getSchemaPath(ApiErrorEnvelopeDto)}}},...(status===429?{headers:{'Retry-After':{schema:{type:'integer',minimum:1}}}}:{})})));}
@phase8Api('analytics') @Controller('analytics')
export class AnalyticsController {
  constructor(@Inject(AnalyticsApplicationService) private readonly service:AnalyticsApplicationService){}
  @Get('options') @ApiOkResponse({type:D.AnalyticsOptionsEnvelopeDto})
  options(@Req() r:AuthenticatedRequest){return this.service.options(r.principal);}
  @Post('query') @HttpCode(200) @ApiBody({type:D.AnalyticsQueryDto}) @ApiOkResponse({type:D.AnalyticsEnvelopeDto})
  query(@Req() r:AuthenticatedRequest,@Body() body:D.AnalyticsQueryDto){return this.service.query(r.principal,body);}
}
@phase8Api('dashboard') @Controller('dashboard')
export class DashboardController {
  constructor(@Inject(AnalyticsApplicationService) private readonly service:AnalyticsApplicationService){}
  @Get() @ApiOkResponse({type:D.DashboardEnvelopeDto})
  get(@Req() r:AuthenticatedRequest,@Query() query:D.DashboardQueryDto){return this.service.dashboard(r.principal,query);}
}
