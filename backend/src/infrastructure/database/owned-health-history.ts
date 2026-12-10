import type { ConfigService } from '@nestjs/config';
import type { Prisma } from '../../generated/prisma/client.js';
import type { HealthHistoryRow, HealthHistoryWindow } from '../../common/measurements/health-history.js';
import { resourceError } from '../../common/validation/health-input.js';

// Static table/field names come exclusively from their owning repository.
export async function readOwnedHealthHistory(scope: object, config: ConfigService,
  table: 'body_metrics' | 'vital_signs', fields: readonly string[], owner: string,
  window: HealthHistoryWindow): Promise<HealthHistoryRow[]> {
  const quote = (name: string) => {
    if (!/^[a-zA-Z_][a-zA-Z0-9_]*$/.test(name)) throw new Error('Invalid static identifier');
    return `"${name}"`;
  };
  const schema = new URL(config.getOrThrow<string>('DATABASE_URL')).searchParams.get('schema') ?? 'public';
  const name = `${quote(schema)}.${quote(table)}`;
  const at = '(extract(epoch FROM "measuredAt")*1000000000)';
  const filter = `"userId"=$1::uuid AND "deletedAt" IS NULL AND ${at}>=$2::numeric AND ${at}<$3::numeric`;
  const args = [owner, window.from.toString(), window.to.toString()];
  const db = scope as Prisma.TransactionClient;
  const count = await db.$queryRawUnsafe<{ count: bigint }[]>(`SELECT count(*) FROM ${name} WHERE ${filter}`, ...args);
  if (count[0]!.count > 100_000n) throw resourceError(422, 'ANALYTICS_QUERY_LIMIT_EXCEEDED');
  const values = fields.map(field => `${quote(field)}::text AS ${quote(field)}`).join(',');
  const result: HealthHistoryRow[] = [];
  let cursor: string | null = null;
  for (;;) {
    const rows: (Record<string, string | null> & { id: string; at: string; sourceType: string; version: string })[] = await db.$queryRawUnsafe<
      (Record<string, string | null> & { id: string; at: string; sourceType: string; version: string })[]>(
      `SELECT id::text,${at}::text AS at,"sourceType"::text,"sourceApp",version::text,${values} FROM ${name}
       WHERE ${filter} AND ($4::uuid IS NULL OR id>$4::uuid) ORDER BY id LIMIT 500`, ...args, cursor);
    for (const row of rows) {
      if (result.length >= 100_000) throw resourceError(422, 'ANALYTICS_QUERY_LIMIT_EXCEEDED');
      result.push({ id: row.id, at: BigInt(row.at.split('.')[0]!), sourceType: row.sourceType,
        sourceApp: row.sourceApp ?? null, version: Number(row.version),
        values: Object.fromEntries(fields.map(field => [field, row[field] === null ? null : Number(row[field])])) });
    }
    if (rows.length < 500) return result;
    cursor = rows.at(-1)!.id;
  }
}
