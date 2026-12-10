# Android–Backend integration contract

Status: **Foundation v0.1 released — 2026-11-20**, shared ownership.

Backend Phase 1 candidate (2026-11-25): the ten Auth/Users paths below now have
an executable Backend implementation. DTOs, new errors and session semantics are
documented in [CCR-002](../governance/contract-changes/CCR-002-auth-session.md)
and generated OpenAPI. The user explicitly authorized Backend implementation;
Android review and joint integration acceptance remain pending. This notice
does not record a new jointly approved contract release.

Backend Phase 2 candidate (2026-11-30): the user explicitly instructed Backend
implementation after the proposal/gate report. Eight Health Profile / Medical
Records operations are described in [CCR-003](../governance/contract-changes/CCR-003-health-profile-medical-records.md)
and generated OpenAPI. Backend schema/security choices are recorded in
[DB-P2-001](../database/proposals/DB-P2-001-health-profile-medical-records.md).
Android review and joint acceptance are pending; the Foundation release above
is unchanged. See the [Phase 2 handoff](../development/backend-phase-2-handoff.md)
and synthetic fixtures at `backend/test/fixtures/phase2-contract.json`.

Backend Phase 3 approved addition (2026-11-30): the user confirmed both owners
approved [CCR-004](../governance/contract-changes/CCR-004-body-metrics-vital-signs.md)
and [DB-P3-001](../database/proposals/DB-P3-001-measurement-version-idempotency.md).
Ten body-metrics/vital-signs operations are implemented with canonical units,
server BMI, strict UTC, nullable/provenance-aware history, versions, retry keys
and manual-only soft deletion. Wire details are in CCR-004 and generated
OpenAPI; [handoff](../development/backend-phase-3-handoff.md) and synthetic
fixtures at `backend/test/fixtures/phase3-contract.json` support Android work.
Proposal approval is complete; Android/device and joint runtime acceptance
are NOT VERIFIED. Earlier Phase 1/2 review status and Foundation release remain
as recorded above.

Backend Phase 4 approved addition (2026-11-30): the user confirmed both owners
approved [CCR-005](../governance/contract-changes/CCR-005-reminders-water-intake.md)
and [DB-P4-001](../database/proposals/DB-P4-001-reminder-revisions-water-intake.md).
Thirteen reminder/outcome/water operations are implemented. The approved addition
defines typed IANA schedules and DST gap/fold rules, private effective revisions
for delayed reports, explicit water logging/totals, versions/retries and soft
deletion. It accepts appointment lead=0 under UC-10 BR3, resolving the surfaced
exception wording conflict. Shared enum values/auth remain unchanged; the one new
error is WATER_INTAKE_INVALID. Generated OpenAPI, [handoff](../development/backend-phase-4-handoff.md)
and `backend/test/fixtures/phase4-contract.json` accompany the contract. Android
notification/device and joint runtime acceptance remain NOT VERIFIED; earlier
phase approval status and Foundation release are unchanged.

Backend Phase 5 approved addition (2026-11-30): the user confirmed both owners
approved [CCR-006](../governance/contract-changes/CCR-006-nutrition-mood.md) and
[DB-P5-001](../database/proposals/DB-P5-001-nutrition-mood-metadata.md). Twelve
food/mood journal operations provide manual explicit-unit food entries, total
kcal and meal/day summaries, private timestamped mood entries and descriptive
daily counts. Writes use versions, immutable retry digests and soft deletion;
local dates require explicit IANA zones. New errors: NUTRITION_ENTRY_INVALID,
MOOD_ENTRY_INVALID. MealType wire values: BREAKFAST | LUNCH | DINNER | SNACK;
MoodType is unchanged. No provider, automatic energy conversion or diagnosis.
Generated OpenAPI, [handoff](../development/backend-phase-5-handoff.md) and
`backend/test/fixtures/phase5-contract.json` accompany this addition. Android
runtime/device and hosted CI remain NOT VERIFIED; earlier review statuses remain.

CCR-007 approved change (2026-12-02): the user confirmed Backend and Android
approval of [optional registration verification](../governance/contract-changes/CCR-007-optional-registration-verification.md).
This explicitly supersedes mandatory pre-activation OTP for new registrations
when `REGISTRATION_VERIFICATION_MODE=optional`. Both modes now return HTTP 201
`{ data: { verificationRequired, challenge } }`; required mode contains a Challenge,
optional mode contains null and permits immediate password login. No session is
issued by registration and skipped verification never populates verification dates.

Three authenticated operations, `POST /auth/contact-verification/request`,
`POST /auth/contact-verification/resend` and `POST /auth/contact-verification/confirm`,
allow active users to prove their original contact voluntarily from Account.
They use existing Challenge/Verification shapes, enforce session ownership and
OTP limits, and add `409 AUTH_CONTACT_ALREADY_VERIFIED`. Active unverified users
cannot perform contact-based password recovery; generic acknowledgements retain
enumeration protection. Pending-account recovery is unchanged. The required
registration OTP paths remain pending-only. Existing active accounts remain
usable if the policy switches back to required; no data migration occurs.

This registration response is BREAKING for the previous Android decoder and
requires coordinated client/server rollout. The updated Android supports both
results and Account verification. This approval is specific to CCR-007, not a
retroactive joint acceptance of every prior phase. See
[implementation and verification notes](../development/optional-registration-verification.md).

## Transport and root

- HTTPS is mandatory outside local development.
- All application endpoints are rooted at `/api/v1/`.
- JSON uses UTF-8.
- Authenticated endpoints derive ownership from the authenticated principal, never a client-supplied owner ID.

## Success envelopes

Single resource:

```json
{
  "data": {}
}
```

Paginated list:

```json
{
  "data": [],
  "meta": {
    "page": 1,
    "pageSize": 20,
    "total": 0
  }
}
```

## Error envelope

```json
{
  "error": {
    "code": "ERROR_CODE",
    "message": "Human-readable message",
    "details": null,
    "traceId": "request-correlation-id"
  }
}
```

Android branches on HTTP status and `error.code`; it does not parse messages for business logic.

## HTTP semantics

Use 200, 201, and 204 for successful operations; 400 invalid request, 401 unauthenticated, 403 unauthorized, 404 not found, 409 conflict, 413 payload too large, 422 business validation, 429 rate limit, 500 unexpected server error, and 503 unavailable dependency.

## Phase 6 approved addition — 2026-12-05

The user confirmed both owners' approval of
[CCR-008](../governance/contract-changes/CCR-008-health-connect-sync.md),
[DB-P6-001](../database/proposals/DB-P6-001-health-connect-sync.md) and
[ADR-009](../architecture/decisions/ADR-009-health-connect-import-store.md),
including migration creation/application locally. Nine private operations implement
consent, one active connection, ordered batches/receipts, source updates/deletes,
bounded reconciliation and read-only imported records. Protocol types:
STEPS | HEART_RATE | SLEEP | EXERCISE | WEIGHT | HEIGHT. DataSource is unchanged.
Only these new source-time fields accept UTC fractions up to nine digits and
return nine digits; existing endpoint precision remains unchanged. New error:
HEALTH_SYNC_RATE_LIMITED. Synthetic fixtures: `backend/test/fixtures/phase6-contract.json`.
Android implementation/device and joint acceptance remain NOT VERIFIED.

## Activity & Goals approved addition — 2026-12-05

Both owners' approval of [CCR-009](../governance/contract-changes/CCR-009-activity-goals.md),
[DB-ACT-001](../database/proposals/DB-ACT-001-activity-goals.md) and
[ADR-010](../architecture/decisions/ADR-010-activity-goal-progress.md) was confirmed
by the user, including additive migration creation/application locally after tests.
Eighteen private operations cover completed manual workouts, source-aware history/
summary/source choices, versioned day/week goals/progress and labeled mock suggestions.
New ActivityGoalType value WORKOUT_SESSIONS joins existing STEPS, ACTIVE_MINUTES,
CALORIES_BURNED and DISTANCE. Goal period DAILY/WEEKLY, status ACTIVE/PAUSED/ENDED,
and units STEPS/MINUTES/SESSIONS/METERS/KCAL follow CCR-009's type/unit mapping.

Progress selects one source only; it does not sum manual + Health Connect/apps/
connections. Missing/partial/ambiguous data yields null numerical progress. Source
history stays at its owning resource, with no physical import projection. Manual
time inputs stay 0–3 UTC fractional digits; federated/source queries preserve up
to nine. Suggestions are explicitly MOCK with user-selected duration/intensity;
ACCEPTED means saved interest and never creates a completed workout. No AI provider,
clinical rules/catalog, sensor permission or dependency addition. Android/device
and joint acceptance remain separate from Backend verification.

## Phase 8 approved addition — 2026-12-05

The user confirmed Backend/Android approval of CCR-010 / DB-P8-001 / ADR-011 /
DR-002, including dependencies/fonts, local PDF activation and additive local
migration after tests. [CCR-010](../governance/contract-changes/CCR-010-analytics-reports.md)
defines eight private dashboard/analytics/report operations. Aggregates retain
source, units, explicit IANA dates and missing/conflict states. Reports capture
selected aggregates under an authorized account scope, render locally outside
transactions and publish only through session/lease fencing to private storage.

PDFKit 0.21.0/types 0.17.7 and Noto Sans 2.015 are approved in DR-002. Mock stays
the default provider but cannot publish a READY report. AI summary/medical file
embedding/comparison are unavailable. ReportStatus and existing APIs are unchanged.
Android/device and joint acceptance remain separate from Backend verification.

## Foundation error codes

```text
AUTH_INVALID_CREDENTIALS
AUTH_TOKEN_EXPIRED
AUTH_REFRESH_INVALID
AUTH_ACCOUNT_LOCKED
VALIDATION_FAILED
FORBIDDEN_RESOURCE
RESOURCE_NOT_FOUND
FILE_TYPE_UNSUPPORTED
FILE_TOO_LARGE
FILE_STORAGE_UNAVAILABLE
HEALTH_METRIC_INVALID
HEALTH_SYNC_DUPLICATE
HEALTH_SYNC_REJECTED
HEALTH_CONNECT_CONSENT_REQUIRED
HEALTH_SYNC_RATE_LIMITED
HEALTH_DATA_SOURCE_UNAVAILABLE
ACTIVITY_ENTRY_INVALID
ACTIVITY_GOAL_CONFLICT
ACTIVITY_SOURCE_UNAVAILABLE
ACTIVITY_NO_RECOMMENDATION
ACTIVITY_QUERY_LIMIT_EXCEEDED
ANALYTICS_RANGE_INVALID
ANALYTICS_SOURCE_UNAVAILABLE
ANALYTICS_QUERY_LIMIT_EXCEEDED
REPORT_NO_DATA
REPORT_SOURCE_UNAVAILABLE
REPORT_TOO_LARGE
REPORT_AUTHORIZATION_EXPIRED
REPORT_PDF_PROVIDER_UNAVAILABLE
REPORT_CONTENT_UNAVAILABLE
REPORT_RATE_LIMITED
REPORT_QUEUE_FULL
REPORT_AI_SUMMARY_UNAVAILABLE
RESOURCE_VERSION_CONFLICT
AI_CONSENT_REQUIRED
AI_PROVIDER_UNAVAILABLE
AI_FEATURE_UNAVAILABLE
AI_CONSENT_CHANGED
AI_CONTEXT_CHANGED
AI_REQUEST_IN_PROGRESS
AI_EPHEMERAL_RESULT_UNAVAILABLE
AI_TURN_FAILED
AI_NO_CONTEXT_DATA
AI_CONTEXT_UNAVAILABLE
AI_CONTEXT_TOO_LARGE
AI_OUTPUT_REJECTED
AI_RATE_LIMITED
AI_BUDGET_EXCEEDED
AI_CAPACITY_UNAVAILABLE
AI_HISTORY_UNAVAILABLE
AI_PROVIDER_TIMEOUT
REMINDER_INVALID_SCHEDULE
REPORT_NOT_READY
REPORT_GENERATION_FAILED
VERSION_CONFLICT
DATABASE_UNAVAILABLE
INTERNAL_SERVER_ERROR
```

Unknown server errors map to an internal code without exposing sensitive details.

## Time and dates

- Instants are ISO 8601 UTC, for example `2026-11-17T03:30:00Z`.
- Calendar dates use `YYYY-MM-DD`.
- Backend stores instants in UTC; Android converts to the device/user timezone for display.
- Reminder schedules that depend on wall-clock behavior must carry an IANA timezone identifier when contracted.

## Units

Units are explicit per DTO. Semantic fields are preferred where unambiguous (`heartRateBpm`, `weightKg`); reusable quantity structures may use `{ value, unit }`. A DTO may not switch representation after approval without a contract change.

Canonical storage units include cm, kg, kg/m², bpm, mmHg, °C, breaths/minute, percent, steps, minutes, millilitres, and kcal. Fahrenheit input converts to Celsius before server persistence when supported.

## Foundation shared enums

These wire values are canonical. Persistence and Android models use the same names, and Android maps any future unknown value to `UNKNOWN` without crashing. The enums reserve terminology for later business endpoint contracts; they do not make those endpoints executable in Foundation.

```text
DataSource: USER_INPUT | HEALTH_CONNECT | IMPORTED | SYSTEM_GENERATED
MoodType: HAPPY | NORMAL | SAD | STRESSED | ANXIOUS
AlertSeverity: INFO | WARNING | CRITICAL
ReportStatus: REQUESTED | GENERATING | READY | FAILED
ConsentType: AI_HEALTH_CONTEXT | AI_MEDICAL_DOCUMENT | AI_REPORT_SUMMARY
ConsentStatus: GRANTED | REVOKED
```

`MANUAL` from the business analysis maps to `USER_INPUT`. `CRITICAL` is an informational severity label only; it does not claim diagnosis, medical-grade triage, emergency monitoring, or emergency dispatch.

## Authentication foundation

- Access token: Bearer JWT, 15-minute lifetime.
- Refresh token: 30-day lifetime, rotated on refresh, stored only as a hash on Backend.
- Android uses a secure token-storage abstraction and never logs tokens.
- Register and login support either normalized email or Vietnamese phone-number policy from Business Analysis v0.2.
- Passwords are 8–30 characters with upper, lower, digit, and special-character requirements; Backend hashes with Argon2id.
- When registration verification is required, OTP is six digits, valid for five minutes, at most five failed entries; resend after 60 seconds, at most three resends per registration request, invalidating the previous OTP. Optional registration skips OTP and allows password login with null verification dates. Deferred authenticated verification uses the same OTP limits plus CCR-007's 15-minute quiet period before a fresh request.
- Five failed login attempts within 15 minutes temporarily restrict login for 15 minutes.

Auth/Users paths (Phase 1 candidate plus approved CCR-007 additions):

```text
POST /api/v1/auth/register
POST /api/v1/auth/verify-otp
POST /api/v1/auth/resend-otp
POST /api/v1/auth/contact-verification/request
POST /api/v1/auth/contact-verification/resend
POST /api/v1/auth/contact-verification/confirm
POST /api/v1/auth/login
POST /api/v1/auth/refresh
POST /api/v1/auth/logout
POST /api/v1/auth/forgot-password
POST /api/v1/auth/reset-password
GET   /api/v1/users/me
PATCH /api/v1/users/me
```

## Foundation health endpoint

`GET /api/v1/health` returns 200 only when the database check succeeds:

```json
{
  "data": {
    "status": "ok",
    "database": "connected",
    "version": "foundation-v0.1"
  }
}
```

Database unavailability returns HTTP 503 using the error envelope.

## Health Connect boundary

Android owns availability, permissions, reads, mapping, local cache, retry and
device integration. Backend owns authorization, validation, deduplication,
idempotency and persistence. CCR-008 authorizes foreground user-triggered sync;
background/WorkManager reads and extended-history permissions are outside Phase 6.

The approved [CCR-008 protocol](../governance/contract-changes/CCR-008-health-connect-sync.md)
defines all nine operations, typed payloads, consent/version fencing, immutable
receipts, source tombstones and safe snapshot finalization. Each stream is
connection/type scoped. Raw overlapping sources remain separate; Phase 6 does
not project imports into manual metrics or sum them as dashboard totals.
Disconnect retains imported history and stops future uploads. Source provenance
is client reported, not verified device evidence. Health Connect grants and
Backend upload consent are separate. Android advances local encrypted
checkpoints only after ACK and never equates a batch receipt with a complete read.

## Reminder boundary

Backend persists configuration and validates business rules. Android schedules local notifications and handles device permissions. Saving a reminder may succeed while local notification permission is unavailable; Android exposes that state.

## Medical files

Allowed formats are PDF, JPG, JPEG, and PNG, maximum 10 MB per file. Objects are private. Android never receives MinIO/S3 credentials. Database records contain metadata, ownership, and object keys only. Download is authorized API access or a later-approved short-lived signed URL.

## AI consent and data access

Android never calls the external AI provider. Backend verifies `AI_HEALTH_CONTEXT` consent, obtains data through authorized domain services, minimizes and sanitizes context, and invokes `AIProvider`. No health context is sent when the user asks in general-information mode.

AI content is labeled as AI-generated, does not diagnose, prescribe, alter medication, or update source health data. Medical documents are excluded unless explicitly selected.

## Analytics and reports

Backend aggregates; Android renders. Missing data remains missing rather than becoming zero or generated sample data. Backend creates PDFs with source, unit, time range, creation time, and a separate label for optional AI summaries.

### CCR-014 — last confirmed display summaries (approved 2026-12-08)

Analytics series optionally include nullable `lastKnownSummary`, using the existing
AnalyticsBucket schema. It preserves selected `from`/`to`, caps `observedTo` at
the stream's verified endpoint and contains numeric values only when that capped
window is AVAILABLE under existing ownership, source, coverage and conflict rules.
It is not a complete total through the present. Current `summary` and `state`
retain their existing semantics, including null numbers for PARTIAL.

Android may display this confirmed summary with “Lần cập nhật gần nhất: …” using
its observedTo, and retain it during refresh only within the same account/source/
date/timezone selection. Reports, AI facts, goals and alerts do not use it as a
fallback. Revoked/disconnected/open/incomplete sources and invalid/conflicted or
empty capped results produce no fallback number. No client-side summation or
source substitution is permitted. See [CCR-014](../governance/contract-changes/CCR-014-last-known-health-summary.md).

## Compatibility

Android must safely handle unknown enum values. Removing/renaming fields, changing types/semantics, changing auth, errors, time, or units is breaking. Adding an optional field is non-breaking only after Android compatibility is confirmed.

Foundation v0.1 is the initial released contract baseline. Later changes follow the contract-change process and changelog in `docs/governance/`.

## Phase 9 AI Assistant — CCR-011 approved 2026-12-05

Both owners approved CCR-011 / DB-P9-001 / ADR-012 / DR-003 (D-038). The
[complete wire contract](../governance/contract-changes/CCR-011-ai-assistant.md)
and generated OpenAPI define eleven private operations:

| Method | Path | Success |
|---|---|---|
| GET | /ai/options | 200 |
| GET | /ai/consents | 200 |
| PUT | /ai/consents/{type} | 200 |
| POST | /ai/context/preview | 200 |
| POST | /ai/conversations | 201 |
| GET | /ai/conversations | 200 |
| GET | /ai/conversations/{id} | 200 |
| GET | /ai/conversations/{id}/messages | 200 |
| DELETE | /ai/conversations/{id} | 204 |
| POST | /ai/turns | 200 |
| GET | /ai/turns/{id} | 200 |

GENERAL performs zero health reads. HEALTH_CONTEXT/PERSONAL_SUMMARY require
current explicit AI_HEALTH_CONTEXT consent, selected Analytics-compatible sources,
31-day/5-goal bounds, and a fresh signed preview. New requests acknowledge current
provider policy. User text itself may contain personal information in any mode.
No medical-document processing or report AI summary is enabled by this change.

Temporary is the default UI choice; Backend persists metadata/HMAC only. Saved
history requires a separate explicit opt-in, immutable mode/policy, application
AES-256-GCM encryption, and owner-scoped read/soft deletion. Existing legacy rows
remain labeled incomplete, readable/soft-deletable, never silently re-consented.
Live session/consent fences run before reads, egress and publication. Provider I/O
is outside DB transactions; late unauthorized output is discarded.

Mutations require UUID Idempotency-Key except preview. Conversation versions and
consent revisions use CAS. Same-key retries never repeat an external call; saved
success replays the stored answer, temporary success gives 409
AI_EPHEMERAL_RESULT_UNAVAILABLE. Pending replay gives 409 AI_REQUEST_IN_PROGRESS
and Retry-After: 1. Explicit failed-turn retries use a new key and retryOfTurnId,
at most three attempts. Android must never automatically retry a paid turn.

429 rate/budget/capacity errors contain Retry-After. Requests are bounded to
6/account/minute, 30/day UTC, one active/account and two/project. Real dispatch
reserves USD 0.25 against USD 1/day and USD 10/month. Dispatched reservations
remain held even when usage is available, until billing reconciliation is
verified: currently at most four real attempts/day and forty/month. This is a
conservative app limit, not an account invoice guarantee. Known pre-dispatch
failures release spend; replays consume only request quota. No automatic paid
retry or fallback to mock. See DR-003 for provider privacy/retention disclosures.

All AI paths/errors are no-store and route suffix/query are redacted in logs.
New errors: 409 AI_CONSENT_CHANGED/AI_CONTEXT_CHANGED/AI_REQUEST_IN_PROGRESS/
AI_EPHEMERAL_RESULT_UNAVAILABLE/AI_TURN_FAILED; 422 AI_FEATURE_UNAVAILABLE/
AI_NO_CONTEXT_DATA/AI_CONTEXT_UNAVAILABLE/AI_CONTEXT_TOO_LARGE/AI_OUTPUT_REJECTED;
429 AI_RATE_LIMITED/AI_BUDGET_EXCEEDED/AI_CAPACITY_UNAVAILABLE; 503
AI_HISTORY_UNAVAILABLE/AI_PROVIDER_UNAVAILABLE; 504 AI_PROVIDER_TIMEOUT. Existing
AI_CONSENT_REQUIRED is 403; existing auth, database, owner-404, CAS and idempotency
errors retain their meaning. Persisted safe failure metadata can additionally
report AI_AUTHORIZATION_EXPIRED or AI_TURN_CANCELLED.


## Phase 10 ? configured personal smart alerts (Backend candidate)

2026-12-07: Backend implemented under the user's explicit D-040 instruction,
CCR-012 / DB-P10-001 / ADR-013. Android review and joint acceptance remain pending;
this does not redefine the previous joint release. See [CCR-012](../governance/contract-changes/CCR-012-smart-alerts.md)
and [handoff](../development/backend-phase-10-handoff.md).

Eight authenticated operations: GET /smart-alerts/options; POST/GET
/smart-alert-rules; PATCH/DELETE /smart-alert-rules/{id}; GET /smart-alerts;
GET/PATCH /smart-alerts/{id}. All use existing owner-scoped JWT, envelopes,
strict query/input parsing, UTC instants and no-store. Existing APIs/enums unchanged.

Rules configure one of six manual vital fields with nullable lower/upper bounds
(at least one), canonical CCR-004 units/precision and personal-threshold-info-v1
policy. Created disabled; enabling requires current policy. No medical defaults,
clinical labels or Health Connect inference. New alerts emit severity INFO,
referenceOnly=true and immutable evidence; source deletion masks evidence=null.

All writes require UUID Idempotency-Key; mutation receipts replay the current
resource to preserve deletion/status semantics. expectedVersion is required for
PATCH/DELETE. New errors: 409 SMART_ALERT_RULE_EXISTS and 409
SMART_ALERT_POLICY_CHANGED. Existing VALIDATION_FAILED, RESOURCE_NOT_FOUND,
VERSION_CONFLICT, IDEMPOTENCY_CONFLICT and DATABASE_UNAVAILABLE retain semantics.

SmartAlertStatus remains ACTIVE | ACKNOWLEDGED | DISMISSED. New validity field
VALID | INVALIDATED is independent from read/hidden status. Invalidation reasons:
SOURCE_CHANGED | SOURCE_DELETED | RULE_CHANGED | RULE_DISABLED | RULE_DELETED |
DATA_EXPIRED. No reopen, medical resolution or safety conclusion is inferred.

Freshness/cooldown 24h, server UTC; no backfill before current evaluation criteria
became effective. Durable account-serialized evaluation follows source writes;
no alert is promised synchronously in the existing vital-sign response. Notification
preference does not disable evaluation/history; disabling clears eligibility,
re-enabling does not replay old notifications. Android owns local notification
permissions/dedup/delivery; no server push provider added. OQ-007 medical rules
remain deferred. Synthetic examples: backend/test/fixtures/phase10-contract.json.

## CCR-013 — System-wide health-data integration (approved 2026-12-08)

The user confirmed the named joint Backend/Android package CCR-013 / ADR-014 /
DB-INT-001. See [CCR-013](../governance/contract-changes/CCR-013-system-wide-health-data.md)
for the normative request/response, source, date, unit, alert and compatibility
rules. This is an additive integration; all previously released routes, enums,
DTOs, consent gates and manual behavior retain their meanings.

Five authenticated reads: GET `/health-data/options`, `/health-data/body-metrics`,
`/health-data/vital-signs`, `/health-data/activity`, `/health-data/sleep`.
Lists require UTC `from`/`to` for `[from,to)` (at most 366 days), support explicit
source binding and category metrics, and return paginated typed source-labeled
rows. HC time precision is nine digits and values such as 65.125 kg are retained.
The nine kinds are BODY_METRIC, VITAL_SIGN, WORKOUT, HC_WEIGHT, HC_HEIGHT,
HC_HEART_RATE, HC_STEPS, HC_SLEEP, HC_EXERCISE. Imported rows are read-only and
link to the existing owned Health Sync detail; there are no manual projection copies.
Unfiltered history is a labeled union, not an aggregate. Bounded scans fail with
ANALYTICS_QUERY_LIMIT_EXCEEDED rather than returning truncated totals.

Eight source-aware alert operations are under `/health-data`: GET
`smart-alerts/options`, POST/GET `smart-alert-rules`, PATCH/DELETE
`smart-alert-rules/{id}`, GET `smart-alerts`, GET/PATCH `smart-alerts/{id}`.
They retain UUID Idempotency-Key, CAS/expectedVersion, principal ownership,
no-store envelopes and uniform owner-404 behavior. Create requires `source`:
USER_INPUT, or HEALTH_CONNECT with connectionId/sourceApp. There are at most
six manual plus six HC rules, with immutable metric/binding. HC supports only
heartRateBpm and policy `personal-threshold-info-hc-v2`; new rules start disabled.
INFO/referenceOnly, personal thresholds, 24h freshness/cooldown and no backfill
apply. HC evidence has exact sample measuredAt, owned import ID/version,
connectionId/sourceApp and opaque sampleKey; v2-only SOURCE_UNAVAILABLE suppresses
notifications after connection/scope loss. Durable snapshot scans and sample
cursors recover work across restarts without replaying notifications.

Only these new paths can return 422 HEALTH_DATA_SOURCE_UNAVAILABLE for an owned
unsupported binding. Foreign/missing IDs remain 404 RESOURCE_NOT_FOUND. Old
alert routes remain manual-only and exclude HC v2 evidence and invalidation enums.

Android stores account-scoped source/date preferences with the existing DataStore.
Today, measured profile cards, history, goal viewing/defaults, Analytics, new
Reports and AI preview share the explicit selection. Existing goal source/start/
timezone, declared profile values and generated PDFs are immutable through this
selection. AI expansion requires in-app allowedSections consent and a new preview;
31-day/five-goal AI limits, GENERAL health isolation and includeAiSummary=false
remain. Source/date changes invalidate previews and pending context signatures.
There is no new permission, dependency, clinical threshold or provider budget.

Typed examples/mocks: `backend/test/fixtures/health-data-contract.json` and the
six-type 36-record dataset in `docs/development/fixtures/health-connect-demo-2026-12-08.json`.
Verification and phone acceptance are tracked in the implementation handoff.

### CCR-015 — manual current body measurements (approved 2026-12-08)

Profile, Overview and Analytics current height/weight/BMI now use one shared,
latest USER_INPUT body record, obtained through the existing body list with an
explicit manual filter and no analysis-date filter. Preserve record pairing,
server BMI, nullable fields and its measuredAt timestamp. A missing manual record
stays empty with an entry action; never substitute or copy imported data.

The approved Android BODY_METRICS default is visibly fixed to USER_INPUT. Only
that saved source preference changes; other source/date preferences remain.
Body Analytics, new reports and consented AI previews use this explicit selection.
Period averages and daily history retain Backend semantics and separate labels;
they are not the current body record. Selection changes invalidate previews under
existing revision/consent rules. Generated reports and existing goal bindings are
not rewritten. Imported body data remain readable in labeled all-source history;
Health Connect permission/sync APIs and supported Backend source policies remain
compatible for older clients. No schema, path, DTO, unit, time or database change.
See [CCR-015](../governance/contract-changes/CCR-015-manual-body-measurements.md)
and `backend/test/fixtures/manual-body-client.json`.

### CCR-016 AI explanations briefings and meal photos

Approved by the project owner for Backend and Android on 2026-12-08. Existing
envelopes, authentication, consent types, modes, limits and food-entry writes
remain compatible. New requests are optional extensions; no schema migration.

`POST /ai/context/preview` and health-mode `POST /ai/turns` accept optional
`insight: {kind:"EXPLAIN"|"BRIEFING",section?:Section,metric?:string,
includeCurrentBody?:boolean}`.
EXPLAIN metric requires section; the section must be selected and metric must
exist in that section. BRIEFING does not accept section/metric filters. GENERAL
does not accept insight. Insight body selections require USER_INPUT. Preview
returns the validated insight and signs it into previewToken; send must repeat
it exactly. `includeCurrentBody` defaults false. A separate unchecked UI choice
explicitly permits the latest manual body snapshot even outside the selected
dates; BODY_METRICS must still be selected and covered by health consent. The
existing preview digest binds that choice and the included manual measurements.

For insight requests only, `facts` adds:

* `insight`: the validated selection.
* `currentBody`: latest USER_INPUT `{heightCm,weightKg,bmi,measuredAt,sourceType,
  version}`, or null. Read only if BODY_METRICS is selected/consented and
  includeCurrentBody is explicitly true; independent of period means, no imported
  fallback, nullable fields retained. A valid opted-in snapshot can provide
  context even if the selected period has no observations; without the opt-in,
  that empty period retains AI_NO_CONTEXT_DATA.
* `comparison`: `{state,reason,items,startDate?,endDate?,currentStartDate?,
  currentEndDate?,days?}`. Items contain section/metric/unit/current/previous/delta
  calculated by Backend. Previous/current values require AVAILABLE section-series
  summaries. A rolling week compares its completed subset with an equal preceding
  period, explicitly carrying both date ranges; today-only has no completed
  subset and is unavailable. Missing/partial data never becomes zero or a stale
  current value. Context changes invalidate the existing preview token.

Answers retain existing AI provenance/disclaimer. Unsupported numeric tokens
are rejected against the allowed facts, including localized decimal/date forms;
this is an additional output check, not proof of clinical meaning or association
of each number. UI retains the selected facts and sources for inspection.

`GET /ai/options` adds capabilities `insights:true,mealPhotos:true` and
`mealPhotos:{policyVersion:"meal-photo-v1",description,maxImageBytes:65536,
maxImageDimension:512}`. Existing maxProviderBytes applies to text; image calls
have an internal 96 KiB provider body cap within the unchanged 100 KiB API parser
cap. Images use existing real-call reservations/quotas/project caps, no automatic
POST retry, vendor fallback or budget increase.

GENERAL temporary `POST /ai/turns` may include
`mealPhoto:{imageBase64,policyVersion:"meal-photo-v1",accepted:true}`. Only canonical
base64 of a single-scan JPEG <=64 KiB, dimensions <=512, no EXIF/ICC/comment
metadata is accepted. No URL/file ID is accepted. Android redraws to sRGB JPEG
and strips encoder metadata before sending. Reject history, health context,
preview and insight on photo turns. Image acceptance is separate per-request
consent, disclosing OpenAI processing/retention and optional USDA food-name
lookup; existing health/document consent is not reused. Images are memory-only,
never in storage, chat or logs. Request HMAC includes image/acceptance; durable
turn metadata and conservative spend reservations retain existing behavior.

Photo `turn.answer` is a validated JSON string:
`{items:[{name,searchTerm,grams:number|null}],note}`. Up to six items, name <=150,
searchTerm <=100, gram estimate 1..5000 with <=2 decimal places, note <=800. The
model cannot supply kcal or source writes; unknown fields and unsafe output
are rejected. Empty items is a valid no-food/mock result with a clear note.
The UI reviews names and portions and explicitly confirms all food writes.
Lost temporary results remain unrecoverable under the existing replay contract;
the same key never dispatches twice. A new paid attempt is explicit.

`POST /ai/food-reference/search` accepts
`{query:string<=100,policyVersion:"meal-photo-v1",accepted:true}` and returns
`{foods:[{id,description,kcalPer100g,source}],source,basis:"100 g",estimated:true}`.
Private, authenticated, no query parameters, no-store; six requests/account/minute
per process and bounded upstream response/deadline. Upstream searches use only
the chosen generic food term, not health context or image. Nutrition facts are
from USDA FoodData Central, not the LLM. Missing results return an empty list;
upstream failure is `503 FOOD_REFERENCE_UNAVAILABLE`. Server-only optional
`NUTRITION_FDC_API_KEY`; empty uses USDA's rate-limited DEMO_KEY.

Users select a food reference and confirm grams; kcal is calculated with decimal
half-up rounding to two places. Manual kcal remains available and visibly manual.
Photo-assisted confirmed USDA entries show the exact saved name with the suffix
“Ước tính USDA” before confirmation. This preserves the existing journal schema
and makes estimation visible in old clients too; it is not new imported data.
Multiple dishes use stable per-item UUID keys and the existing durable Android
food-create queue. Already saved/pending rows lock; partial failures are visible.
Cancellation before confirmation creates no food entries. Existing records are
not rewritten or deleted.

Fixtures: `backend/test/fixtures/ai-insights-meals.json`. Scope and acceptance:
[CCR-016](../governance/contract-changes/CCR-016-ai-insights-meal-photos.md).
