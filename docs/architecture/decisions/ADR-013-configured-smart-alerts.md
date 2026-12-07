# ADR-013 — Evidence-backed configured informational alerts

Status: IMPLEMENTED for Backend under D-040, 2026-12-07.
User authorized implementation after this package; Android review/joint acceptance pending.
Related: [proposal](../../development/phase-10-proposal.md),
[CCR-012](../../governance/contract-changes/CCR-012-smart-alerts.md),
[DB-P10-001](../../database/proposals/DB-P10-001-smart-alerts.md).

## Context

UC-11 requires versioned rules, evidence, cooldown and reevaluation. Manual vitals
cannot establish continuous measurement or inactivity. The user selected
descriptive personal thresholds; medical rules remain gated by OQ-007. Existing
module is empty; sources and alerts must maintain modular-monolith ownership.

## Implemented decision

Implement a deterministic comparison engine in smart-alerts application services.
Only USER_INPUT vitals in this version; no LLM/provider calls, medical defaults,
severity inference, AFib or synthetic rest-state inference. Rule template and
policy versions are code-reviewed; user values are personal settings, not expert
approval. The user authorized Backend implementation of this roadmap exception in D-040.

Vitals exports an owner-scoped source interface returning metric/value/unit,
source identity/version/measuredAt/deleted state. Smart-alerts never queries the
vital-signs tables directly. Source hooks call an exported alert invalidation/
enqueue interface in the same transaction as source mutations. This interface
must be wired without circular module imports, through a shared port token and
integration-layer binding; no new queue dependency is required.

Durable PostgreSQL jobs use bounded batches, atomic claims/leases and retries.
No process-memory-only event loss window. Startup/periodic recovery resumes
pending jobs, with bounded attempts and sanitized failure reasons. Permanent
failure is visible to operators; no silent successful evaluation.

All source/rule mutations and evaluation share the existing `account:{owner}`
advisory transaction lock from AccountUnitOfWork. Evaluator uses the exported
Users interface to verify ACTIVE/not-deleted accounts, and Vitals application
interface to read owner-scoped sources. No rule lock is acquired before the
account lock. Job claims use short CAS outside that transaction, with a lease
nonce rechecked under the account lock; no job lock is held while waiting for
an account. Source write hooks invoke AlertSourceSink through AlertsCoreModule
inside the same transaction. There are no circular Nest module imports. Real
PostgreSQL races and rollback tests validate this protocol.

Before publish, re-read rule/source revision and active owner; mismatch retries
or invalidates. Source mutation must invalidate stale alerts atomically with
its commit, so a delayed worker cannot republish stale evidence. Source delete
masks API evidence immediately; immutable history retention stays internal and
requires OQ-005 before production policy closure. No medical values in queues,
operational logs, idempotency error details or notification lock-screen text.

Freshness expiration invalidates evidence on read and through bounded maintenance;
validity is separate from user read/hidden status. No auto-resolution of health
status is inferred. Cooldown is server-time, persistent and independent of user
ack/dismiss. Source and rule modifications do not bypass notification suppression.

Android fetches authorized alerts and handles optional local notifications. A
push transport and guaranteed background delivery are not part of this phase.
Disabling notifications clears pending eligibility without altering evidence.
No notification permission is required for reading stored alerts. Device stale
cache and offline notification limitations must be visible in acceptance reports.

## Alternatives

- Framework/mock only: consistent with original roadmap; useful fallback if
  personal-threshold exception is not approved, but does not satisfy selected scope.
- Medical defaults: defer until expert review; copied vendor thresholds are not validation.
- Statistical personal baselines: defer pending data sufficiency and validation.
- Direct Prisma cross-module reads or ephemeral events: reject due to ownership
  and lost-event/stale-evidence risks.
- Full broker/push stack: defer; unnecessary new dependencies for initial scope.

## Consequences and impact

Backend needs source integration, durable queue, CAS/replay and a migration.
Android needs an explicit rule editor and factual evidence UI. No existing API,
shared enum, AI consent or Health Connect contract changes are implied. Internal
Vitals hooks are owned by Backend but must preserve old write semantics through
regression tests. Full UC-11/production remains incomplete beyond this scope.
