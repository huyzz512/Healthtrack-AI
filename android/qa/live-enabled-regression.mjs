import { randomUUID } from 'node:crypto';
import { check, dateAgo, expect, finish, fixture, key, login, request, today, zone } from './live-support.mjs';

await login();
// A new empty owner checks isolation; no OTP delivery is requested in this suite.
const secondary = { email: 'scope.' + Date.now() + '@example.test', password: 'Scope!' + randomUUID().replaceAll('-', '').slice(0, 14) + '9Aa' };
await expect('OWNERSHIP register empty secondary', 'POST', 'auth/register',
    { ...secondary, confirmPassword: secondary.password, fullName: 'Hồ sơ đối chiếu phân quyền' }, 201, { anonymous: true });
const session = await expect('OWNERSHIP login empty secondary', 'POST', 'auth/login', secondary, 200, { anonymous: true });
const token = session.data?.accessToken;
if (!token) throw new Error('Isolated account session unavailable.');
for (const collection of ['body-metrics', 'vital-signs', 'food-entries', 'mood-entries', 'water-intakes',
    'workouts', 'activity-goals', 'medical-records', 'reports']) {
    const list = await expect('OWNERSHIP empty list ' + collection, 'GET', collection, undefined, 200, { token });
    check('OWNERSHIP no primary rows in ' + collection, Array.isArray(list.data) && list.data.length === 0);
    const id = fixture.created[collection]?.[0];
    if (id) await expect('OWNERSHIP rejects resource ' + collection, 'GET', collection + '/' + id, undefined, 404, { token });
}
for (const collection of ['medical-records', 'reports']) {
    const primary = await expect('PRIVATE primary list ' + collection, 'GET', collection);
    const row = primary.data?.find(value => collection === 'medical-records' || value.status === 'READY');
    check('PRIVATE downloadable primary resource exists ' + collection, Boolean(row));
    if (row) await expect('OWNERSHIP rejects file ' + collection, 'GET', collection + '/' + row.id + '/content', undefined, 404, { token });
}
await expect('AUTH revoke isolated secondary sessions', 'POST', 'auth/logout', { scope: 'ALL' }, 204, { token });
await expect('AUTH revoked token rejected', 'GET', 'users/me', undefined, 401, { token });

const rules = await expect('ALERT list configured rules', 'GET', 'smart-alert-rules');
check('ALERT six rules remain configured', rules.data?.length === 6);
const rule = rules.data?.find(value => !value.enabled);
if (rule) {
    const updated = await expect('ALERT patch notification preference', 'PATCH', 'smart-alert-rules/' + rule.id,
        { expectedVersion: rule.version, notificationsEnabled: false }, 200, { key: key() });
    check('ALERT preference edit increments version', updated.data?.version === rule.version + 1 && updated.data?.enabled === false);
    await expect('ALERT stale version rejected', 'PATCH', 'smart-alert-rules/' + rule.id,
        { expectedVersion: rule.version, notificationsEnabled: false }, 409, { key: key() });
}
const alerts = await expect('ALERT read actual events', 'GET', 'smart-alerts');
check('ALERT events remain reference-only', alerts.data?.length > 0 && alerts.data.every(value => value.referenceOnly === true && value.severity === 'INFO'));

const range = { startDate: dateAgo(6), endDate: today, timezone: zone };
await expect('ANALYTICS custom range with selected source', 'POST', 'analytics/query',
    { ...range, sections: ['BODY_METRICS', 'ACTIVITY'], bodySource: { sourceType: 'USER_INPUT' }, activitySource: { sourceType: 'USER_INPUT' } });
const connections = await expect('HEALTH CONNECT actual connections', 'GET', 'health-sync/connections');
check('HEALTH CONNECT has no fabricated device connection', Array.isArray(connections.data) && connections.data.length === 0);
console.log(JSON.stringify({ stage: 'OTP', status: 'SKIPPED_BY_REQUEST' }));
finish('regression');
