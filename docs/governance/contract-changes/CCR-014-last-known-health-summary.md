# [CONTRACT] CCR-014 — Last confirmed health summaries

Status: APPROVED — implemented; automated checks and connected-phone smoke pass,
2026-12-08. Full device/network/access-loss acceptance matrix is NOT VERIFIED.

The user explicitly selected “Phê duyệt và triển khai CCR-014” for both Backend
and Android after reviewing this concrete proposal. Implementation is authorized.

```text
UC/Feature: Overview / shared health summaries
Type: Additive response field; compatibility review required
Current contract: Analytics returns no numeric summary for an incomplete window
Proposed contract: Optional nullable lastKnownSummary on AnalyticsSeriesDto,
  containing an existing AnalyticsBucketDto calculated through verified coverage
Reason: Keep previously observed values visible with their actual update time
Backend impact: Reuse owned Analytics/Health Sync reads and existing calculators;
  calculate a separate confirmed snapshot without changing current summary/state
Android impact: Display current available summary, otherwise lastKnownSummary;
  show "Lần cập nhật gần nhất: ..." using that summary's observedTo
Migration: None
Backward compatibility: Existing fields/states/null behavior remain unchanged;
  old Android ignores the added field; Reports/AI/Goals retain current semantics
Tests required: Coverage cutoff, ownership, source scope, conflicts, missing data,
  snapshot invalidation, interval handling, Android refresh/account fences
Backend approval: CONFIRMED by explicit user approval, 2026-12-08
Android approval: CONFIRMED by explicit user approval, 2026-12-08
```

## Exact response and selection behavior

Add `lastKnownSummary?: AnalyticsBucketDto | null` to an analytics series. It
describes the same selected `from`/`to` window, but its `observedTo` is capped at
the smaller of current observedTo and that stream's verifiedTo. Never label it
as a complete total through the present. Its observationCount, value, exactValue
and other numeric fields use the existing server calculators, with no Android
sum or inferred interval splitting. Existing summary and state are untouched.

Return a last-known bucket only if coverage starts at or before the selected
window, the capped interval is nonempty, and the existing calculator returns
AVAILABLE. Missing streams, inactive/disconnected/revoked sources, an open
snapshot, incomplete coverage, conflicts or excluded invalid observations do not
produce a fallback total. Never combine sources or use another account's data.
Deletion and current source versions are respected on every read: last known is
not permission to resurrect deleted or unauthorized observations.

For manual/current AVAILABLE series, Android uses summary and the existing
response asOf. For an incomplete Health Connect series, Android may use the
server's lastKnownSummary and label its observedTo in the device timezone as
"Lần cập nhật gần nhất: dd/MM/yyyy HH:mm". The selected seven-day window remains
visible. With neither current nor last-known numeric data, show the real empty
or unavailable state. During a refresh retain a displayed value only for the
same authenticated account, source and date window, and clear it on access loss.

## Ownership, privacy and validation

Analytics continues to call application interfaces; it never queries another
module's tables. No new cache, database column, dependency, permission, provider,
medical interpretation or external AI call is introduced. The new fallback is
for display, not trusted goal progress, reports, AI facts, or alert evaluation.

Update the integration contract, changelog, generated OpenAPI, mocks and tests
together after both approvals, per collaboration-rules.md. Verify Backend
lint/typecheck/unit/build/OpenAPI and relevant integration cases; verify Android
unit/lint/debug assembly and the connected-phone display.

## Verification and local delivery

Backend lint, typecheck, build, 369 unit tests and OpenAPI check pass. The existing
Phase 8 isolated PostgreSQL suite passes all 34 cases, including the new confirmed
cutoff and compatibility/owner/open-snapshot/deletion cases. The separate owned
health-data integration suite passes all 14 cases, including immutable PDF and
consented mock-AI behavior; paid provider calls are zero.

Android debug assembly, 156 unit tests and lint pass (zero errors, 29 warnings).
The debug APK and updated local Backend are running for the connected Samsung.
Phone smoke shows 44,900 steps and 49 hours for the selected seven-day window,
with "Lần cập nhật gần nhất: 08/12/2026 14:15" instead of a missing-data placeholder.
These are synthetic-source totals through verified coverage, not medical data.

The user also requested a cleaner Profile measurement section. The phone now
shows compact weight/height/heart-rate cards with units, observation time and a
friendly source label, without raw sample counts or application package names.
