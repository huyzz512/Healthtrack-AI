import { Inject, Injectable } from '@nestjs/common';
import type { Principal } from '../auth/auth.crypto.js';
import { AnalyticsApplicationService } from '../analytics/analytics.service.js';
import type { AnalyticsQuery } from '../analytics/analytics.input.js';
import { AiCrypto } from './ai.crypto.js';
import { AiClock } from './ai.port.js';
import { fail } from './ai.policy.js';
import { BodyMetricsApplicationService } from '../body-metrics/body-metrics.service.js';
import { localTime } from '../../common/time/local-day.js';
import { previousPeriod } from './ai.insights.js';
import type { InsightSelection } from './ai.insights.js';
@Injectable()
export class AiContext {
  constructor(
    @Inject(AnalyticsApplicationService)
    private readonly analytics: AnalyticsApplicationService,
    @Inject(AiCrypto)
    private readonly crypto: AiCrypto,
    @Inject(AiClock)
    private readonly clock: AiClock,
    @Inject(BodyMetricsApplicationService)
    private readonly body?: BodyMetricsApplicationService) { }
  async prepare(principal: Principal, scope: object, query: AnalyticsQuery, insight: InsightSelection | null = null) {
    if (insight && query.sections.includes('BODY_METRICS') && query.bodySource?.sourceType !== 'USER_INPUT')
      return fail(400, 'VALIDATION_FAILED');
    if (insight?.includeCurrentBody && !query.sections.includes('BODY_METRICS'))
      return fail(400, 'VALIDATION_FAILED');
    const data = await this.analytics.queryIn(principal, scope, query, this.clock.now());
    if (data.sections.some(section => section.errorCode))
      return fail(422, 'AI_CONTEXT_UNAVAILABLE');
    const currentBody = insight?.includeCurrentBody && this.body ? await this.body.currentManual(principal, scope) : null;
    if (!data.sections.some(section => section.observationCount > 0) && !currentBody)
      return fail(422, 'AI_NO_CONTEXT_DATA');
    const bucket = (b: typeof data.sections[number]['series'][number]['summary']) => ({
      date: b.date,
      state: b.state,
      value: b.value,
      exactValue: b.exactValue,
      min: b.min,
      max: b.max,
      latest: b.latest,
      latestAt: b.latestAt,
      counts: b.counts,
      latestMood: b.latestMood,
      observationCount: b.observationCount,
      excludedCount: b.excludedCount
    });
    const facts = {
      startDate: query.startDate,
      endDate: query.endDate,
      timezone: query.timezone,
      sections: data.sections.map((section, i) => ({
        section: section.section,
        state: section.state,
        series: section.series.map(series => ({
          sourceRef: `source-${i + 1}`,
          sourceType: series.source.sourceType,
          metric: series.metric,
          unit: series.unit,
          aggregation: series.aggregation,
          state: series.state,
          summary: bucket(series.summary),
          days: series.buckets.map(bucket)
        })),
        goals: section.goalPeriods.map((g, j) => ({
          sourceRef: `goal-${j + 1}`,
          sourceType: g.source?.sourceType ?? null,
          date: g.date,
          period: g.period,
          timezone: g.timezone,
          unit: g.unit,
          targetValue: g.targetValue,
          actualValue: g.actualValue,
          exactValue: g.exactValue,
          state: g.state,
          completionPercent: g.completionPercent
        }))
      }))
    };
    let extra: Record<string, unknown> = {};
    if (insight) {
      if (insight.section && !query.sections.includes(insight.section as typeof query.sections[number]))
        return fail(400, 'VALIDATION_FAILED');
      if (insight.metric && !facts.sections.some(s => s.section === insight.section && s.series.some(m => m.metric === insight.metric)))
        return fail(400, 'VALIDATION_FAILED');
      let comparison: Record<string, unknown> = { state: 'UNAVAILABLE', reason: 'CURRENT_PERIOD_INCOMPLETE', items: [] };
      const today = localTime(this.clock.now(), query.timezone).date;
      const completed = query.endDate >= today && query.startDate < today ? { ...query, endDate: new Date(Date.parse(today) - 86400000).toISOString().slice(0, 10) } : query;
      if (completed.endDate < today) {
        const current = completed.endDate === query.endDate ? data : await this.analytics.queryIn(principal, scope, completed, this.clock.now());
        const period = previousPeriod(completed.startDate, completed.endDate), prior = await this.analytics.queryIn(principal, scope, { ...completed, ...period }, this.clock.now());
        const items = current.sections.flatMap(section => section.series.flatMap(series => {
          const old = prior.sections.find(s => s.section === section.section)?.series.find(s => s.metric === series.metric && s.source.sourceType === series.source.sourceType);
          if (series.state !== 'AVAILABLE' || series.summary.state !== 'AVAILABLE' || old?.state !== 'AVAILABLE' || old.summary.state !== 'AVAILABLE' || series.summary.value === null || old.summary.value === null)
            return [];
          return [
            {
              section: section.section,
              metric: series.metric,
              unit: series.unit,
              current: series.summary.value,
              previous: old.summary.value,
              delta: Math.round((series.summary.value - old.summary.value) * 100) / 100
            }
          ];
        }));
        comparison = {
          ...period,
          currentStartDate: completed.startDate,
          currentEndDate: completed.endDate,
          days: Math.round((Date.parse(completed.endDate) - Date.parse(completed.startDate)) / 86400000) + 1,
          state: items.length ? 'AVAILABLE' : 'UNAVAILABLE',
          reason: items.length ? null : 'INSUFFICIENT_COMPARABLE_DATA',
          items
        };
      }
      extra = { insight, currentBody, comparison };
    }
    const selectedFacts = { ...facts, ...extra };
    if (Buffer.byteLength(JSON.stringify(selectedFacts)) > 40 * 1024)
      return fail(422, 'AI_CONTEXT_TOO_LARGE');
    return {
      facts: selectedFacts,
      asOf: data.asOf,
      coverage: data.sections.map(section => ({ section: section.section, state: section.state })),
      factDigest: this.crypto.hmac({ query, facts: selectedFacts })
    };
  }
}
