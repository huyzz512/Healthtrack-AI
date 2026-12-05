# Foundation verification

Foundation changes are accepted only when the affected checks below pass without disabled tests or weakened expectations.

Latest integration baseline: [verification of source `32aaf57`, 2026-12-05](integration-verification-32aaf57.md).
Local Backend functional checks pass (317 automated tests); production dependency
audit fails. Hosted Android build/test/lint pass on the same commit, while hosted
Backend integration steps are skipped after the audit failure. Device acceptance
uses the [Android E2E handoff checklist](android-e2e-handoff-32aaf57.md).

Phase 6 working tree (2026-12-05): [Backend handoff](backend-phase-6-handoff.md).
236 Jest + 143 PostgreSQL/storage tests = 379 PASS; local migration applied with
zero drift and unchanged fingerprints of all 28 old tables. Dependency audit
still fails; Android/device and hosted CI for this change remain NOT VERIFIED.

Activity & Goals working tree (2026-12-05):
[Backend handoff](backend-activity-goals-handoff.md). Backend/Android approval is
recorded in CCR-009 / DB-ACT-001 / ADR-010, including local migration.
268 Jest + 163 PostgreSQL/storage tests = **431 PASS**, no skips. Eight migrations
are applied, zero drift, all 34 old tables preserve counts/fingerprints. Lint,
typecheck/build, generated OpenAPI and real health/Swagger pass. Audit still
fails with one critical cross-spawn issue; Android/device and hosted execution
for this working tree are NOT VERIFIED.

## Static and generated contract

From `backend/` with `DATABASE_URL` set:

```text
npm run prisma:generate
npm run prisma:validate
npm run lint
npm run typecheck
npm test
npm run build
npm audit --omit=dev --audit-level=high
npm run openapi:check
```

`openapi:check` fails when generated Swagger differs from the committed `docs/api/openapi.json`. Contract alignment tests compare released shared enum values with Prisma; Android tests verify known and unknown-safe mappings.

## PostgreSQL and provider integration

With `postgres` and `minio` healthy under Docker Compose:

```text
npm exec prisma migrate deploy
npm exec prisma migrate status
npm run integration:verify
npm run storage:verify
npm run test:phase6:integration
npm run test:activity:integration
```

The integration check boots the real application, queries PostgreSQL through the health endpoint, and loads Swagger. Storage verification creates a temporary object in the private local bucket, reads it, and deletes it in a `finally` block.

## Android

From `android/`:

```text
gradlew.bat --no-daemon assembleDebug testDebugUnitTest lintDebug
```

CI uses the equivalent Linux Gradle Wrapper command with JDK 17.

## Continuous integration

Backend Phase 1 adds `npm run test:auth:integration` after build. It exercises
real PostgreSQL HTTP flows, transaction rollback and auth races inside a new
isolated `auth_test_<random>` schema. It requires DATABASE_URL (or
AUTH_TEST_DATABASE_URL) and schema-create permission. Synthetic schemas are
retained intentionally; no existing data is reset or deleted. The Backend CI
job runs this suite against its ephemeral PostgreSQL service.

`.github/workflows/foundation-ci.yml` runs two independent jobs:

- Backend/contract/PostgreSQL: locked install, Prisma generation and migration, lint, typecheck, tests, build, production dependency audit, OpenAPI drift, database health, and Swagger integration.
- Android: Gradle Wrapper build, unit tests, and lint on JDK 17.

Production providers, production infrastructure, device instrumentation, medical thresholds, and UC-01 through UC-20 acceptance remain outside Foundation v0.1.

## Backend Phase 2 candidate

`npm run test:phase2:integration` exercises the real HTTP/database chain in a
fresh `phase2_test_<random>` schema with a controllable object-storage double.
It covers legacy backfill/preflight, atomic versions, ownership, parser limits,
binary responses, idempotency, transaction failure, lost ACK/lock, late writes,
capacity and revocation. A separate preflight schema is also retained. CI runs
this suite against its PostgreSQL service after Auth integration.

`npm run test:phase2:storage` additionally requires the local private Silo bucket
and exercises actual HTTP uploads/downloads, replay, anonymous storage denial
and soft deletion. Its `phase2_storage_<random>` schema and synthetic private
object are retained for inspection. Existing application data is not reset.
The hosted workflow does not provision Silo; this check is local evidence.

See [Phase 2 handoff](backend-phase-2-handoff.md) and its linked verification
report. Passing Backend checks does not record Android review/joint acceptance.

## Backend Phase 3

`npm run test:phase3:integration` uses DATABASE_URL (or PHASE3_TEST_DATABASE_URL)
to create a fresh `phase3_test_<random>` synthetic schema. It tests all
migrations, preservation of legacy values/nulls/provenance/timestamps, database
metadata checks, ownership, numeric/time serialization, manual-only mutation,
concurrent versions/retries, rollback/lost ACK, soft deletion, sparse/history
filters, redacted errors and revoked-session rechecks. CI runs it after Phase 2.
No existing application data is reset; synthetic schemas are retained.

`npm test` also runs Phase 3 validation/BMI and generated-contract/fixture tests.
Both owners' proposal approval is recorded in CCR-004/DB-P3-001. See the
[Phase 3 report](backend-phase-3.md) and [handoff](backend-phase-3-handoff.md).
Android/device integration and hosted execution remain NOT VERIFIED locally.

## Backend Phase 4

`npm run test:phase4:integration` uses DATABASE_URL (or PHASE4_TEST_DATABASE_URL)
to create a fresh `phase4_test_<random>` schema. It verifies legacy preservation
across all five old Reminders tables, metadata/revision constraints, all four
configuration types, ownership/child integrity, retries/CAS, delayed outcomes,
rollback/lost ACK, revocation, local-day totals and parser/log privacy. Real
notification delivery is intentionally absent: an unavailable provider does not
block saving. Synthetic artifacts are retained; no existing data is reset.

`npm test` also runs pure recurrence/validation and generated-contract/fixture
checks, including DST gaps/folds, half-hour offsets, legacy null scheduling and
typed nested schemas. CI adds the PostgreSQL suite after Phase 3. See the
[report](backend-phase-4.md) and [Android handoff](backend-phase-4-handoff.md).
Proposal approval is confirmed; Android/device and hosted execution remain
NOT VERIFIED. Existing real Silo evidence is historical and was not rerun here.

## Backend Phase 5

`npm run test:phase5:integration` uses DATABASE_URL (or PHASE5_TEST_DATABASE_URL)
and a fresh `phase5_test_<random>` schema. It checks legacy decimal/enum/unit/
note/microsecond preservation, metadata constraints, all journal operations,
ownership/revocation, concurrent keys/CAS, rollback/lost ACK, exact kcal totals,
multi-batch scans, local DST/skipped dates/year bounds and private errors/logs.
Content-only edits preserve original event-time microseconds. No application
data is reset; synthetic schemas are retained. CI runs the suite after Phase 4.

`npm test` includes decimal/validation/application and generated OpenAPI/fixture
tests. Backend/Android proposal approval is recorded in CCR-006/DB-P5-001.
See the [report](backend-phase-5.md) and [handoff](backend-phase-5-handoff.md).
Android/device and hosted CI remain NOT VERIFIED; no food provider was introduced.

## Backend Activity & Goals

`npm run test:activity:integration` uses DATABASE_URL (or ACTIVITY_TEST_DATABASE_URL)
and a fresh `activity_test_<random>` schema. It verifies approved additive migration
preservation/rollback, same-owner FKs, all 18 private routes, workouts/goals/revisions,
MOCK lifecycle, ownership/session revocation, retry/CAS/rollback/lost ACK, manual
microseconds/imported nanoseconds, HC source coverage/deletion/disconnect and
cross-module scope authorization. Scans go beyond one page; 100001 candidates
must fail 422 without a truncated total. Schemas are retained; no reset/drop.

`npm test` includes Activity validation/quantity/timezone/interval calculations
and OpenAPI/fixture/approved-registry checks. CI runs the PostgreSQL Activity suite
after Health Connect while keeping the audit gate. See the
[handoff](backend-activity-goals-handoff.md) for evidence and ACT-01–12 Android gates.
