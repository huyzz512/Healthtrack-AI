# Integration verification — 32aaf57

Verification date: 2026-12-05 (Asia/Saigon).
Source: `32aaf57d08e7e9701039f9cef581401a4b758598`, branch
`feature/backend-phase-2-health-records`.

Result: **Backend functional checks PASS locally; dependency audit FAIL;
joint device acceptance remains NOT VERIFIED.** This is a verification record,
not a new contract release or production-readiness approval.

## Environment and scope

Windows / PowerShell, Node `24.16.0`, npm `11.13.0`, existing locked Backend
dependencies, local PostgreSQL `18.7` at `localhost:5432`, database `healthtrack`.
The configured application schema is `public`. Silo/S3 is reachable locally on
port `9000`. URLs with credentials and secret values were not printed.

No Backend/Android source, dependency, lockfile, migration or workflow was
modified for this verification. `npm ci` and Prisma client regeneration were
**NOT VERIFIED locally in this run**; hosted CI records their success below.
The build used the existing generated Prisma client.

## Commands and results

Commands below ran from `backend/` using the pinned local tools. Direct Node
commands reused the successful build produced by `npm.cmd test`.

| Command / check | Result |
|---|---|
| `npm.cmd run lint` | PASS |
| `npm.cmd run typecheck` | PASS |
| `npm.cmd test` | PASS: 14 Jest suites, 203 tests; pretest `npm run build` also PASS |
| `npm.cmd run prisma:validate` | PASS |
| `node node_modules/prisma/build/index.js migrate status` | PASS: all 6 migrations applied; schema up to date |
| `node node_modules/prisma/build/index.js migrate diff --from-config-datasource --to-schema prisma/schema.prisma --exit-code` | PASS: no difference, exit 0 |
| `node scripts/generate-openapi.mjs --check` | PASS: committed OpenAPI matches generated document |
| `node scripts/verify-integration.mjs` | PASS: real PostgreSQL health endpoint and Swagger |
| Real `AppModule` + `app.get(AuthCrypto).ready()` without provider overrides | PASS with local `REGISTRATION_VERIFICATION_MODE=optional`; JWT secret loading works |
| PostgreSQL and real-storage command below | PASS: 114 tests, 0 failures, 0 skipped |
| `npm.cmd audit --omit=dev --audit-level=high --json` | FAIL: exit 1, one vulnerable package classified critical (`cross-spawn`) |
| `npm.cmd ls cross-spawn --all` | `cross-spawn@7.0.6`; production path includes `argon2@0.45.2 → cross-env@10.1.0 → cross-spawn` |

```text
node --test --test-concurrency=1 test/auth.postgres.integration.mjs test/phase2.postgres.integration.mjs test/phase2.storage.integration.mjs test/phase3.postgres.integration.mjs test/phase4.postgres.integration.mjs test/phase5.postgres.integration.mjs
```

| PostgreSQL/storage suite | Passed |
|---|---:|
| Auth, including optional signup/deferred verification | 14 |
| Phase 2: profile, uploads, ownership, retry, migration | 23 |
| Phase 2: actual HTTP/PostgreSQL/Silo upload/download | 3 |
| Phase 3: measurements, provenance, versions, migration | 28 |
| Phase 4: schedules, outcomes, water, migration | 24 |
| Phase 5: nutrition, mood, aggregates, migration | 22 |
| Total PostgreSQL/storage | 114 |

**317 automated tests PASS: 203 Jest + 114 PostgreSQL/storage.** PostgreSQL
suites isolate data in fresh schemas and replace selected providers (including
AuthCrypto/clock/OTP) as declared in their sources. The three storage tests use
the actual S3 adapter. Their PASS verifies Backend behavior; it does not verify
Android upload UI, offline networking, notification delivery or a fresh-session
device journey. The separate real-AppModule readiness check covers JWT loading.

The health error-path Jest test intentionally emits `DATABASE_UNAVAILABLE`/503;
that suite passed. It is not a failure of the real database health check.

## Database and storage artifacts

Application migration status/diff were read-only. No deploy/reset, purge or
application-data cleanup was performed. Each integration suite applied the
existing migration SQL only inside its newly generated synthetic schema.
The suites exercised legacy preservation and retained these artifacts:

```text
auth_test_78122707963d47209ed41eb2f81c0f0f
phase2_test_5f6c61abb4ab4e10b28aa3e5a8b7de1d
phase2_test_5f6c61abb4ab4e10b28aa3e5a8b7de1d_preflight
phase2_storage_3185d13652da416bb2298cbce47cc588
phase3_test_bb8fa756aafd4227a834f71471ebaea3
phase4_test_73da13d2bac947f18ff1a2c247c4fdf4
phase5_test_2dbf739d72154b7f846f94990145b930
```

The real-storage suite retained its synthetic private PDF object; its metadata
was soft-deleted by the test. Tests verified byte-for-byte download, identical
retry, foreign-user rejection, unauthenticated rejection and anonymous S3 403.
`storage:verify` was not additionally run: it would duplicate the storage
round-trip already covered here.

## Hosted CI on this exact commit

GitHub Actions metadata was queried on 2026-12-05 for the exact full source SHA.
[Foundation CI run 47356994771](https://github.com/huyzz512/Healthtrack-AI/actions/runs/47356994771)
started on 2026-12-04 at 21:43:38 Asia/Saigon and completed with **failure**.

| Job | Recorded result |
|---|---|
| [Android build, tests, and lint](https://github.com/huyzz512/Healthtrack-AI/actions/runs/47356994771/job/145124067745) | PASS, including `assembleDebug testDebugUnitTest lintDebug` |
| [Backend, contract, and PostgreSQL](https://github.com/huyzz512/Healthtrack-AI/actions/runs/47356994771/job/145124067080) | Locked install, Prisma generate/validate, migration deploy/status, lint/typecheck, tests/build PASS; production audit FAIL |
| Hosted OpenAPI, health/Swagger, Auth and Phases 2–5 PostgreSQL steps | SKIPPED after audit failure; NOT VERIFIED on this hosted run |
| Android instrumentation / real storage on hosted CI | NOT VERIFIED; current workflow has no device or Silo service |

This identifies the failed CI step from job metadata. Its detailed audit log was
not downloaded; the local audit independently identifies the finding below.
No workflow was changed or test/audit gate bypassed. The current workflow already
contains the Phase 1–5 database suites; a passing hosted run is still required.

## Open finding: dependency audit

The locked production tree contains `cross-spawn@7.0.6`. Local npm audit reports
two advisories against that package, with aggregate severity **critical**:
[GHSA-ghv9-86vm-4v8m](https://github.com/advisories/GHSA-ghv9-86vm-4v8m)
and [GHSA-m6qr-m48x-3xhh](https://github.com/advisories/GHSA-m6qr-m48x-3xhh).
The advisories concern command/argument injection when untrusted input is passed
to commands running through `cmd.exe` on Windows. This run does not establish
application exploitability. Both advisories list `7.1.0` as patched for 7.x.

Backend/Integration owner follow-up: prepare and approve a dependency review,
evaluate updating the parent resolution versus a pinned same-major override,
then update the lockfile and rerun locked install, audit and quality gates.
No dependency decision or implementation is approved by this verification report.
Do not disable audit or downgrade its threshold to turn the workflow green.

## Acceptance and handoff

Backend is functionally ready for coordinated device testing at this source SHA.
Security/CI closure and joint runtime acceptance remain open. Android build/unit
test/lint have hosted evidence on the same SHA, but no device run was performed
in this Backend verification session.

Use the [Android E2E handoff checklist](android-e2e-handoff-32aaf57.md) for a
fresh-account journey, medical files, offline/lost acknowledgements, sessions,
account isolation and API 31+/33+ notification testing. Record each case as
PASS / FAIL / NOT VERIFIED with its source SHA and evidence. Prior resumed
sessions do not close the fresh-account case.
