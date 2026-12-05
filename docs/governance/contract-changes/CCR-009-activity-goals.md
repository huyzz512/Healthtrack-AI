# [CONTRACT] CCR-009 — Activity & Goals (UC-16–18)

Status: **APPROVED — 2026-12-05; Backend implemented; Android/joint acceptance pending**.

UC/Feature: Activity & Goals; UC-16, UC-17, UC-18.
Type: NON-BREAKING new APIs; Android compatibility review required.
Baseline before this change: Foundation Activity models only; ActivityModule was empty.
CCR-008 imports Health Connect into its own store without Activity projection.
Approved contract: eighteen operations, typed manual workouts, versioned goals,
explicit single-source progress, federated read-only history and labeled mock suggestions.
Reason: implement the missing activity flows without double counting source data.
Backend impact: Activity application/repositories, authorized Health Sync read
interface, exact time/quantity calculations, migration, private HTTP/Swagger/tests.
Android impact: workout forms/history, goals/progress, source picker, mock
suggestions, offline retry/CAS handling and imported-record read-only behavior.
Migration: [DB-ACT-001](../../database/proposals/DB-ACT-001-activity-goals.md).
Backward compatibility: preserve all old API behavior, existing enum values and
original database columns/rows. Add WORKOUT_SESSIONS only to ActivityGoalType.
Tests required: ACT-01–ACT-12 in the [plan](../../development/activity-goals-proposal.md).
Backend approval: **APPROVED**.
Android approval: **APPROVED**.

Architecture/security/privacy approval: **APPROVED**, see
[ADR-010](../../architecture/decisions/ADR-010-activity-goal-progress.md).
Migration creation/local application approval: **APPROVED**.
The user confirmed “Cả hai đã duyệt, gồm migration local” in response to the
question naming CCR-009 / DB-ACT-001 / ADR-010, eighteen APIs, single-source
progress, MOCK suggestions and creation/application locally after testing.
This does not authorize production deployment, purge or dependency changes.

Backend verification: **431 automated tests PASS**, local migration applied,
eight migrations current and zero Prisma drift. See the
[Backend handoff](../../development/backend-activity-goals-handoff.md) for evidence
and Android ACT-01–12 acceptance gates. Production dependency audit still fails;
Android/device and hosted execution for this working tree are NOT VERIFIED.

## 1. Operations and common behavior

Prefix `/api/v1`; existing Bearer/live-account authorization. All responses,
including errors/parser failures, use `Cache-Control: no-store`. Principal owns
every resource; missing and foreign IDs return the same 404. Existing object/list
envelopes remain `{data:...}` and `{data:[],meta:{page,pageSize,total}}`.

| Method | Path | Success |
|---|---|---|
| POST | /workouts | 201; create completed manual session |
| GET | /workouts | 200; Activity-owned sessions, including readable legacy sources |
| GET | /workouts/{id} | 200; session detail |
| PATCH | /workouts/{id} | 200; edit USER_INPUT session with expectedVersion |
| DELETE | /workouts/{id} | 204; soft-delete USER_INPUT session with expectedVersion |
| GET | /activity/history | 200; federated workout history, no physical projection |
| GET | /activity/summary | 200; source-scoped history totals with ambiguity states |
| GET | /activity/sources | 200; own selectable sources and supported goal types |
| POST | /activity-goals | 201; create an explicit personal goal |
| GET | /activity-goals | 200; goal history, including ended/legacy goals |
| GET | /activity-goals/{id} | 200; goal detail |
| PATCH | /activity-goals/{id} | 200; update target/end/status with expectedVersion |
| GET | /activity-goals/{id}/progress | 200; one period containing required date |
| GET | /activity-goals/{id}/revisions | 200; immutable goal configuration history |
| POST | /exercise-recommendations | 201; create one labeled mock suggestion |
| GET | /exercise-recommendations | 200; suggestion history |
| GET | /exercise-recommendations/{id} | 200; suggestion detail |
| PATCH | /exercise-recommendations/{id} | 200; accept/dismiss with expectedVersion |

POST requires UUID Idempotency-Key. Store normalized original-input SHA-256 in
the same transaction as creation. Same owner/collection/key + same input returns
current resource; changed input is 409 IDEMPOTENCY_CONFLICT. Deleted workout
replay is 410 RESOURCE_DELETED. Different collections have independent keys.
Concurrent requests serialize under the existing account transaction lock;
recheck live session inside it. No SDK/provider/network calls in transactions.

PATCH requires integer expectedVersion 1..2147483646 and at least one editable
field. Effective changes increment version. No-op PATCH returns current resource
without a revision/version increment. DELETE body is `{expectedVersion}`; repeat
delete of an owned tombstone is 204. Unknown writes/queries, numeric strings and
malformed identifiers fail 400. Bound JSON bodies at the existing 100 KiB cap.
Do not log body, notes, source IDs/apps, tokens or arbitrary private path suffixes.

## 2. Completed manual workouts — UC-17

POST fields: activityType, startedAt, durationSeconds; optional nullable note,
distanceMeters, caloriesBurnedKcal and steps. Omitted optional fields become null.
sourceType is server-assigned USER_INPUT; reject client owner/source fields.

activityType writes: WALKING, RUNNING, CYCLING, SWIMMING, STRENGTH_TRAINING,
YOGA, OTHER. Persist varchar, not a destructive conversion of legacy strings.
Reads keep unknown legacy strings for Android's generic display fallback.
note: trim surrounding whitespace, blank becomes null, max 1000 Unicode code points.

startedAt: real UTC Z instant, four-digit positive year, 0–3 fractional digits.
durationSeconds: integer 1..604800 (seven-day transport cap, not training advice).
Server derives endedAt = startedAt + durationSeconds and requires endedAt <= now
and year <=9999. Do not replace offline event time with upload time. No in-progress
stopwatch, GPS tracking, automatic step sensor or live calories estimation.

distanceMeters/caloriesBurnedKcal: finite numbers 0..9999999999.99, at most two
decimal digits, no rounding excess precision; steps integer 0..2147483647.
Null means unknown, never zero. Kcal is total exercise expenditure as entered,
not kcal/minute and not nutrition intake. No conversion from steps/distance/body
weight into missing calories. New manual kcal is labeled USER_REPORTED;
legacy values without managed-contract metadata are labeled UNKNOWN.

PATCH accepts the same fields; validate the merged record and recompute endedAt
only when startedAt/durationSeconds changes. Preserve original sub-millisecond
database times if those fields are omitted. Only USER_INPUT is editable/deletable;
reject other owned sources with 403 FORBIDDEN_RESOURCE. Preserve provenance.
Managed writes require contract-valid intervals/values. Legacy USER_INPUT edits
must supply/correct any invalid required fields, never silently coerce old data.

Workout response fields: id, activityType, startedAt, endedAt, durationSeconds,
distanceMeters, caloriesBurnedKcal, caloriesBurnedSource, steps, note, sourceType,
sourceApp, sourceDevice, sourceRecordId, version, createdAt, updatedAt,
dataState (VALID/LEGACY_INCOMPLETE). Legacy missing values remain null.
No owner, digest, retry key or tombstone metadata in normal reads.

GET /workouts query: page 1..1000000, pageSize 1..100 (defaults 1/20), optional
from/to UTC, activityType string <=100 and sourceType from existing DataSource.
Filter by startedAt in `[from,to)`, order startedAt/id descending, exclude tombstones.
No default date inferred from the server timezone.

## 3. Federated history and source choice

/activity/history requires from/to UTC source instants (0–9 fractional digits),
0 < duration <=366 elapsed days. Optional page/pageSize, activityType and
sourceType (USER_INPUT or HEALTH_CONNECT). Omitting sourceType lists both; it
does not authorize summing them. activityType filters only the manual code;
when supplied, imported exercises are excluded rather than guessed from SDK codes.

Read Activity-owned rows plus Health Sync EXERCISE through an exported authorized
application interface. A Health Sync row is not copied into WorkoutSession.
Activity-owned legacy HEALTH_CONNECT rows stay visible as legacy with no invented
connection binding; they are excluded from managed goal progress. Metadata
duplicate count on a page is never presented as a deduplicated workout count.

History item fields: kind (WORKOUT/HEALTH_SYNC), id, connectionId nullable,
activityType nullable, exerciseTypeCode nullable, startedAt, endedAt nullable,
durationSeconds nullable, distanceMeters nullable, caloriesBurnedKcal nullable,
caloriesBurnedSource nullable, steps nullable, sourceType, sourceApp nullable,
sourceDevice nullable, sourceDeviceType nullable, sourceRecordId nullable,
editable, dataState, detailPath. Manual times retain millisecond wire formatting;
HC times retain nine digits; exact ordering/filtering uses database/source precision,
then kind and id descending. Membership is by start instant, not interval overlap.
Unknown SDK exercise codes stay numeric/unknown. detailPath uses existing
/workouts/{id} or /health-sync/records/{id}; no new imported mutation route.

/activity/sources returns `{data:{sources:[]}}`. Each source has sourceType,
connectionId nullable, sourceApp nullable, connectionStatus nullable,
supportedGoalTypes, syncCoverage nullable. Always offer USER_INPUT. HC choices
come only from the account's known source apps/connection metadata. Include
historical disconnected sources with explicit status. Source provenance is client
reported, not verified device evidence. No hardware IDs or external queries.

/activity/summary requires from/to (same <=366-day UTC range), sourceType
USER_INPUT or HEALTH_CONNECT and optional activityType for USER_INPUT. HC requires
owned connectionId plus sourceApp; reject inconsistent filters. Summary uses
workout/EXERCISE history, not a silent second read of STEPS to fill missing fields.
It returns `{data:{from,to,source,asOf,observationCount,excludedCount,metrics}}`.
metrics has sessionCount, elapsedMinutes, distanceMeters, caloriesBurnedKcal and
steps; each is `{state,value,exactValue}` using the exact/ambiguity rules below.
HC EXERCISE does not contain distance/kcal/steps, so those metrics are
SOURCE_UNAVAILABLE with null values, not zero. A valid sessionCount or elapsed
time can coexist with a partial scalar metric. No grand total across source apps,
connections or manual+HC; UI selects a source before presenting totals.

## 4. Goals and immutable revisions — UC-16

POST requires type, targetValue, unit, period, timezone, startDate, source;
optional endDate null, allowOverlap false. Supported type/unit pairs:

| type | unit | USER_INPUT basis | HEALTH_CONNECT basis |
|---|---|---|---|
| STEPS | STEPS | explicit workout steps | selected app's STEPS observations |
| ACTIVE_MINUTES | MINUTES | logged session elapsed time | selected app's EXERCISE elapsed time |
| WORKOUT_SESSIONS | SESSIONS | completed nonconflicting sessions | selected app's EXERCISE sessions |
| DISTANCE | METERS | explicit workout distanceMeters | not supported by CCR-008 payloads |
| CALORIES_BURNED | KCAL | explicit workout caloriesBurnedKcal | not supported by CCR-008 payloads |

ACTIVE_MINUTES here means logged session elapsed minutes, which may include
breaks. It is not Health Connect intensity minutes or a clinical activity target.
No calorie/distance import is invented from EXERCISE. Reject unsupported HC
type/source combinations with 422 ACTIVITY_SOURCE_UNAVAILABLE.

targetValue: positive, <=9999999999.99, at most two decimal digits; STEPS and
WORKOUT_SESSIONS require integer targets. These are technical storage bounds.
period DAILY/WEEKLY. timezone: explicit UTC or valid IANA zone, canonicalized;
do not accept fixed numeric offsets/abbreviations. Dates are real YYYY-MM-DD,
year 0001..9999, startDate <= endDate when present. Selected dates must exist
in that timezone. Future start is allowed; progress before applicability is empty.
Reject a configuration/query whose required UTC period boundaries cannot be
represented in years 0001..9999; never roll over silently to year zero/10000.

source is exactly `{sourceType:"USER_INPUT"}` or
`{sourceType:"HEALTH_CONNECT",connectionId:"UUID",sourceApp:"known package"}`.
HC goal creation requires an owned active connection, appropriate allowed type
and known source choice. After disconnect, history remains readable with stale
coverage; do not imply current permission. No implicit newest-phone selection.
Goal source/type/unit/period/timezone/startDate are immutable; create a new goal
to change them. This prevents silent rebasing or merging of historical progress.

status ACTIVE/PAUSED/ENDED, initial ACTIVE. PATCH allows targetValue, endDate,
status. PAUSED suppresses active-plan selection/suggestions; observed historical
progress can still be queried and is not frozen or erased. ENDED is terminal,
sets endedAt=server now and keeps history; it does not create a workout. An
expired endDate is shown as out of range even if stored status is ACTIVE.
Do not reopen ENDED or edit closed historical target periods.

Each effective PATCH appends an immutable same-owner configuration revision.
Target edits apply to the current period (or first applicable future period),
not to earlier closed periods. effectiveDate=max(startDate,current period start).
Past queries choose the highest version with effectiveDate <= the period's
applicable start. End-date edits must not move the end before today or before
startDate. EndedAt clips further eligibility; reading never mutates status/data.

Overlapping ACTIVE/PAUSED goals with same type/period/timezone/source return
409 ACTIVITY_GOAL_CONFLICT unless create explicitly includes allowOverlap:true.
Android must explain coexistence; no implicit replacement or deletion of old goals.

Goal response: id, type, targetValue, unit, period, timezone, startDate, endDate,
source, status, endedAt, version, createdAt, updatedAt, dataState.
Legacy goals retain type/unit/target/date values in reads, with dataState
LEGACY_INCOMPLETE and nullable managed source/timezone/status. The Foundation
active boolean remains unchanged in storage; the explicit Goal response above
has status, not an additional active field. They are not given
an invented source or timezone; create an explicit managed successor to track
progress. Legacy goal edits are 422 ACTIVITY_ENTRY_INVALID until a separate
legacy-upgrade contract is approved. No legacy goal is overwritten by migration.

Goal list query: page/pageSize, optional type/status; include ended goals by
default; createdAt/id descending. Revisions list uses page/pageSize and version
descending. Revision fields: version, effectiveDate, configuration, createdAt;
configuration is the strict goal snapshot, excluding owner/retry metadata.

## 5. Progress semantics and ambiguity

GET /activity-goals/{id}/progress?date=YYYY-MM-DD selects the day or ISO Monday
week in the goal's saved timezone, clipped to start/end dates and endedAt.
Return planned from/to and observedTo=min(to,server asOf); only data before
observedTo participates. If no applicable interval has started, observedTo is
null and state OUTSIDE_RANGE. Current-period coverage is evaluated only through
observedTo, not against the future end of its week/day.
Days are calendar days, not assumed 24-hour durations. Use actual local day
boundaries through DST gaps/folds; a whole skipped day is 422 ACTIVITY_ENTRY_INVALID.

Progress uses one explicit source only. No addition of manual + HC, apps or
connections. Imported identities are deduped by CCR-008; source deletions and
edits must be reflected. Legacy Activity rows outside managed USER_INPUT and
legacy duplicate HC projections are excluded and counted as exclusions.

- Session elapsed minutes: union eligible overlapping intervals and clip to the
  period; nanosecond integer duration is the exact basis. No double time count.
- Session counts: count distinct completed identities whose starts are in range.
  Overlapping sessions in the selected stream are ambiguous and return CONFLICTED;
  never infer that equal times from different IDs are separate or the same workout.
- Steps, distance, kcal: sum explicit values only from intervals wholly inside
  the period. A crossing interval cannot be proportionally split without evidence.
  Missing eligible scalar values or crossing intervals return PARTIAL. Overlapping
  scalar intervals return CONFLICTED. Zero-valued observed scalar is valid zero.
- No eligible observations is NO_DATA, with null actualValue/remaining/percentage,
  not a fabricated zero. Observations with incomplete source coverage are PARTIAL.
  HC retained history that cannot establish the current scope/window is PARTIAL.

State: AVAILABLE, NO_DATA, PARTIAL, CONFLICTED, SOURCE_UNAVAILABLE,
OUTSIDE_RANGE, LEGACY_UNSUPPORTED. Only AVAILABLE has numeric progress.
AVAILABLE means valid progress over the observed declared scope, not proof of
complete real-world activity or equality with Health Connect's priority-based totals.

Response: goalId, goalVersion, effectiveRevisionVersion nullable, date, period,
timezone, from, to, observedTo nullable, source, unit, targetValue, state, actualValue nullable,
exactValue nullable `{numerator:"integer",denominator:"positive integer"}`,
remainingValue nullable, completionPercent nullable, observationCount,
excludedCount, conflictingCount, crossingBoundaryCount, missingValueCount,
coverage nullable, asOf. Actual/remaining/percent are HALF_UP two-decimal display
values; percentage clamps 0..100, actual retains overshoot. Calculate from exact
rationals before display rounding. Duration exactValue denominator is 60e9 for
minutes; quantity hundredths use 100; integer counters use 1.

Bound one computation to 100000 candidate records; exceedance gives 422
ACTIVITY_QUERY_LIMIT_EXCEEDED and no partial numerical total. Use repository
cursor scanning, not a hidden first-page cap. Keep numerator exact; overflow of
agreed JSON-safe numeric display limits fails explicitly, never rounds/truncates.
Read Activity and Health Sync under one authorized serialized account context;
do not swallow a database error as NO_DATA.

This is a deliberately scoped observation calculation. For authoritative HC
cumulative totals, Android recommends aggregate() and accounts for app priority;
implementing that transport later requires another reviewed contract. Official
[raw-data guidance](https://developer.android.com/health-and-fitness/health-connect/read-data)
and [aggregation behavior](https://developer.android.com/health-and-fitness/health-connect/aggregate-data)
support that distinction. No Android SDK/dependency change is part of this proposal.

## 6. Clearly labeled mock suggestions — UC-18

This task proposes the roadmap's mock/rule boundary, not medically personalized
recommendations. No LLM/provider call, health-profile/medical-file read, external
data sharing, or clinical catalog/threshold is introduced.

POST requires preferredActivityType (WALKING/CYCLING/YOGA),
requestedDurationMinutes (integer 1..1440), intensity (LOW/MODERATE) and
needsProfessionalGuidance boolean; optional activityGoalId null. Duration and
intensity are the user's choices and technical bounds, never a recommended dose.
If needsProfessionalGuidance=true, no eligible mock candidate, unsupported
preference, or paused/ended linked goal: return 422 ACTIVITY_NO_RECOMMENDATION,
persist no suggestion and let UI show no suitable suggestion. Unknown enum/shape
still gives 400. The caution flag is not persisted as a medical assessment.

Mock catalog `activity-demo-v1` contains three presentation templates matching
the three allowed types, both requested intensities and user-selected duration.
Label every new suggestion `mode:MOCK`, `isMock:true`, title “Mẫu vận động đã chọn”,
description “Dữ liệu minh họa để kiểm tra luồng ứng dụng; không phải gợi ý cá nhân.”
No estimated calories, prescribed frequency or inferred health benefit.

Optional owned ACTIVE goal supplies goalId/version/type only. A scoped history
query supplies contextState NO_HISTORY/HAS_HISTORY/PARTIAL; no free-text notes,
medical values or source payload snapshot. RationaleCode USER_CHOICE or
MATCHES_GOAL_TYPE describes selection, not proof of clinical suitability. If goal
data cannot be safely matched, use USER_CHOICE and make the limitation visible.

Response: id, activityGoalId nullable, goalVersion nullable, activityType,
durationMinutes, intensity, title, description, rationale, rationaleCode,
contextState, mode, isMock, catalogVersion, status, generatedAt, expiresAt nullable,
version, createdAt, updatedAt. Existing SUGGESTED/ACCEPTED/DISMISSED values retained.
PATCH only status ACCEPTED/DISMISSED; terminal states do not revert/change. Same
terminal state is a no-op when version matches. ACCEPTED means saved/interested,
not completed; never create a WorkoutSession or alter a goal. Legacy untyped
suggestions stay readable with nullable added fields and mode LEGACY_UNKNOWN;
no fabricated mock provenance. Legacy status writes remain owner/CAS protected.

List query page/pageSize and optional status; generatedAt/id descending. Do not
expire mock cards automatically; expiresAt null. This narrow mock delivery must
remain labeled in acceptance; real candidate/rule recommendations need their own
reviewed catalog before being enabled.

## 7. Errors, Android and approval deliverables

New codes proposed: ACTIVITY_ENTRY_INVALID (422), ACTIVITY_GOAL_CONFLICT (409),
ACTIVITY_SOURCE_UNAVAILABLE (422), ACTIVITY_NO_RECOMMENDATION (422),
ACTIVITY_QUERY_LIMIT_EXCEEDED (422). Existing errors: VALIDATION_FAILED (400),
auth/session codes (401/403), FORBIDDEN_RESOURCE (403), RESOURCE_NOT_FOUND (404),
IDEMPOTENCY_CONFLICT/VERSION_CONFLICT (409), RESOURCE_DELETED (410),
REQUEST_TOO_LARGE (413), DATABASE_UNAVAILABLE (503). Existing envelope/details:null;
do not echo health values or provider exceptions. No new throttle semantics.

Android preserves account-scoped retry keys/input, shows CAS conflict, empty and
offline states, warns for overlap/legacy/source ambiguity, and does not turn null
progress into zero. Imported detail routes are read-only. Backend approval does
not authorize editing collaborator Android solely to pass builds.

After both approvals, update released integration contract, changelog, generated
OpenAPI, strict synthetic fixtures/mocks, Backend tests and Android handoff together.
Migration is gated separately by DB-ACT-001. No production deployment, purge,
retention-policy change, new dependency, sensor/background permission or AI consent
change is authorized by approving this proposal.

## 8. Synthetic wire examples for review (not executed)

POST /workouts with a new UUID Idempotency-Key:

```json
{
  "activityType": "WALKING",
  "startedAt": "2026-12-01T03:00:00Z",
  "durationSeconds": 1800,
  "steps": 2500,
  "distanceMeters": null,
  "caloriesBurnedKcal": null,
  "note": null
}
```

POST /activity-goals with its own UUID key:

```json
{
  "type": "WORKOUT_SESSIONS",
  "targetValue": 2,
  "unit": "SESSIONS",
  "period": "WEEKLY",
  "timezone": "Asia/Ho_Chi_Minh",
  "startDate": "2026-12-01",
  "endDate": null,
  "source": {"sourceType": "USER_INPUT"},
  "allowOverlap": false
}
```

Progress example after one eligible manual session; this is a user's own
illustrative target, not an exercise recommendation:

```json
{
  "data": {
    "goalId": "70000000-0000-4000-8000-000000000001",
    "goalVersion": 1,
    "effectiveRevisionVersion": 1,
    "date": "2026-12-05",
    "period": "WEEKLY",
    "timezone": "Asia/Ho_Chi_Minh",
    "from": "2026-11-30T17:00:00.000000000Z",
    "to": "2026-12-06T17:00:00.000000000Z",
    "observedTo": "2026-12-05T05:00:00.000000000Z",
    "source": {"sourceType": "USER_INPUT"},
    "unit": "SESSIONS",
    "targetValue": 2,
    "state": "AVAILABLE",
    "actualValue": 1,
    "exactValue": {"numerator": "1", "denominator": "1"},
    "remainingValue": 1,
    "completionPercent": 50,
    "observationCount": 1,
    "excludedCount": 0,
    "conflictingCount": 0,
    "crossingBoundaryCount": 0,
    "missingValueCount": 0,
    "coverage": null,
    "asOf": "2026-12-05T05:00:00.000Z"
  }
}
```

POST /exercise-recommendations, requesting a labeled demo matching the user's
choice. No automatic medical context or LLM invocation:

```json
{
  "preferredActivityType": "WALKING",
  "requestedDurationMinutes": 20,
  "intensity": "LOW",
  "needsProfessionalGuidance": false,
  "activityGoalId": null
}
```
