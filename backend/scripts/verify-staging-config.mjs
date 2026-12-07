import { readFile } from 'node:fs/promises';
import dotenv from 'dotenv';
import { checkStagingConfig } from './lib/staging-config.mjs';

try {
  if (process.argv.length !== 3) throw new Error('usage');
  // Explicit file only; never inherit a developer's live AI credentials implicitly.
  const errors = checkStagingConfig(dotenv.parse(await readFile(process.argv[2])));
  if (errors.length) {
    console.error(`Staging configuration rejected: ${errors.join(', ')}`);
    process.exitCode = 1;
  } else {
    console.log('Staging configuration PASS (offline, synthetic-only). Connectivity, TLS, private bucket policy and restore still require verification.');
  }
} catch {
  console.error('Staging preflight failed. Usage after build: node scripts/verify-staging-config.mjs <explicit-env-file>. Values and paths are not logged.');
  process.exitCode = 1;
}
