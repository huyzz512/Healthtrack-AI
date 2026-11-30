import { Inject, Injectable } from '@nestjs/common';
import type { OnModuleDestroy } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { Pool } from 'pg';
import { resourceError } from '../../common/validation/health-input.js';
import { MedicalUploadLock } from './medical-records.port.js';
import type { UploadLease } from './medical-records.port.js';

@Injectable()
export class PgMedicalUploadLock extends MedicalUploadLock implements OnModuleDestroy {
  private readonly pool: Pool;
  constructor(@Inject(ConfigService) config: ConfigService) {
    super();
    this.pool = new Pool({ connectionString: config.getOrThrow<string>('DATABASE_URL'), max: 2, connectionTimeoutMillis: 3000, idleTimeoutMillis: 10000 });
    // A dropped idle connection is not a request payload and is never logged.
    this.pool.on('error', () => {});
  }
  async run<T>(owner: string, key: string, work: (lease: UploadLease) => Promise<T>): Promise<T> {
    let client;
    try { client = await this.pool.connect(); } catch { throw resourceError(503, 'DATABASE_UNAVAILABLE'); }
    let alive = true, acquired = false;
    const dropped = () => { alive = false; };
    client.on('error', dropped);
    const lockKey = `medical-upload:${owner}:${key}`;
    try {
      try {
        const result = await client.query<{ locked: boolean }>('SELECT pg_try_advisory_lock(hashtextextended($1, 1)) AS locked', [lockKey]);
        acquired = result.rows[0]?.locked === true;
      } catch { throw resourceError(503, 'DATABASE_UNAVAILABLE'); }
      if (!acquired) throw resourceError(409, 'UPLOAD_IN_PROGRESS');
      return await work({ assertHeld() { if (!alive) throw resourceError(409, 'UPLOAD_IN_PROGRESS'); } });
    } finally {
      if (acquired && alive) {
        try { await client.query('SELECT pg_advisory_unlock(hashtextextended($1, 1))', [lockKey]); }
        catch { alive = false; }
      }
      client.removeListener('error', dropped);
      client.release(!alive);
    }
  }
  async onModuleDestroy(): Promise<void> { await this.pool.end(); }
}
