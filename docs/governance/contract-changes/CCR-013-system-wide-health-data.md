# Implementation authorization — 2026-12-08

The user answered “triển khai” to the explicit request to approve CCR-013 / ADR-014 / DB-INT-001 for both Backend and Android, including architecture/security/privacy decisions and additive local migration after rehearsal. Implementation is authorized. Verification and device acceptance remain in progress; this is not a production rollout approval.

# [CONTRACT] CCR-013 — System-wide health-data consumption

Status: **APPROVED — IMPLEMENTATION / VERIFICATION IN PROGRESS**, 2026-12-08.

```text
UC/Feature: UC-04/05/06/11/14/15/16/17/19/20 and supporting Today/provenance
Type: NON-BREAKING additive APIs; explicit review required for cross-module use
Current contract: CCR-004/008/009/010/011/012; separate manual and import stores
Proposed contract: Five federated read operations and eight v2 alert operations;
  shared Android source/date selection; existing Analytics/Reports/AI contracts
Reason: Imported data must be usable throughout relevant features, not only ingest UI
Backend impact: HealthData orchestration, owned read interfaces, HC alert evidence/outbox
Android impact: Common source/query state, federated history, all consumers and refresh
Migration: DB-INT-001, additive metadata/index changes plus durable HC scan outbox
Backward compatibility: Old routes/DTOs/manual semantics preserved; no projection copies
Tests required: INT-01–12 and compatibility/security/precision/recovery cases below
Backend approval: CONFIRMED by user's explicit package authorization, 2026-12-08
Android approval: CONFIRMED by user's explicit package authorization, 2026-12-08
```

Scope/acceptance: [implementation proposal](../../development/system-wide-health-data-integration.md).
Architecture/privacy: [ADR-014](../../architecture/decisions/ADR-014-system-wide-health-data.md).
Database: [DB-INT-001](../../database/proposals/DB-INT-001-health-connect-alert-evidence.md).
The subsequent explicit package authorization confirms review; D-045 records it.

## 1. Compatibility and ownership

Keep all released paths and response DTOs intact. No new DataSource, imported
record type, OS permission, provider or dependency. HC storage remains canonical
for imported observations; no new VitalSign/BodyMetric/Workout copies.

Every operation below is under `/api/v1`, authenticated with the existing live
account/session checks, principal-derived owner, `Cache-Control: no-store`, and
existing `{data}` / `{data,meta}` / error envelopes. Foreign and missing object
IDs give the same 404 RESOURCE_NOT_FOUND; malformed/repeated/unknown inputs give
400 VALIDATION_FAILED. Controllers never query repositories/Prisma directly.

## 2. Five new read operations

| Method/path | Meaning |
|---|---|
| GET `/health-data/options` | Owned source choices and supported metrics/history categories |
| GET `/health-data/body-metrics` | Manual body rows plus HC WEIGHT/HEIGHT |
| GET `/health-data/vital-signs` | Manual vital rows plus HC HEART_RATE series summaries |
| GET `/health-data/activity` | Manual workouts plus HC STEPS/EXERCISE |
| GET `/health-data/sleep` | HC SLEEP sessions; no synthetic manual sleep rows |

List query: required `from`, `to` UTC instants; optional `page` (1), `pageSize`
(20, max 100), `sourceType` (existing DataSource values), `connectionId`,
`sourceApp` and `metric` below. Range `[from,to)` must be nonempty and at most
366 days. Only new source-aware endpoints accept 0–9 UTC fractional digits.
`connectionId` and `sourceApp` must appear together with sourceType HEALTH_CONNECT;
both are validated through Health Sync's authorized interface. History permits
owned disconnected connections; availability for new aggregates/alerts is separate.

| Category | Optional metric filter |
|---|---|
| body-metrics | WEIGHT, HEIGHT, BMI |
| vital-signs | HEART_RATE, BLOOD_PRESSURE, BODY_TEMPERATURE, RESPIRATORY_RATE, OXYGEN_SATURATION |
| activity | STEPS, EXERCISE |
| sleep | No metric query accepted |

Absent sourceType returns labeled history from available owned stores, never a
sum. Legacy rows with incomplete provenance remain marked; no connection/app is
guessed. A specific HC connection/app excludes legacy rows lacking that binding.
Do not deduplicate distinct sources just because timestamps/values match.

Sort newest relevant observation time, then kind and ID, with a deterministic
tie order. HR relevant time is the last included sample; other intervals sort
by start. Point records are included by time; interval records by overlap.
For HR, select samples in the query window and no later than server asOf;
omit series with no selected samples. Always retain original source interval.
Do not split steps or claim an overlapping session's whole duration is a daily
aggregate. Aggregation remains with CCR-009/010.

Return a standard paginated envelope. Each row is a typed union with common:

```text
id: server UUID
kind: BODY_METRIC | VITAL_SIGN | WORKOUT |
      HC_WEIGHT | HC_HEIGHT | HC_HEART_RATE | HC_STEPS | HC_SLEEP | HC_EXERCISE
source: {sourceType, connectionId: UUID|null, sourceApp: string|null,
         sourceDeviceType: integer|null}
event: {time: UTC|null, startTime: UTC|null, endTime: UTC|null}
observedAt: UTC|null   # event time or last selected HR sample time
summary: typed per kind below
editable: boolean
version: integer
dataState: VALID | LEGACY_INCOMPLETE
detailPath: server-generated path to the existing owning resource
```

Point events have time only; intervals have startTime/endTime only. HC instants
retain nine digits. Existing manual values/time are preserved; do not narrow
HC weight 65.125 to the manual input's two-decimal rule. Partial legacy fields
remain null, with LEGACY_INCOMPLETE rather than made-up timestamps or values.
Rows without any known event time cannot satisfy a required time filter and
remain accessible through the owning legacy resource rather than a guessed date.

| Kind | Summary |
|---|---|
| BODY_METRIC | heightCm, weightKg, bmi (existing nullable fields) |
| VITAL_SIGN | Existing six nullable manual vital fields |
| WORKOUT | Existing activityType, durationSeconds, steps, distanceMeters, caloriesBurnedKcal and legacy validity |
| HC_WEIGHT / HC_HEIGHT | weightKg / heightCm |
| HC_HEART_RATE | sampleCount, selectedSampleCount, lastBpm, lastSampleTime |
| HC_STEPS | count |
| HC_SLEEP | stageCount |
| HC_EXERCISE | exerciseTypeCode |

HC detail links use `/api/v1/health-sync/records/{id}`; manual detail links use
the unchanged owning endpoints. List responses do not include raw HR samples,
GPS routes, notes, account identifiers or SDK record identifiers. Existing HC
detail remains the authorized place for samples/stages. Only USER_INPUT rows
from editable manual resources have editable=true; mutations use those old APIs.

`options` returns `{data:{sources,capabilities}}`. Sources compose the existing
Analytics/Activity source metadata: sourceType, connectionId, sourceApp,
connectionStatus, supportedSections, supportedMetrics, supportedGoalTypes and
per-type coverage. Never advertise distance/calories/HC BMI when unsupported.
Capabilities declare history categories, supported filters, page/range limits
and alert-v2 availability. Body/Vitals/Activity/HealthSync own the read adapters;
the new orchestration layer cannot query their tables.

Use bounded per-source queries and a merge plan, preserving existing domain
scan budgets. Exceeding a scan budget returns existing 422
ANALYTICS_QUERY_LIMIT_EXCEEDED; never truncate a list and return a false total.
Totals are unique `(kind,id)` rows, not the sum of sync receipt counters.

## 3. Android consumers and refresh

Store source defaults for BODY_METRICS/VITAL_SIGNS/ACTIVITY/SLEEP with the existing
DataStore, keyed by authenticated account. An unselected preference remains
unselected; source changes are visible. Resolve capabilities before use. A
missing/disconnected source must prompt selection or show unavailable; no silent
fallback to manual/another device. History can independently show all labeled sources.

Use explicit existing SourcePolicy payloads for Analytics, new reports and AI
preview. Existing GET `/dashboard` remains manual for compatibility; Android
Today uses the current Analytics query for source-selected metrics and the new
history API for last observations. Keep nutrition/mood/water/profile interfaces
for their own facts. Profile declared measurements and last observed measurements
have separate labels; do not overwrite the profile with sensor data.

New goals inherit a visible default source only before user confirmation. Existing
goal source/type/timezone/start remain immutable under CCR-009. Changing the
default must not move old goals or rewrite closed periods. Add date/period viewing
using existing progress API; no retrospective achievements from historical fixtures.

After successful sync ACK, source edit/delete, manual save, source/date preference
change and foreground resume, cancel old queries and refresh affected consumers.
Namespace events/caches by account and connection. Accepted partial data can be
shown with coverage state; do not represent an ACK as complete coverage. No new
background permission, two-way writes, polling guarantee or realtime transport.

Reports UI exposes all supported sections, date, source and goal selection using
CCR-010. Existing PDFs remain immutable private snapshots; regenerate a new report
to reflect changed data. `includeAiSummary=false` stays mandatory.

AI UI exposes supported sections and sources using existing options/preview APIs.
Current NUTRITION/MOOD consent is not permission for new sections. The user must
grant the requested additional allowedSections and preview the resulting aggregate
facts before sending. Source/date changes clear preview and saved-turn signatures.
GENERAL still reads no health data. No raw samples/medical attachments, automatic
provider calls, increased quota, prompt/history retention change or new AI consent
type is introduced. Date limits remain 31 days for AI, regardless of wider history.
If the common date selection exceeds that limit, require the user to narrow and
review it; do not silently trim the selected period before preview or egress.

## 4. Eight new alert-v2 operations

These are additive paths; old smart-alert APIs remain manual-only, including
their options, max-six rules, DTO enums, policies and evidence precision.

| Method/path | Meaning |
|---|---|
| GET `/health-data/smart-alerts/options` | v1 manual and v2 HC bindings/policies/limits |
| POST `/health-data/smart-alert-rules` | Create a disabled rule bound to one source |
| GET `/health-data/smart-alert-rules` | Owned manual and HC rules |
| PATCH `/health-data/smart-alert-rules/{id}` | Versioned bounds/enabled/notification changes |
| DELETE `/health-data/smart-alert-rules/{id}` | Versioned soft deletion |
| GET `/health-data/smart-alerts` | Paginated manual and HC alerts |
| GET `/health-data/smart-alerts/{id}` | Current validity and source-aware evidence |
| PATCH `/health-data/smart-alerts/{id}` | Versioned acknowledge/dismiss |

New rule create is CCR-012's body plus required `source`:
`{sourceType:USER_INPUT}` or `{sourceType:HEALTH_CONNECT,connectionId,sourceApp}`.
Manual bindings support the original six metrics; HC supports heartRateBpm only.
HC creation requires active owned connection, allowed HEART_RATE and known source.
Metric/source are immutable. At most six manual and six HC rules per account;
uniqueness is owner+metric+binding, not metric alone. Do not migrate or enable a
rule automatically when a default source changes.

Manual rules keep personal-threshold-info-v1 and original behavior. New HC rules
use proposed policy `personal-threshold-info-hc-v2`, require explicit reviewed
policy version and start disabled. Existing units, technical bounds validation,
INFO/referenceOnly, <=24h freshness and 24h persistent cooldown apply. There
are no medical defaults, WARNING/CRITICAL, resting-state assumptions, missing-
measurement alerts, LLM decisions or retrospective alert generation.

New rule responses add `source` and `policyVersion` to the current rule view;
sourceType reflects the actual binding. New alert views keep current fields,
with evidence extended by connectionId/sourceApp/sampleKey (null for manual).
HC evidence.sourceId is the server import ID, sourceVersion its version, and
measuredAt the exact nine-digit sample time. sampleKey is a stable opaque digest
of record ID, version, sample ordinal and exact timestamp; it is not an SDK ID.

Evaluate actual HR samples in time order, no averaging into fabricated VitalSign
rows. Dedup `(owner,rule,ruleVersion,sourceKind,sourceId,sourceVersion,sampleKey)`.
No event before rule effectiveAt or beyond freshness/now can trigger. Within
cooldown keep original immutable evidence, advance lastObservedAt only for a new
eligible observation, and never create another notification for a replay.

Health Sync mutations atomically invalidate prior HC evidence on changed/deleted
source versions. Tombstones immediately mask deleted evidence. Evaluators re-read
active owner, connection/consent, current rule, record version and complete stream
coverage with no open snapshot before publishing. Completion enqueues a durable,
bounded scan; see ADR/DB proposal. Partial/aborted snapshots cannot publish alerts.
Connection/scope loss invalidates affected HC conclusions with the v2-only reason
SOURCE_UNAVAILABLE and suppresses notifications; history remains private and
retained under CCR-008. Reconnect does not reset cooldown or reactivate evidence.

All alert writes retain Idempotency-Key UUID, expectedVersion/CAS, replay digest,
owner-404 and current rule-policy errors from CCR-012. New v2 operation names
namespace their receipts, so a v1 retry cannot execute a v2 mutation. Manual
resources appearing through both views retain one ID and one set of rules,
evidence, cooldown and revisions. Legacy contractVersion=null alerts stay excluded.

Notifications keep generic lock-screen text, account+alert dedup, live validity/
freshness checks, explicit Android permission and cancellation limitations.
There is no push/background-delivery promise or automatic threshold selection.

New error for these paths only: 422 HEALTH_DATA_SOURCE_UNAVAILABLE when an owned
connection/source cannot support a requested binding/operation. Foreign or missing
connection IDs remain uniform 404. Existing errors and enum sets on released
paths are unchanged. Register the new code in contract/OpenAPI/fixtures/tests
with implementation, after approval.

## 5. Delivery and review gates

No migrations are generated/applied before approval. Once approved, update the
integration contract/changelog, generated OpenAPI, typed fixtures/mocks and tests
together with implementation. Do not put proposed endpoints into released
OpenAPI early. Architecture/security/privacy and local migration approval are
requested as one package; no dependency or production rollout is included.

Required compatibility tests prove old manual APIs, v1 alerts, source/time/unit
semantics, snapshots/receipts, reports and AI consent remain unchanged. INT-01–12
also cover namespace collisions, nanosecond sample identity, timestamp ties,
overlap, bounded totals, policy/source invalidation, worker restart, source revoke
before publication, protected historical PDFs and changed AI preview rejection.

Backend approval: **CONFIRMED**. Android approval: **CONFIRMED**. See authorization above.
