import { randomUUID } from 'node:crypto';
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { resolve } from 'node:path';

export const directory = resolve('android/build/live-qa');
mkdirSync(directory, { recursive: true });
const credentials = JSON.parse(process.env.HEALTHTRACK_QA_CREDENTIALS ?? '{}');
if (!credentials.email || !credentials.password) throw new Error('Encrypted QA credentials were not supplied.');
if (!['Hồ sơ minh họa', 'Hồ sơ đối chiếu'].includes(credentials.fullName)) {
    throw new Error('Live fixtures are restricted to explicitly synthetic profiles.');
}
const base = 'http://127.0.0.1:3000/api/v1/';
const run = process.env.HEALTHTRACK_QA_RUN ?? '';
if (run && !/^[a-z0-9-]{1,40}$/.test(run)) throw new Error('Invalid QA run label.');
let accessToken;
export const results = [];
export const fixture = readManifest();
export const zone = 'Asia/Ho_Chi_Minh';
export const today = new Intl.DateTimeFormat('en-CA', { timeZone: zone }).format(new Date());
export const dateAgo = days => new Date(Date.parse(today + 'T00:00:00Z') - days * 86400000).toISOString().slice(0, 10);
export const instantAgo = (days, hour = 7) => new Date(Math.min(
    Date.parse(dateAgo(days) + 'T' + String(hour).padStart(2, '0') + ':00:00+07:00'),
    Date.now() - 120000,
)).toISOString();
export const key = () => randomUUID();

function readManifest() {
    try { return JSON.parse(readFileSync(resolve(directory, 'fixture-ids.json'), 'utf8')); }
    catch { return { scope: 'Synthetic demonstration profile, never a patient record', created: {} }; }
}
export function check(name, passed, details = {}) {
    const result = { case: name, passed: Boolean(passed), ...details };
    results.push(result);
    if (!result.passed || process.env.HEALTHTRACK_QA_VERBOSE === 'true') console.log(JSON.stringify(result));
    writeFileSync(resolve(directory, 'latest-results.json'), JSON.stringify(results, null, 2));
    return passed;
}
export function remember(collection, resource) {
    if (resource?.id) {
        fixture.created[collection] ??= [];
        if (!fixture.created[collection].includes(resource.id)) fixture.created[collection].push(resource.id);
        writeFileSync(resolve(directory, 'fixture-ids.json'), JSON.stringify(fixture, null, 2));
    }
    return resource;
}
export async function request(method, path, body, options = {}) {
    const headers = { Accept: 'application/json' };
    const token = options.token ?? accessToken;
    if (token && !options.anonymous) headers.Authorization = 'Bearer ' + token;
    if (options.key) headers['Idempotency-Key'] = options.key;
    const form = body instanceof FormData;
    if (body !== undefined && !form) headers['Content-Type'] = 'application/json';
    const response = await fetch(base + path, {
        method, headers, body: body === undefined ? undefined : form ? body : JSON.stringify(body),
        signal: AbortSignal.timeout(45000),
    });
    const type = response.headers.get('content-type') ?? '';
    const data = type.includes('json') ? await response.json() : Buffer.from(await response.arrayBuffer());
    return { status: response.status, body: data, data: data?.data, meta: data?.meta,
        code: data?.error?.code, traceId: data?.error?.traceId,
        private: response.headers.get('cache-control')?.includes('no-store') === true };
}
export async function expect(name, method, path, body, status = 200, options = {}) {
    const response = await request(method, path, body, options);
    check(name, response.status === status, { status: response.status, expected: status,
        ...(response.code ? { code: response.code, traceId: response.traceId } : {}) });
    return response;
}
export async function login(register = false) {
    if (register) {
        const response = await request('POST', 'auth/register', {
            email: credentials.email, password: credentials.password,
            confirmPassword: credentials.password, fullName: credentials.fullName,
        }, { anonymous: true });
        check('AUTH registration', response.status === 201 && response.data?.verificationRequired === false,
            { status: response.status, ...(response.code ? { code: response.code } : {}) });
        if (response.status !== 201) throw new Error('New fixture account registration failed; no other account will be modified.');
    }
    const response = await request('POST', 'auth/login',
        { email: credentials.email, password: credentials.password }, { anonymous: true });
    if (!check('AUTH login', response.status === 200 && typeof response.data?.accessToken === 'string', { status: response.status, ...(response.code ? {code: response.code} : {}) })) {
        throw new Error('Fixture login failed.');
    }
    accessToken = response.data.accessToken;
    const identity = await request('GET', 'users/me');
    if (identity.status !== 200 || identity.data?.fullName !== credentials.fullName) {
        accessToken = undefined;
        throw new Error('Confirmed account is not the intended synthetic profile; refusing further requests.');
    }
    return response.data;
}
export async function refresh(session) {
    const response = await expect('AUTH refresh rotation', 'POST', 'auth/refresh',
        { refreshToken: session.refreshToken });
    if (response.data?.accessToken) accessToken = response.data.accessToken;
    return response.data;
}
export function finish(name) {
    writeFileSync(resolve(directory, (run ? run + '-' : '') + name + '-results.json'), JSON.stringify(results, null, 2));
    console.log(JSON.stringify({ suite: name, passed: results.filter(r => r.passed).length,
        failed: results.filter(r => !r.passed).length }));
    if (results.some(result => !result.passed)) process.exitCode = 1;
}
