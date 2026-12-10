# Implementation authorization — 2026-12-08

The user answered “triển khai” to the explicit request to approve CCR-013 / ADR-014 / DB-INT-001 for both Backend and Android, including architecture/security/privacy decisions and additive local migration after rehearsal. Implementation is authorized. Verification and device acceptance remain in progress; this is not a production rollout approval.

# ADR-014 — Shared consumption of owned health observations

Status: **ACCEPTED**, 2026-12-08. Implementation and verification in progress.
Related: [CCR-013](../../governance/contract-changes/CCR-013-system-wide-health-data.md),
[DB-INT-001](../../database/proposals/DB-INT-001-health-connect-alert-evidence.md),
[delivery and acceptance](../../development/system-wide-health-data-integration.md).

## Context

Ingest verification of six Health Connect types is complete for a synthetic phone
dataset. Body/Vitals/Today still use manual measurement APIs; Reports and AI
Android selectors are limited to Nutrition/Mood. Activity already federates
EXERCISE but hides its type behind a generic label. Source-aware Analytics exists.
The user requests consistent data use throughout relevant system features.

ADR-009/010 prohibit projection copies and mixed-source totals. ADR-011/012
require owned aggregate reads and consent-bound AI. ADR-013 currently limits
alerts to manual vitals. Extending those boundaries needs explicit dual review.

## Proposed decision

1. Add a HealthData application orchestration module. Controllers call application
   services; services call exported owner interfaces within Auth's authorized
   account transaction. Domain repositories retain ownership of their tables.
   HealthData does not get Prisma access to Body/Vitals/Activity/HealthSync data.
2. Add read-only typed history APIs with explicit source metadata, original event
   time, selected HR sample summary, edit capability and owning detail path.
   Keep HC samples in Health Sync; detail returns original series. Source list
   history can contain multiple labeled sources; aggregates always pick one.
3. Reuse Analytics/Activity calculation rules instead of a second aggregation
   engine. Preserve nanosecond instants as bigint/decimal strings internally;
   convert only at existing approved presentation boundaries. No automatic
   pairing for HC BMI, interval splitting or inferred calories/distance/stages.
4. On Android use Domain → Data repositories and shared source/date state, with
   Presentation MVVM/UDF. Use current DataStore, scoped to account, for source
   defaults; preferences are not authorization. Explicit SourcePolicy in each
   aggregate/report/AI request remains the server input. Existing goal bindings
   and explicit AI consent are not silently changed by a preference.
5. Invalidate affected foreground data after ACK/manual mutation/source selection
   and refresh on resume. Cancel stale requests, keep account generation fences,
   show offline asOf/coverage. No new background SDK/permission, socket or client
   calculation of trusted progress. A partial upload is not complete coverage.
6. New alert-v2 paths permit HC heart-rate evidence while old paths remain manual
   only. Generalize private alert storage with explicit sourceKind/binding and
   sample identity. Preserve one rule/cooldown/evidence identity for existing
   manual resources even when accessed through either API view.

## HC alert durability and publication

Use the existing AlertsCore integration port pattern, avoiding circular Nest
imports. Health Sync calls an extended source sink in its current account-locked
transaction. The sink invalidates changed/deleted evidence immediately. A retry
with unchanged canonical import version does not enqueue a new observation.

On successful HEART_RATE snapshot completion, atomically persist an HC alert-scan
outbox row tied to owner/connection/stream/snapshot. A bounded worker reads pages
through Health Sync's exported interface and enqueues deduplicated source-version
jobs. Persist a scan cursor; restart cannot lose the tail of a completed import.
Use a new stream lastCompletedSnapshotId field to fence superseded scans.

For accepted changes outside a snapshot, enqueue source-version work only under
valid complete coverage. Otherwise defer to the next completed snapshot. On any
record change the old evidence is still invalidated in the source transaction.
Do not treat batch ACK or sourceModifiedAt freshness as completed sample coverage.

Workers process bounded sample batches with persisted progress. Source-version
rechecks, scan-cursor advancement and queue enqueue are account-serialized and
transactional. A new snapshot supersedes older scans; its completion reschedules
currently eligible records. Version changes after a scan passed an ID are covered
by immediate eligible change hooks or the next complete scan. Unique queue and
evaluation identities prevent duplicate publication from either route.

Before every alert publish, re-read owner, rule policy/revision/effective time,
source binding/version, sample identity, current connection consent and stream
coverage/no-open-snapshot through owning interfaces. Evaluate samples in event
order under the same account lock and durable rule cooldown. Never turn all
samples into rows in VitalSigns. Bound work without marking skipped tails complete.

Source delete masks evidence in the same commit. Connection/scope loss invalidates
HC alerts and clears pending notification eligibility atomically. Source edits,
rule changes and expiry retain existing validity semantics. Local notifications
remain best-effort with generic text and account-scoped dedup; no medical realtime
claim. Historical fixture imports must not trigger new rules retroactively.

## Security and privacy

Auth/user/session behavior is unchanged. Each owner interface enforces account
scope, and cache invalidation cannot cross accounts. No public evaluate-all or
ingest bypass, raw sensitive logging or storage credential exposure. Source
provenance stays client reported, not verified medical-device evidence.

AI still uses Backend-owned allowlisted aggregate facts, applicable consent,
preview binding and existing cost ceilings. Raw samples, profile notes, contacts
and medical files are excluded. GENERAL reads zero health data. Reports retain
private durable snapshots and authenticated downloads; existing PDFs are not
rewritten to pretend they describe the current source state.

## Alternatives and consequences

- Copy imports into manual tables: rejected; duplicates identity, ownership,
  delete reconciliation, sample precision and totals.
- Patch each UI with independent calculations: rejected; facts and missing-data
  rules would drift between goals, charts, reports and AI.
- Change released manual DTOs to a series union: rejected; old typed clients
  cannot safely deserialize it. Additive read/v2 APIs provide compatibility.
- Ephemeral alert events: rejected; crash after source commit could lose work.
- Enable clinical defaults or expand HC vital types: outside this package.

Costs: a read orchestration module, Android shared state, additive alert metadata,
an HC scan outbox and extensive regression/device acceptance. Existing dependencies
and provider setup suffice. Backend/Android architecture/security/privacy approval
and local additive migration authorization were confirmed in the package approval above.
