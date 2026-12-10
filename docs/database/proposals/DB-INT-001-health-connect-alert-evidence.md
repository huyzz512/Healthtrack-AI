# Implementation authorization — 2026-12-08

The user answered “triển khai” to the explicit request to approve CCR-013 / ADR-014 / DB-INT-001 for both Backend and Android, including architecture/security/privacy decisions and additive local migration after rehearsal. Implementation is authorized. Verification and device acceptance remain in progress; this is not a production rollout approval.

# DB-INT-001 — Source-aware alert evidence and HC scan outbox

Status: **APPROVED; REHEARSED AND APPLIED LOCALLY**, 2026-12-08. Migration status and schema drift pass. Isolated old-column preservation and the live 36-record fixture comparison pass; the full public before/after fingerprint is NOT VERIFIED because the baseline capture failed before application.
Related: [CCR-013](../../governance/contract-changes/CCR-013-system-wide-health-data.md),
[ADR-014](../../architecture/decisions/ADR-014-system-wide-health-data.md).

The new history APIs do not require copied observations or new measurement tables.
Database work is needed for durable HC heart-rate alert processing. Existing v1
schema constrains contractVersion=1, rule uniqueness to owner+metric, and queue/
evaluation identity to source UUID/version without a source kind or sample key.

## Proposed additive metadata

| Owned table | Change |
|---|---|
| smart_alert_rules | Add sourceType (default USER_INPUT), nullable connectionId/sourceApp and sourceScopeKey (manual default). Replace partial owner+metric uniqueness with owner+metric+sourceScopeKey; retain one manual rule per metric |
| smart_alert_rule_revisions | New revisions snapshot binding/policy; old configuration JSON remains unchanged and resolves to manual |
| smart_alerts | Add nullable sourceKind, connectionId/sourceApp, sampleKey and exact measuredAtNs Decimal(30,0) for v2 evidence. Leave legacy/newly added columns null on contractVersion=null/v1 rows |
| smart_alert_source_changes | Add sourceKind default MANUAL_VITAL and persisted nextSampleIndex default 0; extend unique identity to owner+sourceKind+sourceId+sourceVersion |
| smart_alert_evaluations | Add sourceKind default MANUAL_VITAL and sampleKey default empty string; extend unique identity to owner+rule+revision+sourceKind+sourceId+sourceVersion+sampleKey |
| health_sync_streams | Add nullable lastCompletedSnapshotId, set only when an approved new implementation completes a snapshot |
| smart_alert_hc_scans (new) | Durable owner/connection/stream/snapshot reference, keyset afterRecordId cursor, status/attempt/lease/completed/error metadata and timestamps; unique owner+snapshotId |

sourceKind is private storage metadata MANUAL_VITAL or HC_HEART_RATE, not a new
DataSource enum. sourceScopeKey is `manual` or a fixed SHA-256 hex digest of the
HC connection/app tuple; every digest lookup also verifies the original tuple.
Do not hash clinical values into rule identity. HC sampleKey is a fixed digest
of source import ID/version/sample ordinal/exact time; evaluation identity includes
its source kind and version. Keep exact sample time separately in v2 evidence.

## Constraints, indexes and compatibility

- Keep all source IDs owner scoped. HC rules/scans use owner+connection/stream/
  snapshot composite foreign keys where available. Validate sourceApp and allowed
  HEART_RATE through Health Sync, not a client owner ID or cross-table repository.
- Rule check: USER_INPUT has null HC fields/manual scope key; HEALTH_CONNECT
  requires connection/app/digest and metric=heartRateBpm. At most six manual plus
  six HC rules is enforced under the existing account lock in the application.
- Replace smart_alert_v1_shape with a compatibility check that preserves its v1
  branch and adds v2 INFO/evidence/source metadata requirements. Existing legacy
  CRITICAL rows remain untouched. No new shared severity/status enum values.
- Existing manual queue/evaluation rows get safe metadata defaults only. Their
  old identity lookups map to MANUAL_VITAL and empty sampleKey. Keep old worker
  behavior for manual jobs and route HC jobs explicitly after the code upgrade.
- Cursor/attempt/status/lease checks bound both scan and sample work. HC scan
  states: PENDING, PROCESSING, COMPLETE, SUPERSEDED, FAILED. A COMPLETE scan means
  its bounded pages were enqueued, not that every sample created an alert.
- Add indexes for owner+sourceKind+sourceId invalidation, binding lookup, scan
  status/lease, and import `(owner,stream,id)` keyset access if the existing query
  plan cannot use a current index. Document EXPLAIN before adding an extra index.
- HC exact event time stays in Decimal/JSON with nine-digit formatting. Never
  move it into the legacy timestamptz(6) measuredAt field or round before dedup.
- Rule cooldown table remains keyed by rule identity. Editing bounds, ack/dismiss,
  reconnect and preference changes do not reset suppression. Existing mutation
  receipts remain valid; new operation names namespace v2 receipt keys.
- Old APIs filter manual bindings/v1 alerts, so legacy Android clients never
  receive HC rule/evidence fields or new v2 invalidation reasons by surprise.

The stream completion pointer and scan outbox commit with snapshot completion.
The source invalidation hook commits with an import update/tombstone. Scanner
cursor movement and source-job enqueue are atomic; worker claims use short CAS
and lease nonces without holding a job lock while waiting for the account lock.
Only IDs/version/cursors are stored in queues, never raw HR values or payloads.

## Rehearsal and local migration gate

No reset/drop/purge, no removal of old migrations, no import backfill into manual
tables and no deletion of the 36 demo or three earlier fixtures. Replacing an
index/check must preserve all released constraints for legacy/v1 data.

After dual approval: generate reviewed additive SQL; rehearse in an isolated
database/schema; fingerprint the old projection of every existing table, including
manual rules/revisions, alerts, queue jobs, cooldowns, receipts, imports, streams
and snapshot history. Verify no old fields/row counts changed. New metadata
defaults are compared separately, rather than hiding old-column differences.

Tests must include v1 queued work recovery after migration, v1 receipt replay,
rule binding uniqueness, UUID collisions across source kinds, identical sample
timestamps with different ordinals, version edits/deletes, lease recovery and
source revoke/worker races. Update legacy query adapters and Prisma composite
unique names together; never disable a test to make the schema pass.

Then run Prisma format/validate, migration rehearsal and relevant PostgreSQL
integration suites before applying locally. Record Prisma migration status and
schema drift. An old binary must not be run against new HC queue work; deployment
ordering requires updated workers before activating v2 rules. Production rollout
and retention cleanup remain outside this local proposal.

Database/security/privacy approval and local migration authorization: **CONFIRMED** by the explicit package authorization above.
