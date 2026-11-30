# [CONTRACT] CCR-004 — Body Metrics & Vital Signs

Status: **APPROVED for implementation — 2026-11-30**.

The user explicitly confirmed: "Cả Backend và Android đã duyệt hai đề xuất"
in response to the review request naming CCR-004 and DB-P3-001. This records
both owners' approval of the concrete proposals, including the additive schema
and local migration. Android implementation and joint runtime acceptance are
separate deliverables; this approval does not claim either has been verified.

```text
UC/Feature: UC-05 body measurements/BMI; UC-06 vital signs
Type: NON-BREAKING candidate additions; both owners must evaluate compatibility
Current contract: Foundation plus CCR-002/CCR-003 Backend candidates; no measurement routes
Proposed contract: Ten owner-scoped manual/history operations described below
Reason: User requested Phase 3; approved analysis requires validation, provenance and history
Backend impact: BodyMetrics/VitalSigns services, repository adapters, DTOs, tests and OpenAPI
Android impact: Forms, canonical units/UTC, versions, retry keys, provenance and history; collaborator owns implementation
Migration: DB-P3-001 additive metadata on existing measurement tables; approved
Backward compatibility: Existing endpoints/enums/auth behavior retained; no Health Connect sync API
Tests required: Boundaries, BMI, nullable values, UTC, ownership/provenance, retry/version races, migration, OpenAPI
Backend approval: APPROVED, user confirmation of both owners, 2026-11-30
Android approval: APPROVED, user confirmation of both owners, 2026-11-30
```

Sources: [Phase 3 plan](../../development/backend-phase-3.md) identifies the
approved v0.2 analysis and roadmap. Canonical DataSource values remain those
released by Foundation. These are technical input limits, not medical norms.
OQ-007 remains open; no clinical thresholds, diagnoses or risk labels are added.

## Operations and authorization

All paths use `/api/v1`, Bearer auth, no-store, the existing error envelope and
principal-derived ownership. JSON resources use `{ data: ... }`; lists use
`{ data: [], meta: { page, pageSize, total } }`.

Each collection `/body-metrics` and `/vital-signs` has:

| Operation | Request | Result |
|---|---|---|
| GET collection | Pagination/time/source filters; optional vital metric filter | 200 paginated history |
| POST collection | Manual measurement; Idempotency-Key UUID header required | 201 measurement; identical retry returns existing resource |
| GET /{id} | UUID | 200 measurement |
| PATCH /{id} | expectedVersion plus at least one editable field | 200 updated measurement |
| DELETE /{id} | JSON { expectedVersion } | 204 owner-scoped soft delete |

Manual editing is explicitly required by UC-05 5.3 / UC-06 6.3. DELETE is a
proposed roadmap extension, conditional on approval of this contract; it is not
claimed as an explicit UC-05/UC-06 normal-flow requirement.

All writes recheck the live account/session through Auth's exported application
boundary and use the existing account-serialized transaction. Controllers do
not use Prisma. Feature repositories query only their own tables. Foreign,
missing and deleted IDs return 404 RESOURCE_NOT_FOUND for read/update. Only
USER_INPUT records may be edited or deleted; an owner attempting to change
HEALTH_CONNECT, IMPORTED or SYSTEM_GENERATED data receives 403 FORBIDDEN_RESOURCE.
Unknown fields, client owner IDs, BMI, version assignment and provenance fields
are rejected. No Health Connect access or external provider call is added.

## UC-05 body fields

POST requires heightCm, weightKg and measuredAt. PATCH allows these three fields
plus required expectedVersion; omitted fields retain their current value.
Height and weight cannot be cleared to null in the manual flow. A saved height
may be reused only after Android displays its measurement date and obtains the
user's confirmation, then submits the actual numeric value explicitly.

| Field | Canonical representation / technical validation |
|---|---|
| heightCm | JSON number, 80–250 inclusive, at most two decimal places |
| weightKg | JSON number, 5–300 inclusive, at most two decimal places |
| bmi | Read-only JSON number or null, kg/m²; Backend computes weightKg / (heightCm / 100)² |

Manual BMI is recomputed after every measurement change and rounded half-up to
two decimals using the original height/weight without binary midpoint drift.
Do not carry a BMI from another row or infer a missing measurement. Read-side
fields are nullable for existing non-manual partial records; missing data stays
missing. Manual POST always supplies both dimensions. BMI has no diagnostic
classification in this phase.

## UC-06 vital fields

POST requires measuredAt and at least one measurement. PATCH requires
expectedVersion and at least one editable field, merging omitted fields before
validation. Explicit null clears a vital field; at least one measurement must
remain. Blood pressure must be present or cleared as a complete pair after merge.

| Field | Canonical unit / inclusive technical range | Precision |
|---|---|---|
| heartRateBpm | bpm; 20–250 | Integer |
| systolicMmHg | mmHg; 50–260 | Integer |
| diastolicMmHg | mmHg; 30–180 | Integer |
| bodyTemperatureCelsius | °C; 30–45 | At most two decimals |
| respiratoryRatePerMin | breaths/minute; 4–60 | At most two decimals |
| oxygenSaturationPercent | percent; 50–100 | At most two decimals |

Systolic must exceed diastolic. Numeric strings, booleans and non-finite values
are invalid. API temperature uses Celsius only. If Android offers Fahrenheit,
it displays the selected unit and converts (F − 32) × 5/9 to Celsius, rounded to
two decimals before submission. bodyTemperatureFahrenheit and free-form unit
fields are not accepted. Input limits never become warning/medical thresholds.

## Time, history and provenance

- measuredAt is a valid UTC instant, YYYY-MM-DDTHH:mm:ss[.SSS]Z, with zero to
  three fractional digits. Calendar dates, offsets, leap-second 60, impossible
  dates and excess fractional precision are rejected. No future tolerance is
  proposed; measuredAt cannot exceed the server clock. Responses normalize to
  millisecond UTC ISO 8601. Versioning does not use truncated timestamps.
- Lists default to page 1/pageSize 20, with maximum page 1,000,000/pageSize 100.
  from is an inclusive UTC instant and to is exclusive; require from < to when
  both are supplied. Android converts a local-day interval to [start, nextStart)
  UTC rather than sending a calendar date or manufacturing an end-of-day value.
- Order is measuredAt descending, then id descending. Offset pagination has no
  cross-request snapshot guarantee when concurrent writes occur; refresh when
  needed. Empty history stays empty; no interpolation or sample readings.
- Optional sourceType filter uses existing DataSource values. Vital history may
  filter metric: HEART_RATE, BLOOD_PRESSURE, BODY_TEMPERATURE,
  RESPIRATORY_RATE or OXYGEN_SATURATION. A metric filter selects rows containing
  that measurement; BLOOD_PRESSURE requires both values. Other values in that
  row remain present. This is a query vocabulary, not a new persistence enum.
- Responses contain id, measurement fields, measuredAt, sourceType, nullable
  sourceApp/sourceDevice/sourceRecordId, version, createdAt and updatedAt.
  Manual creates force USER_INPUT and null external source identifiers. Clients
  never assign or change provenance. Existing imported/Health Connect records
  retain their source metadata and are read-only through these routes.

## Retry, edits and deletion

UUID Idempotency-Key is scoped to owner plus collection. Store an immutable
SHA-256 digest of normalized creation values and UTC instant. Atomic owner/key
uniqueness ensures retries do not add a measurement. Same key/different creation
input returns 409 IDEMPOTENCY_CONFLICT. Same original input returns the existing
resource's current state/version if it was later edited; it does not undo edits.
After soft deletion an identical replay returns 410 RESOURCE_DELETED.

Rows start at version 1. PATCH uses expectedVersion and atomically increments
once; stale updates return 409 VERSION_CONFLICT without changing data. First
DELETE also checks expectedVersion and increments version while setting
deletedAt. A valid repeated DELETE of an already deleted own manual row returns
204. It cannot be used to delete imported data. No purge or retention duration
is introduced. Physical record deletion and Health Connect sync are outside scope.

## Errors and review

| HTTP | Code | Meaning |
|---|---|---|
| 400 | VALIDATION_FAILED | Missing/extra/malformed fields, numeric types, timestamps, versions, UUIDs or query values |
| 401/403 | Existing auth codes, including AUTH_TOKEN_INVALID | Existing account/session rules; revoked session families retain AUTH_TOKEN_INVALID |
| 403 | FORBIDDEN_RESOURCE | Own non-manual row cannot be edited/deleted here |
| 404 | RESOURCE_NOT_FOUND | Missing, foreign or deleted row |
| 409 | VERSION_CONFLICT | Stale measurement edit/delete |
| 409 | IDEMPOTENCY_CONFLICT | Retry key reused for different normalized input |
| 410 | RESOURCE_DELETED | Identical create retry after deletion |
| 413 | REQUEST_TOO_LARGE | Existing 100 KiB JSON cap |
| 422 | HEALTH_METRIC_INVALID | Technical range/precision, future time, missing required measurements or inconsistent BP |
| 503 | DATABASE_UNAVAILABLE | Persistence unavailable; no partial success |

Messages/details do not contain submitted readings or source identifiers. Extend
the existing private-route log redaction to both collections. No new dependency
or clinical rule is proposed. After approval, update the candidate contract
notice/changelog, generate OpenAPI from controllers/DTOs, and supply synthetic
fixtures/tests for Android review together. The released Foundation contract
and existing Phase 1/2 behavior remain unchanged.

Implementation evidence: all ten operations, generated OpenAPI, synthetic
fixtures and additive local migration are complete. See the
[Phase 3 report](../../development/backend-phase-3.md) and
[Android handoff](../../development/backend-phase-3-handoff.md). Local Backend
checks pass; device/hosted CI and joint runtime acceptance are NOT VERIFIED.
