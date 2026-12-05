import { resourceError } from '../validation/health-input.js';

export interface OwnedObservation {
  id: string;
  at: bigint;
  values: Record<string, number | null>;
  category: string | null;
}
export interface ReadWindow { from: bigint; to: bigint }
export class QueryBudget {
  private readonly records = new Set<string>();
  private readonly samples = new Set<string>();
  addRecord(module: string, id: string): void { this.add(this.records, `${module}:${id}`); }
  addSample(module: string, id: string): void { this.add(this.samples, `${module}:${id}`); }
  private add(set: Set<string>, id: string) {
    set.add(id);
    if (set.size > 100_000) throw resourceError(422, 'ANALYTICS_QUERY_LIMIT_EXCEEDED');
  }
}
