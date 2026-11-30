# Backend Phase 3 — Body Metrics & Vital Signs

Status: **BACKEND IMPLEMENTED AND VERIFIED LOCALLY — joint runtime acceptance pending**.
Date: 2026-11-30. Workstream: Backend; Android belongs to the collaborator.

The user confirmed both Backend and Android approval of CCR-004/DB-P3-001:
"Cả Backend và Android đã duyệt hai đề xuất". D-031 records implementation and
local migration authorization. Ten Phase 3 operations and the additive metadata
migration are implemented. Existing Phase 2 work remains uncommitted and is
preserved; no dependency was added. Android implementation remains owned by the
collaborator. See the [handoff](backend-phase-3-handoff.md).

## Source evidence

Approved analysis read directly: UC-05 paragraphs 177–207 and UC-06 209–239.

```text
File: HealthTrack_AI_Hoan_thien_phan_tich_v0.2.docx
Local source: C:/Users/nhath/Downloads/HealthTrack_AI_Hoan_thien_phan_tich_v0.2.docx
SHA256: 6167C1C9C82B300ED130390AFB275631114F45AFC68DFE4E2F830DEECEC84380

Supporting roadmap: Tai_lieu_trien_khai_Backend_Android_phu_hop_du_an.docx
Phase 03: paragraphs 163–179, UC-05/UC-06
```

| Approved requirement | Backend consequence |
|---|---|
| UC-05 requires height and weight, confirmed reuse of old height | Manual POST submits both values; no automatic hidden reuse |
| UC-05 BR2: height 80–250 cm, weight 5–300 kg | Technical validation only; no claim these are medical norms |
| UC-05 BR3/BR5: formula and two-decimal display, recompute after edit | Backend-authoritative BMI from original values |
| UC-05/06: non-future measurement times and history | Explicit UTC precision, half-open filters and stable ordering |
| UC-06 BR1/BR2: one or more readings and consistent BP pair | Validate merged PATCH state; preserve nulls and missing data |
| UC-06 BR4: heart 20–250, BP 50–260/30–180, C 30–45, respiration 4–60, SpO2 50–100 | Canonical field units; enforce technical ranges without medical labels |
| UC-06 Fahrenheit alternative | Android converts selected Fahrenheit input to canonical Celsius before submission |
| UC-06 BR6/BR7 and OQ-007 | No medical warning labels without approved thresholds |
| Both use cases allow editing self-entered data; provenance governance prohibits editing imports | USER_INPUT-only mutation; all other sources read-only |
| Roadmap asks for conflict/retry decisions and conditional manual deletion | Propose integer versions, owner/key idempotency and soft delete for review |

## Concrete review artifacts

- [CCR-004](../governance/contract-changes/CCR-004-body-metrics-vital-signs.md):
  ten proposed operations, fields, technical limits, precision, UTC/filter
  semantics, provenance, versions, retry, deletion and errors.
- [DB-P3-001](../database/proposals/DB-P3-001-measurement-version-idempotency.md):
  four additive metadata columns per existing measurement table, preserving
  values, source keys and prior phases. No new dependency is proposed.

The root AGENTS.md requires review of API/DTO/time/unit changes and approval of
database/security decisions. Collaboration rules say: "Do not implement until
both approvals are present." Phase 2's explicit Backend-only authorization is
not treated as Android approval or a standing exception for all future phases.
The user subsequently confirmed dual approval of these concrete proposals,
including the roadmap DELETE addition and additive schema/local migration.
Proposal approval does not imply Android/device or joint runtime verification.

## Delivery sequence

| Step | Deliverable | Status |
|---|---|---|
| BE-P3-01 | Source review, scope, contract and schema proposal | DONE |
| BE-P3-02 | Record review/approval of CCR-004 and DB-P3-001 | DONE; user confirmation of both owners |
| BE-P3-03 | Body/vital services, repository ports/adapters, validation and migration | DONE; local migration applied |
| BE-P3-04 | Ownership, nullable data, BMI, time/unit, provenance, retry/CAS and migration tests | DONE |
| BE-P3-05 | Generate OpenAPI, synthetic fixtures, handoff and verification report | DONE |
| BE-P3-06 | Android integration and joint runtime acceptance | PENDING; collaborator; proposals approved |

## Kickoff baseline (historical, before approval/implementation)

Local kickoff checks, 2026-11-30, against the preserved Phase 2 working tree:

| Command / assessment | Result |
|---|---|
| `npm run lint` | PASS |
| `npm run typecheck` | PASS |
| `npm test` (includes `npm run build` via pretest) | PASS: 6 suites, 90 tests; production build passed |
| `npm run prisma:validate` | PASS; no schema modification |
| `npx prisma migrate status` | PASS: all three existing migrations applied |
| `npx prisma migrate diff --from-config-datasource --to-schema prisma/schema.prisma --exit-code` | PASS: no difference |
| `node scripts/generate-openapi.mjs --check` | PASS: current candidate contract is up to date |
| Read-only transaction: aggregate counts grouped by provenance | `public.body_metrics`: 0; `public.vital_signs`: 0; no readings printed |
| Proposal files: UTF-8, code fences and relative links | PASS |
| `git diff --check` | PASS; existing Windows line-ending warnings only |

Commands ran from `backend/` except documentation/Git checks from the repository
root. Database commands used the documented local development connection. At
that kickoff no Phase 3 schema had been changed. No test was disabled or
weakened. Existing Phase 2 work and the supplied roadmap DOCX remain intact.
The roadmap checksum remains
`6B33721D8E69E1DB553EF701CE28AD3FA302CAB7C43975A6B54ADDBD0CE26199`.

## Implementation and files

- `backend/src/modules/body-metrics/` and `vital-signs/`: controllers, wire DTOs,
  application services, repository ports and Prisma adapters; module wiring.
- `backend/src/common/measurements/`: shared authorization/retry/version/history
  mechanics and DTO metadata. Each feature repository accesses only its own
  table. Controllers/DTOs have no business logic or direct persistence access.
- Body service validates original dimensions and calculates BMI with integer
  rational arithmetic and half-up rounding, including exact decimal midpoints.
  Vital service validates nullable merged state and paired BP. No diagnosis,
  clinical thresholds, hidden height reuse or fake history is introduced.
- `backend/prisma/schema.prisma` and
  `20261130120000_phase3_measurement_metadata/migration.sql`: approved additive
  version/deletion/immutable creation metadata for both existing tables.
- Exception filter extends private-path/no-store/log redaction to both routes.
  Existing Auth exported authorization/serialized account transactions are reused.
- New `phase3.spec.mjs`, `phase3-contract.spec.mjs`,
  `phase3.postgres.integration.mjs` and `fixtures/phase3-contract.json`.
- Existing Auth integration migration harness now uses session search_path:
  migration-owned COMMIT must not expire SET LOCAL and send later SQL to public.
  Phase 2 legacy seed targets its exact migration rather than any same-day
  migration. Existing assertions remain intact; both suites pass all migrations.
- package.json/CI add `test:phase3:integration`; OpenAPI generation, integration
  contract, changelog, database docs, project status and handoff are updated.
  No Android implementation, dependency/lockfile or released Foundation enum
  was changed. Branch remains `feature/backend-phase-2-health-records`; Phase 2
  and Phase 3 working-tree changes are uncommitted/unpushed.

## Implementation verification — 2026-11-30

| Command / check, from backend unless stated | Result |
|---|---|
| `npm run lint`, `npm run typecheck`, `npm run build` | PASS |
| `npm test` | PASS: 8 suites, 134 tests (90 prior-phase + 39 measurement + 5 contract) |
| `node --test test/auth.postgres.integration.mjs` | PASS: 9 tests with all four migrations |
| `node --test test/phase2.postgres.integration.mjs` | PASS: 23 tests with all four migrations |
| `node --test test/phase3.postgres.integration.mjs` | PASS: 28 tests |
| `npx prisma format`, `npm run prisma:validate`, `npm run prisma:generate` | PASS |
| Migration SQL inspection | PASS: transaction, 2 tables, 8 additive columns, 2 unique indexes, 4 checks; no data rewrite/reset/destructive statement |
| `npx prisma migrate deploy`, then `npx prisma migrate status` | PASS: four migrations applied on local development public schema |
| `npx prisma migrate diff --from-config-datasource --to-schema prisma/schema.prisma --exit-code` | PASS: no difference |
| `npm run openapi:generate`, `node scripts/generate-openapi.mjs --check` | Generated; drift PASS; UTC pattern contract tests rerun after metadata refinement |
| `node scripts/verify-integration.mjs` | PASS: real local PostgreSQL health and Swagger |

Total successful unit/HTTP/contract/PostgreSQL checks: **194 tests**. Phase 3
PostgreSQL coverage includes complete legacy-row JSON equality (including nulls,
provenance and microsecond timestamps), metadata checks/source uniqueness,
ownership, six simultaneous identical retries, owner/collection key scope,
normalized timestamps, replay after edits, stale versions, edit/delete races,
soft deletion/no resurrection, every non-manual source, transaction rollback,
lost commit ACK, nullable BP merge, sparse metric filters, half-open intervals,
stable ordering/pagination, parser caps, redacted logs and revocation after guard.

The final fresh passing Phase 3 schema is
`phase3_test_f22df98080044c7a802bb3a11ddfff3f`. The earlier harness run is retained
as `phase3_test_2b60115cae21494ba231c1ba0b2e4800`. Regression schemas:
`auth_test_39dd158ffdad4d0dab92a31a42956060`,
`phase2_test_abba744762244f0496dfdb56266ec7cc` and its `_preflight` schema.
All contain synthetic records and are retained for inspection; no DROP cleanup.

Local pre/post deployment aggregate counts for users, health_profiles,
medical_documents, body_metrics and vital_signs were all zero and remained zero.
Eight Phase 3 metadata columns and all four checks are present after deployment.
No real measurements were printed or rewritten. The local migration was applied
only after approval, SQL inspection and passing synthetic migration tests.

## Limits and next acceptance

Android/device Phase 3 integration, hosted CI and production deployment are
**NOT VERIFIED**. Phase 1/2 real Silo tests were not rerun in this phase because
storage code is unchanged; their prior local evidence is in the Phase 2 report.
No medical threshold or risk-label acceptance is claimed (OQ-007 remains open).
Soft deletion has no physical retention/purge policy. Offset pagination has no
cross-request snapshot. Future time is strict server time without tolerance.
Next: collaborator integrates using the handoff/OpenAPI/fixtures and records
joint runtime acceptance. No further proposal approval is needed for this scope.
