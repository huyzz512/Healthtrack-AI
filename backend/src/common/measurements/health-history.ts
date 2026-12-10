import type { ReadWindow } from '../analytics/source.js';

export interface HealthHistoryRow {
  id: string; at: bigint; sourceType: string; sourceApp: string | null;
  version: number; values: Record<string, number | null>;
}
export type HealthHistoryWindow = ReadWindow;
