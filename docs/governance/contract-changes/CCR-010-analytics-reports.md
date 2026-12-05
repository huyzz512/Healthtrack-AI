# [CONTRACT] CCR-010 — Dashboard, Analytics & Reports

Status: **APPROVED — 2026-12-05; Backend implemented/verified locally; joint acceptance pending**.

UC/Feature: Phase 8; UC-19/20.
Type: NON-BREAKING new APIs after compatibility review.
Current contract: aggregation/PDF boundaries only; Analytics/Reports modules empty.
Proposed contract: eight private operations, explicit-source daily series and
private generated reports with durable attempts and bounded authorization.
Reason: display real aggregates and export selected content without invented data.
Backend impact: exported read interfaces, analytics, reports/worker, PDF adapter,
auth internal job grant, storage, additive persistence and private HTTP/tests.
Android impact: dashboard/chart/source UI, report create/poll/retry/download/share.
Migration: [DB-P8-001](../../database/proposals/DB-P8-001-report-generation.md).
Backward compatibility: no existing route/DTO/shared enum changed; old Report
columns/rows/statuses retained; legacy metadata never silently upgraded.
Tests required: P8-01–14 in the [plan](../../development/phase-8-proposal.md).
Backend approval: **APPROVED**.
Android approval: **APPROVED**.

Architecture/security/privacy: [ADR-011](../../architecture/decisions/ADR-011-analytics-private-reports.md), APPROVED.
Dependencies/config/font: [DR-002](../dependency-reviews/DR-002-phase8-pdf-renderer.md), APPROVED.
Migration creation/local application: **APPROVED**. No production/purge permission.
Evidence: user confirmed “Cả hai đã duyệt toàn bộ, gồm dependency/PDF và migration local”
for the named CCR-010 / DB-P8-001 / ADR-011 / DR-002 package, its eight APIs,
session-authorized worker, pinned PDF/font dependencies and local migration after tests.

## 1. Operations and shared HTTP behavior

Prefix `/api/v1`; existing Bearer/live-account auth and object/list/error envelopes.
All responses/errors/downloads use Cache-Control: no-store and private path/query
redaction. Foreign/missing owner resources return the same 404 RESOURCE_NOT_FOUND.
Reject unknown fields/queries, duplicate query keys, invalid types and UUIDs with
400 VALIDATION_FAILED. JSON cap stays 100 KiB. No secrets or health payload logs.

| Method | Path | Success |
|---|---|---|
| GET | /dashboard | 200; one explicitly dated local day, independent section states |
| GET | /analytics/options | 200; sections/metrics/unit/source choices/capabilities |
| POST | /analytics/query | 200; stateless selected-series query; no Idempotency-Key |
| POST | /reports | 202; persist REQUESTED generation request |
| GET | /reports | 200; owned paginated report metadata/history |
| GET | /reports/{id} | 200; current metadata/status/content availability |
| POST | /reports/{id}/retry | 202; requeue FAILED report with a fresh authorization grant |
| GET | /reports/{id}/content | 200; bounded authorized application/pdf bytes |

Creation and retry require UUID Idempotency-Key. Immutable normalized-input SHA256
is scoped by owner+operation (retry also report ID). Same key/body returns current
report without duplicate work; changed body gives 409 IDEMPOTENCY_CONFLICT.
Retry body `{expectedVersion}`; only FAILED may retry. Stale version or invalid
transition: 409 RESOURCE_VERSION_CONFLICT. READY artifact is immutable; a different
selection/range requires a new report. A retry can capture newer source data and
must update dataAsOf; it never claims to be the same historical snapshot.

Report list: page=1..1000000/pageSize=1..100, defaults 1/20; optional existing
ReportStatus; order createdAt/id descending. Detail/retry/content accept no query.
At most 3 create/retry mutations/account/minute, including replays; excess 429
REPORT_RATE_LIMITED with Retry-After seconds. At most 10 queued/running requests
per account; excess 409 REPORT_QUEUE_FULL. Reads are not counted by this limiter.

## 2. Query request and source selection

POST /analytics/query fields: startDate, endDate, timezone, sections,
bodySource?, vitalsSource?, activitySource?, sleepSource?, goalIds?.
Report POST adds includeAiSummary (required false) to this same query shape.
Dates are real YYYY-MM-DD in years 0001..9999, inclusive local calendar range,
start<=end, <=366 dates. UTC boundaries must be representable; skipped local dates
fail 422 ANALYTICS_RANGE_INVALID. timezone is explicit canonical IANA/UTC, not a
numeric offset/ambiguous abbreviation. Daily buckets use actual calendar boundaries,
clip observations at server asOf and never extrapolate into future time.

sections is unique nonempty subset of BODY_METRICS/VITAL_SIGNS/ACTIVITY/NUTRITION/
MOOD/GOALS/SLEEP. Each selected source-based section requires its matching source
field; reject irrelevant source fields. NUTRITION/MOOD are local explicit journals.
GOALS requires 1..10 distinct owned goalIds; reject goalIds without GOALS.
Each source is exactly `{sourceType:"USER_INPUT"}` or
`{sourceType:"HEALTH_CONNECT",connectionId:"UUID",sourceApp:"known package"}`.
SLEEP requires HC. Resolve source only through its module's authorized interface.
No owner supplied by client. Unknown source/unsupported section-source combination
is 422 ANALYTICS_SOURCE_UNAVAILABLE; foreign connection/goal is 404. For a supported
section-source choice, individual metrics absent from the imported payload (for
example HC exercise kcal) have SOURCE_UNAVAILABLE/null without rejecting the
other supported metrics in that section.
Historical disconnected sources remain selectable but coverage is explicit.

Options response: `{data:{sections,metrics,sources,limits,capabilities}}`.
Metric entries: section,metric,unit,aggregation,sourceTypes. Source entries:
sourceType,connectionId?,sourceApp?,connectionStatus?,supportedSections,
supportedMetrics,coverage. Capabilities: aiSummary=false, comparison=false,
medicalAttachments=false, realPdfEnabled (server configuration, no provider keys).
Legacy unbound projections are not selected as a guessed HC connection.

GET /dashboard requires date/timezone and no other query. It queries the day
with USER_INPUT for body/vitals/activity and local nutrition/mood, plus up to 10
most recently created ACTIVE managed goals (goal ID tie-break). It explicitly
returns those source choices and goal count/limit; it never chooses an HC app or
merges imports automatically. HC/sleep visualization uses analytics options/query.
No mutation, report, source upload or AI call from dashboard reads.

## 3. Response, units, arithmetic and missing data

Query/dashboard envelope data: startDate,endDate,timezone,from,to,observedTo,asOf,
sections. Each section: section,state,errorCode nullable,series,goalPeriods,
observationCount,excludedCount. Dashboard also has date,goalSelection metadata.
Section state: AVAILABLE/NO_DATA/PARTIAL/SOURCE_UNAVAILABLE/LEGACY_UNSUPPORTED.
Goal periods exists only for GOALS; series exists for the other sections.

Series: metric,unit,source,aggregation,state,summary,buckets,coverage nullable.
Each bucket: date,from,to,observedTo nullable,state,observationCount,excludedCount,
value nullable,exactValue nullable,min nullable,max nullable,latest nullable,
latestAt nullable,counts nullable,latestMood nullable. Numeric state: AVAILABLE/NO_DATA/PARTIAL/
CONFLICTED/SOURCE_UNAVAILABLE/OUTSIDE_RANGE/LEGACY_UNSUPPORTED. An unavailable
numeric state has null scalar values; counts describe actual observations, not
fake measurements. Mood uses labeled counts and latestMood instead of value.
Summary uses the same metric quantities/counts over the selected interval.

Use integer/decimal rational arithmetic, exactValue as numerator/denominator
integer strings, denominator positive; display HALF_UP two decimal places.
Do not change stored/raw precision or sum displayed rounded daily means. Decimal
HC payloads use their canonical decimal representation for exact accumulation.
Unit/source mismatch is separated into distinct series or explicitly unsupported,
never silently converted. Do not compute a single “health score”.

| Section | Quantities and aggregation |
|---|---|
| BODY_METRICS | heightCm/cm, weightKg/kg, bmi/kg/m²; observation mean/min/max/latest, never sum BMI; HC weight/height remain separate, no guessed paired BMI |
| VITAL_SIGNS | heartRateBpm/bpm, systolic/diastolicMmHg/mmHg paired, bodyTemperatureCelsius/°C, oxygenSaturationPercent/%, respiratoryRatePerMin/breaths/min; observation mean/min/max/latest, no time weighting |
| ACTIVITY | steps/STEPS, elapsedMinutes/MINUTES, sessionCount/SESSIONS, distanceMeters/METERS, caloriesBurnedKcal/KCAL; exact one-source rules from CCR-009; selected HC STEPS is distinct from EXERCISE-derived quantities |
| NUTRITION | caloriesKcal/KCAL total explicit entry calories; no multiplication by portion; count by existing meal labels; no comparison to exercise kcal as net energy |
| MOOD | existing mood label frequencies, latestMood/latestAt; no numeric score/mean or clinical interpretation; notes excluded |
| GOALS | unique applicable daily/weekly periods via Activity interface, saved goal timezone/source/revision; existing goal-progress fields retained; ratio denominator only AVAILABLE periods |
| SLEEP | selected HC SLEEP interval union clipped to local day, elapsedMinutes/MINUTES only; no invented stage score, sleep quality or clinical advice |

HC raw identity dedup remains with Health Sync. Overlapping scalar/session records
follow CCR-009; overlapping HC sample identity/time domains are surfaced as
CONFLICTED when a unique contribution cannot be established. Heart-rate samples
are filtered by sample time, not only record start; repeated imports do not add
new samples. Source times keep ns and SQL comparisons preserve existing µs.
No data is NO_DATA/null, observed zero remains zero. Missing/invalid/ambiguous
inputs are counted and labeled; no nearest-value fill, interpolated line data,
implicit cross-source fallback or merging of legacy projections.

One query is bounded at 100000 candidate records and 100000 normalized samples/
observations total, plus <=3660 unique requested goal periods. Repositories scan
with cursors/count preflight, never only the first page. Budget/display overflow
fails 422 ANALYTICS_QUERY_LIMIT_EXCEEDED, without numerical truncated totals.
Individual source query failures produce SOURCE_UNAVAILABLE/errorCode and permit
other sections to render. Use infrastructure savepoints within the authorized
read scope; failed SQL must not poison later reads. Broken connection/global DB
failure remains 503 DATABASE_UNAVAILABLE; auth failures always abort the request.

## 4. Reports and authorization

Report fields: id,status,version,dataState,query nullable,includeAiSummary=false,
aiSummaryIncluded,createdAt,updatedAt,requestedAt,startedAt nullable,generatedAt
nullable,dataAsOf nullable,attemptNumber,errorCode nullable,contentAvailable,
contentType nullable,byteCount nullable,sha256 nullable,downloadPath nullable.
No storageKey, request digest/key, family ID, lease, credential or health snapshot
in metadata. downloadPath is the relative authenticated API route, never public URL.
Managed dataState=VALID; legacy=LEGACY_INCOMPLETE with nullable new metadata,
no inferred query/source/provider/AI provenance. Legacy retry/content returns
409 REPORT_NOT_READY until a separate upgrade policy exists; original rows stay.

REQUESTED → GENERATING → READY or FAILED. Worker claims durable attempts with
lease/nonce fencing, one active attempt/report. Max 60 seconds/attempt (also
clipped to the initiating access-token expiry); expired/interrupted work becomes
FAILED, requiring explicit retry. No automatic unlimited retry or silent stuck job.
Retry uses the current caller's live session and creates a new attempt. Existing
JWT claims, lifetimes, refresh/OTP/contact policy and other APIs stay unchanged.

Auth supplies a server-derived internal job grant with user/family/access expiry;
no token is persisted and no grant field is accepted from Android. Worker checks
account/live family and deadline before source reads, before storage and before
publishing READY. Expired/revoked work fails REPORT_AUTHORIZATION_EXPIRED and
cannot expose an artifact. Every download separately checks the current session.
Reports never query Auth tables directly.

Capture one minimized selected aggregate model through application interfaces
under an authorized account scope; record dataAsOf. Renderer/storage I/O occurs
outside transactions. No source reads by renderer, no source payload replication
into Report rows, no external AI or automatic medical-document embedding. Query
failure of any selected source fails the report rather than silently omitting it.
Quality states PARTIAL/CONFLICTED/NO_DATA are shown explicitly if other selected
data exists. No observations in all selected content fails REPORT_NO_DATA and
creates no empty PDF. READY bytes are immutable for that generation.

PDF uses fixed local templates, embedded approved Vietnamese fonts, descriptive
charts/tables and clear labels. No account email/phone/name, journal notes, food
names, arbitrary title/HTML, remote URLs/images/fonts, executable scripts or medical
certification. Include report ID, query/timezone, source/unit/aggregation, asOf,
created time, missing/conflict labels and “báo cáo ứng dụng, không phải chẩn đoán”.
Max 100 pages/10000000 bytes; exceeding limits fails REPORT_TOO_LARGE, never drops
pages/rows silently. Mock renderer cannot produce READY.

Content GET: application/pdf, attachment filename `healthtrack-report-{id}.pdf`,
Content-Length, nosniff and no-store. No range/signed/public URLs in this contract.
Bound storage read to max bytes, compare stored length/SHA256/MIME before sending.
Non-READY/legacy: 409 REPORT_NOT_READY; missing/corrupt/unavailable object:
503 REPORT_CONTENT_UNAVAILABLE. No silent state mutation or regen from GET.
No automatic deletion/retention sweep; uncommitted attempt artifacts stay private
and identifiable for later separately approved retention work (OQ-005).

## 5. Errors, exclusions and approval scope

New codes: ANALYTICS_RANGE_INVALID (422), ANALYTICS_SOURCE_UNAVAILABLE (422),
ANALYTICS_QUERY_LIMIT_EXCEEDED (422), REPORT_NO_DATA, REPORT_SOURCE_UNAVAILABLE,
REPORT_TOO_LARGE, REPORT_AUTHORIZATION_EXPIRED, REPORT_PDF_PROVIDER_UNAVAILABLE
(persisted generation failure codes), REPORT_CONTENT_UNAVAILABLE (503),
REPORT_RATE_LIMITED (429), REPORT_QUEUE_FULL (409). Existing REPORT_NOT_READY,
REPORT_GENERATION_FAILED, validation/auth/version/ownership/database codes retained.
Generation errorCode is sanitized from an allowlist, never exception text.
includeAiSummary=true: 422 REPORT_AI_SUMMARY_UNAVAILABLE (new code), no AI call.

This package needs both-owner review plus DB/ADR/DR approval. It does not approve
production deployment, deleting data/objects, changing old contracts, Android
libraries, alert thresholds, real AI, medical attachments or the baseline
cross-spawn remediation. Local migration and local PDF_PROVIDER activation must
be explicitly included in approval.

## 6. Synthetic request examples

POST /analytics/query; POST /reports adds `"includeAiSummary":false`:

```json
{
  "startDate": "2026-11-29",
  "endDate": "2026-12-05",
  "timezone": "Asia/Ho_Chi_Minh",
  "sections": ["BODY_METRICS", "ACTIVITY", "NUTRITION", "MOOD"],
  "bodySource": {"sourceType": "USER_INPUT"},
  "activitySource": {"sourceType": "USER_INPUT"}
}
```

Report request response (synthetic IDs, no storage address):

```json
{
  "data": {
    "id": "80000000-0000-4000-8000-000000000001",
    "status": "REQUESTED",
    "version": 1,
    "dataState": "VALID",
    "query": {
      "startDate": "2026-11-29",
      "endDate": "2026-12-05",
      "timezone": "Asia/Ho_Chi_Minh",
      "sections": ["NUTRITION", "MOOD"]
    },
    "includeAiSummary": false,
    "aiSummaryIncluded": false,
    "createdAt": "2026-12-05T05:00:00.000Z",
    "updatedAt": "2026-12-05T05:00:00.000Z",
    "requestedAt": "2026-12-05T05:00:00.000Z",
    "startedAt": null,
    "generatedAt": null,
    "dataAsOf": null,
    "attemptNumber": 1,
    "errorCode": null,
    "contentAvailable": false,
    "contentType": null,
    "byteCount": null,
    "sha256": null,
    "downloadPath": null
  }
}
```
