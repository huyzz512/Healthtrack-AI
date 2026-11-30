# [CONTRACT] CCR-006 — Nutrition and mood journals

Status: **APPROVED for implementation/local application — 2026-11-30**.

UC/Feature: UC-12, UC-13; roadmap Phase 05 Nutrition & Mood.
Type: NON-BREAKING addition; new operations, no released field replacement.
Current contract: Foundation reserves MoodType and kcal semantics. FoodEntry
and MoodEntry exist in Prisma, but neither module exposes business APIs.
Proposed contract: twelve authenticated journal/history/summary operations below.
Reason: manual food recording, exact daily energy totals, private mood history
and descriptive counts; OQ-008 keeps the food database provider deferred.
Backend impact: controllers/services/scoped repositories, decimal arithmetic,
local-date selection, retry/version metadata, privacy redaction and tests.
Android impact: explicit portion units and total kcal, stable offline keys/time,
version conflicts, date/zone queries, nullable notes and unknown enum fallback.
Migration: [DB-P5-001](../../database/proposals/DB-P5-001-nutrition-mood-metadata.md).
Backward compatibility: additive routes and metadata; preserve original rows,
decimal values, enums and timestamps; no dependency changes.
Tests required: validation, day/DST boundaries, exact totals, missing data,
ownership, revocation, retries/CAS, rollback, legacy preservation and wire tests.
Backend approval: **APPROVED**.
Android approval: **APPROVED**.

Source traceability and delivery gates: [Phase 5 plan](../../development/backend-phase-5.md).
Approval evidence: user confirmed "Cả Backend và Android đã duyệt CCR-006/DB-P5-001".
Implementation is authorized; joint Android runtime acceptance remains pending.

## Operations and envelopes

All paths have `/api/v1` prefix and require the existing Bearer session plus
live account authorization. Ownership comes exclusively from the principal.

| Method | Path | Success |
|---|---|---|
| POST | /food-entries | 201 food resource; UUID Idempotency-Key required |
| GET | /food-entries | 200 paginated foods |
| GET | /food-entries/summary | 200 local-day energy summary |
| GET | /food-entries/{id} | 200 owned food resource |
| PATCH | /food-entries/{id} | 200 updated food resource |
| DELETE | /food-entries/{id} | 204; JSON expectedVersion required |
| POST | /mood-entries | 201 mood resource; UUID Idempotency-Key required |
| GET | /mood-entries | 200 paginated moods |
| GET | /mood-entries/trends | 200 daily descriptive mood counts |
| GET | /mood-entries/{id} | 200 owned mood resource |
| PATCH | /mood-entries/{id} | 200 updated mood resource |
| DELETE | /mood-entries/{id} | 204; JSON expectedVersion required |

Use existing `{data: resource}` and `{data: [], meta: {page,pageSize,total}}`
envelopes; no body for 204. Summary/trends use a single data object. IDs are
UUIDs. All responses/errors on these routes are private and `Cache-Control:
no-store`. Unknown body/query fields and client-supplied ownership are rejected.

## Food fields and units

POST requires all six fields:

```json
{
  "foodName": "Synthetic rice",
  "portion": 1.5,
  "portionUnit": "SERVING",
  "caloriesKcal": 210.25,
  "mealType": "LUNCH",
  "consumedAt": "2026-11-30T05:00:00.000Z"
}
```

`foodName` is trimmed,
nonblank, at most 150 Unicode code points. `portionUnit` accepts exactly `G`,
`ML`, `SERVING` for new writes; display labels are Android's responsibility.
No mass/volume/serving conversion or food-density inference. `portion` is a
JSON number from 0.01 through 99999999.99. `caloriesKcal` is a JSON number from
0 through 99999999.99. Both allow at most two decimal places, without rounding
excess precision. Numeric strings, null and nonfinite values are invalid.
These limits reflect existing Decimal(10,2) storage, not nutrition advice.

`caloriesKcal` means the TOTAL energy for the supplied portion, not per gram,
per 100 grams or per serving. Summation never multiplies it by portion. A patch
changing only portion preserves the explicitly entered total; Android should
prompt the user to review kcal, and must not infer a new total from a provider.
Decimal input is normalized through its decimal representation into hundredths;
equivalent numbers (1, 1.0) have the same retry digest. Persist as Prisma Decimal;
sum in exact decimal/integer hundredths, never floating-point accumulation.

MealType uses the existing database values `BREAKFAST`, `LUNCH`, `DINNER`,
`SNACK`; this proposal registers them for the new wire APIs. MoodType stays
`HAPPY`, `NORMAL`, `SAD`, `STRESSED`, `ANXIOUS`. Unknown writes fail validation;
Android must retain the existing unknown-value display fallback on reads.

`consumedAt` is the event instant, UTC with Z and 0–3 fractional digits, real
calendar date, positive four-digit year and not in the future at initial write.
PATCH requires `expectedVersion` plus at least one of the six fields. Validate
the merged record; null is not a valid food value. Event time may be corrected.
Food responses contain id, foodName, portion, portionUnit, caloriesKcal, mealType,
consumedAt, version, createdAt, updatedAt. No owner/retry/digest/deletion metadata.

## Mood fields, timestamps and privacy

POST requires mood and recordedAt; note is optional, defaults null. Note accepts
null or text up to 1000 Unicode code points; trim surrounding whitespace and
normalize blank text to null. Reject NUL/unpaired surrogates in all text fields.
recordedAt follows the same UTC/nonfuture validation as consumedAt. Android
captures the actual recording instant on the device and retains it when queued
offline; server createdAt records arrival. Do not assign the reconnect time as
the mood time. Client timestamps are assertions, not independently verified.

PATCH requires expectedVersion and mood and/or note; recordedAt is immutable.
Omitted note preserves it; explicit null clears it. Multiple entries per day
are allowed. Responses contain id, mood, note, recordedAt, version, createdAt,
updatedAt. No mood score, severity, diagnosis, risk label, recommendation or AI
provider call. The note is private health data and never enters logs/errors.

UC-13 explicitly describes creation, reading and editing, not deletion or
offline timestamp handling. Soft deletion and client-captured recordedAt are
intentional additions submitted for dual review here. They are not silently
attributed to the BA. Deletion removes the record from normal reads/counts;
physical retention/purge remains OQ-005. No new daily uniqueness constraint.

## Lists, local days and aggregates

Both lists accept page (default 1, max 1000000), pageSize (default 20, max 100),
optional inclusive from/exclusive to UTC event instants, or a date/timezone
pair. Date filters and from/to are mutually exclusive. If both UTC bounds are
provided require from < to. Food adds optional mealType; mood adds optional
mood. Order event instant descending then id descending; no cross-request
snapshot guarantee. Totals count matching undeleted rows. Empty lists are [].

date uses YYYY-MM-DD with real calendar and years 0001–9999. timezone accepts
supported named IANA zones and UTC, canonicalizes aliases, rejects raw offsets
and abbreviations such as EST. Zone is explicit for every local-day request;
never silently use the server's zone. Date selection includes every UTC instant
whose local date matches, including 23/25-hour days and repeated/missing midnight.
A whole skipped date is a 422 domain error. Reuse tested date primitives through
a common utility; nutrition/mood must not depend on reminders' persistence.

Food summary requires date and timezone, no meal filter. Response:

```json
{
  "data": {
    "date": "2026-11-30",
    "timezone": "Asia/Ho_Chi_Minh",
    "totalCaloriesKcal": 210.25,
    "entryCount": 1,
    "meals": [
      {"mealType":"BREAKFAST","caloriesKcal":0,"entryCount":0},
      {"mealType":"LUNCH","caloriesKcal":210.25,"entryCount":1},
      {"mealType":"DINNER","caloriesKcal":0,"entryCount":0},
      {"mealType":"SNACK","caloriesKcal":0,"entryCount":0}
    ]
  }
}
```

Always return all four meals in that order. Empty means total 0 and count 0;
a logged zero-kcal food increases count, preserving missing-versus-zero meaning.
No target, macros, net calories, exercise subtraction or calorie recommendation.
Edits/deletes immediately affect derived totals; no denormalized total column.
Before encoding numbers, require exact hundredths <= Number.MAX_SAFE_INTEGER
and verify the serialized numeric value round-trips to the same hundredths;
otherwise return sanitized 503 instead of rounding. Counts must be safe integers.

Mood trends requires startDate, endDate (inclusive, ordered, maximum 31 calendar
days) and timezone. Response: startDate, endDate, canonical timezone, entryCount,
days ascending. Each day contains date, entryCount, counts object with exactly
HAPPY/NORMAL/SAD/STRESSED/ANXIOUS integer keys, and latestMood/latestRecordedAt
(both null on empty day). Latest tie breaks by id descending, matching list.
Return every day including empty days with all counts zero; never impute NORMAL.
No notes or IDs in aggregates. If any requested day is entirely skipped in that
zone, reject the whole query with 422 MOOD_ENTRY_INVALID. This descriptive series
supports Android charts; no numeric averaging/ranking of mood or diagnosis.

Aggregates run inside Auth's existing serialized per-account transaction so
concurrent journal edits cannot interleave batches. Use bounded cursor batches
and exact local-date filtering; never aggregate only the first page. Database
failure, timeout or unrepresentable totals fail wholly with sanitized 503.

## Retry, versions and legacy data

Each POST requires a UUID key scoped by owner and collection. Immutable SHA-256
digest covers normalized original fields, including captured event time. Same
key and payload return current resource with 201; different original payload
returns 409 IDEMPOTENCY_CONFLICT. Identical replay of a deleted row returns 410
RESOURCE_DELETED. Check original replay before time-sensitive new-write checks.
Independent food/mood collections can reuse a key. Keys survive edit/delete.

PATCH/DELETE require integer expectedVersion in 1..2147483646. Successful writes
increment the positive 32-bit version; stale writes return 409 VERSION_CONFLICT.
Delete is soft and increments version; repeat own delete with a valid version
body returns 204. Normal read/edit of deleted or foreign IDs returns 404.
Never allow unscoped lookup to disclose another owner's key or row existence.

Migration leaves legacy decimal/text/enum/time values unchanged. Existing rows
read with version 1 and nullable internal key/digest. Read portionUnit as string
to preserve older arbitrary units without coercion; new writes use only the
three approved values. Reads preserve original legacy notes even beyond the new
write limit. Editing requires the merged record to meet current write rules,
so a legacy invalid portion/unit or oversized note needs explicit correction.
Deletion remains possible without rewriting content. Historical future dates
remain readable; a correction must satisfy new-write time rules. Summaries use
valid persisted kcal even for an unknown legacy unit (kcal already means total).
Invalid/nonfinite/negative stored kcal fails the affected summary with sanitized
503; do not hide the row, rewrite it, clamp it or claim zero. No legacy keys are
invented and no old event/created/updated timestamps are rewritten.

## Errors, security and implementation acceptance

| HTTP | Code | Meaning |
|---|---|---|
| 400 | VALIDATION_FAILED | Missing/unknown fields, wrong scalar/enum/date/UUID/query shape or excess decimal precision |
| 401/403 | Existing auth codes | Existing token, account and session rules |
| 404 | RESOURCE_NOT_FOUND | Missing/foreign/deleted resource |
| 409 | VERSION_CONFLICT | Stale expectedVersion |
| 409 | IDEMPOTENCY_CONFLICT | Key reused for different original input |
| 410 | RESOURCE_DELETED | Identical create replay after deletion |
| 413 | REQUEST_TOO_LARGE | Existing 100 KiB body limit |
| 422 | NUTRITION_ENTRY_INVALID | Portion/kcal bounds, future consumption, unsupported unit/zone, skipped day |
| 422 | MOOD_ENTRY_INVALID | Future recording, unsupported zone, skipped day or invalid trend range |
| 503 | DATABASE_UNAVAILABLE | Persistence/integrity failure, timeout or inexact aggregate encoding |

Only NUTRITION_ENTRY_INVALID and MOOD_ENTRY_INVALID are new error codes.
Malformed date/time format is 400; valid but unsupported IANA zone is 422.
Extend private route redaction to both prefixes, including parser failures and
arbitrary suffixes. Never log food names, portions, kcal, mood, notes, event
times, bodies, tokens or query values. Error details remain null. No AI/external
food provider, public sharing, notification or cross-module table reads.

After approval, update generated OpenAPI, integration contract, changelog,
synthetic fixtures and meaningful tests together. Verify decimal boundaries,
0.1+0.2, totals exceeding a row's capacity, all meals/moods, empty versus zero,
day filters/DST/skipped dates/year bounds, 31-day cap, multiple same-day entries,
legacy null/unknown units/oversized notes, privacy/ownership/revocation, concurrent
retries/CAS, lost ACK/rollback and additive migration preservation. Android
device/offline/chart acceptance and hosted CI require their own evidence.

Implementation record: all twelve operations, generated OpenAPI/fixtures and
approved local migration are complete. See the
[Phase 5 report](../../development/backend-phase-5.md) and
[Android handoff](../../development/backend-phase-5-handoff.md). Local checks pass;
proposal approval does not establish Android/device or joint runtime acceptance.
