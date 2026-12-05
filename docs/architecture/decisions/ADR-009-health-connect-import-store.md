# ADR-009: Typed Health Connect import store and bounded foreground sync

## Status

**ACCEPTED — 2026-12-05**. Backend/Android/architecture/security/privacy approval
confirmed by the user for CCR-008 / DB-P6-001 / ADR-009, including local migration:
“Cả hai đã duyệt, gồm migration local”. Complements accepted ADR-004; it does not
supersede its ownership rules. Backend implementation and Android acceptance
are tracked separately.

## Context

UC-14 requires permission-scoped Health Connect import and repeat sync with
provenance and no duplicate creation. Current manual APIs are not an ingest
contract: separate height/weight measurements cannot be silently combined, and
heart-rate samples/sleep stages do not fit a single manual vital row. Foundation
HealthSyncRecord is metadata, not a full typed observation store. Sources can
change/delete records; permissions, history windows and Changes tokens can change.

## Decision

1. Start with foreground, user-triggered, one-way reads and explicit Backend
   upload consent. Android owns SDK availability/grants/read/checkpoints/cache;
   Backend owns authenticated scope, validation, identity and persistence.
2. Keep six strictly typed imported payloads in Health Sync's own store, with a
   read-only source-aware UI and exported query interface. Do not simultaneously
   project to existing BodyMetric/VitalSign/WorkoutSession tables in Phase 6.
3. One ACTIVE connection per account, scoped to an app-generated installation
   binding. Namespace identity by connection/type/source record ID. Reconnect
   under the same binding is distinct from reinstall/new phone. No automatic
   cross-device or cross-app similarity merge.
4. Ordered per-type streams and immutable idempotency receipts prevent retry
   duplication. Track source modification time, explicit tombstones and bounded
   snapshots; never equate permission/read failure with an empty dataset.
5. Import a bounded readable initial history, then Changes. Token expiry triggers
   a complete comparable-window reconciliation before absence deletion. Outside
   that scope retain data with uncertain freshness. No reset/delete-and-reimport.
6. Do not calculate unified daily steps/sleep/workout totals from raw overlapping
   sources in this phase. Future aggregation must define source priority and
   Health Connect aggregate semantics under a separate approved contract.
7. Minimize metadata, preserve source time precision, encrypt local queue/tokens
   using existing platform APIs, and fence requests after consent/account changes.
   Backend cannot cryptographically attest an Android permission from the payload.

Detailed approved limits, DTOs and lifecycle semantics live in
[CCR-008](../../governance/contract-changes/CCR-008-health-connect-sync.md) and
[DB-P6-001](../../database/proposals/DB-P6-001-health-connect-sync.md).

## Alternatives and tradeoffs

| Alternative | Assessment |
|---|---|
| Direct ingestion through existing manual POST routes | Rejected: contract rejects imported ownership/source fields; sparse observations and series would be altered/lost |
| New cross-module projection adapters now | Possible later, but needs separate ownership-safe transaction/projection semantics and extra contract changes |
| Generic raw SDK JSON log | Rejected: unstable schema and excess sensitive metadata; typed minimal fields are preferable |
| Backend calls Health Connect | Rejected by ADR-004; device-local permission boundary |
| Background/continuous import immediately | Deferred: adds permission, scheduler and lifecycle acceptance scope not required by UC-14's manual sync flow |
| Automatic sum across sources/devices | Rejected for this phase: record identity dedupe cannot solve overlapping observations |

## Consequences

Costs: six new server tables, local queue/crypto migration and a distinct imported
record UI. Imported values will not appear in existing manual measurement APIs
or dashboard totals automatically. Later modules must deliberately consume the
exported interface; they must not duplicate or query the import tables directly.
The old Foundation metadata table remains intact and needs an explicit future
decision if it is ever retired. No production retention/purge policy is inferred.

## Impact

Backend Health Sync/Auth interface boundary, new private API contracts and
Prisma tables; Android Health Connect reader/UI, account-scoped local migration
and encryption; integration/OpenAPI/privacy/CI tests. No released manual health
API or accepted ADR is replaced. Source precision, consent and retention choices
were approved through shared review in CCR-008/DB-P6-001.

## Acceptance and approval

Both owners' architecture/security/privacy approval is recorded above. Validate
SDK 1.1.0 feasibility, bounded large-record behavior,
nanosecond round-trip, receipt/snapshot concurrency, local key failure and device
permission flows. The [Phase 6 plan](../../development/phase-6-proposal.md) defines
HC-01–HC-12. The current critical dependency audit finding must be resolved through
its own dependency review before CI/security closure, without bypassing gates.

No code, migration, library addition or provider selection is authorized merely
by drafting this ADR. Production deployment, historical purge, medical alerting
and AI use remain outside this proposal.
