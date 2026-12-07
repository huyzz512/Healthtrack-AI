# DB-P10-001 — Versioned personal rules and smart-alert evidence

Status: IMPLEMENTED/APPLIED LOCALLY under D-040, 2026-12-07.
Android review/joint acceptance pending.
Related: [CCR-012](../../governance/contract-changes/CCR-012-smart-alerts.md),
[ADR-013](../../architecture/decisions/ADR-013-configured-smart-alerts.md).

## Existing schema and gap

SmartAlert has owner, type, severity, title/message, ruleVersion, JSON evidence,
status, triggeredAt/resolvedAt/createdAt. It lacks a rule entity/revisions,
source identity/version, validity, CAS, durable dedup/cooldown and write receipts.
Do not reinterpret resolvedAt as ACKNOWLEDGED or alter the existing status enum.

## Implemented additive design

- SmartAlertRule: UUID owner/id, immutable metric/source, enabled/preferences,
  version, effectiveAt, deletedAt, timestamps. Partial unique owner+metric for
  non-deleted personal rules; explicit checks for supported USER_INPUT metrics.
- SmartAlertRuleRevision: immutable owner/rule/version and JSON configuration snapshot
  (bounds/unit semantics, enabled/preferences, effectiveAt, policyVersion); unique
  rule+version. No free text executable rules or medical-default seed values.
- SmartAlert additions nullable for legacy: contractVersion, ruleId,
  ruleRevision, sourceId/sourceVersion, metric, evaluatedAt/lastObservedAt,
  validity/invalidationReason, version, notificationEligibleAt. New v1 rows
  require these applicable fields; severity=INFO enforced for v1 only.
- SmartAlertEvaluation: unique owner+rule+revision+sourceId+sourceVersion,
  evaluation status/reason, evaluatedAt and optional alertId. This records skip,
  within-bounds and match without copying unnecessary health values.
- SmartAlertCooldown: unique owner+rule, lastTriggeredAt; lock row
  when evaluating to serialize workers. Revisions and ack/dismiss do not reset it.
- SmartAlertSourceChange: transactional outbox for source insert/edit/delete,
  owner/sourceId/sourceVersion/changeType, rule-independent event time, attempts,
  claim/lease/completed timestamps. Only IDs/version, no health payload in queue.
- SmartAlertMutation: operation/resource/key, canonical request digest,
  outcome/resourceVersion; unique owner+operation+key. Receipt stores resource identity only; replay reads
  current authorized state to respect source deletion. No tokens or raw bodies.
- SmartAlertAudit: owner, entity ID, action, revision, timestamp, sanitized reason;
  no duplicate raw evidence/prompt/notes. Keep distinct from operational logs.

Enforce owner consistency with composite keys/FKs within smart-alert tables.
sourceId is an opaque module reference, not permission to query source tables.
Index worker lease state, owner+triggeredAt+id, owner+rule, and source references
for invalidation. Bound worker batches and receipt growth; retention/purge needs
separate OQ-005 decision. No deletes of user data in this implementation scope.

Rule changes, mutation receipts, invalidation and audit commit atomically.
Evaluation publishes evidence/alert/receipt/cooldown/audit atomically after a
fresh source-version and rule-version check through owning interfaces.

## Migration and verification

Migration `20261207090000_smart_alerts` adds seven tables and nullable legacy-safe
metadata to smart_alerts. SQL checks guard v1 shape/INFO, job status/leases,
rule bounds/version/metric, evaluation outcomes and partial owner+metric uniqueness.
Composite foreign keys guard owner consistency between rule revisions, alerts,
cooldowns and evaluation records. Canonical threshold range/precision validation
is in the application; numeric representation is Decimal(8,2).

Rehearsal preserved legacy CRITICAL alert fields and microsecond timestamps.
The local additive migration was applied after all PostgreSQL/storage regression
passed. All 39 old data tables retained counts/fingerprints (new alert columns
excluded from the legacy projection); 11 migrations current, schema drift zero.
No reset/drop/purge. Existing alerts are not converted, enabled or exposed as v1.
See [handoff](../../development/backend-phase-10-handoff.md) for commands and evidence.
