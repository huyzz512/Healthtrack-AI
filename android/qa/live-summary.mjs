import { readFileSync, writeFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { directory, login, request } from './live-support.mjs';

// Later executions of a case replace the earlier diagnostic outcome after contract review.
const cases = new Map();
for (const name of ['populate', 'checks', 'security-alerts', 'retest', 'populate-verify',
    'notification', 'notification-device', 'notification-cleanup']) {
    const rows = JSON.parse(readFileSync(resolve(directory, name + '-results.json'), 'utf8'));
    for (const row of rows) cases.set(row.case, row);
}
const summary = {
    uniqueCases: cases.size,
    passed: [...cases.values()].filter(row => row.passed).length,
    failed: [...cases.values()].filter(row => !row.passed),
};
writeFileSync(resolve(directory, 'api-final-summary.json'), JSON.stringify(summary, null, 2));
console.log(JSON.stringify(summary));
if (summary.failed.length) process.exitCode = 1;

await login();
const counts = {};
for (const collection of ['body-metrics', 'vital-signs', 'food-entries', 'mood-entries',
    'water-intakes', 'workouts', 'activity-goals', 'reminders', 'medical-records', 'reports',
    'smart-alert-rules', 'smart-alerts']) {
    const response = await request('GET', collection + (collection === 'smart-alert-rules' ? '' : '?pageSize=100'));
    if (response.status !== 200 || !Array.isArray(response.data)) {
        throw new Error('Cannot inventory demonstration collection: ' + collection);
    }
    counts[collection] = response.meta?.totalItems ?? response.data.length;
}
writeFileSync(resolve(directory, 'current-counts.json'), JSON.stringify(counts, null, 2));
console.log(JSON.stringify({ inventory: counts }));
