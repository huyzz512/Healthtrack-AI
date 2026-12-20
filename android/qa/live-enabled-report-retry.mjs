import { check, expect, finish, key, login, request } from './live-support.mjs';

await login();
const reports = await expect('REPORT RETRY list history', 'GET', 'reports');
const failed = reports.data?.find(row => row.status === 'FAILED' && row.errorCode === 'REPORT_PDF_PROVIDER_UNAVAILABLE');
check('REPORT RETRY previous mock-provider failure exists', Boolean(failed));
if (failed) {
    const body = { expectedVersion: failed.version };
    const operation = key();
    const accepted = await expect('REPORT RETRY accepts after provider enabled', 'POST', 'reports/' + failed.id + '/retry', body, 202, { key: operation });
    let current = accepted.data;
    for (let attempt = 0; attempt < 60 && current && !['READY', 'FAILED'].includes(current.status); attempt++) {
        await new Promise(resolve => setTimeout(resolve, 500));
        current = (await request('GET', 'reports/' + current.id)).data;
    }
    check('REPORT RETRY reaches READY', current?.status === 'READY', { state: current?.status, errorCode: current?.errorCode });
    if (current?.status === 'READY') {
        const content = await expect('REPORT RETRY private PDF download', 'GET', 'reports/' + current.id + '/content');
        check('REPORT RETRY content is PDF', Buffer.isBuffer(content.body) && content.body.length > 500 && content.body.subarray(0, 5).toString('ascii') === '%PDF-');
        check('REPORT RETRY content is no-store', content.private);
        const replay = await expect('REPORT RETRY idempotent replay', 'POST', 'reports/' + failed.id + '/retry', body, 202, { key: operation });
        check('REPORT RETRY replay keeps resource id', replay.data?.id === current.id);
    }
}
finish('report-retry');
