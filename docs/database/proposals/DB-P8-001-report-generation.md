# DB-P8-001 — Report metadata and durable generation attempts

Status: **APPROVED — 2026-12-05; additive migration rehearsed and applied locally**.
Owner: Backend; Backend + Android + architecture/security/privacy review required.
Related: [CCR-010](../../governance/contract-changes/CCR-010-analytics-reports.md),
[ADR-011](../../architecture/decisions/ADR-011-analytics-private-reports.md),
[plan](../../development/phase-8-proposal.md).

Backend/schema approval: **APPROVED**.
Android contract approval: **APPROVED**.
Security/privacy/worker grant approval: **APPROVED**.
Migration creation/local application after tests: **APPROVED**.
Evidence: user confirmed “Cả hai đã duyệt toàn bộ, gồm dependency/PDF và migration local”
for CCR-010 / DB-P8-001 / ADR-011 / DR-002. Production/purge are not included.

## Baseline and preservation

Report has owner, UTC periodFrom/periodTo, string-array selectedSections,
ReportStatus, nullable storageKey, aiSummaryIncluded, errorCode and audit times.
All original fields, values, indexes, enum values and owner FK remain unchanged.
No coercion of legacy sections/time/status/AI markers or guessed timezone/query.
Read-only local preflight 2026-12-05: verified localhost/healthtrack/public, eight
applied migrations, reports count=0, with_storage=0, generating=0. This does not
prove production empty and does not authorize dropping old columns.

## Additions to Report

| Field | Proposed definition |
|---|---|
| version | Int NOT NULL DEFAULT 1; >0; CAS on visible changes |
| contractVersion | Int nullable; new managed rows=1, null legacy |
| idempotencyKey | UUID nullable; unique(userId,idempotencyKey) |
| creationDigest | char(64) nullable; normalized original input SHA256 |
| timezone | varchar(100) nullable; managed IANA/UTC |
| request | JSONB nullable; strict CCR-010 query and includeAiSummary=false only |
| updatedAt | timestamptz(6) NOT NULL DEFAULT now(); @updatedAt |
| requestedAt, startedAt, dataAsOf | timestamptz(6) nullable |
| attemptNumber | Int NOT NULL DEFAULT 0; managed creation=1 |
| contentType | varchar(100) nullable; managed READY application/pdf |
| byteCount | Int nullable; managed READY 1..10000000 |
| sha256 | char(64) nullable; managed READY artifact bytes digest |

Keep generatedAt/storageKey existing. New managed periodFrom/periodTo are the
UTC half-open boundaries derived from inclusive request dates/timezone. Selected
sections are mirrored from strict request; no arbitrary client JSON or source
payload is accepted. Preserve original creationDigest forever even after retries.
request contains only selected section/source/goal IDs and range configuration,
not measured values, mood/food notes, medical contents or aggregate snapshots.

Conditional contractVersion=1 checks: positive bounded version/attemptNumber,
nonnull valid shape for request/timezone/requestedAt, ordered time range,
includeAiSummary=false and aiSummaryIncluded=false. READY requires generatedAt,
dataAsOf, approved MIME, storageKey, positive bounded bytes and lowercase SHA256,
with null errorCode. Non-READY must not expose current published content metadata.
Checks explicitly preserve legacy with contractVersion IS NULL; unsupported
versions rejected. Retry key/digest must both be null or both present; no SQL
three-valued null loophole. New request validation remains application-owned.

Unique(id,userId) enables same-owner child FK. Keep storageKey unique. Add worker
and owner/status/time indexes only as justified by actual query plans; candidate
indexes (status,requestedAt,id), (userId,status,createdAt). Do not add precomputed
health totals, cross-module data copies or direct FKs into Auth session tables.

## New ReportGenerationAttempt

| Field | Definition |
|---|---|
| id | UUID PK |
| userId, reportId | UUID NOT NULL, FK (reportId,userId) → Report(id,userId), RESTRICT |
| number | positive Int; unique(reportId,number) |
| operation | varchar(10), CREATE or RETRY |
| requestKey, requestDigest | UUID and char(64), NOT NULL; immutable retry receipt input |
| requestedFamilyId | UUID NOT NULL, server-derived session-family reference, not a bearer token |
| authorizedUntil | timestamptz(6) NOT NULL, original verified access expiry |
| status | existing ReportStatus NOT NULL; no new shared enum |
| leaseToken | UUID nullable, server-generated claim/fencing nonce |
| leaseExpiresAt | timestamptz(6) nullable, <=authorization expiry and 60s claim deadline |
| candidateStorageKey | varchar(512) nullable unique; owner/report/attempt-specific private object |
| errorCode | varchar(100) nullable; allowlisted sanitized code |
| createdAt, startedAt, finishedAt | timestamptz(6), created required, others nullable |

Unique(userId,reportId,operation,requestKey) separates CREATE/RETRY key scopes.
Index(status,leaseExpiresAt,createdAt) for claims and interrupted work. FKs/checks
require equal owner, ordered times and appropriate lease/status/finalization
shape. No tokens, account contacts, raw measurements, PDF bytes or snapshot JSON.

Create Report and first attempt in one owner transaction. Retry atomically checks
version/status, increments attemptNumber, clears published metadata and appends
a new immutable request receipt. No mutation of old receipt input or original
Report digest. No circular active-attempt FK; current attempt is fenced by report
attemptNumber plus attempt ID/lease token in every status publication CAS.

Worker claims with transactional row locking/SKIP LOCKED through Reports's own
repository. Account/source authorization is through Auth/exported interfaces,
not Auth table access. Expired worker or recovered process cannot mark READY for
an obsolete attempt. Expired grant/lease produces FAILED; retries are explicit.

## Objects, lifecycle and retention

Aggregate source data exists in memory for one attempt, then in the selected
private PDF only. PostgreSQL retains configuration and metadata, consistent with
the storage foundation. Candidate key is unique per generation attempt; no
overwriting another attempt or existing READY artifact. Publish Report storage
metadata only after successful PDF upload, auth recheck and fenced CAS.
Stale/orphan attempt objects remain private and recorded; no automatic deletion,
purge, retention sweep or reassignment. OQ-005 must be resolved before production.
No data deletion is included in this proposal or requested local migration.

## Migration acceptance after explicit approval

1. Re-run local target/status/legacy preflight; capture counts/fingerprints for
   every old public table. Keep all eight existing migration files unchanged.
2. Generate only additive reviewed metadata/table/FK/check/index SQL. Do not
   create/apply a migration before schema approval.
3. Rehearse in isolated schemas with populated legacy Report rows, arbitrary
   sections, all four existing statuses, nullable fields, AI marker and µs times;
   compare every original column. New managed checks must not invalidate legacy.
4. Verify same-owner child FK, key scopes, request digest immutability, CAS,
   concurrent claim, failed finalization and stale worker fencing. Induce SQL/FK
   failure and demonstrate transaction rollback without row loss.
5. Run Phase 8 plus existing Jest/PostgreSQL/real-storage suites, required lint/
   typecheck/build, Prisma format/validate and OpenAPI checks.
6. Apply local only after explicit local permission and synthetic PASS; compare
   old counts/fingerprints, applied status and zero schema drift. Retain test
   schemas; no reset/drop/purge. Production needs separate approval/retention.

Implementation/rehearsal/local application complete: migration
`20261205040000_analytics_reports`; nine migrations current, zero drift.
All 35 old public tables retain counts/fingerprints. Legacy original Report
fields/statuses/AI flag/microseconds and attempt FK/check/rollback tests pass.
See the [handoff](../../development/backend-phase-8-handoff.md). Production and
Android/device/joint acceptance remain NOT VERIFIED; no reset or purge.
