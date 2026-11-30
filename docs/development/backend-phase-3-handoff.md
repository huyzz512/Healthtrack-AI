# Backend Phase 3 handoff — UC-05 / UC-06

Date: 2026-11-30. Backend implementation complete locally. The user confirmed
both Backend and Android approval of [CCR-004](../governance/contract-changes/CCR-004-body-metrics-vital-signs.md)
and [DB-P3-001](../database/proposals/DB-P3-001-measurement-version-idempotency.md).
Android implementation/device integration and joint runtime acceptance are
**NOT VERIFIED**. Earlier Phase 1/2 review gates retain their own status.

## Run and inspect

Use the existing local setup and locked dependencies. Apply approved migrations
with `npx prisma migrate deploy`, then start Backend using the existing command.
Swagger: `/api/docs`; JSON: `/api/docs-json`. Generated contract:
[`docs/api/openapi.json`](../api/openapi.json). Synthetic client examples:
[`backend/test/fixtures/phase3-contract.json`](../../backend/test/fixtures/phase3-contract.json).
Full source/check evidence: [Phase 3 report](backend-phase-3.md).

Both collections use Bearer auth and `Cache-Control: no-store`:

| Collection | List / create | Read / patch / delete |
|---|---|---|
| Body measurements | `GET/POST /api/v1/body-metrics` | `GET/PATCH/DELETE /api/v1/body-metrics/{id}` |
| Vital readings | `GET/POST /api/v1/vital-signs` | `GET/PATCH/DELETE /api/v1/vital-signs/{id}` |

## Manual create and retry

Generate one UUID `Idempotency-Key` per intended new measurement and retain it
with the original payload while retrying. POST requires this header. Successful
create/replay returns 201 and `{ "data": measurement }`. The authenticated user
is the owner; clients never submit userId, source, version, BMI or retry digest.

Body example, using synthetic values:

```json
{
  "heightCm": 170,
  "weightKg": 65,
  "measuredAt": "2026-11-01T00:00:00Z"
}
```

The response contains BMI 22.49. Both dimensions are required on manual create.
To reuse a previous height, Android first shows its measurement date and obtains
confirmation, then submits that confirmed numeric height. Backend does not pick
a prior height implicitly. BMI is calculated server-side and recomputed after
edits, using decimal half-up to two places. No BMI risk category is returned.

Vital example:

```json
{
  "heartRateBpm": 70,
  "bodyTemperatureCelsius": 36.55,
  "measuredAt": "2026-11-01T00:00:00Z"
}
```

One or more readings are required. Missing vital fields return null. BP must
include both systolicMmHg and diastolicMmHg, with systolic greater than diastolic.
Canonical ranges and precision are in CCR-004/OpenAPI. They are technical input
limits and must not become medical warning thresholds. OQ-007 remains open.
If Android offers Fahrenheit, convert `(F - 32) * 5 / 9` to Celsius and round to
two decimals before sending bodyTemperatureCelsius. API accepts Celsius only.

Numeric fields require JSON numbers. Heart rate and BP are integers; other
manual readings permit at most two decimal places. measuredAt requires a real
non-future UTC instant ending in Z, with zero to three fractional digits.
Offsets and calendar-only dates are rejected. Responses use millisecond UTC.
There is no future-clock tolerance: show a correction message when client time
exceeds server time.

A retry with the same normalized original input returns the current row even
after an edit; it never restores old values. A different original input using
that key returns 409 IDEMPOTENCY_CONFLICT. Replay after deletion returns
410 RESOURCE_DELETED. Retry keys are independent per owner and collection.

## Editing, deletion and provenance

PATCH includes the response's expectedVersion and at least one editable field:

```json
{ "expectedVersion": 1, "weightKg": 70 }
```

Omitted fields stay unchanged. Body dimensions cannot be cleared. Vital fields
can be set to null, provided one reading remains and the merged BP pair is
consistent. Success returns 200 and version incremented once. A stale request
returns 409 VERSION_CONFLICT; reload before the user chooses a new change.

DELETE requires JSON `{ "expectedVersion": 1 }` and returns an empty 204.
Android clients must use a DELETE method that supports a JSON body (for
example Retrofit's `@HTTP(method = "DELETE", hasBody = true)`). It is a soft
delete. Repeated valid DELETE is 204; deleted records are absent from history
and return 404 on read/patch. No purge/retention job is introduced.

Only USER_INPUT is editable/deletable. HEALTH_CONNECT, IMPORTED and
SYSTEM_GENERATED rows remain readable with original source metadata and nulls.
Their mutation returns 403 FORBIDDEN_RESOURCE. Missing/foreign IDs return
404 RESOURCE_NOT_FOUND. Do not replace missing values with zero or interpolate
history. No Health Connect sync endpoint is implemented by Phase 3.

## History and errors

GET collection accepts page/pageSize (defaults 1/20; max 1,000,000/100),
sourceType, from (inclusive) and to (exclusive). from must precede to. Send local
day boundaries as UTC `[dayStart, nextDayStart)`; never send just a date.
Sort is measuredAt descending, then id descending. Offset pagination is not a
snapshot across requests; refresh after changes. Empty response:

```json
{ "data": [], "meta": { "page": 1, "pageSize": 20, "total": 0 } }
```

Vital metric filters: HEART_RATE, BLOOD_PRESSURE, BODY_TEMPERATURE,
RESPIRATORY_RATE, OXYGEN_SATURATION. Rows must contain that reading (both BP
values for BLOOD_PRESSURE); other readings in selected rows are retained.

Branch on HTTP status plus error.code, using the existing error envelope.
400 VALIDATION_FAILED covers malformed/unknown fields, types and formats;
422 HEALTH_METRIC_INVALID covers technical ranges/precision, future time and
incomplete measurements. Auth rules are unchanged, including
401 AUTH_TOKEN_INVALID for a revoked session family. Also handle 409 conflicts,
410 deleted replay, 413 REQUEST_TOO_LARGE (100 KiB JSON cap), and
503 DATABASE_UNAVAILABLE. Error details/logs do not expose submitted readings.

## Joint acceptance still to perform

Android owner integrates forms, confirmed height reuse, selected units, UTC,
nullable history/charts, provenance read-only state, retained retry keys,
conflict refresh and DELETE JSON. Verify those flows against the generated
contract on device and attach joint acceptance evidence. Hosted CI and
production deployment are **NOT VERIFIED**. This work remains uncommitted and
unpushed alongside the preserved Phase 2 changes; no dependency was added.
