# Backend Phase 5 — Nutrition & Mood

Status: **BACKEND IMPLEMENTED AND VERIFIED LOCALLY — 2026-11-30**.
Workstream: Backend; Android implementation belongs to the collaborator.

The user confirmed "Cả Backend và Android đã duyệt CCR-006/DB-P5-001" after
reviewing the concrete package. D-033 records both approvals and authorization
for implementation and additive local migration. Twelve operations are now
implemented. See the [Android handoff](backend-phase-5-handoff.md). Earlier
Phase 2–4 changes remain preserved, uncommitted and unpushed. No dependency or
Android implementation changed.

## Source and requirements

Read the original Word XML including every table paragraph, using one-based
paragraph indexes. Approved analysis: UC-12 paragraphs 340–370, UC-13 372–402.
Roadmap Phase 05: 200–216.

```text
Analysis: C:/Users/nhath/Downloads/HealthTrack_AI_Hoan_thien_phan_tich_v0.2.docx
SHA256: 6167C1C9C82B300ED130390AFB275631114F45AFC68DFE4E2F830DEECEC84380
Roadmap: Tai_lieu_trien_khai_Backend_Android_phu_hop_du_an.docx
SHA256: 6B33721D8E69E1DB553EF701CE28AD3FA302CAB7C43975A6B54ADDBD0CE26199
```

| Requirement | Proposed Backend behavior |
|---|---|
| UC-12 required food name, positive portion, nonnegative kcal, meal/day | Explicit G/ML/SERVING; Decimal(10,2); existing four meal types; captured UTC time |
| UC-12 add/edit/delete and daily totals/history | Versioned CRUD, soft delete, exact local-day totals with per-meal breakdown |
| UC-13 mood required, optional note, time recorded, own records only | Existing five moods, nullable note, private owner-scoped journal |
| UC-13 history/edit and no mental-health diagnosis | Immutable event time on edits, descriptive daily counts/latest mood, no scores |
| Roadmap offline/missing data/unknown fallback | Stable retry keys and timestamps, explicit empty counts, Android fallback acceptance |
| OQ-008 food provider deferred | Manual inputs only, no lookup/provider or automatic calorie inference |

Approved new decisions: portion-unit vocabulary,
two-decimal input bounds and total-kcal semantics, local date/DST selection,
version/idempotency/soft deletion, client-captured mood time for offline use,
mood deletion (not specified by UC-13), and descriptive trend range/shape.
There is no claim these details were already fixed by the BA.

## Review package and delivery

- [CCR-006](../governance/contract-changes/CCR-006-nutrition-mood.md): twelve
  operations, request/response fields, validation, exact arithmetic, time/day
  filters, offline behavior, errors/privacy, compatibility and acceptance.
- [DB-P5-001](../database/proposals/DB-P5-001-nutrition-mood-metadata.md): eight
  additive columns on two existing tables, key/version checks, migration and
  legacy preservation, account-serialized writes/aggregates; no new dependency.

| Step | Deliverable | State |
|---|---|---|
| BE-P5-01 | Source traceability, concrete proposals and baseline checks | DONE |
| BE-P5-02 | Backend + Android approval, schema/local migration approval | DONE; explicit user confirmation |
| BE-P5-03 | Nutrition/Mood services, controllers, repositories and migration | DONE; applied locally |
| BE-P5-04 | Unit/HTTP/contract/PostgreSQL tests, existing phase regressions | DONE |
| BE-P5-05 | Generated OpenAPI, fixtures, contract updates and Android handoff | DONE |
| BE-P5-06 | Android form/history/chart/offline/device integration | Collaborator; NOT VERIFIED |

Root [AGENTS.md](../../AGENTS.md) requires approval of shared API/unit/time and
database decisions. [backend/AGENTS.md](../../backend/AGENTS.md) says "Do not
create a migration until its schema proposal is approved." The
[collaboration rules](../governance/collaboration-rules.md) say "Do not implement
until both approvals are present." The user subsequently supplied both approvals for the linked concrete Phase 5
proposals; implementation and local migration are authorized.

The implementation stays within the existing modular monolith and dependency
set. Reuse Auth's exported authorized transaction and private HTTP infrastructure.
Pure shared timezone helpers were extracted with Phase 4 regression coverage;
Nutrition/Mood do not depend on Reminder persistence. No Android code
changes, external provider integration, medical interpretation or data cleanup.

## Kickoff verification (historical, before implementation)

Checks run against the preserved Phase 4 implementation, 2026-11-30:

| Command / read-only assessment | Result |
|---|---|
| `npm run lint` | PASS |
| `npm run typecheck` | PASS |
| `npm test` including pretest `npm run build` | PASS: 10 suites, 161 tests; build passed |
| `npm run prisma:validate` | PASS |
| `npx prisma migrate status` | PASS: five prior migrations applied |
| `npx prisma migrate diff --from-config-datasource --to-schema prisma/schema.prisma --exit-code` | PASS: no difference |
| `node scripts/generate-openapi.mjs --check` | PASS: existing OpenAPI matches implementation |
| Read-only transaction, FoodEntry/MoodEntry counts and proposed-limit checks | Both tables empty; no data changed |
| Proposal UTF-8, fences, whitespace and relative links | PASS |
| `git diff --check` | PASS; existing Windows line-ending warnings only |
| Android implementation / backend package-lock diff | Empty |

Backend commands ran from backend/ using the documented local development
database connection. No journal content or secrets were printed. Existing
PostgreSQL integration/storage suites were not rerun for this documentation-only
preparation; their prior evidence remains in Phase 4/2 reports. No new API,
Prisma schema change or migration was created. No test was disabled or weakened.
At kickoff, Phase 5 implementation/migration were not yet verified. Implementation
evidence follows. Android/device and hosted CI remain **NOT VERIFIED**.

## Implementation and files

- `backend/src/modules/nutrition/` and `mood/`: two controllers, application
  services, repository ports and Prisma adapters, typed request/query/response
  DTOs, and modules using Auth's exported live authorization boundary. Twelve
  operations with owner-scoped retries, CAS edits, soft deletion and history.
- `backend/src/common/journals/`: shared journal transaction flow, strict query/
  date/zone parsing, metadata/DTOs and exact decimal hundredths arithmetic.
  Every adapter accesses only its own module's table. Aggregate scans are
  cursor-batched (1000) under the existing account lock; all matching rows count.
- `backend/src/common/time/local-day.ts`: pure timezone/date helpers extracted
  from Phase 4. Reminder exports remain compatible; Phase 4 regressions pass.
  Named-zone DST gaps/folds, skipped dates and year boundaries are exercised.
- Prisma schema and `20261130180000_phase5_nutrition_mood_metadata`: eight
  additive columns, two unique indexes and four checks on existing tables.
  Legacy decimals, arbitrary units, null/long notes, owners and microsecond
  timestamps survive unchanged. Content-only updates preserve event-time
  microseconds; only an explicit food consumedAt patch replaces that instant.
- Private error filter includes food/mood routes and parser failures. DTOs
  expose no owner/key/digest/deletion metadata. Mood aggregates contain no note,
  numerical mood ranking, diagnosis or inferred observation. No provider call.
- `phase5.spec.mjs`, `phase5-contract.spec.mjs`,
  `phase5.postgres.integration.mjs`, synthetic contract JSON, generated OpenAPI,
  integration contract/changelog and handoff are delivered together. package.json
  and Backend CI add `test:phase5:integration`; no lockfile/dependency change.

## Implementation verification — 2026-11-30

| Actual command / check (backend/ unless stated) | Result |
|---|---|
| `npm run lint`, `npm run typecheck` | PASS |
| `npm test` with pretest `npm run build` | PASS: 12 suites, 180 tests (161 prior + 13 Phase 5 unit/application + 6 contract) |
| `node --test test/auth.postgres.integration.mjs` | PASS: 9 tests with six migrations |
| `node --test test/phase2.postgres.integration.mjs` | PASS: 23 tests with six migrations |
| `node --test test/phase3.postgres.integration.mjs` | PASS: 28 tests with six migrations |
| `node --test test/phase4.postgres.integration.mjs` | PASS: 24 tests with shared date utility and six migrations |
| `node --test test/phase5.postgres.integration.mjs` | PASS: 22 tests, final run includes content-edit microsecond preservation |
| Prisma format, `npm run prisma:generate`, `npm run prisma:validate` | PASS |
| Migration SQL inspection | PASS: eight columns, four checks, two unique indexes; transactional, no original-value UPDATE or destructive statement |
| Prisma diff against migrated synthetic schema | PASS: no difference |
| Prisma migrate deploy/status | PASS: all six migrations applied locally |
| Prisma migrate diff from configured public database to schema, exit-code mode | PASS: no difference |
| `node scripts/generate-openapi.mjs --check` | PASS |
| `node scripts/verify-integration.mjs` | PASS: real local database health and Swagger |
| Read-only local post-migration counts/checks | Food/mood counts remain zero; four new checks present |

**286 distinct tests pass: 180 Jest + 106 PostgreSQL.** Full prior-phase
PostgreSQL regressions ran after the implementation and shared date extraction.
The final event-time preservation fix changes only Phase 5 adapters/shared
journal code; Phase 5 integration and the complete Jest suite were rerun after it.
No test was disabled or weakened. Prisma work used the existing pinned backend
dependency. No dependency/lockfile changed.

Retained synthetic schemas from this delivery:

```text
auth_test_4be0579a5e5b4dd0b091e0947d97c154
phase2_test_d2d4c14e3cc344c6a8af757eeca9da82
phase2_test_d2d4c14e3cc344c6a8af757eeca9da82_preflight
phase3_test_b6df001f3eda47fc953fb25a8c08ae22
phase4_test_38db3fddb87445ab9b83e68ddd7932bf
phase5_test_866c70ae9dcc4ab4a00ec80fc584e1e3
phase5_test_2e70af54b5cd462b80c946a8617a94dd
phase5_test_a0f1f28a6fe14fd1a34c25b79c24428c
```

## Limits and handoff

Android/device/offline/chart integration and hosted CI: **NOT VERIFIED**.
Actual Silo storage was not rerun for these journal-only changes; prior evidence
is in Phase 2. No production provider or food database integration is claimed.
Food energy is entered by the user; no mass/volume conversion or recommendation.
Mood counts are descriptive; missing entries remain missing.

Very large aggregates retain the existing transaction timeout and can return
sanitized 503; they never truncate/round a partial total. Corrupt persisted kcal
fails the affected summary without rewriting it. Legacy units/long notes remain
readable and need explicit correction when edited. Calendar grouping follows
the supplied zone and the runtime ICU rules. Physical retention remains OQ-005.

No commit/push, Android implementation edit, new dependency, reset, purge or
recursive cleanup was performed. Earlier phase working-tree changes and source
DOCX are retained. The [handoff](backend-phase-5-handoff.md) contains client
semantics and acceptance items for the collaborator.
