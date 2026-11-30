# [CONTRACT] CCR-005 — Reminders, outcomes and water intake

Status: **APPROVED for implementation — 2026-11-30**.

The user explicitly confirmed: "Cả Backend và Android đã duyệt CCR-005/DB-P4-001"
in response to the concrete Phase 4 review request. This authorizes implementation
and the approved additive local migration, including the lead=0 conflict resolution.
Android/device and joint runtime verification remain separate deliverables.
Source traceability and acceptance scope: [Phase 4 plan](../../development/backend-phase-4.md).

```text
UC/Feature: UC-07 water; UC-08 bedtime; UC-09 medication; UC-10 personal appointments
Type: NON-BREAKING additions approved by both owners; existing routes/enums retained
Current contract: Foundation reminder boundary; no executable reminder/intake operations
Proposed contract: 13 owner-scoped operations, type-specific schedules and explicit outcomes
Reason: User requested beginning Phase 4; approved analysis/roadmap require these capabilities
Backend impact: Reminders module, scoped repositories, validation, schedule revisions, tests/OpenAPI
Android impact: Forms, IANA recurrence, local notifications, retained retry payloads, version conflict and outcome history
Migration: DB-P4-001 additive metadata, immutable schedule revisions and optional outcome metadata
Backward compatibility: Existing routes/auth/units/shared enum values retained; legacy schedule JSON not silently converted
Tests required: Ownership, recurrence/UTC/DST, offline outcomes, retries/CAS, child ownership, water totals, migration preservation
Backend approval: APPROVED, user confirmation of both owners, 2026-11-30
Android approval: APPROVED, user confirmation of both owners, 2026-11-30
```

## Boundary and transport

Backend persists configuration and user-reported outcomes/intake; Android owns
notification permission, channels, delivery, reboot/update rescheduling and
deep links. Saving is independent of notification availability. Backend does
not invoke the notification provider or require a permission flag/device token.
No server dispatcher, exact-alarm guarantee, hospital booking, medication advice
or automatic medical/adherence alert is introduced. Delivery is best effort on
Android; exact AlarmManager capability is not required by this proposal.

Use existing Bearer authorization, live account/session checks, owner derived
from principal, serialized authorized write transactions, no-store and sanitized
envelopes. Unknown fields are rejected. JSON cap remains 100 KiB. Lists retain
flat `{ data: [], meta: { page, pageSize, total } }`; resources use `{ data }`.

| Operation | Result / purpose |
|---|---|
| GET /api/v1/reminders | 200 configuration list; type/status filters |
| POST /api/v1/reminders | 201 create or identical replay; Idempotency-Key UUID required |
| GET /api/v1/reminders/{id} | 200 owned non-deleted configuration |
| PATCH /api/v1/reminders/{id} | 200 versioned configuration/status edit |
| DELETE /api/v1/reminders/{id} | 204 versioned soft delete; JSON expectedVersion |
| POST /api/v1/reminders/{id}/occurrences | 201 record/replay one terminal user-reported outcome |
| GET /api/v1/reminder-occurrences | 200 paginated outcome history |
| GET /api/v1/water-intakes | 200 paginated non-deleted intake history |
| POST /api/v1/water-intakes | 201 create/replay explicit intake; Idempotency-Key UUID required |
| GET /api/v1/water-intakes/summary | 200 actual local-day total and optional current configured target |
| GET /api/v1/water-intakes/{id} | 200 owned non-deleted intake |
| PATCH /api/v1/water-intakes/{id} | 200 versioned amount/time edit |
| DELETE /api/v1/water-intakes/{id} | 204 versioned soft delete; JSON expectedVersion |

Summary is a literal route, not an ID. UUIDs, strict UTC instants (real dates,
nonzero four-digit year, Z, zero to three fractional digits) and response
millisecond normalization reuse Phase 3 semantics. expectedVersion is an integer
1..2147483646; successful edit/delete increments once. Stale version: 409
VERSION_CONFLICT. Repeated valid DELETE of an owned deleted resource: 204.
Missing/foreign/deleted read/edit: 404 RESOURCE_NOT_FOUND. No physical purge.

## Reminder shape

POST fields: type, title, timezone, schedule; startDate is additionally required
for recurring types. Optional notes, status (default ACTIVE), endDate,
targetAmountMl, medication, appointment. Types retain WATER, SLEEP, MEDICATION,
APPOINTMENT; status retains ACTIVE, PAUSED, ARCHIVED. Type is immutable after
create. PATCH requires expectedVersion plus an editable field; it merges omitted
top-level fields. A supplied schedule/medication/appointment replaces that whole
nested object, followed by merged-state validation. Explicit null clears only
nullable fields. Title is trimmed nonblank, max 150 code points; notes is nullable
max 1000. No client owner, version assignment or clinical inference is accepted.

Timezone is an IANA identifier supported by runtime Intl, max 100 characters;
UTC is accepted. Reject numeric offsets and abbreviations such as GMT+7/EST.
Canonicalize supported named aliases before digest/persistence/response.
Wall times use HH:mm, 00:00..23:59. weekdays are ISO Monday=1..Sunday=7, unique
nonempty integers, normalized ascending. startDate/endDate are real YYYY-MM-DD
calendar dates; endDate is nullable/inclusive and cannot precede startDate.
Recurring schedules may span a date range that is already over; that does not
invent past deliveries/outcomes. There is no arbitrary medical target default.

| Type | Exact schedule object | Additional fields |
|---|---|---|
| WATER | `{ kind: "WATER_INTERVAL", weekdays: [1,2,3,4,5,6,7], startTime: "08:00", endTime: "20:00", intervalMinutes: 120 }` | Required positive integer targetAmountMl; medication/appointment null |
| SLEEP | `{ kind: "SLEEP_DAILY", weekdays: [1,2,3,4,5,6,7], bedtime: "22:00", wakeTime: "06:00", remindBeforeMinutes: 30 }` | targetAmountMl/medication/appointment null |
| MEDICATION | `{ kind: "MEDICATION_TIMES", weekdays: [1,2,3,4,5,6,7], times: ["08:00","20:00"] }` | Required medication object; other type-specific fields null |
| APPOINTMENT | `{ kind: "APPOINTMENT_ONCE", remindBeforeMinutes: 60 }` | Required appointment object; startDate/endDate/targetAmountMl/medication null |

Water startTime < endTime within one local day. Task slots start at startTime
then advance intervalMinutes in local wall minutes while strictly before
endTime. intervalMinutes is integer 1..1440; a long interval may yield one slot.
targetAmountMl and intake amountMl are integers 1..2147483647 (existing Int
storage capacity, not recommended health quantities). Multiple configurations
per type are allowed; their water targets must never be added together.

Sleep weekdays/date bounds refer to the bedtime date. Wake time at or before
bedtime belongs to the next local date, including equal times (24-hour configured
span, not a recommended sleep duration). Only bedtime notification is included;
wakeTime is saved configuration, not a promised second notification. Sleep and
appointment remindBeforeMinutes is integer 0..1439. Subtract elapsed minutes
from the resolved due instant; a notification may fall on the preceding date.

Medication times are 1..24 unique HH:mm values, normalized ascending; this is a
proposed resource bound, not a prescribing rule. Medication object fields:
medicationName (required, trimmed nonblank <=150), dosage (optional nullable,
nonblank <=120 if supplied), instructions (optional nullable <=1000). Preserve
the user's dosage text; do not calculate, recommend or automatically change it.
The analysis makes medication name/time mandatory; numeric dosage rules are
not supplied, so none are invented.

Appointment object: scheduledAt (required UTC instant), healthcareProvider
(optional nullable <=150), location (optional nullable <=255). Top-level title
and notes are canonical; existing child title/notes mirror them on writes.
New appointment scheduledAt >= server now. Time-sensitive validation runs only
after resolving an existing retry key, so an identical retry after the appointment
has passed returns its existing state. PATCH must recheck future time when
scheduledAt changes or a past appointment is activated, while permitting
ordinary historical title/notes edits. No hospital confirmation is implied.

**Analysis wording conflict for review:** UC-10 exception E3 says reminder time
must precede the appointment; BR3 explicitly allows before or equal under an
approved configuration. This proposal allows lead=0 in accordance with BR3.
Both owners' confirmed approval includes that exact boundary.
The BR2 boundary is likewise inclusive of server-now, rather than strictly later.

Responses contain id, type, title, notes, timezone, validated schedule, startDate,
endDate, targetAmountMl, medication, appointment, status, version, requiresReview,
createdAt and updatedAt. No userId, digest or retry key is returned. Validated new
configurations use requiresReview=false. See legacy behavior below.

## Recurrence, DST and revisions

IANA timezone stays attached to the reminder when the device timezone changes;
Android reschedules using that configured zone. An explicit timezone edit keeps
recurring wall times and changes future UTC occurrences. Appointments retain
their explicit UTC instant; timezone controls display, not silent movement.

For recurring wall slots: nonexistent local times during a forward clock jump
are skipped; repeated local times during a backward jump produce one slot at
the earliest UTC instant. No shift to another wall time and no double reminder.
Bedtime date selection happens before subtracting reminder lead. Both clients
must use these rules. A timezone-database mismatch requires rescheduling/review,
not acceptance of a different slot. These policies are included in the confirmed approval.

Every valid configuration version has a private immutable schedule revision
with its effective interval [effectiveFrom, effectiveTo), type, status, timezone,
date bounds and minimum scheduling data. An edit closes the old revision and
opens the new one atomically; pause/archive revisions are inactive. Soft deletion
closes the last revision. Child data writes and ownership checks share that
transaction. Revision snapshots exclude title, notes, dosage and instructions.

This permits delayed/offline reports of a task that was due before an edit,
pause or delete, without accepting stale future notification actions. New
outcomes must name the revision that was ACTIVE at scheduledAt and prove that
scheduledAt is one of its resolved task slots. Backend validates reported slots;
Android expands/schedules notifications. There is no Backend delivery planner.

## Outcome reports and history

POST occurrence body: reminderVersion (positive integer), scheduledAt,
status (COMPLETED, SKIPPED or MISSED), actedAt. scheduledAt is the task due
instant (water slot, bedtime, medication dose time, or appointment time), not
the earlier notification instant. Require due <= actedAt <= server now. A first
valid terminal report creates one row; natural key (reminderId, scheduledAt)
makes identical payload retry return the same row with 201. No separate
Idempotency-Key header is needed. Preserve original normalized actedAt/payload
when retrying. Changed payload for an already reported slot returns 409
IDEMPOTENCY_CONFLICT; terminal reports are immutable in this phase.

COMPLETED sets completedAt=actedAt; SKIPPED/MISSED set it null. An explicit
MISSED report is a user's/device's report after due time; absence of a row is
not automatically MISSED and notification permission denial is not evidence
of a missed task. Backend never invents clinical adherence or delivery evidence.
Old-revision reports may arrive after a later edit/delete if the original due
instant was inside that ACTIVE revision's interval. All ownership/session
checks still apply, and no deleted configuration or notification is revived.

Response fields: id, reminderId, reminderVersion (nullable for legacy),
scheduledAt, status (existing SCHEDULED/COMPLETED/SKIPPED/MISSED registry),
actedAt (nullable legacy), completedAt, createdAt. New reports never create
SCHEDULED rows. Legacy outcomes are retained/read-only; conflicting attempts
to revise them return 409 VERSION_CONFLICT. No shared enum is added or renamed.

## Water logs and daily total

POST: amountMl and consumedAt. PATCH: expectedVersion plus amountMl and/or
consumedAt. Require integer positive canonical ml and non-future UTC consumedAt.
Response: id, amountMl, consumedAt, version, createdAt, updatedAt. GET list filters
from/to on consumedAt. Only non-deleted logs contribute to totals.

Water outcome and actual intake are separate user actions: completing a reminder
does not insert an assumed quantity. Only explicit water-log POST contributes
to the total; Android must not create an additional implicit intake on outcome
confirmation. Each intended intake retains its own UUID retry key. No relationship
or server inference links a generic completion to an intake amount in this phase.

Summary query requires date (calendar day) and timezone (IANA); optional
reminderId selects an owned non-deleted WATER configuration with a reviewed
schedule. If supplied, timezone must equal that reminder's canonical zone.
Return date, timezone, totalAmountMl, entryCount, reminderId (nullable),
targetAmountMl (nullable) and targetVersion (nullable). A selected target is the
current configured target, not a reconstructed historical target or sum of all
reminders. No progress percentage or medical recommendation is invented.
Without a selected reminder the total is still available and target fields null.
Zero entries means total 0 with entryCount 0. Changing/deleting a log changes the
derived total immediately; there is no separately stored total to drift.

Use the actual UTC interval occupied by that local calendar date, including
23/25-hour days. Do not assume 24 hours. A date entirely skipped in that zone
is rejected with 422 WATER_INTAKE_INVALID, rather than returning another day's
intakes. Summary sums must preserve all integer ml exactly; JSON safe-integer
overflow fails with sanitized 503 instead of returning a rounded total.

## Lists, retry and legacy compatibility

All lists: page 1/pageSize 20, max page 1,000,000/pageSize 100. Reminders order
createdAt descending/id descending; filters type/status. Outcomes filter
reminderId/type/status/from/to (scheduledAt); water filters from/to (consumedAt).
Outcome/water order event time descending then id descending. Time filters use
inclusive from/exclusive to; from < to. No cross-request snapshot guarantee.

Reminder and water POST retry keys are independent per owner/collection, with
immutable digest of normalized original input. Same input returns current state;
changed input 409 IDEMPOTENCY_CONFLICT; identical deleted replay 410
RESOURCE_DELETED. Keys/digests survive edits and soft deletion.

Legacy Foundation schedule JSON has no approved DTO/version. Do not silently
reinterpret it, fabricate revisions or auto-schedule it. Such configurations
return requiresReview=true, schedule/medication/appointment=null, with known
base fields preserved. A full type-valid edit with expectedVersion is required
to activate reviewed scheduling and begin a revision at that edit's time.
Do not erase or truncate original stored data during migration. Historical
outcomes remain readable; no retroactive eligibility/delivery is claimed.

## Errors and security

| HTTP | Code | Meaning |
|---|---|---|
| 400 | VALIDATION_FAILED | Unknown/missing/malformed fields, enum/type/date/UUID/version/query shape |
| 401/403 | Existing auth codes, including AUTH_TOKEN_INVALID | Existing live account/session rules |
| 403 | FORBIDDEN_RESOURCE | Legacy/unsupported mutation that requires explicit configuration review |
| 404 | RESOURCE_NOT_FOUND | Missing/foreign/deleted resource where applicable |
| 409 | VERSION_CONFLICT | Stale edit or immutable legacy-outcome conflict |
| 409 | IDEMPOTENCY_CONFLICT | Different original input for a key/previously reported slot |
| 410 | RESOURCE_DELETED | Identical create replay after deletion |
| 413 | REQUEST_TOO_LARGE | Existing 100 KiB cap |
| 422 | REMINDER_INVALID_SCHEDULE | Wrong type-specific fields, invalid recurrence/timezone, past new appointment or ineligible outcome |
| 422 | WATER_INTAKE_INVALID | Non-positive/out-of-storage-range amount, future intake or nonexistent local day |
| 503 | DATABASE_UNAVAILABLE | Persistence unavailable/transaction failure or unrepresentable exact aggregate |

WATER_INTAKE_INVALID is the only proposed new error code. Existing shared enums
are preserved. Extend private route redaction/no-store to reminders,
reminder-occurrences and water-intakes; no names, dosage, schedule JSON, location,
times, intake values, tokens or request bodies in logs/errors. Repositories
access only this module's tables; use Auth's exported authorization boundary.
All nested medication/appointment userId values must match the parent owner.
No new dependency or provider is proposed. After dual approval, update
OpenAPI/contract/changelog/fixtures/tests together and test migration before
approved local application. Android/device and hosted CI remain NOT VERIFIED.

Implementation record: all thirteen operations, generated OpenAPI/fixtures and
the approved local migration are complete. See the
[Phase 4 report](../../development/backend-phase-4.md) and
[Android handoff](../../development/backend-phase-4-handoff.md). Local checks pass;
proposal approval does not claim Android/device or joint runtime acceptance.
