import { HttpException, Inject, Injectable } from '@nestjs/common';
import { AuthApplicationService } from '../auth/auth.service.js';
import type { Principal } from '../auth/auth.crypto.js';
import { BodyMetricsApplicationService } from '../body-metrics/body-metrics.service.js';
import { VitalSignsApplicationService } from '../vital-signs/vital-signs.service.js';
import { ActivityApplicationService } from '../activity/activity.service.js';
import { SleepApplicationService } from '../sleep/sleep.service.js';
import { HealthSyncApplicationService } from '../health-sync/health-sync.service.js';
import { AnalyticsApplicationService } from '../analytics/analytics.service.js';
import type { SyncType } from '../health-sync/health-sync.input.js';
import { PageResult } from '../../common/http/private-resource.js';
import { MeasurementClock } from '../../common/measurements/measurement.js';
import { QueryBudget } from '../../common/analytics/source.js';
import { database, resourceError } from '../../common/validation/health-input.js';
import { historyInput } from './health-data.input.js';
import type { Category } from './health-data.input.js';
import { compareRows, importedObservation, manualMeasurement, manualSleep, manualWorkout, matches } from './health-data.mapping.js';
import type { HealthDataRow } from './health-data.mapping.js';

const TYPES: Record<Category, SyncType[]> = { 'body-metrics': ['WEIGHT','HEIGHT'], 'vital-signs': ['HEART_RATE'], activity: ['STEPS','EXERCISE'], sleep: ['SLEEP'] };
@Injectable()
export class HealthDataApplicationService {
  constructor(@Inject(AuthApplicationService) private readonly auth: AuthApplicationService,
    @Inject(BodyMetricsApplicationService) private readonly body: BodyMetricsApplicationService,
    @Inject(VitalSignsApplicationService) private readonly vitals: VitalSignsApplicationService,
    @Inject(ActivityApplicationService) private readonly activity: ActivityApplicationService,
    @Inject(SleepApplicationService) private readonly sleep: SleepApplicationService,
    @Inject(HealthSyncApplicationService) private readonly sync: HealthSyncApplicationService,
    @Inject(AnalyticsApplicationService) private readonly analytics: AnalyticsApplicationService,
    @Inject(MeasurementClock) private readonly clock: MeasurementClock) {}

  async options(principal: Principal) {
    const [analytics, activity] = await Promise.all([this.analytics.options(principal), this.activity.sources(principal)]);
    return { sources: analytics.sources.map(source => ({ ...source, supportedGoalTypes: activity.sources.find(item => item.sourceType === source.sourceType && item.connectionId === source.connectionId && item.sourceApp === source.sourceApp)?.supportedGoalTypes ?? [] })),
      capabilities: { historyCategories: Object.keys(TYPES), maxPageSize: 100, maxRangeDays: 366, sourceTimePrecision: 9,
        metricFilters:{'body-metrics':['WEIGHT','HEIGHT','BMI'],'vital-signs':['HEART_RATE','BLOOD_PRESSURE','BODY_TEMPERATURE','RESPIRATORY_RATE','OXYGEN_SATURATION'],activity:['STEPS','EXERCISE'],sleep:[]},
        canEditUserInputOnly: true, alertsV2Available: true } };
  }

  history(principal: Principal, category: Category, input: unknown) {
    const query = historyInput(category, input), now = BigInt(this.clock.now().getTime()) * 1_000_000n;
    return database(() => this.auth.runAuthorized(principal, async scope => {
      const budget = new QueryBudget(), rows: HealthDataRow[] = [];
      if (!query.source && category === 'body-metrics') {
        for (const row of await this.body.healthHistory(principal, scope, query)) { budget.addRecord('body', row.id); rows.push(manualMeasurement(row, false)); }
      } else if (!query.source && category === 'vital-signs') {
        for (const row of await this.vitals.healthHistory(principal, scope, query)) { budget.addRecord('vital', row.id); rows.push(manualMeasurement(row, true)); }
      } else if (!query.source && category === 'activity') {
        for (const row of await this.activity.healthHistory(principal, scope, query.from, query.to)) { budget.addRecord('workout', row.id); rows.push(manualWorkout(row)); }
      } else if (!query.source && category === 'sleep') {
        for (const row of await this.sleep.healthHistory(principal, scope, query.from, query.to)) { budget.addRecord('sleep', row.id); rows.push(manualSleep(row)); }
      }
      if (query.sourceType === null || query.sourceType === 'HEALTH_CONNECT') {
        for (const type of TYPES[category]) {
          try {
            for (const record of await this.sync.healthHistory(principal, scope, type, query.from, query.to, query.source, budget)) {
              const row = importedObservation(record, query, now); if (row) rows.push(row);
            }
          } catch (error) {
            if (error instanceof HttpException && (error.getResponse() as { code?: string }).code === 'ACTIVITY_QUERY_LIMIT_EXCEEDED') throw resourceError(422, 'ANALYTICS_QUERY_LIMIT_EXCEEDED');
            throw error;
          }
        }
      }
      const filtered = rows.filter(row => matches(row, query)).sort(compareRows);
      return new PageResult(filtered.slice((query.page - 1) * query.pageSize, query.page * query.pageSize),
        { page: query.page, pageSize: query.pageSize, total: filtered.length });
    }));
  }
}
