import { readFileSync, writeFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { directory, login, request } from './live-support.mjs';

const names = ['checks', 'populate-verify', 'regression', 'retest', 'report-retry', 'notification', 'notification-cleanup'];
const rows = names.flatMap(name => JSON.parse(readFileSync(resolve(directory, 'live-enabled-' + name + '-results.json'), 'utf8')));
const unique = new Map(rows.map(row => [row.case, row]));
const smoke = readFileSync(resolve(directory, 'android-live-enabled-smoke.txt'), 'utf8').replaceAll('\0', '');
const budget = readFileSync(resolve(directory, 'android-live-enabled-budget.txt'), 'utf8').replaceAll('\0', '');
const paidFlow = readFileSync(resolve(directory, 'android-live-enabled-ai-flow.txt'), 'utf8').replaceAll('\0', '');
const receipt = JSON.parse(readFileSync(resolve(directory, 'android-live-enabled-ai-receipt.json'), 'utf8'));
const notification = JSON.parse(readFileSync(resolve(directory, 'live-enabled-notification-device-results.json'), 'utf8'));
await login();
const ai = await request('GET', 'ai/options');
const analytics = await request('GET', 'analytics/options');
const consents = await request('GET', 'ai/consents');
const inventory = {};
for (const collection of ['body-metrics', 'vital-signs', 'food-entries', 'mood-entries', 'water-intakes',
    'workouts', 'activity-goals', 'reminders', 'medical-records', 'reports', 'smart-alert-rules', 'smart-alerts', 'ai/conversations']) {
    const response = await request('GET', collection + (collection === 'smart-alert-rules' ? '' : '?pageSize=100'));
    if (response.status !== 200 || !Array.isArray(response.data)) throw new Error('Inventory failed: ' + collection);
    inventory[collection] = response.meta?.total ?? response.data.length;
}
const failures = rows.filter(row => !row.passed);
const paidFlowPassed = /OK \(1 test\)/.test(paidFlow) && receipt.cases.length === receipt.maximumPaidTurns;
const paidFlowBlocked = !paidFlowPassed && /FAILURES/.test(paidFlow) && /OK \(1 test\)/.test(budget) && receipt.cases.length === 2;
const successfulDeviceTests = (/OK \(8 tests\)/.test(smoke) ? 8 : 0) + (/OK \(1 test\)/.test(budget) ? 1 : 0) + (paidFlowPassed ? 1 : 0);
const summary = {
    generatedAt: new Date().toISOString(),
    status: paidFlowPassed ? 'PASS' : paidFlowBlocked ? 'PARTIAL_AI_BUDGET_LIMIT' : 'FAILED_AI_FLOW',
    api: { executions: rows.length, passed: rows.length - failures.length, uniqueCases: unique.size, failed: failures },
    device: { successfulTests: successfulDeviceTests, paidFlowCompletedSteps: receipt.cases.length,
        paidFlowPlannedSteps: receipt.maximumPaidTurns, personalSummary: paidFlowPassed ? 'PASS' : paidFlowBlocked ? 'BLOCKED_AI_BUDGET_EXCEEDED' : 'NOT_VERIFIED',
        backgroundNotification: notification.every(row => row.passed) },
    providers: { realAiConfigured: ai.data?.capabilities?.realProviderConfigured, pdfEnabled: analytics.data?.capabilities?.realPdfEnabled },
    healthContextConsent: consents.data?.find(row => row.type === 'AI_HEALTH_CONTEXT')?.status,
    inventory,
};
writeFileSync(resolve(directory, 'live-enabled-final-summary.json'), JSON.stringify(summary, null, 2));
console.log(JSON.stringify(summary));
if (failures.length || successfulDeviceTests < 9 || (!paidFlowPassed && !paidFlowBlocked) || !summary.device.backgroundNotification) process.exitCode = 1;
