# ADR-011: Authorized analytics and private report generation

## Status

**ACCEPTED — 2026-12-05**. Backend/Android/architecture/security/privacy approval
confirmed by the user: “Cả hai đã duyệt toàn bộ, gồm dependency/PDF và migration local”.
Related [CCR-010](../../governance/contract-changes/CCR-010-analytics-reports.md),
[DB-P8-001](../../database/proposals/DB-P8-001-report-generation.md),
[DR-002](../../governance/dependency-reviews/DR-002-phase8-pdf-renderer.md).
No previous approval is extended automatically to reports, dependencies or jobs.

## Context

UC-19 requires real aggregates with units/source/time, appropriate arithmetic and
honest missing/error states. UC-20 exports only selected content with authorized
private access. Existing modules own their records; Analytics/Reports are empty,
and the Foundation PDF renderer is a placeholder. The roadmap suggests persisted
REQUESTED/GENERATING/READY/FAILED states, restart recovery and Android polling.
Auth currently exposes userId/familyId only; queued jobs cannot assume that a
request's authorization remains valid after access expiry or family revocation.

## Proposed decision

1. Analytics calls exported application read interfaces of Body Metrics, Vitals,
   Nutrition, Mood, Activity and Health Sync. Those services validate an opaque
   Auth-authorized account scope and return minimized typed values/provenance.
   Repositories query only their owning tables; no cross-module Prisma joins.
2. One selected account query runs under the existing serialized account unit
   of work, bounded scans and a shared asOf. Add an infrastructure savepoint
   operation per section, executing section reads sequentially on that transaction,
   so failed SQL can roll back locally and surface a source
   error without poisoning other sections. This operation contains transaction
   control only, not module-table queries. Global connection/auth failure aborts.
3. Reuse CCR-009's exact source/time/interval rules and immutable goal revisions.
   Other metrics use appropriate observation means/extrema/latest, calorie sums
   or categorical counts. Never average mood, sum BMI, invent HC BMI, merge raw
   apps or reinterpret session elapsed time as intensity/sleep-quality scoring.
4. Analytics is stateless. Reports persist request configuration and immutable
   attempt receipts, not raw health rows or aggregate snapshots in PostgreSQL.
   A worker captures a selected aggregate model in memory with dataAsOf, then
   leaves the transaction for local rendering/private storage. READY content is
   immutable; retry of FAILED may capture newer data and records the new asOf.
5. Use a PostgreSQL-backed attempt/lease queue within the modular monolith, no
   Redis/queue SDK. A Nest lifecycle worker polls every second, bounded worker
   concurrency=1 per process. Claim uses row locking/SKIP LOCKED, report attempt
   number and a random lease token. Deadline <=60s and the authorizing access
   expiry. Expired/interrupted attempt becomes FAILED, no infinite auto retry.
6. Auth mints an internal report-job grant from verified JWT claims, carrying
   owner/family/accessExpiresAt. Extend only the internal authentication result
   as needed; existing JWT claims, lifetimes, wire DTOs and other endpoint behavior
   remain unchanged. Never accept grant fields from Android or store a token.
   An exported Auth job authorization checks deadline plus live family/account
   before source reads, before upload and before READY publication. Download uses
   a fresh current session and rechecks after bounded storage read before send.
   Reports may mark their own expired attempt FAILED without reading health data;
   they may not read Auth's tables or manufacture a valid authorization scope.
7. Bind approved local PdfKitRenderer only when PDF_PROVIDER=pdfkit. Preserve
   mock as the default configuration, but mock cannot produce a READY health
   report. Templates/fonts are fixed local assets with license/checksum tracking;
   no URLs, HTML, user-selected paths, external commands or AI context. Bounded
   pages/bytes/time and a minimal model limit memory/CPU exposure.
8. Store files under an owner/report/attempt-specific private key. Check stored
   length/hash/MIME on download through the API. Fenced CAS prevents stale workers
   publishing another attempt's bytes. No permanent/public/signed URL is returned.
   Unpublished orphan objects remain private and recorded; do not delete existing
   objects or enable retention cleanup under this task. OQ-005 remains open.
9. Exclude medical files, notes, food names and account contacts from the model;
   include only selected aggregates, source/unit/time/quality metadata and report
   ID. AI summary/attachments/alert narrative require their own approved modules;
   includeAiSummary=true is explicitly unavailable, never silently ignored.

## Alternatives

| Alternative | Assessment |
|---|---|
| Analytics reads all Prisma tables directly | Violates module ownership; rejected |
| Android submits trusted totals or PDF | Weak server provenance/ownership; rejected |
| Add all HC/manual sources | Duplicate/overlap ambiguity; rejected |
| Read only first page for charts | Incorrect totals; bounded cursor scans instead |
| Render PDF inside the account transaction | Holds locks over CPU/storage and impairs rollback; rejected |
| Return Foundation mock bytes as a report | Does not satisfy UC-20; rejected |
| Add Chromium/HTML renderer | Higher runtime/native/image/network surface than needed; not proposed |
| Add Redis/Bull queue | Additional infrastructure/dependency not needed for local monolith |
| Continue job indefinitely after logout/expiry | Conflicts with UC-20 E4; bounded server grant/recheck instead |
| Persist aggregate snapshots in Report JSON | Duplicates sensitive values beyond metadata foundation; in-memory model instead |
| Guess retention/delete orphan objects automatically | OQ-005 unresolved; explicit separate approval required |

## Consequences and acceptance

Costs: additional read interfaces and savepoint control, attempt persistence/worker,
auth grant boundary, PDF dependency/font distribution and explicit null/error UI.
Current reads serialize per account; limits/timeouts are technical bounds rather
than throughput claims. Worker restart/expiry can require explicit user retry.
Preview and later report can differ if source data changes; dataAsOf makes this
visible rather than implying a historical snapshot that was never persisted.

Benefits: source modules retain ownership, original health data is unchanged,
publication is fenced and private, expired sessions cannot authorize background
data access, and missing/ambiguous information is labeled. No production security,
medical validity, regulatory compliance or full Android acceptance is implied.

Validate P8-01–14: precise aggregates/time/source/limits, section failures,
authorization at every transition, concurrent/failed/restarted/stale worker,
legacy migration preservation, actual PDF/private storage and Android viewer/
FileProvider/offline/account isolation. Existing audit blocker must remain visible;
no green CI claim until it is resolved through approved dependency remediation.

Backend implementation/local evidence: [Phase 8 handoff](../../development/backend-phase-8-handoff.md),
485 tests PASS, nine migrations with zero drift and all 35 old table fingerprints
preserved. P8-14, independent Android PDF viewer and hosted Linux remain unverified;
baseline audit and production retention/shared-limiter decisions remain open.
