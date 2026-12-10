import {readFile} from 'node:fs/promises';
const api=JSON.parse(await readFile(new URL('../../docs/api/openapi.json',import.meta.url),'utf8'));
const fixture=JSON.parse(await readFile(new URL('./fixtures/last-known-summary.json',import.meta.url),'utf8'));
test('CCR-014 adds an optional nullable existing bucket without redefining current summaries',()=>{
 const series=api.components.schemas.AnalyticsSeriesDto;
 expect(series.required).not.toContain('lastKnownSummary');
 expect(series.properties.lastKnownSummary.nullable).toBe(true);
 expect(JSON.stringify(series.properties.lastKnownSummary)).toContain('#/components/schemas/AnalyticsBucketDto');
 expect(fixture.summary.value).toBeNull();expect(fixture.state).toBe('PARTIAL');
 expect(fixture.lastKnownSummary.value).toBe(3200);expect(fixture.lastKnownSummary.state).toBe('AVAILABLE');
 expect(fixture.lastKnownSummary.observedTo<fixture.summary.observedTo).toBe(true);
 for(const field of ['from','to'])expect(fixture.lastKnownSummary[field]).toBe(fixture.summary[field]);
 expect(Object.keys(fixture.lastKnownSummary).sort()).toEqual(Object.keys(fixture.summary).sort());
});
