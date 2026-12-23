const IANA_TIMEZONE_ALIASES: Record<string, string> = {
  'Asia/Saigon': 'Asia/Ho_Chi_Minh',
  'Asia/Calcutta': 'Asia/Kolkata',
  'Asia/Katmandu': 'Asia/Kathmandu',
  'Asia/Rangoon': 'Asia/Yangon',
  'Etc/UTC': 'UTC',
  'Etc/GMT': 'UTC',
};

export function canonicalizeTimezone(value: string): string {
  const resolved = new Intl.DateTimeFormat('en', { timeZone: value }).resolvedOptions().timeZone;
  return IANA_TIMEZONE_ALIASES[resolved] ?? resolved;
}

export function sameTimezone(a: string, b: string): boolean {
  if (a === b) return true;
  try {
    return canonicalizeTimezone(a) === canonicalizeTimezone(b);
  } catch {
    return false;
  }
}

const formatters = new Map<string, Intl.DateTimeFormat>();
function formatter(zone: string): Intl.DateTimeFormat {
  let result = formatters.get(zone);
  if (!result) {
    if (formatters.size >= 64) formatters.delete(formatters.keys().next().value!);
    result = new Intl.DateTimeFormat('en-GB', { timeZone: zone, calendar: 'iso8601', numberingSystem: 'latn', era: 'short', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23' });
    formatters.set(zone, result);
  }
  return result;
}
export function localTime(instant: Date, zone: string) {
  const parts = Object.fromEntries(formatter(zone).formatToParts(instant).map(part => [part.type, part.value]));
  const year = parts.era === 'BC' ? 1 - Number(parts.year) : Number(parts.year);
  // Offset probes can cross the wire's year bounds. ISO expanded years keep
  // those internal probes valid without changing accepted API date formats.
  const yearText = year >= 0 && year <= 9999 ? String(year).padStart(4, '0') : `${year < 0 ? '-' : '+'}${String(Math.abs(year)).padStart(6, '0')}`;
  return { date: `${yearText}-${parts.month}-${parts.day}`, time: `${parts.hour}:${parts.minute}`, second: Number(parts.second) };
}
// Evaluate the offsets around this wall date, then verify each candidate by
// round-trip. This preserves sub-hour/second offsets and picks the earlier fold.
// New revision eligibility is bounded by its creation instant (no fabricated
// pre-Foundation history); gap candidates fail the exact round-trip.
export function firstWallInstant(date: string, time: string, zone: string): Date | null {
  const wall = Date.parse(`${date}T${time}:00.000Z`), offsets = new Set<number>();
  for (let hour = -36; hour <= 36; hour++) {
    const probe = new Date(wall + hour * 3600000), local = localTime(probe, zone);
    offsets.add(Date.parse(`${local.date}T${local.time}:${String(local.second).padStart(2, '0')}.000Z`) - probe.getTime());
  }
  const matches: number[] = [];
  for (const offset of offsets) {
    const candidate = new Date(wall - offset), local = localTime(candidate, zone);
    if (local.date === date && local.time === time && local.second === 0) matches.push(candidate.getTime());
  }
  return matches.length ? new Date(Math.min(...matches)) : null;
}
export function localDayExists(date: string, zone: string): boolean {
  // Check each wall hour against nearby offsets. A whole skipped date never
  // round-trips; a midnight-only gap must not hide the rest of an existing day.
  for (const hour of [12, ...Array.from({ length: 24 }, (_, i) => i).filter(i => i !== 12)]) {
    if (firstWallInstant(date, `${String(hour).padStart(2, '0')}:00`, zone)) return true;
  }
  return false;
}
