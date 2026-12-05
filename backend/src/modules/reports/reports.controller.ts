import { Body,Controller,Get,Header,Headers,HttpCode,Inject,Param,Post,Query,Req,StreamableFile } from '@nestjs/common';
import { ApiAcceptedResponse,ApiBody,ApiExtraModels,ApiHeader,ApiOkResponse,ApiParam,ApiProduces } from '@nestjs/swagger';
import type { AuthenticatedRequest } from '../auth/auth.guard.js';
import { phase8Api } from '../analytics/analytics.controller.js';
import { ReportsApplicationService } from './reports.service.js';
import * as D from './reports.dto.js';
const keyHeader=()=>ApiHeader({name:'Idempotency-Key',required:true,schema:{type:'string',format:'uuid'}});
const idParam=()=>ApiParam({name:'id',format:'uuid'});
@phase8Api('reports') @ApiExtraModels(D.ReportQueryDto) @Controller('reports')
export class ReportsController {
  constructor(@Inject(ReportsApplicationService) private readonly service:ReportsApplicationService){}
  @Post() @HttpCode(202) @keyHeader() @ApiBody({type:D.ReportCreateDto}) @ApiAcceptedResponse({type:D.ReportEnvelopeDto})
  create(@Req() r:AuthenticatedRequest,@Body() body:D.ReportCreateDto,@Headers('idempotency-key') key:string|undefined){return this.service.create(r.principal,body,key);}
  @Get() @ApiOkResponse({type:D.ReportListDto})
  list(@Req() r:AuthenticatedRequest,@Query() query:D.ReportQueryDto){return this.service.list(r.principal,query);}
  @Get(':id') @idParam() @ApiOkResponse({type:D.ReportEnvelopeDto})
  get(@Req() r:AuthenticatedRequest,@Param('id') id:string){return this.service.get(r.principal,id);}
  @Post(':id/retry') @HttpCode(202) @idParam() @keyHeader() @ApiBody({type:D.ReportRetryDto}) @ApiAcceptedResponse({type:D.ReportEnvelopeDto})
  retry(@Req() r:AuthenticatedRequest,@Param('id') id:string,@Body() body:D.ReportRetryDto,@Headers('idempotency-key') key:string|undefined){return this.service.retry(r.principal,id,body,key);}
  @Get(':id/content') @idParam() @Header('X-Content-Type-Options','nosniff') @ApiProduces('application/pdf')
  @ApiOkResponse({content:{'application/pdf':{schema:{type:'string',format:'binary'}}}})
  async content(@Req() r:AuthenticatedRequest,@Param('id') id:string){const body=await this.service.content(r.principal,id);return new StreamableFile(body,{type:'application/pdf',length:body.length,disposition:`attachment; filename="healthtrack-report-${id}.pdf"`});}
}
