# Backend Phase 5 — Android handoff

Status: Backend implemented under approved CCR-006/DB-P5-001, 2026-11-30.
Android implementation/device acceptance and hosted CI: **NOT VERIFIED**.
See the [verification report](backend-phase-5.md),
[contract](../governance/contract-changes/CCR-006-nutrition-mood.md),
[OpenAPI](../api/openapi.json) and
[synthetic fixtures](../../backend/test/fixtures/phase5-contract.json).

## Integration surface

All twelve operations require existing Bearer authentication, live account
authorization and private/no-store responses. Prefix `/api/v1`:

| Collection | Operations |
|---|---|
| food-entries | POST, GET list, GET /{id}, PATCH /{id}, DELETE /{id}, GET /summary |
| mood-entries | POST, GET list, GET /{id}, PATCH /{id}, DELETE /{id}, GET /trends |

Single responses use `{data: ...}`; lists use `{data: [], meta: {page,pageSize,total}}`;
DELETE returns 204 with no JSON. POST returns 201 including successful replay.
The summary/trends literal routes are not resource IDs. Swagger: `/api/docs`.

Food create: foodName, portion, portionUnit, caloriesKcal, mealType, consumedAt.
Units G/ML/SERVING; meal types BREAKFAST/LUNCH/DINNER/SNACK. Calories are total
kcal for the specified portion. Changing portion alone does not recompute kcal.
Ask the user to review the total; do not multiply it or call a food provider.
OQ-008 remains deferred. Both quantities are numeric with at most two decimal
places and max 99999999.99; portion >=0.01, kcal >=0. Name <=150 code points.

Mood create: mood, recordedAt and optional nullable note (1000 code points).
Use HAPPY/NORMAL/SAD/STRESSED/ANXIOUS with Android's unknown-read fallback.
Capture recordedAt at the actual user action and retain it offline; createdAt
is server arrival time. PATCH can edit mood/note, not recordedAt. Omitted note
preserves it; null clears it; blank input becomes null. Multiple daily records
are supported. Notes remain private; there is no diagnostic score or AI call.

## Offline writes, conflicts and deletion

Generate one UUID Idempotency-Key per intended POST, persist it with the original
payload/event instant, and reuse it after a timeout or lost acknowledgement.
Do not replace the key merely because the network response was lost. A new
intended entry needs a new key. Same input returns the current resource, even
if edited; differing input with the old key yields 409 IDEMPOTENCY_CONFLICT.
Replaying a deleted entry yields 410 RESOURCE_DELETED, without resurrection.

PATCH requires expectedVersion plus at least one editable field. DELETE requires
JSON `{expectedVersion: ...}`. On 409 VERSION_CONFLICT fetch the latest record
and ask the user to reconcile their edit. No automatic last-write-wins. Successful
mutation increments version; repeated own DELETE with a valid body returns 204.
Normal reads/edit of deleted or foreign IDs return 404. Soft delete removes rows
from history/totals but is not physical purge; OQ-005 retention remains open.

All input instants require UTC Z with 0–3 fraction digits and nonfuture event
time. Four-digit years 0001–9999 only. Server does not silently rewrite a device
clock that is ahead. Content-only edits retain the original stored event instant,
including legacy microseconds; wire serialization retains millisecond precision.

## History, daily energy and mood charts

Both lists support page/pageSize (default 1/20, max 1000000/100), inclusive
from/exclusive to UTC, or date + timezone. Never mix the date pair with from/to.
Optional mealType on foods, mood on moods. Order is event time then id descending;
page requests do not share a snapshot. Empty lists explicitly return total 0.

Food summary requires date/timezone. It returns totalCaloriesKcal, entryCount,
and all four meal totals/counts in BREAKFAST/LUNCH/DINNER/SNACK order. Empty is
0 kcal/count 0; a genuine zero-kcal record has positive count. No target/macros/
net-energy claim. Amounts use exact hundredths and error on unsafe output.

Mood trends requires inclusive startDate/endDate (maximum 31 days) and timezone.
Every date returns five counts, entryCount and nullable latestMood/latestRecordedAt.
Empty days have zero counts and both latest fields null; never show NORMAL as
an imputed observation. No note, record ID, numerical mood ranking, risk label
or diagnosis appears in the aggregate. Equal event times tie-break by id desc.

Supply a supported IANA zone or UTC on every local-calendar request. Aliases
canonicalize; raw offsets/abbreviations are rejected. DST days can have 23/25
hours and repeated/missing midnight. A wholly skipped day is 422; a trend range
containing one also fails explicitly. Changing the query zone regroups instants,
not persisted events. No per-journal permanent timezone is stored.

## Errors, legacy records and acceptance

Handle existing status/code envelopes, including 400 VALIDATION_FAILED,
401/403 auth, 404 RESOURCE_NOT_FOUND, 409 conflicts, 410 RESOURCE_DELETED,
413 REQUEST_TOO_LARGE and 503 DATABASE_UNAVAILABLE. New 422 codes:
NUTRITION_ENTRY_INVALID and MOOD_ENTRY_INVALID. Never branch on error messages.
No raw food/mood/note/query/body values belong in client or server logs.

Legacy reads can contain arbitrary portionUnit strings or notes over 1000 code
points. Preserve/display them without silently remapping; editing must explicitly
bring the merged record into the approved write rules. Migration leaves all old
values untouched. Invalid persisted kcal causes summary failure rather than
quietly omitting data; retain an honest unavailable state in the UI.

Android acceptance still needed: forms and unit/kcal meaning, nullable/unknown
values, captured offline timestamps/keys, lost ACK, conflicts/deletes, loading/
empty/offline/unavailable states, daily zone/DST grouping, mood trend gaps and
no diagnostic language. Backend tests do not establish device acceptance.
