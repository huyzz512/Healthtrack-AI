import assert from 'node:assert/strict';
import { randomBytes } from 'node:crypto';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmdirSync, unlinkSync, writeFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { parseEnv } from 'node:util';
import { test } from 'node:test';
import { setupLocalEnv } from './setup-local-env.mjs';

const repo = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const template = readFileSync(join(repo, '.env.example'), 'utf8');
const keys = ['JWT_ACCESS_SECRET', 'JWT_REFRESH_SECRET', 'AI_IDEMPOTENCY_SECRET', 'AI_HISTORY_KEY_BASE64'];
const data = join(repo, '.data');
mkdirSync(data, { recursive: true });
function fixture(t) {
    const root = mkdtempSync(join(data, 'env-setup-'));
    mkdirSync(join(root, 'backend'));
    writeFileSync(join(root, '.env.example'), template);
    t.after(() => {
        // Remove only the four exact fixture paths, never a recursive cleanup.
        for (const name of ['.env.example', '.env', 'backend/.env']) {
            const path = join(root, name);
            if (existsSync(path)) unlinkSync(path);
        }
        rmdirSync(join(root, 'backend'));
        rmdirSync(root);
    });
    return root;
}
const read = (root, name = '.env') => parseEnv(readFileSync(join(root, name), 'utf8'));

test('both examples match and contain no usable internal keys or API key', () => {
    assert.equal(readFileSync(join(repo, 'backend/.env.example'), 'utf8'), template);
    const values = parseEnv(template);
    assert.equal(values.OPENAI_API_KEY, '');
    for (const key of keys) assert.ok(values[key].startsWith('replace-'));
});

test('fresh setup generates independent keys and matching local AI/PDF/database config', t => {
    const root = fixture(t);
    assert.equal(setupLocalEnv(root).apiKeyConfigured, false);
    const values = read(root);
    assert.deepEqual(values, read(root, 'backend/.env'));
    assert.equal(new Set(keys.map(key => values[key])).size, 4);
    for (const key of keys.slice(0, 3)) assert.equal(Buffer.from(values[key], 'hex').length, 32);
    assert.equal(Buffer.from(values.AI_HISTORY_KEY_BASE64, 'base64').length, 32);
    assert.equal(Buffer.from(values.AI_HISTORY_KEY_BASE64, 'base64').toString('base64'), values.AI_HISTORY_KEY_BASE64);
    assert.equal(values.AI_PROVIDER, 'openai');
    assert.equal(values.AI_REAL_ENABLED, 'true');
    assert.equal(values.PDF_PROVIDER, 'pdfkit');
    assert.equal(values.OTP_PROVIDER, 'mock');
    assert.equal(values.REGISTRATION_VERIFICATION_MODE, 'optional');
    assert.equal(new URL(values.DATABASE_URL).port, values.POSTGRES_PORT);
    assert.equal(values.POSTGRES_PORT, '5434');
});

test('reruns preserve every key, database and unknown settings after API key is filled', t => {
    const root = fixture(t);
    setupLocalEnv(root);
    const before = read(root);
    const path = join(root, 'backend/.env');
    writeFileSync(path, readFileSync(path, 'utf8').replace('OPENAI_API_KEY=', 'OPENAI_API_KEY=fixture-not-a-real-api-key')
        + '\nCUSTOM_SETTING="value with # and spaces"\n');
    assert.equal(setupLocalEnv(root).apiKeyConfigured, true);
    const after = read(root);
    for (const key of [...keys, 'AI_HISTORY_KEY_ID', 'DATABASE_URL']) assert.equal(after[key], before[key]);
    assert.equal(after.OPENAI_API_KEY, 'fixture-not-a-real-api-key');
    assert.equal(after.CUSTOM_SETTING, 'value with # and spaces');
    const serialized = readFileSync(path, 'utf8');
    setupLocalEnv(root);
    assert.equal(readFileSync(path, 'utf8'), serialized);
});

test('existing backend encryption key survives copying the example to root', t => {
    const root = fixture(t);
    const historyKey = randomBytes(32).toString('base64');
    const connection = 'postgresql://fixture:fixture@127.0.0.1:5544/existing?schema=public';
    writeFileSync(join(root, '.env'), template);
    writeFileSync(join(root, 'backend/.env'), `AI_HISTORY_KEY_BASE64=${historyKey}\nAI_HISTORY_KEY_ID=original-v1\nDATABASE_URL=${connection}\n`);
    setupLocalEnv(root);
    assert.equal(read(root).AI_HISTORY_KEY_BASE64, historyKey);
    assert.equal(read(root).AI_HISTORY_KEY_ID, 'original-v1');
    assert.equal(read(root).DATABASE_URL, connection);
});

test('conflicting keys stop setup before writing either env file', t => {
    const root = fixture(t);
    const shared = 'JWT_ACCESS_SECRET=' + randomBytes(32).toString('hex') + '\n';
    const backend = 'JWT_ACCESS_SECRET=' + randomBytes(32).toString('hex') + '\n';
    writeFileSync(join(root, '.env'), shared);
    writeFileSync(join(root, 'backend/.env'), backend);
    assert.throws(() => setupLocalEnv(root), /JWT_ACCESS_SECRET differs/);
    assert.equal(readFileSync(join(root, '.env'), 'utf8'), shared);
    assert.equal(readFileSync(join(root, 'backend/.env'), 'utf8'), backend);
});

test('malformed existing encryption key is never silently replaced', t => {
    const root = fixture(t);
    const original = 'AI_HISTORY_KEY_BASE64=invalid-existing-key\n';
    writeFileSync(join(root, 'backend/.env'), original);
    assert.throws(() => setupLocalEnv(root), /AI_HISTORY_KEY_BASE64 is invalid/);
    assert.equal(existsSync(join(root, '.env')), false);
    assert.equal(readFileSync(join(root, 'backend/.env'), 'utf8'), original);
});

test('local helper refuses a non-development environment without writing', t => {
    const root = fixture(t);
    writeFileSync(join(root, '.env'), 'APP_ENV=production\n');
    assert.throws(() => setupLocalEnv(root), /only prepares APP_ENV=development/);
    assert.equal(readFileSync(join(root, '.env'), 'utf8'), 'APP_ENV=production\n');
    assert.equal(existsSync(join(root, 'backend/.env')), false);
});

test('missing connection URL follows custom Docker port and encoded credentials', t => {
    const root = fixture(t);
    writeFileSync(join(root, '.env'), 'POSTGRES_PORT=5545\nPOSTGRES_USER=fixture\nPOSTGRES_PASSWORD="example#password"\n');
    setupLocalEnv(root);
    const url = new URL(read(root).DATABASE_URL);
    assert.equal(url.port, '5545');
    assert.equal(decodeURIComponent(url.password), 'example#password');
});
