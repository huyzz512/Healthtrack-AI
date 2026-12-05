import type { ConfigService } from '@nestjs/config';
import type { Prisma } from '../../generated/prisma/client.js';
import type { OwnedObservation, ReadWindow } from '../../common/analytics/source.js';
import { resourceError } from '../../common/validation/health-input.js';

// Called only by each owning repository with static identifiers. All values are
// parameters, including owner/window/cursor; SQL keeps stored microseconds exact.
export async function readOwnedObservations(scope: object, config: ConfigService,
  table: 'body_metrics' | 'vital_signs' | 'food_entries' | 'mood_entries',
  timeField: string, valueFields: readonly string[], category: string | null, window: ReadWindow, owner: string,
): Promise<OwnedObservation[]> {
  const schema = new URL(config.getOrThrow<string>('DATABASE_URL')).searchParams.get('schema') ?? 'public';
  const quote = (name: string) => { if (!/^[a-zA-Z_][a-zA-Z0-9_]*$/.test(name)) throw new Error('Invalid static SQL identifier'); return `"${name}"`; };
  const name = `${quote(schema)}.${quote(table)}`, at = `(extract(epoch FROM ${quote(timeField)}) * 1000000000)`;
  const filter = `"userId"=$1::uuid AND "deletedAt" IS NULL AND ${at}>=$2::numeric AND ${at}<$3::numeric${table === 'body_metrics' || table === 'vital_signs' ? ' AND "sourceType"=\'USER_INPUT\'' : ''}`;
  const db = scope as Prisma.TransactionClient, args = [owner, window.from.toString(), window.to.toString()];
  const count = await db.$queryRawUnsafe<{ count: bigint }[]>(`SELECT count(*) FROM ${name} WHERE ${filter}`, ...args);
  if (count[0]!.count > 100_000n) throw resourceError(422, 'ANALYTICS_QUERY_LIMIT_EXCEEDED');
  const fields = [...valueFields, ...(category ? [category] : [])].map(field => `${quote(field)}::text AS ${quote(field)}`).join(',');
  const result: OwnedObservation[] = []; let cursor: string | null = null;
  for (;;) {
    const rows: (Record<string, string | null> & { id: string; at: string })[] = await db.$queryRawUnsafe<(Record<string, string | null> & { id: string; at: string })[]>(
      `SELECT id::text,${at}::text AS at${fields ? ',' + fields : ''} FROM ${name} WHERE ${filter} AND ($4::uuid IS NULL OR id>$4::uuid) ORDER BY id LIMIT 500`, ...args, cursor);
    for (const row of rows) {
      const values = Object.fromEntries(valueFields.map(field => [field, row[field] === null ? null : Number(row[field])]));
      result.push({ id: row.id, at: BigInt(row.at.split('.')[0]!), values, category: category ? row[category] ?? null : null });
    }
    if (result.length > 100_000) throw resourceError(422, 'ANALYTICS_QUERY_LIMIT_EXCEEDED');
    if (rows.length < 500) return result;
    cursor = rows.at(-1)!.id;
  }
}
