import { readFileSync, writeFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { directory, expect, finish, key, login, zone } from './live-support.mjs';

await login();
const path = resolve(directory, 'notification-fixture.json');
if (process.argv.includes('--cleanup')) {
    const fixture = JSON.parse(readFileSync(path, 'utf8'));
    await expect('NOTIFICATION delete own temporary appointment', 'DELETE', 'reminders/' + fixture.id,
        { expectedVersion: fixture.version }, 204);
    finish('notification-cleanup');
} else {
    const dueAt = new Date(Date.now() + 100000).toISOString();
    const response = await expect('NOTIFICATION create near-future appointment', 'POST', 'reminders', {
        type: 'APPOINTMENT', title: 'Trao đổi kế hoạch sinh hoạt', timezone: zone,
        schedule: { kind: 'APPOINTMENT_ONCE', remindBeforeMinutes: 0 },
        appointment: { scheduledAt: dueAt, healthcareProvider: null, location: null },
    }, 201, { key: key() });
    if (!response.data?.id) throw new Error('Cannot schedule notification fixture.');
    const { id, version } = response.data;
    const notificationId = [...id].reduce((hash, char) => (hash * 31 + char.charCodeAt(0)) | 0, 0);
    writeFileSync(path, JSON.stringify({ id, version, dueAt, notificationId }));
    finish('notification');
    console.log(JSON.stringify({ stage: 'notification-scheduled', dueInSeconds: 100 }));
}
