import { HttpException, Inject, Injectable } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { AuthApplicationService } from '../auth/auth.service.js';
import type { Principal } from '../auth/auth.crypto.js';
import { BodyMetricsApplicationService } from '../body-metrics/body-metrics.service.js';
import { VitalSignsApplicationService } from '../vital-signs/vital-signs.service.js';
import { VITAL_LIMITS } from '../vital-signs/vital-signs.port.js';
import { NutritionApplicationService } from '../nutrition/nutrition.service.js';
import { MoodApplicationService } from '../mood/mood.service.js';
import { ActivityApplicationService } from '../activity/activity.service.js';
import { SleepApplicationService } from '../sleep/sleep.service.js';
import { HealthSyncApplicationService } from '../health-sync/health-sync.service.js';
import type { SyncType } from '../health-sync/health-sync.input.js';
import { instant, nsNow, nanos } from '../activity/activity.input.js';
import type { SourcePolicy } from '../activity/activity.input.js';
import { metric as intervalMetric } from '../activity/activity.progress.js';
import type { Metric } from '../activity/activity.progress.js';
import type { Observation } from '../activity/activity.port.js';
import { QueryBudget } from '../../common/analytics/source.js';
import type { OwnedObservation } from '../../common/analytics/source.js';
import { MEALS, MOODS } from '../../common/journals/journal.js';
import { database, object } from '../../common/validation/health-input.js';
import { AnalyticsClock } from './analytics.port.js';
import { failure, queryInput, SECTIONS, windows } from './analytics.input.js';
import type { AnalyticsQuery, DayWindow, Section } from './analytics.input.js';
import { emptyBucket, numericBucket } from './analytics.math.js';
import type { Bucket, Point } from './analytics.math.js';
const MANUAL: SourcePolicy = { sourceType: 'USER_INPUT' };
export const DEFINITIONS = [
  ['BODY_METRICS', 'heightCm', 'cm', 'MEAN'],
  ['BODY_METRICS', 'weightKg', 'kg', 'MEAN'],
  ['BODY_METRICS', 'bmi', 'kg/m²', 'MEAN'],
  ['VITAL_SIGNS', 'heartRateBpm', 'bpm', 'MEAN'],
  ['VITAL_SIGNS', 'systolicMmHg', 'mmHg', 'MEAN'],
  ['VITAL_SIGNS', 'diastolicMmHg', 'mmHg', 'MEAN'],
  ['VITAL_SIGNS', 'bodyTemperatureCelsius', '°C', 'MEAN'],
  ['VITAL_SIGNS', 'oxygenSaturationPercent', '%', 'MEAN'],
  ['VITAL_SIGNS', 'respiratoryRatePerMin', 'breaths/min', 'MEAN'],
  ['ACTIVITY', 'steps', 'STEPS', 'SUM'],
  ['ACTIVITY', 'elapsedMinutes', 'MINUTES', 'UNION'],
  ['ACTIVITY', 'sessionCount', 'SESSIONS', 'COUNT'],
  ['ACTIVITY', 'distanceMeters', 'METERS', 'SUM'],
  ['ACTIVITY', 'caloriesBurnedKcal', 'KCAL', 'SUM'],
  ['NUTRITION', 'caloriesKcal', 'KCAL', 'SUM'],
  ['MOOD', 'mood', 'COUNT', 'COUNTS'],
  ['SLEEP', 'elapsedMinutes', 'MINUTES', 'UNION'],
] as const;
export interface Series {
  metric: string;
  unit: string;
  source: SourcePolicy;
  aggregation: string;
  state: string;
  summary: Bucket;
  lastKnownSummary?: Bucket | null;
  buckets: Bucket[];
  coverage: unknown;
}
type GoalPeriod = Awaited<ReturnType<ActivityApplicationService['analyticsGoalPeriods']>>[number];
export interface AnalyticsSection {
  section: Section;
  state: string;
  errorCode: string | null;
  series: Series[];
  goalPeriods: GoalPeriod[];
  observationCount: number;
  excludedCount: number;
}
export interface AnalyticsResult {
  startDate: string;
  endDate: string;
  timezone: string;
  from: string;
  to: string;
  observedTo: string | null;
  asOf: string;
  sections: AnalyticsSection[];
}
type HCData = Awaited<ReturnType<HealthSyncApplicationService['analyticsRead']>>;
function coverage(data: HCData) {
  return {
    connectionStatus: data.connection.status,
    state: data.stream?.coverageState ?? 'NEVER_SYNCED',
    verifiedFrom: data.stream?.verifiedFromNs == null ? null : instant(data.stream.verifiedFromNs),
    verifiedTo: data.stream?.verifiedToNs == null ? null : instant(data.stream.verifiedToNs),
    lastCompletedSnapshotAt: data.stream?.lastCompletedSnapshotAt?.toISOString() ?? null
  };
}
function covered(data: HCData, day: DayWindow): boolean {
  return day.observedTo === null || data.connection.status === 'ACTIVE' && data.connection.allowedDataTypes.includes(data.stream?.recordType as SyncType) && !data.open && data.stream?.coverageState === 'COMPLETE_WITHIN_WINDOW' && data.stream.verifiedFromNs !== null && data.stream.verifiedToNs !== null && data.stream.verifiedFromNs <= day.from && data.stream.verifiedToNs >= day.observedTo;
}
function lastConfirmed(data: HCData | null, day: DayWindow, calculate: (window: DayWindow) => Bucket): Bucket | null {
  const verifiedTo = data?.stream?.verifiedToNs;
  if (!data || verifiedTo == null || day.observedTo === null)
    return null;
  const cutoff = verifiedTo < day.observedTo ? verifiedTo : day.observedTo;
  if (cutoff <= day.from)
    return null;
  const window = { ...day, observedTo: cutoff };
  if (!covered(data, window))
    return null;
  const result = calculate(window);
  return result.state === 'AVAILABLE' ? result : null;
}
const definitions = (section: Section) => DEFINITIONS.filter(row => row[0] === section);
function sectionState(states: string[]): string {
  if (!states.length || states.every(s => ['NO_DATA', 'OUTSIDE_RANGE'].includes(s)))
    return 'NO_DATA';
  if (states.every(s => s === 'SOURCE_UNAVAILABLE'))
    return 'SOURCE_UNAVAILABLE';
  if (states.every(s => s === 'LEGACY_UNSUPPORTED'))
    return 'LEGACY_UNSUPPORTED';
  return states.some(s => ['PARTIAL', 'CONFLICTED', 'SOURCE_UNAVAILABLE', 'LEGACY_UNSUPPORTED'].includes(s)) ? 'PARTIAL' : 'AVAILABLE';
}
@Injectable()
export class AnalyticsApplicationService {
  constructor(
    @Inject(AuthApplicationService)
    private readonly auth: AuthApplicationService,
    @Inject(BodyMetricsApplicationService)
    private readonly body: BodyMetricsApplicationService,
    @Inject(VitalSignsApplicationService)
    private readonly vitals: VitalSignsApplicationService,
    @Inject(NutritionApplicationService)
    private readonly nutrition: NutritionApplicationService,
    @Inject(MoodApplicationService)
    private readonly mood: MoodApplicationService,
    @Inject(ActivityApplicationService)
    private readonly activity: ActivityApplicationService,
    @Inject(SleepApplicationService)
    private readonly sleep: SleepApplicationService,
    @Inject(HealthSyncApplicationService)
    private readonly sync: HealthSyncApplicationService,
    @Inject(ConfigService)
    private readonly config: ConfigService,
    @Inject(AnalyticsClock)
    private readonly clock: AnalyticsClock) { }
  query(principal: Principal, input: unknown) {
    const q = queryInput(input), now = this.clock.now(), days = windows(q, now);
    return database(() => this.auth.runAuthorized(principal, scope => this.queryIn(principal, scope, q, now, days)));
  }
  dashboard(principal: Principal, input: unknown) {
    const raw = object(input, ['date', 'timezone']);
    const q = queryInput({
      startDate: raw.date,
      endDate: raw.date,
      timezone: raw.timezone,
      sections: ['BODY_METRICS', 'VITAL_SIGNS', 'ACTIVITY', 'NUTRITION', 'MOOD'],
      bodySource: MANUAL,
      vitalsSource: MANUAL,
      activitySource: MANUAL
    });
    const now = this.clock.now(), days = windows(q, now);
    return database(() => this.auth.runAuthorized(principal, async (scope) => {
      const selection = await this.activity.analyticsGoalSelection(principal, scope);
      if (selection.ids.length) {
        q.sections.push('GOALS');
        q.goalIds = selection.ids;
      }
      return {
        ...await this.queryIn(principal, scope, q, now, days),
        date: q.startDate,
        goalSelection: { goalIds: selection.ids, total: selection.total, limit: 10 }
      };
    }));
  }
  options(principal: Principal) {
    return database(() => this.auth.runAuthorized(principal, scope => this.optionsIn(principal, scope)));
  }
  private async optionsIn(principal: Principal, scope: object) {
    const choices = await this.sync.analyticsSources(principal, scope);
    const supports = (types: string[]) => SECTIONS.filter(s => s === 'BODY_METRICS' ? types.some(t => ['HEIGHT', 'WEIGHT'].includes(t)) : s === 'VITAL_SIGNS' ? types.includes('HEART_RATE') : s === 'ACTIVITY' ? types.some(t => ['STEPS', 'EXERCISE'].includes(t)) : s === 'SLEEP' ? types.includes('SLEEP') : false);
    const sources = [
      {
        ...MANUAL,
        connectionId: null,
        sourceApp: null,
        connectionStatus: null,
        supportedSections: [...SECTIONS],
        supportedMetrics: DEFINITIONS.map(d => d[1]),
        coverage: null as unknown
      },
      ...choices.map(c => {
        const types = c.streams.map(s => s.recordType);
        return {
          sourceType: 'HEALTH_CONNECT' as const,
          connectionId: c.connectionId,
          sourceApp: c.sourceApp,
          connectionStatus: c.connection.status,
          supportedSections: supports(types),
          supportedMetrics: [
            ...(types.includes('WEIGHT') ? ['weightKg'] : []),
            ...(types.includes('HEIGHT') ? ['heightCm'] : []),
            ...(types.includes('HEART_RATE') ? ['heartRateBpm'] : []),
            ...(types.includes('STEPS') ? ['steps'] : []),
            ...(types.includes('EXERCISE') ? ['elapsedMinutes', 'sessionCount'] : []),
            ...(types.includes('SLEEP') ? ['elapsedMinutes'] : [])
          ],
          coverage: c.streams.map(s => ({ recordType: s.recordType, state: s.coverageState }))
        };
      })
    ];
    return {
      sections: [...SECTIONS],
      metrics: DEFINITIONS.map(([section, metric, unit, aggregation]) => ({
        section,
        metric,
        unit,
        aggregation,
        sourceTypes: [
          'USER_INPUT',
          ...(['NUTRITION', 'MOOD'].includes(section) || metric === 'bmi' || ['distanceMeters', 'caloriesBurnedKcal'].includes(metric) || section === 'VITAL_SIGNS' && metric !== 'heartRateBpm' ? [] : ['HEALTH_CONNECT'])
        ]
      })),
      sources,
      limits: {
        maxDays: 366,
        maxGoals: 10,
        maxCandidateRecords: 100000,
        maxObservations: 100000,
        maxGoalPeriods: 3660
      },
      capabilities: {
        aiSummary: false,
        comparison: false,
        medicalAttachments: false,
        realPdfEnabled: this.config.get('PDF_PROVIDER') === 'pdfkit'
      }
    };
  }
  async validateSources(principal: Principal, scope: object, q: AnalyticsQuery) {
    const policies = [
      ['BODY_METRICS', q.bodySource],
      ['VITAL_SIGNS', q.vitalsSource],
      ['ACTIVITY', q.activitySource],
      ['SLEEP', q.sleepSource]
    ] as const;
    const needsOptions = policies.some(([section, policy]) => q.sections.includes(section) && policy?.sourceType === 'HEALTH_CONNECT');
    const options = needsOptions ? await this.optionsIn(principal, scope) : { sources: [] as Awaited<ReturnType<AnalyticsApplicationService['optionsIn']>>['sources'] };
    for (const [section, policy] of [
      ['BODY_METRICS', q.bodySource],
      ['VITAL_SIGNS', q.vitalsSource],
      ['ACTIVITY', q.activitySource],
      ['SLEEP', q.sleepSource]
    ] as const) {
      if (!q.sections.includes(section) || policy?.sourceType !== 'HEALTH_CONNECT')
        continue;
      const chosen = options.sources.find(s => s.sourceType === 'HEALTH_CONNECT' && s.connectionId === policy.connectionId && s.sourceApp === policy.sourceApp);
      if (!chosen) {
        await this.sync.analyticsConnection(principal, scope, policy.connectionId);
        failure('ANALYTICS_SOURCE_UNAVAILABLE');
      }
      if (!(chosen!.supportedSections as readonly Section[]).includes(section))
        failure('ANALYTICS_SOURCE_UNAVAILABLE');
    }
    if (q.sections.includes('GOALS') && q.goalIds)
      await this.activity.analyticsValidateGoals(principal, scope, q.goalIds);
  }
  async queryIn(principal: Principal, scope: object, q: AnalyticsQuery, now = this.clock.now(), days = windows(q, now)): Promise<AnalyticsResult> {
    return this.auth.useAuthorizedScope(principal, scope, async () => {
      const budget = new QueryBudget(), from = days[0]!.from, to = days.at(-1)!.to, cut = to < nsNow(now) ? to : nsNow(now), whole: DayWindow = { date: q.startDate, from, to, observedTo: cut > from ? cut : null };
      const sections: AnalyticsSection[] = [];
      for (const section of q.sections) {
        try {
          sections.push(await this.auth.readSection(principal, scope, async () => {
            await this.validateSources(principal, scope, { ...q, sections: [section] });
            return this.readSection(principal, scope, section, q, days, whole, now, budget);
          }));
        }
        catch (e) {
          if (e instanceof HttpException) {
            const response = e.getResponse() as {
              code?: string;
            };
            if ([400, 401, 403, 404].includes(e.getStatus()) || response.code === 'ANALYTICS_SOURCE_UNAVAILABLE')
              throw e;
            if (response.code?.includes('QUERY_LIMIT_EXCEEDED'))
              failure('ANALYTICS_QUERY_LIMIT_EXCEEDED');
          }
          const code = e && typeof e === 'object' && 'code' in e ? String(e.code) : '';
          if (['P1001', 'P1002', 'P1017', 'P2024', 'P2028', '08006', '57P01'].includes(code))
            throw e;
          sections.push({
            section,
            state: 'SOURCE_UNAVAILABLE',
            errorCode: 'ANALYTICS_SOURCE_UNAVAILABLE',
            series: [],
            goalPeriods: [],
            observationCount: 0,
            excludedCount: 0
          });
        }
      }
      return {
        startDate: q.startDate,
        endDate: q.endDate,
        timezone: q.timezone,
        from: instant(from),
        to: instant(to),
        observedTo: whole.observedTo === null ? null : instant(whole.observedTo),
        asOf: now.toISOString(),
        sections
      };
    });
  }
  private async readSection(principal: Principal, scope: object, section: Section, q: AnalyticsQuery, days: DayWindow[], whole: DayWindow, now: Date, budget: QueryBudget): Promise<AnalyticsSection> {
    if (section === 'GOALS') {
      const periods = await this.activity.analyticsGoalPeriods(principal, scope, q.goalIds!, q.startDate, q.endDate, now, budget);
      return {
        section,
        state: sectionState(periods.map(p => p.state)),
        errorCode: null,
        series: [],
        goalPeriods: periods,
        observationCount: periods.filter(p => p.state === 'AVAILABLE').length,
        excludedCount: periods.filter(p => p.state === 'LEGACY_UNSUPPORTED').length
      };
    }
    const policy = section === 'BODY_METRICS' ? q.bodySource! : section === 'VITAL_SIGNS' ? q.vitalsSource! : section === 'ACTIVITY' ? q.activitySource! : section === 'SLEEP' ? q.sleepSource! : MANUAL;
    if (whole.observedTo === null) {
      const series = definitions(section).map(([, key, unit, aggregation]) => ({
        metric: key,
        unit,
        source: policy,
        aggregation,
        state: 'OUTSIDE_RANGE',
        summary: emptyBucket(whole, 'OUTSIDE_RANGE'),
        buckets: days.map(d => emptyBucket(d, 'OUTSIDE_RANGE')),
        coverage: null
      }));
      return {
        section,
        state: 'NO_DATA',
        errorCode: null,
        series,
        goalPeriods: [],
        observationCount: 0,
        excludedCount: 0
      };
    }
    const to = whole.observedTo ?? whole.from, window = { from: whole.from, to }, series: Series[] = [], observed = new Set<string>(), excluded = new Set<string>();
    const register = (module: string, id: string) => { budget.addRecord(module, id); budget.addSample(module, id); };
    const addNumeric = (key: string, points: Point[], hc: HCData | null, labels: readonly string[] = []) => {
      for (const p of points) {
        if (p.valid)
          observed.add(p.id);
        else
          excluded.add(p.id);
      }
      const def = definitions(section).find(d => d[1] === key)!;
      const mode = def[3] as 'MEAN' | 'SUM' | 'COUNTS';
      const calc = (d: DayWindow) => numericBucket(d, points, mode, labels, hc ? covered(hc, d) : true);
      const summary = calc(whole), buckets = days.map(calc);
      series.push({
        metric: key,
        unit: def[2],
        source: policy,
        aggregation: def[3],
        state: summary.state,
        summary,
        lastKnownSummary: summary.state === 'AVAILABLE' ? null : lastConfirmed(hc, whole, calc),
        buckets,
        coverage: hc ? coverage(hc) : null
      });
    };
    const unavailable = (key: string) => {
      const def = definitions(section).find(d => d[1] === key)!;
      const summary = emptyBucket(whole, 'SOURCE_UNAVAILABLE');
      series.push({
        metric: key,
        unit: def[2],
        source: policy,
        aggregation: def[3],
        state: summary.state,
        summary,
        buckets: days.map(d => emptyBucket(d, 'SOURCE_UNAVAILABLE')),
        coverage: null
      });
    };
    const addIntervals = (key: string, kind: Metric, rows: Observation[], hc: HCData | null) => {
      for (const row of rows) {
        register(policy.sourceType === 'USER_INPUT' ? 'workout' : 'hc', row.id);
        if (row.valid)
          observed.add(row.id);
        else
          excluded.add(row.id);
      }
      const def = definitions(section).find(d => d[1] === key)!, calc = (d: DayWindow): Bucket => {
        if (d.observedTo === null)
          return emptyBucket(d, 'OUTSIDE_RANGE');
        const value = intervalMetric(rows, kind, d.from, d.observedTo, hc ? covered(hc, d) : true);
        return {
          ...emptyBucket(d),
          state: value.state,
          value: value.value,
          exactValue: value.exactValue,
          observationCount: value.observationCount,
          excludedCount: value.excludedCount
        };
      };
      const summary = calc(whole);
      series.push({
        metric: key,
        unit: def[2],
        source: policy,
        aggregation: def[3],
        state: summary.state,
        summary,
        lastKnownSummary: summary.state === 'AVAILABLE' ? null : lastConfirmed(hc, whole, calc),
        buckets: days.map(calc),
        coverage: hc ? coverage(hc) : null
      });
    };
    const load = async (type: SyncType) => {
      if (policy.sourceType !== 'HEALTH_CONNECT')
        throw new Error('Explicit HC source required');
      return this.sync.analyticsRead(principal, scope, type, window.from, window.to, policy, budget);
    };
    if (section === 'BODY_METRICS' || section === 'VITAL_SIGNS') {
      if (policy.sourceType === 'USER_INPUT') {
        const rows = await (section === 'BODY_METRICS' ? this.body : this.vitals).analyticsRead(principal, scope, window);
        for (const row of rows)
          register(section, row.id);
        for (const [, key] of definitions(section)) {
          const points: Point[] = rows.filter(r => r.values[key] !== null && (r.values[key] !== undefined) || (['systolicMmHg', 'diastolicMmHg'].includes(key) && Object.entries(r.values).some(([k, v]) => ['systolicMmHg', 'diastolicMmHg'].includes(k) && v !== null))).map(row => {
            const value = row.values[key] ?? null, limits: readonly [
              number,
              number,
              boolean
            ] = section === 'VITAL_SIGNS' ? VITAL_LIMITS[key as keyof typeof VITAL_LIMITS] : key === 'heightCm' ? [80, 250, false] : key === 'weightKg' ? [5, 300, false] : [0.01, 9999.99, false];
            const paired = !['systolicMmHg', 'diastolicMmHg'].includes(key) || (row.values.systolicMmHg !== null && row.values.diastolicMmHg !== null && row.values.systolicMmHg! > row.values.diastolicMmHg!);
            return {
              id: row.id,
              at: row.at,
              value,
              valid: paired && value !== null && Number.isFinite(value) && value >= limits[0]! && value <= limits[1]! && (!limits[2] || Number.isInteger(value))
            };
          });
          addNumeric(key, points, null);
        }
      }
      else {
        for (const [, key] of definitions(section)) {
          const type = key === 'heightCm' ? 'HEIGHT' : key === 'weightKg' ? 'WEIGHT' : key === 'heartRateBpm' ? 'HEART_RATE' : null;
          if (!type) {
            unavailable(key);
            continue;
          }
          const data = await load(type);
          if (!data.stream) {
            unavailable(key);
            continue;
          }
          const points: Point[] = [];
          for (const row of data.rows) {
            if (type === 'HEART_RATE') {
              const samples = row.payload?.samples as {
                time: string;
                bpm: number;
              }[] ?? [];
              for (let i = 0; i < samples.length; i++) {
                const sample = samples[i]!, at = nanos(sample.time);
                if (at < whole.from || at >= to)
                  continue;
                const id = `${row.id}:${i}`;
                budget.addSample('hc', id);
                points.push({
                  id,
                  at,
                  value: sample.bpm,
                  valid: Number.isInteger(sample.bpm) && sample.bpm >= 0 && sample.bpm <= 1000,
                  conflicted: false
                });
              }
            }
            else {
              budget.addSample('hc', row.id);
              const value = Number(row.payload?.[key]);
              points.push({ id: row.id, at: row.eventStartNs!, value, valid: Number.isFinite(value) && value > 0 });
            }
          }
          if (type === 'HEART_RATE') {
            const times = new Map<string, Point>();
            for (const point of points) {
              const key = String(point.at), old = times.get(key);
              if (old) {
                old.conflicted = true;
                point.conflicted = true;
              }
              else
                times.set(key, point);
            }
            const records = [...data.rows].sort((a, b) => a.eventStartNs! < b.eventStartNs! ? -1 : 1), overlaps: {
              from: bigint;
              to: bigint;
            }[] = [];
            let high: bigint | null = null;
            for (const row of records) {
              if (high !== null && row.eventStartNs! < high) {
                const to = row.eventEndNs! < high ? row.eventEndNs! : high, last = overlaps.at(-1);
                if (last && row.eventStartNs! <= last.to) {
                  if (to > last.to)
                    last.to = to;
                }
                else
                  overlaps.push({ from: row.eventStartNs!, to });
              }
              if (high === null || row.eventEndNs! > high)
                high = row.eventEndNs;
            }
            const sorted = [...points].sort((a, b) => a.at < b.at ? -1 : 1);
            let cursor = 0;
            for (const point of sorted) {
              while (cursor < overlaps.length && overlaps[cursor]!.to < point.at)
                cursor++;
              const overlap = overlaps[cursor];
              if (overlap && point.at >= overlap.from && point.at <= overlap.to)
                point.conflicted = true;
            }
          }
          addNumeric(key, points, data);
        }
      }
    }
    else if (section === 'NUTRITION' || section === 'MOOD') {
      const rows: OwnedObservation[] = await (section === 'NUTRITION' ? this.nutrition : this.mood).analyticsRead(principal, scope, window);
      for (const row of rows)
        register(section, row.id);
      const points = rows.map(row => ({
        id: row.id,
        at: row.at,
        value: section === 'MOOD' ? null : row.values.caloriesKcal ?? null,
        category: row.category ?? '',
        valid: section === 'MOOD' ? MOODS.includes(row.category as typeof MOODS[number]) : MEALS.includes(row.category as typeof MEALS[number]) && Number.isFinite(row.values.caloriesKcal) && row.values.caloriesKcal! >= 0 && row.values.caloriesKcal! <= 99999999.99
      }));
      addNumeric(section === 'NUTRITION' ? 'caloriesKcal' : 'mood', points, null, section === 'MOOD' ? MOODS : MEALS);
    }
    else if (section === 'ACTIVITY' || section === 'SLEEP') {
      if (policy.sourceType === 'USER_INPUT') {
        if (section === 'SLEEP') {
          const rows = await this.sleep.analyticsSleep(principal, scope, whole.from, to);
          addIntervals('elapsedMinutes', 'ACTIVE_MINUTES', rows, null);
        } else {
          const rows = await this.activity.analyticsWorkouts(principal, scope, whole.from, to);
          for (const [key, kind] of [
            ['steps', 'STEPS'],
            ['elapsedMinutes', 'ACTIVE_MINUTES'],
            ['sessionCount', 'WORKOUT_SESSIONS'],
            ['distanceMeters', 'DISTANCE'],
            ['caloriesBurnedKcal', 'CALORIES_BURNED']
          ] as const)
            addIntervals(key, kind, rows, null);
        }
      }
      else {
        const types: SyncType[] = section === 'SLEEP' ? ['SLEEP'] : ['STEPS', 'EXERCISE'];
        for (const type of types) {
          const data = await load(type), rows = data.rows.map(row => ({
            id: row.id,
            start: row.eventStartNs!,
            end: row.eventEndNs,
            valid: true,
            steps: type === 'STEPS' ? Number(row.payload?.count) : null,
            distance: null,
            kcal: null
          }));
          for (const [key, kind] of type === 'STEPS' ? [['steps', 'STEPS'] as const] : type === 'SLEEP' ? [['elapsedMinutes', 'ACTIVE_MINUTES'] as const] : [['elapsedMinutes', 'ACTIVE_MINUTES'] as const, ['sessionCount', 'WORKOUT_SESSIONS'] as const]) {
            if (data.stream)
              addIntervals(key, kind, rows, data);
            else
              unavailable(key);
          }
        }
        if (section === 'ACTIVITY') {
          unavailable('distanceMeters');
          unavailable('caloriesBurnedKcal');
        }
      }
    }
    return {
      section,
      state: sectionState(series.map(s => s.state)),
      errorCode: null,
      series,
      goalPeriods: [],
      observationCount: observed.size,
      excludedCount: excluded.size
    };
  }
}
