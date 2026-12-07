# Backend Phase 11 handoff

Date: 2026-12-07. Baseline before this work: `333baf9`.
Status: ITEMS 1–6 IMPLEMENTED AND VERIFIED LOCALLY; HOSTED CI / EXTERNAL STAGING
ACCEPTANCE PENDING. Scope and authorization:
[Phase 11](phase-11-backend.md), decision D-041.

## Delivered

1. Dependency remediation [DR-004](../governance/dependency-reviews/DR-004-phase11-security-patches.md):
   exact overrides `cross-spawn 7.1.1`, `minimatch@11.0.5 → 11.0.10`, only those
   two lockfile entries changed. Existing direct versions/Effect override retained.
   Production audit is clean; full-tree high-severity gate now also runs in CI.
2. [Security review](../security/phase-11-review.md): every 103 OpenAPI bearer
   operation checked anonymously, owner/foreign-owner and revoked-session flows.
   Fixed arbitrary unknown-route suffixes leaking through logs/default 404 text.
3. Worker resilience: persisted alert lease reclaimed by a new worker instance,
   stale evaluator unable to duplicate alert; report/AI regression and lifecycle
   coalescing/shutdown/error-recovery checks. Existing retry contracts unchanged.
4. Repeatable synthetic measurement for history pagination, analytics, dashboard,
   five concurrent history requests and PostgreSQL EXPLAIN. No speculative index
   or migration added: measured history query uses the existing owner/time index.
5. Offline staging preflight, placeholder-only config and
   [deployment/monitoring/migration/backup/restore runbook](staging-runbook.md).
   Synthetic PostgreSQL and private PDF restore rehearsed successfully.
6. Full backend regression, unchanged OpenAPI, Prisma status/drift and current
   integration instructions. Android implementation is untouched.

## Verification on final installed dependency versions

| Check | Result |
|---|---|
| lint, typecheck, build | PASS |
| Jest existing + staging tests | 25 suites / 356 PASS |
| Worker lifecycle suite | 1 suite / 4 PASS |
| All 12 PostgreSQL/storage integration files, sequential | 258 PASS, 0 skipped, 0 failed; 130.2 seconds |
| Total automated tests | **618 PASS** |
| Prisma generate, validate, migration status, schema diff | PASS; 11 current migrations; no difference |
| OpenAPI drift, real database health and Swagger | PASS |
| Production audit at high threshold | PASS; 0 advisories |
| Full-tree audit at high threshold | PASS; 18 moderate, 0 high/critical |
| Source preservation | 47 public tables including migration ledger unchanged by Phase 11; 46 data tables |
| Live paid provider calls | None made |

Commands from `backend/`: `npm ci`, `npm run prisma:generate`, `npm run lint`,
`npm run typecheck`, `npm run build`, `npm test`, targeted Jest lifecycle suite,
`node --test --test-concurrency=1` with all `test/*.integration.mjs` filenames,
`npm run prisma:validate`, `npm exec prisma -- migrate status`,
`npm exec prisma -- migrate diff --from-config-datasource --to-schema prisma/schema.prisma --exit-code`,
`node scripts/generate-openapi.mjs --check`, `node scripts/verify-integration.mjs`,
`npm audit --omit=dev --audit-level=high`, `npm audit --audit-level=high`.

## Performance and recovery evidence

Local Windows/Node 24, Docker PostgreSQL, two synthetic accounts with 10,000 vital
rows each. These are small-sample local observations, not a production SLO or load
certification. Totals/means were asserted, so performance did not hide truncation.

| Operation | Samples | p50 ms | p95 ms |
|---|---:|---:|---:|
| History page 1, 100 rows | 10 | 14.84 | 18.65 |
| History page 100, 100 rows | 10 | 21.44 | 35.00 |
| Analytics over 10,000 rows | 5 | 311.00 | 317.13 |
| Daily dashboard over 10,000 rows | 5 | 331.32 | 338.65 |
| Batch of five concurrent history requests | 5 | 35.95 | 45.87 |

History EXPLAIN: existing `vital_signs_userId_measuredAt_idx`, 0.300 ms execution,
no disk sort. Peak is not sampled; observed final process RSS is 382.6 MiB.
Large per-account histories, sustained traffic and remote latency remain staging
measurements; the source reader still has the approved 100,000-record cap.

Recovery: schema `phase11_test_fe3c566e3d424286a9f2a4629be1c600` restored into new
database `phase11_restore_b4ba091547cd4f03b363f684282e1e79`; all 46 tables match
row counts/content fingerprints, source unchanged. Database rehearsal took
3,186.05 ms. Synthetic PDF restored from disk to a new key with byte count/SHA-256
match and anonymous HTTP 403. This uses the same local failure domain and is not
an offsite backup/PITR or real deployment test. All synthetic artifacts retained.
Local ignored evidence: `tmp/phase11/performance.json`, `recovery.json` and
synthetic recovery PDF; no real secret or health payload is committed.

## Remaining acceptance and Android handoff

- Hosted CI at the baseline
  [47770873411](https://github.com/huyzz512/Healthtrack-AI/actions/runs/47770873411)
  failed at production audit; Android build/test/lint passed. A new run after this
  patch is required to close hosted acceptance. Local checks do not imply it.
- User confirmed “Chưa có — chuẩn bị cấu hình và hướng dẫn trước”. Staging
  preparation is the requested deliverable and is complete; actual deployment,
  TLS, offsite recovery and target-host load are NOT VERIFIED.
- Live AI previously failed for provider credit; real OTP remains unselected.
  No live provider acceptance or mock-to-real claim is made.
- Full-tree moderate Jest/Glob advisory remains; no force-downgrade, audit
  suppression or major dependency update was performed.
- Android collaborator integrates against the same paths/DTOs/errors/units and
  Phase 6–10 fixtures. Test login/session expiry, account switching, retries,
  PDF download, AI consent and alert source deletion on devices. OQ-007 and all
  prior Android/shared acceptance requirements remain open.
