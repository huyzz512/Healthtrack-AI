# ADR-010: Activity history and explicit single-source goal progress

## Status

**ACCEPTED — 2026-12-05**. Backend/Android/architecture/security/privacy approval
confirmed by the user: “Cả hai đã duyệt, gồm migration local”, for the named
CCR-009 / DB-ACT-001 / ADR-010 package. Related [CCR-009](../../governance/contract-changes/CCR-009-activity-goals.md)
and [DB-ACT-001](../../database/proposals/DB-ACT-001-activity-goals.md).
Complements ADR-009; it does not reopen or rename CCR-008/DB-P6-001.

## Context

BA UC-16–18 requires personal goals, actual-source workout history and suggestions
that never count as completed activity. Foundation ActivityModule is empty, while
Health Sync now owns a typed import store. A copied EXERCISE record could appear
twice, and raw observations may overlap even when their source IDs differ.
Missing values and incomplete sync cannot be treated as zero or complete progress.
The original roadmap's phase numbers differ from the name used for Health Connect
in the latest work; this task is identified by feature/UC rather than renumbering it.

## Decision

1. Keep manual WorkoutSession and imported Health Sync observations in their
   owning modules. Federate read-only history via exported authorized application
   queries. Detail links target the original resource; no shadow workout/projection.
2. Bind each managed goal to one immutable source policy: USER_INPUT or one owned
   HC connection/app. Never auto-add manual/HC, apps, devices or historical installs.
3. Calculate observed progress under one authorized account transaction. Repositories
   access only their tables; an exported Health Sync read interface provides
   source choices, eligible EXERCISE/STEPS and coverage with exact integer instants.
   The interface validates principal/owner and shares the authorized transaction
   context; it never performs SDK reads or trusts a request userId.
4. Use session interval union for elapsed minutes, explicit per-source identities
   for session counts, and fully contained nonconflicting intervals for scalar
   sums. Surface ambiguity/missing/crossing/coverage states with null progress,
   not heuristic splits or invented totals. This is a declared observed-source
   calculation, not Health Connect's priority-based cumulative total.
5. Store immutable goal configuration revisions. Target changes affect current/
   upcoming applicable period, not earlier closed periods. Type/source/timezone/
   period/start are immutable. Ended goals remain history; pause does not erase
   observations. Exact source event time and calendar-day timezone semantics stay explicit.
6. Suggestion delivery is clearly labeled MOCK with user-chosen duration/intensity
   and a fixed demo catalog. Accepting saves interest only; it never creates a
   workout/changes a goal. Real rules/catalog/personalization remain a separate
   review. No LLM, medical-profile reads, provider dependency or external context.
7. Preserve all legacy values and mark missing configuration/provenance. Add
   only reviewed metadata, enum value, revisions and indexes; no resets, purge,
   guessed source/timezone or reinterpretation of old enum values.

## Alternatives

| Alternative | Assessment |
|---|---|
| Project imports into WorkoutSession | Duplicates ownership, reconciliation and precision; rejected for this task |
| Sum every source | Identity dedupe cannot resolve semantic overlap; rejected |
| Let Android submit trusted progress | Weak authorization/auditability and difficult corrections; rejected |
| Hardcode one preferred app/device | Ignores explicit source choice/account binding; rejected |
| Store current totals on goals | Stale after source/manual edits/deletes; calculate through owning interfaces instead |
| Treat no observations as zero | Conflicts with UC-16 E3 and missing-data semantics; rejected |
| Return a mock as personalized advice | Misrepresents validation and safety evidence; always label mock |
| Reuse Health Connect SDK aggregate on Backend | SDK is Android-local; any future aggregate-result transport needs separate approval |

## Consequences

Costs include an additional revision table, nullable legacy/ambiguity states and
a new read interface within Health Sync. Some HC scalar windows intentionally
have no numerical progress until the source scope is complete/unambiguous.
No imported kcal/distance goal is supported without the corresponding payloads;
manual goals provide those metrics. This limitation must be visible on Android.

Benefits: corrections/deletes remain at the source, actual intervals retain
precision, retries remain deterministic, and partial progress cannot masquerade
as successful complete activity. Future analytics/reporting can consume Activity's
exported query interface; they cannot query either module's tables directly.

## Security, privacy and acceptance

Principal ownership and live session checks apply to all reads/writes. Same-owner
goal child FKs protect suggestions/revisions. Private logs redact query/body/source
metadata and arbitrary suffixes. Retained data has no new purge/retention policy.
No OS permission, background sync or external AI-consent boundary is changed.

Review exact DTOs/units/DST/source-policy/legacy behavior in CCR-009. Verify
preservation, >one-page scans, overlap/time boundaries, source revocation/deletes,
CAS/rollback/retry and mock labels under ACT-01–12. Existing dependency audit
blocker requires a separate approved remediation; no green CI/security claim
until it is resolved. This ADR alone authorizes no code/schema/migration.
