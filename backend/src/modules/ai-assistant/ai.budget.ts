import type { AiRecords, TurnRow, UsageRow } from './ai.port.js';
import { limited } from './ai.policy.js';
export const windowId = (scope: string, subject: string, kind: string, window: string) => `${scope}:${subject}:${kind}:${window}`;
export function emptyUsage(scope: string, subject: string, kind: string, window: string, now: Date): UsageRow {
  return {
    id: windowId(scope, subject, kind, window),
    scope,
    subject,
    userId: scope === 'USER' ? subject : null,
    kind,
    window,
    count: 0,
    reservedMicroUsd: 0n,
    settledMicroUsd: 0n,
    version: 1,
    updatedAt: now
  };
}
export async function quota(records: AiRecords, owner: string, now: Date) {
  for (const [kind, window, limit, reset] of [
    ['REQUESTS_MINUTE', now.toISOString().slice(0, 16), 6, 60000 - now.getTime() % 60000],
    ['REQUESTS_DAY', now.toISOString().slice(0, 10), 30, 86400000 - now.getTime() % 86400000]
  ] as const) {
    const row = await records.usage(windowId('USER', owner, kind, window)) ?? emptyUsage('USER', owner, kind, window, now);
    if (row.count >= limit)
      limited('AI_RATE_LIMITED', reset / 1000);
    row.count++;
    row.version++;
    row.updatedAt = now;
    await records.saveUsage(row);
  }
}
export async function reserve(records: AiRecords, owner: string, now: Date, amount: bigint, dayCap: bigint, monthCap: bigint) {
  if (await records.active(owner, now) >= 1 || await records.active(null, now) >= 2)
    limited('AI_CAPACITY_UNAVAILABLE', 1);
  for (const [kind, window, cap, reset] of [
    [
      'SPEND_DAY',
      now.toISOString().slice(0, 10),
      dayCap,
      86400 - now.getTime() % 86400000 / 1000
    ],
    [
      'SPEND_MONTH',
      now.toISOString().slice(0, 7),
      monthCap,
      (Date.UTC(now.getUTCFullYear(), now.getUTCMonth() + 1, 1) - now.getTime()) / 1000
    ]
  ] as const) {
    const row = await records.usage(windowId('PROJECT', 'project', kind, window)) ?? emptyUsage('PROJECT', 'project', kind, window, now);
    if (row.reservedMicroUsd + row.settledMicroUsd + amount > cap)
      limited('AI_BUDGET_EXCEEDED', reset);
    row.reservedMicroUsd += amount;
    row.version++;
    row.updatedAt = now;
    await records.saveUsage(row);
  }
}
export async function releaseUndispatched(records: AiRecords, turn: TurnRow, now: Date) {
  if (turn.dispatchedAt || turn.reservedMicroUsd === 0n)
    return;
  for (const [kind, window] of [['SPEND_DAY', turn.dayWindow], ['SPEND_MONTH', turn.monthWindow]]) {
    const row = await records.usage(windowId('PROJECT', 'project', kind!, window!));
    if (!row || row.reservedMicroUsd < turn.reservedMicroUsd)
      throw new Error('AI budget integrity');
    row.reservedMicroUsd -= turn.reservedMicroUsd;
    row.version++;
    row.updatedAt = now;
    await records.saveUsage(row);
  }
  turn.reservedMicroUsd = 0n;
}

export function calculateUsageMicroUsd(
  usage: { inputTokens: number; outputTokens: number },
  inputUsdPer1M = 2.0,
  outputUsdPer1M = 8.0,
): bigint {
  const input = Math.max(0, usage.inputTokens);
  const output = Math.max(0, usage.outputTokens);
  if (input === 0 && output === 0) return 0n;
  // $1 per 1,000,000 tokens == 1 micro-USD per token.
  const micro = Math.ceil(input * inputUsdPer1M + output * outputUsdPer1M);
  return BigInt(Math.max(1, micro));
}

export async function settle(
  records: AiRecords,
  turn: TurnRow,
  usage: { inputTokens: number; outputTokens: number } | null | undefined,
  now: Date,
  inputUsdPer1M = 2.0,
  outputUsdPer1M = 8.0,
) {
  if (turn.reservedMicroUsd === 0n) return;
  if (!usage) return;
  const actual = calculateUsageMicroUsd(usage, inputUsdPer1M, outputUsdPer1M);
  for (const [kind, window] of [['SPEND_DAY', turn.dayWindow], ['SPEND_MONTH', turn.monthWindow]]) {
    const row = await records.usage(windowId('PROJECT', 'project', kind!, window!));
    if (!row || row.reservedMicroUsd < turn.reservedMicroUsd)
      throw new Error('AI budget integrity');
    row.reservedMicroUsd -= turn.reservedMicroUsd;
    row.settledMicroUsd += actual;
    row.version++;
    row.updatedAt = now;
    await records.saveUsage(row);
  }
  turn.reservedMicroUsd = 0n;
  turn.settledMicroUsd = actual;
  turn.usageCertain = true;
}
