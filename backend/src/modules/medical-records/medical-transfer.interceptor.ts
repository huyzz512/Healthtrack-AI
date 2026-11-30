import { HttpException, Injectable } from '@nestjs/common';
import type { CallHandler, ExecutionContext, NestInterceptor } from '@nestjs/common';
import { FileInterceptor } from '@nestjs/platform-express';
import type { Response } from 'express';
import { finalize } from 'rxjs';
import type { Observable } from 'rxjs';
import { resourceError } from '../../common/validation/health-input.js';
import { MAX_FILE_BYTES, MAX_METADATA_BYTES } from './medical-records.port.js';

// Keep buffers bounded even when a client disconnects while storage is writing.
// A slot is released only after both application work and the response finish.
@Injectable()
export class MedicalTransferInterceptor implements NestInterceptor {
  private active = 0;
  intercept(context: ExecutionContext, next: CallHandler): Observable<unknown> {
    if (this.active >= 2) throw new HttpException({ code: 'FILE_TRANSFER_LIMITED', message: 'File transfer capacity reached.', details: { retryAfterSeconds: 5 } }, 429);
    this.active++;
    const response = context.switchToHttp().getResponse<Response>();
    let responseDone = response.writableFinished || response.destroyed, workDone = false, released = false;
    const release = () => {
      if (!released && responseDone && workDone) {
        released = true; this.active--;
        response.removeListener('finish', finish); response.removeListener('close', finish);
      }
    };
    const finish = () => { responseDone = true; release(); };
    response.once('finish', finish); response.once('close', finish);
    return next.handle().pipe(finalize(() => { workDone = true; release(); }));
  }
}

const MultipartParser = FileInterceptor('file', {
  preservePath: true, defParamCharset: 'utf8',
  limits: { fileSize: MAX_FILE_BYTES + 1, files: 1, fields: 3, parts: 4, fieldSize: MAX_METADATA_BYTES, fieldNameSize: 32, fieldNestingDepth: 0, fieldArrayIndexLimit: 0, headerPairs: 32 },
});

@Injectable()
export class MedicalMultipartInterceptor implements NestInterceptor {
  private readonly parser = new MultipartParser();
  async intercept(context: ExecutionContext, next: CallHandler): Promise<Observable<unknown>> {
    try { return await this.parser.intercept(context, next); }
    catch (error) {
      const cause = error instanceof Error ? error.cause : null;
      const code = cause && typeof cause === 'object' && 'code' in cause ? cause.code : null;
      if (code === 'LIMIT_FILE_SIZE') throw resourceError(413, 'FILE_TOO_LARGE');
      if (code === 'LIMIT_FIELD_VALUE' || code === 'LIMIT_FIELD_KEY') throw resourceError(413, 'REQUEST_TOO_LARGE');
      if (error instanceof HttpException && [400, 413, 415].includes(error.getStatus())) throw resourceError(400, 'VALIDATION_FAILED');
      // Never return parser messages: they can contain caller-supplied field names.
      throw resourceError(500, 'INTERNAL_SERVER_ERROR');
    }
  }
}
