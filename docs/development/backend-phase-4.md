# Backend Phase 4 — Reminders & Notifications

Status: **BACKEND IMPLEMENTED AND VERIFIED LOCALLY — joint runtime acceptance pending — 2026-11-30**.
Workstream: Backend. Android implementation remains the collaborator's work.

The user confirmed "Cả Backend và Android đã duyệt CCR-005/DB-P4-001" in response
to the concrete proposal. D-032 records authorization. Thirteen operations and
the additive local migration are implemented. Existing Phase 2/3 changes remain
preserved, uncommitted and unpushed on feature/backend-phase-2-health-records.
No dependency or Android implementation changed. See the [handoff](backend-phase-4-handoff.md).

## Source and scope

Approved analysis read directly using all Word paragraphs, including table
cells: UC-07 paragraphs 242–272, UC-08 274–304, UC-09 306–336, UC-10 700–730.
The water-feedback supplement at 455–457 was also reviewed.

```text
Source: C:/Users/nhath/Downloads/HealthTrack_AI_Hoan_thien_phan_tich_v0.2.docx
SHA256: 6167C1C9C82B300ED130390AFB275631114F45AFC68DFE4E2F830DEECEC84380
Roadmap: Tai_lieu_trien_khai_Backend_Android_phu_hop_du_an.docx
SHA256: 6B33721D8E69E1DB553EF701CE28AD3FA302CAB7C43975A6B54ADDBD0CE26199
Phase 04: paragraphs 181–197, including Word table paragraphs in the index
```

| Source requirement | Proposed Backend behavior |
|---|---|
| UC-07 daily target >0, start before end, interval >0; enable/disable | Explicit integer ml target and typed wall-clock interval schedule |
| v0.2 water feedback | Explicit amount/time intake logs and local-day total; no assumed amount from completion |
| UC-08 bedtime/wake time, next-day wake allowed; lead and disable | Bedtime recurrence with IANA timezone; preserve wake configuration and chosen lead |
| UC-09 medication name/time mandatory, multiple schedules, edit/delete | Type-specific child persistence and recurrence; retain user dose text, no prescribing |
| UC-10 named personal appointment, new time >=now, lead, edit/cancel/complete | One-time UTC appointment and versioned edits; no hospital booking |
| Roadmap complete/skip/miss and IANA timezone | Explicit reported outcomes validated against effective schedule revisions |
| Missing notification permission must not prevent saving | No Backend provider or permission dependency; Android owns notification state |
| Roadmap ownership, validation, restart/update/timezone behavior | Scoped repositories/transactions; contract handoff and Android acceptance checklist |

Source conflict exposed for dual review: UC-10 exception E3 says lead must be
strictly before the appointment, while BR3 allows before or equal under approved
configuration. CCR-005 explicitly proposes allowing lead=0 under BR3. Recurrence,
DST policies, technical caps and immutable terminal-outcome semantics are new
wire decisions for approval, not claims already settled by the analysis.

## Concrete review package

- [CCR-005](../governance/contract-changes/CCR-005-reminders-water-intake.md):
  13 operations, type-specific fields, units/time/recurrence, DST, offline
  outcomes, retries/CAS, water totals, legacy review state, security and errors.
- [DB-P4-001](../database/proposals/DB-P4-001-reminder-revisions-water-intake.md):
  additive metadata, minimum schedule-revision snapshots, optional legacy-safe
  action metadata and synthetic migration-preservation acceptance.

The root AGENTS.md requires approval of shared API/time/unit and database
decisions. backend/AGENTS.md says "Do not create a migration until its schema
proposal is approved." Collaboration rules say "Do not implement until both
approvals are present." The user's Phase 3 approval named CCR-004/DB-P3-001;
it is not extended silently to CCR-005/DB-P4-001. Obtain a concrete review
decision before implementing the new proposal or creating migration SQL. The
user subsequently supplied that dual approval, including local migration and
the surfaced lead=0 conflict resolution. No further scope approval is pending.

## Delivery and acceptance

| Step | Deliverable | State |
|---|---|---|
| BE-P4-01 | Source traceability, contract/schema proposal and baseline assessment | DONE |
| BE-P4-02 | Backend/Android review plus schema/local migration approval | DONE; explicit user confirmation |
| BE-P4-03 | DTO/controller → application service → repository/Prisma implementation | DONE; local migration applied |
| BE-P4-04 | Recurrence/DST, ownership, offline outcomes, retry/CAS and migration tests | DONE |
| BE-P4-05 | OpenAPI, synthetic fixtures, handoff and verification report | DONE |
| BE-P4-06 | Android local scheduling/permission/UI and joint acceptance | PENDING; collaborator; proposals approved |

Backend acceptance after approval includes: all four configuration types, child
ownership, explicit-unit validation, UTC and local day boundaries, DST gap/fold,
pause/archive/delete, no notification-provider dependency, revision boundary
proof, offline delayed outcome acceptance, rejected stale future reports,
idempotency after appointment time passes, conflicts/rollback/lost ACK,
water-log edits/deletes updating exact totals and legacy migration preservation.
No clinical interpretation of doses, targets or missed events is added.

Android acceptance: permission denied still saves with accurate device state;
cancel/reschedule on config edits, timezone changes, reboot and app updates;
notification channels/deep links; configured IANA zone and DST policy; retained
retry keys/payloads; nullable legacy review state; conflict handling; intake and
outcome UI must not insert an implicit duplicate amount. Best-effort scheduling
does not claim exact delivery or emergency/medical-grade reliability.

## Kickoff verification (historical, before implementation)

Local checks ran against the preserved Phase 3 working tree, 2026-11-30:

| Command / read-only assessment | Result |
|---|---|
| `npm run lint` | PASS |
| `npm run typecheck` | PASS |
| `npm test` (includes `npm run build` via pretest) | PASS: 8 suites, 134 tests; build passed |
| `npm run prisma:validate` | PASS |
| `npx prisma migrate status` | PASS: four prior migrations applied |
| `npx prisma migrate diff --from-config-datasource --to-schema prisma/schema.prisma --exit-code` | PASS: no difference |
| `node scripts/generate-openapi.mjs --check` | PASS: current OpenAPI matches existing implementation |
| Read-only transaction: aggregate counts for all five Reminders tables | All zero; no rows changed |
| Read-only child-owner mismatch counts: medication_schedules, appointments, reminder_occurrences | All zero |
| Proposal UTF-8, whitespace, fences and relative links | PASS |
| `git diff --check` | PASS; existing Windows line-ending warnings only |

Backend commands ran from backend/ with the documented local development
connection; documentation/Git checks used the repository workspace. No health
payload, dosage, location or credentials were printed. No tests were disabled
or weakened. No Phase 4 schema/migration was created or applied. Earlier phase
PostgreSQL/storage suites were not rerun for this documentation-only preparation;
their existing evidence remains in the Phase 3/2 reports.

Local runtime probe: Node v24.16.0 / ICU 78.3 exposes Intl named-zone support;
no date/time dependency is proposed. This capability probe is not verification
of the then-proposed recurrence algorithm. Implementation evidence follows;
Android/device and hosted CI remain **NOT VERIFIED**.

## Implementation and files

- `backend/src/modules/reminders/`: three controllers with 13 operations,
  complete request/response/query DTOs, reminder/outcome and water application
  services, repository interface and scoped Prisma adapter. No controller/DTO
  business logic and no cross-module table reads. Auth's exported authorized
  transaction/account-lock boundary is reused; no provider delivery call.
- `reminder-input.ts` validates merged/type-specific fields, canonical units,
  ownership-free requests, dates, nulls, weekdays and dose text. `reminder-time.ts`
  uses bounded Intl formatters/offset round-trips for gap/fold eligibility.
  Runtime reference: [ECMA-402 formatToParts](https://tc39.es/ecma402/2026/#sec-intl.datetimeformat.prototype.formattoparts).
  The approved gap/fold policy itself comes from CCR-005, verified by tests.
- Schema/migration add 13 metadata columns and one minimal scheduling-revision
  table with effective intervals and one-open-revision enforcement. Existing
  Reminder.title varchar(120) is widened to the approved CCR-005 capacity 150.
  No old clinical/event/schedule value is rewritten. Only the new water updatedAt
  metadata is initialized from that row's exact createdAt.
- Summary uses exact local-date selection in cursor batches of 1000 with BigInt
  accumulation, under the account lock so concurrent edits cannot interleave
  batches/selected target. UTC windows include repeated/missing midnight effects;
  the earliest valid API year avoids an unencodable year-zero lower SQL bound.
  Unsafe JSON integer totals or invalid persisted positive-amount invariants fail
  sanitized 503, without rounding/truncating/repairing stored data.
- Exception filter extends private path/no-store/log redaction. Existing units,
  auth and shared enums remain unchanged; WATER_INTAKE_INVALID is the only new
  error. No assumed amount, notification delivery, medical/adherence label,
  automatic MISSED state or hospital booking is added.
- New `phase4.spec.mjs`, `phase4-contract.spec.mjs`,
  `phase4.postgres.integration.mjs` and `fixtures/phase4-contract.json` provide
  behavior, wire and real persistence evidence. package.json/CI add
  `test:phase4:integration`; generated OpenAPI, integration contract/changelog,
  database docs, status, README and Android handoff are updated together.

## Implementation verification — 2026-11-30

| Actual command / check (backend/ unless stated) | Result |
|---|---|
| `npm run lint`, `npm run typecheck`, `npm run build` | PASS |
| `npm test` | PASS: 10 suites, 161 tests (134 prior-phase + 21 Phase 4 unit/application + 6 contract) |
| `node --test test/auth.postgres.integration.mjs` | PASS: 9 tests with five migrations |
| `node --test test/phase2.postgres.integration.mjs` | PASS: 23 tests with five migrations |
| `node --test test/phase3.postgres.integration.mjs` | PASS: 28 tests with five migrations |
| `node --test test/phase4.postgres.integration.mjs` | PASS: 24 tests, rerun after year-boundary fix |
| `npx prisma format`, `npm run prisma:validate`, `npm run prisma:generate` | PASS |
| Migration SQL inspection | PASS: transaction, one new table, 13 additive columns, eight checks; no reset/delete; only new metadata backfill |
| Prisma diff against synthetic migrated schema | PASS: no difference |
| `npx prisma migrate deploy` / `npx prisma migrate status` | PASS: all five migrations applied locally |
| `npx prisma migrate diff --from-config-datasource --to-schema prisma/schema.prisma --exit-code` | PASS: no difference in local development public schema |
| `npm run openapi:generate` / `node scripts/generate-openapi.mjs --check` | PASS: generated contract current |
| `node scripts/verify-integration.mjs` | PASS: real local health/PostgreSQL/Swagger |

Total: **245 tests** (161 unit/HTTP/contract + 84 PostgreSQL). No test was
disabled or weakened. Phase 4 migration compares complete JSON representations
of every old column across five legacy tables, all reminder types/statuses,
48 historical outcomes, arbitrary JSON, children and microsecond timestamps.
Metadata/FK/uniqueness checks and 150-character titles are exercised.

Behavior tests cover six simultaneous identical creates/reports, owner/key and
collection scope, CAS/soft-delete races, child/revision rollback, lost ACK,
revocation after guard, original appointment replay after due, lead=0/server-now,
historical notes edits, nested object replacement, delayed old revision reports,
rejected stale future actions, no inferred water amount/delivery/adherence,
legacy review/read-only outcomes, child-owner corruption, filters/pagination,
parser caps, redacted logs and notification-provider independence.

Time/aggregate cases include New York gaps/folds, Lord Howe half-hour folds,
Kathmandu quarter-hour offsets, 23/25-hour days, Havana repeated midnight,
Sao Paulo missing midnight, Apia's skipped date, years 0001/9999, 1001-row cursor
batching and exact totals exceeding Int storage size without integer overflow.

Final passing synthetic schema: `phase4_test_a7d599b133af4ea1b186b8d094320f3e`.
Earlier retained Phase 4 schemas: `phase4_test_facff92c403a4f7fa1b2bbd80be14a62`,
`phase4_test_a1a03364d4284dddb97856c54e2aaac4`,
`phase4_test_25728827a18c4b76a4b6b2b6e314cff0`.
Regression schemas: `auth_test_1073695e43684900b5e1d0fe33702dae`,
`phase2_test_7ad49e1f6e9a467f9f2776282674d72d` and its `_preflight`,
`phase3_test_ee5c7d63ec8849e38f389f70349091ed`. All are synthetic and retained;
no destructive cleanup or public-schema test inserts were performed.

Local pre/post counts for the five existing Reminders tables remained zero;
the new revision table is empty. Child-owner mismatch counts before deployment
were zero. After deployment title capacity is 150 and all eight new checks are
present. The supplied roadmap DOCX checksum is unchanged from source evidence.

## Limits and next acceptance

Android/device, hosted CI and production deployment are **NOT VERIFIED**.
Storage code is unchanged; real Silo tests were not rerun in this phase (prior
Phase 2 evidence remains historical). Terminal reports are immutable and require
retained original due/version context; private revision history has no public
lookup in this scope. Summary targets are current configuration, not historical
target reconstruction. No physical retention/purge is defined. Offset lists
have no cross-request snapshot; long summaries may time out safely instead of
returning partial totals. Client/server timezone-data mismatch requires review.
Collaborator should follow the handoff and attach device/joint acceptance evidence.
