# Contract changelog

## CCR-016 — explanations briefings and meal photos, 2026-12-08

- Project owner authorizes all three features across Backend and Android (D-047).
- Optional signed insight selection, consent-scoped current manual body snapshot
  and server-computed comparison facts; daily/weekly compact briefing and metric
  explanation in the existing chat bubble.
- Explicit per-request food-image policy, bounded metadata-free inline JPEG,
  strict editable suggestions, private USDA lookup and confirmed queued journal
  saves. Model never writes source data or supplies authoritative kcal.
- Existing endpoints/modes/consent purposes/units and food DTOs remain supported.
  No migration, new dependency or increased AI budget. New endpoint/error/options,
  OpenAPI, mock provider and fixtures accompany the change.

## CCR-015 — approved manual current body source, 2026-12-08

- Both Backend and Android explicitly approved by the user.
- Current body cards share one latest USER_INPUT record independently of the
  analysis window; period means/history remain separate and clearly labeled.
- Android visibly replaces only the BODY_METRICS default with manual selection;
  imported history remains available and other sources are unchanged.
- Existing API/schema/calculators/consent rules remain compatible. No data
  migration, deletion, copying imported values into manual history or dependency.
- Shared contract, source fixture and manual-versus-mean integration coverage
  accompany the Android change. Verification is tracked in CCR-015.

## CCR-014 Last confirmed display summaries — approved 2026-12-08

- Both Backend and Android explicitly approved by the user after reviewing CCR-014.
- Optional nullable `lastKnownSummary` on analytics series uses the existing bucket
  shape, confirmed source coverage and exact server calculators.
- Android retains values for an unchanged authenticated selection and displays
  “Lần cập nhật gần nhất: …” at the confirmed observedTo cutoff.
- Existing current-window summaries, null/PARTIAL rules, goal progress, report/AI
  facts, source ownership, schemas in storage and dependencies remain unchanged.
- No migration, external AI request or production rollout is authorized here.

## CCR-013 System-wide health data — approved 2026-12-08

- Both owners' package authorization recorded in D-045, CCR-013, ADR-014 and DB-INT-001.
- Five authenticated federated history/options reads under `/health-data`; nine
  typed row kinds keep source/time/unit precision and link to their owning resource.
- Eight additive source-aware alert operations under `/health-data`; old v1 routes,
  DTOs and manual behavior remain. HC heart-rate rules start disabled and use INFO
  personal thresholds, exact immutable sample evidence and durable bounded scans.
- New 422 `HEALTH_DATA_SOURCE_UNAVAILABLE` is confined to these new operations.
- Android shares account-scoped source/date preferences across history, Today,
  profile observations, goals, Analytics, Reports and consent-bound AI preview.
- No extra dependency, OS permission, clinical default, provider budget change or
  two-way write. Verification and device acceptance are recorded separately.

## CCR-011 AI Assistant — approved 2026-12-05

- Both owners approved the full CCR-011 / DB-P9-001 / ADR-012 / DR-003 package,
  real OpenAI model/privacy/budget, and additive local migration after tests.
- Eleven private operations with scoped consent/CAS, preview-bound selected
  aggregate context, three modes, default temporary text and separately opted-in
  encrypted saved history. UUID receipts, explicit bounded retries, live session
  and consent fences, persistent request/concurrency/cost limits.
- Responses API with store=false and strict structured text; no tools, implicit
  health access, provider history, automatic retry or mock fallback.
- Legacy data/enums/routes remain; medical-document AI and Reports AI summary
  remain disabled. No SDK/dependency/lockfile change or Android implementation.
- See [Backend handoff](../development/backend-phase-9-handoff.md) for verification,
  local activation, conservative spend reservations and Android acceptance gates.

## CCR-010 Dashboard, Analytics & Reports — approved 2026-12-05

- Both owners' CCR-010 / DB-P8-001 / ADR-011 / DR-002 approval confirmed by user,
  including pinned PDF dependencies/fonts, local activation and local migration.
- Eight private operations: dated dashboard, options, selected daily analytics,
  report create/list/detail/retry and authorized PDF content. Existing APIs and
  schema contracts retained. Exact quantities, source/coverage/time/unit and
  missing/conflict states remain explicit; no invented scores or implicit merge.
- Durable attempt/grant/lease/CAS publication; selected aggregates only in memory,
  real PDFKit rendering outside transactions, private bounded downloads. Mock
  cannot READY. AI summary/comparison/medical embedding remain unavailable.
- UUID replay/digest semantics, expectedVersion retry, queue/rate limits and
  legacy incomplete metadata are documented in CCR-010; all new errors registered.
- Nine migrations applied locally, 485 tests PASS; Android/device/hosted CI and
  joint acceptance unverified. See the [handoff](../development/backend-phase-8-handoff.md).
  Existing critical cross-spawn audit blocker remains open.

## CCR-009 Activity & Goals — approved 2026-12-05

- User confirmed Backend/Android approval of CCR-009 / DB-ACT-001 / ADR-010,
  including additive migration creation and local application after verification.
- Eighteen private workout/history/summary/source/goal/revision/progress/mock
  suggestion operations; manual-only edits, typed units/time, UUID retries and CAS.
- Append WORKOUT_SESSIONS goal type; preserve all old enum values and legacy data.
  Exact interval/quantity arithmetic, explicit source selection and null partial/
  conflicted/missing progress prevent invented totals across imported/manual data.
- Goal revisions preserve previous closed targets. Mock suggestions retain labels,
  reasons and accept/dismiss state without creating workouts or changing goals.
- New errors ACTIVITY_ENTRY_INVALID, ACTIVITY_GOAL_CONFLICT,
  ACTIVITY_SOURCE_UNAVAILABLE, ACTIVITY_NO_RECOMMENDATION,
  ACTIVITY_QUERY_LIMIT_EXCEEDED. No dependency, clinical provider or background change.
- Existing Health Sync and manual endpoint contracts retained; Android/device
  and hosted verification are reported separately from local Backend evidence.

## CCR-008 Health Connect import/sync — approved 2026-12-05

- The user confirmed Backend/Android approval of CCR-008, DB-P6-001 and ADR-009,
  including creation and application of the additive migration locally.
- Nine private operations: connections, consent updates/status, batches,
  reconciliation start/complete, imported record lists/details. Six typed payloads
  preserve source metadata, units, complete samples/stages and nanosecond instants.
- Owner/connection/type identity, consent/version fencing, atomic stream sequences
  and immutable receipts handle retries, edits, source tombstones and lost ACKs.
  Complete bounded snapshots alone can mark comparable missing rows absent.
- One active connection/account; historical imports retained on disconnect. No
  projection into manual metrics, invented BMI or raw overlapping-source totals.
- New error HEALTH_SYNC_RATE_LIMITED, 60 account mutations/minute including retries,
  1 MiB batch, 512 KiB record and bounded local ingress. No dependency change.
- Generated OpenAPI and synthetic fixtures accompany the Backend implementation;
  Android/device acceptance and hosted CI are verified separately.

## Foundation v0.1 — released 2026-11-20

- Established `/api/v1` root, response envelopes, trace identifiers, HTTP status semantics, initial error codes, shared enums, UTC/local-date rules, and explicit units.
- Established authenticated ownership, Health Connect, reminder, private file, AI consent, analytics, and report boundaries.
- Added the only executable Foundation endpoint: `GET /api/v1/health`.
- Added `DATABASE_UNAVAILABLE` and `INTERNAL_SERVER_ERROR` to support the approved health-check and sanitized internal-error behavior.
- Business term `MANUAL` maps to shared contract value `USER_INPUT`; no business meaning changes.
- Resolved CCR-001/OQ-012 by releasing the canonical cross-platform values `DataSource`, `NORMAL`, `CRITICAL`, and `REQUESTED`/`READY`.
- Released provenance values `USER_INPUT`, `HEALTH_CONNECT`, `IMPORTED`, and `SYSTEM_GENERATED` plus the explicit AI consent type/status values.
- Preserved Android forward compatibility through `UNKNOWN` fallbacks; no UC-01–UC-20 business endpoint was added.

This is the initial contract baseline. Breaking changes require explicit Backend and Android approval.

## Backend Phase 1 candidate — 2026-11-25

- CCR-002: user-directed Backend Auth/Users implementation, ten previously
  reserved paths, DTOs/errors and generated OpenAPI; Android review pending.
- Existing Foundation health behavior and canonical enums retained.
- No migration or dependency addition. Mock OTP and process-local IP throttling;
  joint acceptance and production readiness are not claimed.

## Backend Phase 2 candidate — 2026-11-30

- CCR-003: user-directed Backend UC-03/UC-04 implementation after the proposal
  report; eight authenticated profile/document operations and generated OpenAPI.
- Structured profile entries, medication dates, atomic version conflicts and
  proposed demographic fields/enums; unchanged Foundation enum registry.
- Private bounded multipart upload/download; inclusive 10,000,000-byte file cap;
  owner-scoped idempotency, immutable file bytes, soft delete and safe replay.
- New candidate errors: IDEMPOTENCY_CONFLICT, UPLOAD_IN_PROGRESS,
  RESOURCE_DELETED, REQUEST_TOO_LARGE, FILE_TRANSFER_LIMITED. Existing auth and
  health envelopes retained; lists and binary content use the declared formats.
- Additive DB-P2-001 migration preserves legacy arrays and tracks upload intent;
  no new dependency, physical purge or retention duration. Android review and
  joint acceptance remain pending. See the Phase 2 handoff and verification report.

## Backend Phase 3 approved addition — 2026-11-30

- CCR-004/DB-P3-001: user confirmed approval by both Backend and Android.
- Ten authenticated UC-05/UC-06 operations: manual body dimensions/server BMI,
  vital readings, nullable history, source/metric and half-open UTC filters.
- Integer versions and immutable original-input digests make concurrent edits
  and create retries explicit; soft delete is restricted to owned USER_INPUT.
- Strict canonical units/numeric precision and non-future UTC; technical limits
  do not produce clinical warning labels. OQ-007 remains open.
- Additive measurement metadata migration; no dependency or shared enum change.
  Generated OpenAPI, synthetic fixtures and handoff are supplied together.
- Local Backend verification passes; Android/device, hosted CI and runtime joint
  acceptance remain NOT VERIFIED. Phase 1/2 approval status is not changed.

## Backend Phase 4 approved addition — 2026-11-30

- CCR-005/DB-P4-001 approved by Backend and Android, as explicitly confirmed by
  the user. Thirteen owner-scoped reminder/outcome/water operations implemented.
- Type-specific recurrence, canonical IANA zones, skip gaps/first fold policy,
  minimal effective schedule revisions and explicit immutable terminal reports.
- New appointments allow server-now and lead=0; identical committed replay works
  after due time. No delivery/permission dependency or hospital booking.
- Explicit integer-ml intake logs, safe exact local-day totals, optional current
  selected target, versions/retries and soft deletion. No inferred intake or
  automatic missed/adherence classification. New error WATER_INTAKE_INVALID.
- Additive metadata/revision migration preserves old JSON/statuses/children/time;
  title capacity widened to approved 150. No new dependency/shared enum change.
- OpenAPI/fixtures/handoff and 245 passing local tests supplied together.
  Android/device, hosted CI and joint runtime acceptance remain NOT VERIFIED.

## Backend Phase 5 approved addition — 2026-11-30

- CCR-006/DB-P5-001 approved by Backend and Android, explicitly confirmed by user.
- Twelve authenticated food/mood journal operations; explicit G/ML/SERVING,
  existing four MealType/five MoodType values, two-decimal total kcal and strict
  nonfuture captured UTC event times. No food provider or calorie inference.
- Date/zone history, exact daily meal/energy totals and up to 31 days of private
  descriptive mood counts/latest state. Empty days do not imply NORMAL.
- Owner-scoped UUID retries, immutable original digests, CAS and soft deletion;
  captured offline mood times remain immutable. Notes never enter aggregates.
- New errors NUTRITION_ENTRY_INVALID and MOOD_ENTRY_INVALID. Additive eight-column
  migration preserves legacy values/timestamps; no dependency change.
- OpenAPI, synthetic fixtures, handoff and 286 passing local tests delivered.
  Android/device, hosted CI and runtime joint acceptance remain NOT VERIFIED.

## CCR-007 optional registration verification — approved 2026-12-02

- Backend and Android approval confirmed by the user. BREAKING registration
  response: `{ data: { verificationRequired, challenge } }` in both modes.
- Optional mode creates ACTIVE accounts without OTP or verification timestamps;
  password login is immediately available. Default policy remains required;
  local/example configuration selects optional. Switching back affects new users.
- Three authenticated contact-verification operations enforce ownership, OTP
  limits, a fresh-request quiet period and transactionally recorded proof.
  New error: AUTH_CONTACT_ALREADY_VERIFIED. Public OTP routes stay pending-only.
- Active unverified recovery sends no code and returns generic acknowledgements;
  reset rechecks eligibility. Pending and verified recovery retain existing rules.
- Android supports both registration responses and voluntary Account verification.
  OpenAPI, shared fixtures, mocks and tests accompany the change. No schema or
  dependency change. See the CCR-007 handoff for actual verification results;
  real email/SMS delivery remains OQ-002 and is NOT VERIFIED.


## 2026-12-07 ? CCR-012 Backend candidate: personal configured smart alerts

User instructed Backend implementation after CCR-012 / DB-P10-001 / ADR-013
(D-040); Android review/joint acceptance remains pending. Adds eight private APIs,
six manual-vital personal thresholds, INFO evidence, validity independent of read
status, durable source evaluation and 24h freshness/cooldown. Mutation replay
re-reads current state; source deletion masks evidence. New errors:
SMART_ALERT_RULE_EXISTS and SMART_ALERT_POLICY_CHANGED (409). Existing paths,
schemas and shared enums are unchanged. No medical defaults, external AI,
notification provider or Android implementation added. Local migration applied;
598 tests PASS. [Handoff](../development/backend-phase-10-handoff.md).
