import { invalid, member, object, text } from '../../common/validation/health-input.js';
import { SECTIONS } from '../analytics/analytics.input.js';
import { fail } from './ai.policy.js';
import { localTime } from '../../common/time/local-day.js';

export interface InsightSelection { kind: 'EXPLAIN' | 'BRIEFING'; section?: string; metric?: string; includeCurrentBody?: boolean }
export function insightInput(value: unknown): InsightSelection | null {
  if (value === undefined) return null;
  const raw = object(value, ['kind', 'section', 'metric', 'includeCurrentBody']);
  const kind = member(raw.kind, ['EXPLAIN', 'BRIEFING'] as const);
  const section = raw.section === undefined ? undefined : member(raw.section, SECTIONS);
  const metric = raw.metric === undefined ? undefined : text(raw.metric, 80, true);
  if (metric && !section || kind === 'BRIEFING' && (metric || section)) return invalid();
  if(raw.includeCurrentBody !== undefined && typeof raw.includeCurrentBody !== 'boolean') return invalid();
  return { kind, ...(section ? { section } : {}), ...(metric ? { metric } : {}), ...(raw.includeCurrentBody !== undefined ? {includeCurrentBody:raw.includeCurrentBody as boolean} : {}) };
}

export function previousPeriod(startDate: string, endDate: string) {
  const days = Math.round((Date.parse(endDate) - Date.parse(startDate)) / 86400000) + 1;
  const shift = (day: string) => new Date(Date.parse(day) - days * 86400000).toISOString().slice(0, 10);
  return { startDate: shift(startDate), endDate: shift(endDate) };
}

// This catches unsupported numeric content; it does not prove clinical meaning
// or the association of a number with a particular metric. The UI retains facts.
export function validateInsightNumbers(answer: string, facts: Record<string, unknown>) {
  const allowed = new Set<number>([1, 2, 3]);
  const tokens = (value: string) => value.replaceAll('\u2212', '-').match(/(?<!\d)[-+]?\d+(?:[.,]\d+)*/g) ?? [];
  const numbers = (value: string) => tokens(value).flatMap(token => {
    // A mixed separator format must have valid thousands groups. It is the
    // same fact, not a new quantity (1.250,5 / 1,250.5 both mean 1250.5).
    if (token.includes('.') && token.includes(',')) {
      if (/^[+-]?\d{1,3}(?:\.\d{3})+,\d+$/.test(token)) return [Number(token.replaceAll('.', '').replace(',', '.'))];
      if (/^[+-]?\d{1,3}(?:,\d{3})+\.\d+$/.test(token)) return [Number(token.replaceAll(',', ''))];
      return [];
    }
    const decimal = Number(token.replace(',', '.'));
    const grouped = /^[+-]?\d{1,3}(?:[.,]\d{3})+$/.test(token) ? Number(token.replace(/[.,]/g, '')) : decimal;
    return [decimal, grouped].filter(Number.isFinite);
  });
  const visit = (value: unknown): void => {
    if (typeof value === 'number' && Number.isFinite(value)) allowed.add(value);
    else if (typeof value === 'string') {
      numbers(value).forEach(number => allowed.add(number));
      // The facts retain UTC instants; the answer may display those same
      // instants in the selected zone, including crossing a calendar day.
      if (typeof facts.timezone === 'string' && /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d+)?(?:Z|[+-]\d{2}:\d{2})$/.test(value) && Number.isFinite(Date.parse(value))) {
        const local = localTime(new Date(value), facts.timezone);
        numbers(`${local.date} ${local.time}:${local.second}`).forEach(number => allowed.add(number));
      }
    }
    else if (Array.isArray(value)) value.forEach(visit);
    else if (value && typeof value === 'object') Object.values(value).forEach(visit);
  };
  visit(facts);
  if (typeof facts.startDate === 'string' && typeof facts.endDate === 'string') allowed.add(Math.round((Date.parse(facts.endDate)-Date.parse(facts.startDate))/86400000)+1);
  for (const token of tokens(answer)) if (!numbers(token).some(number => allowed.has(number))) return fail(422, 'AI_OUTPUT_REJECTED');
}
