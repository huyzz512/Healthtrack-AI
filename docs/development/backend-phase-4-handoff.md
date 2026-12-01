# Backend Phase 4 handoff — UC-07 through UC-10

Date: 2026-11-30. Backend implemented and verified locally. User confirmed both
owners approved [CCR-005](../governance/contract-changes/CCR-005-reminders-water-intake.md)
and [DB-P4-001](../database/proposals/DB-P4-001-reminder-revisions-water-intake.md).
Android/device integration and joint runtime acceptance are **NOT VERIFIED**.

## Artifacts and run

Follow the existing local setup and locked dependencies. Approved local migration
`20261130150000_phase4_reminder_revisions_water` is applied; five migrations are
in sync. Other environments apply migrations with `npx prisma migrate deploy`.
Swagger: `/api/docs`; JSON: `/api/docs-json`. Generated
[OpenAPI](../api/openapi.json), [synthetic fixtures](../../backend/test/fixtures/phase4-contract.json)
and [verification report](backend-phase-4.md) accompany this handoff.

Every operation requires Bearer auth and returns Cache-Control: no-store. Clients
never send userId, version assignment, storage metadata, permission flags or device
tokens. Backend saving does not depend on notification availability or invoke
the notification provider. Android must show account-save and device-permission
state accurately, manage channels/local scheduling and cancel/reschedule itself.

| API | Purpose |
|---|---|
| GET/POST `/api/v1/reminders` | List/create configuration |
| GET/PATCH/DELETE `/api/v1/reminders/{id}` | Read/edit/soft-delete configuration |
| POST `/api/v1/reminders/{id}/occurrences` | Record/replay an explicit terminal outcome |
| GET `/api/v1/reminder-occurrences` | Paginated outcome history |
| GET/POST `/api/v1/water-intakes` | List/create explicit water intake |
| GET/PATCH/DELETE `/api/v1/water-intakes/{id}` | Read/edit/soft-delete intake |
| GET `/api/v1/water-intakes/summary` | Actual local-day total; optional selected current target |

## Configuration and retry

POST reminder requires a UUID Idempotency-Key retained with the original input.
Both create and identical replay return 201 `{ data: reminder }`. Example:

```json
{
  "type": "WATER",
  "title": "Drink water",
  "timezone": "Asia/Ho_Chi_Minh",
  "startDate": "2026-12-01",
  "targetAmountMl": 2000,
  "schedule": {
    "kind": "WATER_INTERVAL",
    "weekdays": [1, 2, 3, 4, 5, 6, 7],
    "startTime": "08:00",
    "endTime": "20:00",
    "intervalMinutes": 120
  }
}
```

This is synthetic configuration, not a recommended health target. Full shapes
for SLEEP_DAILY, MEDICATION_TIMES and APPOINTMENT_ONCE are in CCR-005/fixtures.
Canonical units are integer ml/minutes. Clock times are HH:mm; weekdays use
Monday=1..Sunday=7. Type is immutable. Top-level title/notes are canonical for
appointment child title/notes. Dosage is user-supplied text; never infer or alter
it. Target amounts from different water configurations must not be added together.

PATCH requires expectedVersion plus a changed field. Omitted top-level fields
stay unchanged. A supplied schedule/medication/appointment replaces the entire
nested object; include its required fields. Success returns version incremented
once. Stale edits return 409 VERSION_CONFLICT; reload before a new user change.
DELETE requires JSON `{ "expectedVersion": 1 }` and returns empty 204. Retrofit
must use a DELETE declaration supporting a body, such as `@HTTP(method =
"DELETE", hasBody = true)`. Valid repeat DELETE is 204. No physical purge.

Same create key/different original input: 409 IDEMPOTENCY_CONFLICT. Same original
input returns the current edited resource, not original values. Identical replay
after deletion: 410 RESOURCE_DELETED. An appointment's identical committed retry
still works after its scheduled time passes. Retain the original normalized
payload; do not replace its time with now when retrying.

## Local scheduling, time and legacy state

Keep each configured IANA zone when the device timezone changes. An explicit
recurring timezone edit changes future UTC tasks while retaining chosen wall
times. An appointment remains at its explicit UTC scheduledAt. Reconcile local
notifications after every version edit, pause/archive/delete, reboot, app update
and timezone change. No exact-alarm/delivery or hospital-booking guarantee exists.

Water slots include startTime and exclude endTime, with start < end within one
day. Sleep date bounds/weekdays refer to bedtime; wakeTime at or before bedtime
belongs to the next date. Only bedtime alert is included. Resolve the due wall
time first, then subtract remindBeforeMinutes as elapsed time; the notification
may be on the preceding date. Appointment lead=0 is explicitly approved. New
appointment time is >= server now; UTC input is strict Z with at most three
fractional digits, and responses normalize to milliseconds.

Skip nonexistent recurring wall times during a forward clock change; use the
earliest UTC instant once when a wall time repeats. Do not shift/double a slot.
Backend validates reports against this same rule. A client/server timezone-data
mismatch requires review/rescheduling, not a different guessed UTC time.

requiresReview=true identifies legacy uncontracted configuration. Its schedule,
medication and appointment are null in the response; do not schedule it. A full
type-valid configuration PATCH with expectedVersion starts reviewed scheduling
from that edit time. Existing history is retained; no past delivery is fabricated.

## Explicit outcomes and offline context

POST outcome example, with synthetic UTC timestamps:

```json
{
  "reminderVersion": 1,
  "scheduledAt": "2026-12-01T08:00:00Z",
  "status": "COMPLETED",
  "actedAt": "2026-12-01T08:05:00Z"
}
```

scheduledAt means task due time, not earlier notification time. Require due <=
actedAt <= server now. Keep the original reminderVersion/scheduledAt/actedAt
with local notifications and offline reports. The natural key is reminderId +
due instant; identical retry returns 201 with the same row, without a UUID header.
Changed report for an already reported slot: 409 IDEMPOTENCY_CONFLICT. Terminal
reports are immutable in this phase. COMPLETED sets completedAt=actedAt; SKIPPED
and MISSED leave completedAt null. Legacy outcomes remain read-only.

Backend preserves minimal effective schedule revisions. A delayed report may be
accepted after edit/pause/delete if that task was due while its named revision
was ACTIVE. A stale future task is rejected. No deleted configuration or local
notification is revived. No missing outcome is automatically MISSED; denied
notification permission is not proof of adherence or of a missed task.

Revisions are private; this API does not expose a public revision-history lookup.
A fresh client cannot reconstruct an unreported old task solely from the latest
configuration. Retain original due/version context; do not guess it after an edit.
Verify this cache/queue behavior during Android joint acceptance.

## Intake, totals, lists and errors

Water POST has its own UUID Idempotency-Key and explicit `{ amountMl, consumedAt }`.
PATCH/DELETE use expectedVersion. Only positive integer actual ml and non-future
UTC input are accepted. Completing a water reminder inserts no assumed intake:
only an explicit water-log POST contributes to totals. Keep these as distinct
actions and never add an implicit second intake when recording an outcome.

Summary requires `date=YYYY-MM-DD&timezone=IANA`; optional reminderId selects an
owned reviewed WATER reminder, whose canonical zone must match the query. It
returns totalAmountMl, entryCount and nullable targetAmountMl/targetVersion.
Selected target is the current configured target, including for historical date
queries. Without selection, target fields are null. Empty actual history gives
total 0/entryCount 0. Edits/deletes immediately change the derived total. Days
with 23/25 hours and midnight transitions are handled; a wholly skipped local
date is rejected. No percentage or clinical recommendation is inferred.

Lists default to page 1/pageSize 20 (max 1,000,000/100). Reminder filters:
type/status; order createdAt then id descending. Outcome filters:
reminderId/type/status/from/to; water filters from/to. Their event time then id
sort descending. from is inclusive, to exclusive; from < to. Pagination is flat
with no cross-request snapshot. Outcomes remain in history after soft deletion.

Use HTTP status + error.code. 400 VALIDATION_FAILED covers unknown/malformed
fields; 422 REMINDER_INVALID_SCHEDULE covers recurrence/timezone/due rules;
422 WATER_INTAKE_INVALID covers amount/future intake/nonexistent local day.
Also handle unchanged Auth errors, 403 review-required, 404, 409, 410, 413
(100 KiB JSON), and sanitized 503 for persistence/integrity/unrepresentable exact
totals. Errors/logs contain no submitted dose, location, schedule or intake data.

Android acceptance still needs denied-permission save state, all four forms,
channels/deep links, cancel/reschedule, reboot/update, IANA/DST parity, retained
offline context and retries, conflict/legacy handling, and separate intake versus
outcome UI. Android integration now includes the reminder/water API client,
encrypted local cache and retry queue, local scheduling, and Compose screens.
`:app:testDebugUnitTest`, `:app:assembleDebug`, and `:app:lintDebug` pass; the
debug app launches on the connected LDPlayer. API/device acceptance remains
**NOT VERIFIED**: the local backend was not listening on ports 3000, 3001, or
8080 during this run, so authenticated requests, retry recovery, notification
delivery, and migration from a populated v2 database were not exercised. Work
is uncommitted and unpushed alongside preserved Phase 2/3 changes.
