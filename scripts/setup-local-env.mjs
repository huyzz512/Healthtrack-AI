import { randomBytes } from 'node:crypto';
import { existsSync, lstatSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { parseEnv } from 'node:util';

const generatedKeys = ['JWT_ACCESS_SECRET', 'JWT_REFRESH_SECRET', 'AI_IDEMPOTENCY_SECRET', 'AI_HISTORY_KEY_BASE64'];
const missing = value => !value?.trim() || value.startsWith('replace-');
const read = path => existsSync(path) ? parseEnv(readFileSync(path, 'utf8')) : {};

function validKey(name, value) {
    if (name === 'AI_HISTORY_KEY_BASE64') {
        const bytes = Buffer.from(value, 'base64');
        return bytes.length === 32 && bytes.toString('base64') === value;
    }
    return Buffer.byteLength(value) >= 32;
}

/** Local config only. Never rotates an existing key or connects to any service. */
export function setupLocalEnv(root) {
    const paths = [join(root, '.env'), join(root, 'backend', '.env')];
    for (const path of paths) {
        if (existsSync(path) && !lstatSync(path).isFile()) throw new Error('Env target must be a regular file.');
    }
    const template = readFileSync(join(root, '.env.example'), 'utf8');
    const defaults = parseEnv(template);
    const [shared, backend] = paths.map(read);
    for (const previous of [shared, backend]) {
        if (previous.APP_ENV && previous.APP_ENV !== 'development') {
            throw new Error('This helper only prepares APP_ENV=development. No files were changed.');
        }
    }
    // backend/.env is the active config when starting from backend/, as documented.
    const values = { ...defaults, ...shared, ...backend };
    values.OPENAI_API_KEY = backend.OPENAI_API_KEY?.trim() || shared.OPENAI_API_KEY?.trim() || '';
    for (const name of generatedKeys) {
        const saved = [backend[name], shared[name]].filter(value => !missing(value));
        if (saved.some(value => !validKey(name, value))) {
            throw new Error(`${name} is invalid. Refusing to replace an existing key.`);
        }
        if (new Set(saved).size > 1) {
            throw new Error(`${name} differs between env files. Resolve the active key before retrying; no files were changed.`);
        }
        values[name] = saved[0] ?? randomBytes(32).toString(name === 'AI_HISTORY_KEY_BASE64' ? 'base64' : 'hex');
    }
    if (new Set(generatedKeys.map(name => values[name])).size !== generatedKeys.length) {
        throw new Error('JWT and AI keys must be independent. No files were changed.');
    }
    if (!/^[a-zA-Z0-9_-]{1,50}$/.test(values.AI_HISTORY_KEY_ID)) {
        throw new Error('AI_HISTORY_KEY_ID is invalid. No files were changed.');
    }
    if (!shared.DATABASE_URL && !backend.DATABASE_URL) {
        values.DATABASE_URL = `postgresql://${encodeURIComponent(values.POSTGRES_USER)}:${encodeURIComponent(values.POSTGRES_PASSWORD)}@127.0.0.1:${values.POSTGRES_PORT}/${encodeURIComponent(values.POSTGRES_DB)}?schema=public`;
    }
    values.AI_PROVIDER = 'openai';
    values.AI_REAL_ENABLED = 'true';
    values.PDF_PROVIDER = 'pdfkit';
    values.OTP_PROVIDER = 'mock';
    values.NOTIFICATION_PROVIDER = 'mock';
    values.REGISTRATION_VERIFICATION_MODE = 'optional';

    // Quoting protects env delimiters; round-trip validation rejects unsupported values.
    const encode = value => /^[a-zA-Z0-9_./:@?=&%+,-]*$/.test(value) ? value : JSON.stringify(value);
    const seen = new Set();
    let output = template.replace(/^([A-Z][A-Z0-9_]*)=.*$/gm, (_, name) => {
        seen.add(name);
        return `${name}=${encode(values[name])}`;
    }).trimEnd() + '\n';
    const extra = Object.keys(values).filter(name => !seen.has(name));
    if (extra.length) output += '\n# Additional existing local settings preserved by setup-local-env.\n'
        + extra.map(name => `${name}=${encode(values[name])}`).join('\n') + '\n';
    const roundTrip = parseEnv(output);
    if (Object.keys(values).some(name => roundTrip[name] !== values[name])) {
        throw new Error('An env value cannot be serialized safely. No files were changed.');
    }
    for (const path of paths) {
        if (!existsSync(path) || readFileSync(path, 'utf8') !== output) writeFileSync(path, output, { mode: 0o600 });
    }
    return { apiKeyConfigured: Boolean(values.OPENAI_API_KEY) };
}

if (process.argv[1] && import.meta.url === pathToFileURL(resolve(process.argv[1])).href) {
    try {
        const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
        const result = setupLocalEnv(root);
        console.log('Prepared .env and backend/.env. Existing internal keys were preserved.');
        console.log(result.apiKeyConfigured ? 'Existing OpenAI key preserved. Restart backend to load configuration.'
            : 'Fill OPENAI_API_KEY in backend/.env, then start/restart backend.');
        console.log('OpenAI and PDF enabled locally. OTP delivery remains mock. No services were started or reset.');
    } catch (error) {
        console.error(error instanceof Error ? error.message : 'Local env setup failed.');
        process.exitCode = 1;
    }
}
