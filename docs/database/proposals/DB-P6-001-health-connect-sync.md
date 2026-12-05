# DB-P6-001 — Health Connect import store and synchronization metadata

Status: **APPROVED — 2026-12-05**. Additive migration implemented and applied locally.
Owner: Backend. Review: Backend + Android, architecture/security/privacy.
Related: [CCR-008](../../governance/contract-changes/CCR-008-health-connect-sync.md),
[ADR-009](../../architecture/decisions/ADR-009-health-connect-import-store.md),
[Phase 6 proposal](../../development/phase-6-proposal.md).

Backend/schema/security/privacy approval: **APPROVED**.
Android contract/local persistence review: **APPROVED**.
Migration creation and local application approval: **APPROVED**.

The user confirmed both owners' approval of CCR-008 / DB-P6-001 / ADR-009:
“Cả hai đã duyệt, gồm migration local”. Validate in an isolated synthetic schema
before applying locally. This does not authorize production migration or resets.

## 1. Existing data and alternatives

Foundation has `HealthSyncRecord`, unique on `(userId,clientSyncId)` and on
`(userId,sourceType,sourceRecordId)`, with one status/hash/target reference. It has
no typed imported payload, connection namespace, ordered receipt stream or
bounded-snapshot reconciliation. BodyMetric/VitalSign preserve provenance but
their existing manual write contracts do not model independent source weight/
height, heart-rate series, sleep stages or exercise intervals without loss.

Propose six new Health Sync-owned tables. Keep the existing HealthSyncRecord,
its rows/uniques/status enum, and all existing domain tables unchanged. New APIs
do not reinterpret historical HealthSyncRecord rows or treat them as completed
new-protocol imports. A preflight must count existing rows and report any needed
legacy mapping; a nonempty legacy table does not authorize destructive conversion.

Alternatives evaluated:

- Extend the old table and repurpose its identity: risks existing uniqueness,
  audit meaning and historical rows; not recommended without a separate migration.
- Write every source directly into current domain tables: loses typed series or
  requires cross-module transaction/projection and contract changes now.
- Keep only Android data: fails durable server ownership/retry/query requirements.
- Store arbitrary SDK JSON: rejects minimization and stable typed validation.

The proposed extra tables have maintenance cost. ADR-009 explicitly chooses a
separate typed import store for this phase, with an exported query interface for
future domain consumers; it does not authorize duplicate projections later.

## 2. New tables (logical schema for review)

Names/columns below are approved; the reviewed Prisma/SQL must preserve these
semantics. Application DTOs must not expose internal hashes, keys or owner IDs.

| Table | Main columns / constraints |
|---|---|
| HealthSyncConnection | UUID id/userId/installationId; status ACTIVE or DISCONNECTED; positive Int version; allowedDataTypes JSONB unique bounded string array; consentPolicyVersion varchar(64); consentRecordedAt/createdAt/updatedAt; creationKey UUID and creationDigest char(64); unique `(userId,creationKey)` |
| HealthSyncConsentEvent | UUID id; userId/connectionId; connectionVersion; allowedDataTypes; status; policy version; recordedAt; unique `(connectionId,connectionVersion)`; no copied health payload or raw OS permissions |
| HealthSyncStream | UUID id; userId/connectionId; recordType; nextSequence; latest batch outcomes/rejection count, lastAcknowledgedBatchAt/lastCompletedSnapshotAt; coverage state/window; unique `(connectionId,recordType)` |
| HealthSyncBatch | UUID id; userId/connectionId/streamId; UUID idempotencyKey; sequence; requestDigest char(64); connectionVersion; nullable snapshotId; bounded receipt JSONB and processedAt; unique `(connectionId,idempotencyKey)` and `(streamId,sequence)` |
| HealthSyncImportedRecord | UUID id; userId/connectionId/streamId; recordType; sourceRecordId varchar(255); nullable sourceApp varchar(255)/integer sourceDeviceType; nullable sourceModifiedNs/eventStartNs/eventEndNs; nullable typed payload JSONB/payloadDigest char(64); positive version; lastAppliedSequence; nullable lastSeenSnapshotId; createdAt/updatedAt; nullable lastVerifiedAt/deletedAt/deleteReason (SOURCE_DELETED or SNAPSHOT_ABSENT); unique `(connectionId,recordType,sourceRecordId)` |
| HealthSyncReconciliation | UUID id; userId/connectionId/streamId; scopeConnectionVersion; fromNs/toNs; state OPEN/COMPLETED/ABORTED; distinct seen/rejected counts; start sequence; creation/finalization keys and digests; bounded completion receipt; createdAt/finalizedAt; unique create key within connection |

Use owner-consistent composite references for children so a connection, stream,
batch, snapshot and record cannot be attached to another owner/type by raw SQL.
For lastSeenSnapshotId, keep a nullable reference or typed identifier with checks
that does not cascade-delete health observations. Restrict deletion of sync
metadata/receipts while referenced. User deletion behavior must be coordinated
with the existing account-deletion policy; Phase 6 adds no public physical purge.

Numbers: nextSequence/sequence/lastAppliedSequence use BigInt with CHECK
`1..9007199254740991` where applicable; serialize only checked safe JSON integers.
Source instants use Numeric(30,0) integer epoch nanoseconds, parsed without
floating-point loss, covering the approved four-digit-year UTC range. Use
eventStartNs for ordering/range indexes. Server audit times are timestamptz(6)
and serialize using the existing millisecond format. This deliberately avoids
truncating nanosecond source timestamps to PostgreSQL timestamp precision.

Typed scalar numbers remain in validated JSONB; do not cast them to old manual
Decimal(7,2) fields. Preserve a normalized finite decimal representation and
safe round-trip checks specified by CCR-008. Arrays are bounded by request/record
byte caps. Deleted rows retain private payload until an approved retention/purge
policy; ordinary reads omit them. No historical payload log or array of all
previous versions is added. A never-imported source deletion can have null
payload, digest, sourceApp and source/event instants, but must have identity,
sequence and tombstone. An active observation requires payload/digest/sourceApp/
sourceModifiedNs/eventStartNs; interval types additionally require eventEndNs.
No invented event timestamp is assigned to an unknown deletion.

Required indexes/checks beyond the table:

- Partial unique ACTIVE connection per user; partial unique OPEN reconciliation
  per stream. The older connection is never silently disconnected on collision.
- Foreign key ownership/type consistency and positive bounded sequences/versions;
  fixed record type/status strings; valid paired digests/keys and soft-delete reason.
- Payload must be a JSON object for an active record and match its recordType at
  the application boundary; null allowed only for a never-imported tombstone.
  Source time/end-time presence must match instant versus interval type.
- `(userId,connectionId,recordType,eventStartNs,id)` for reads;
  `(streamId,lastSeenSnapshotId,eventStartNs)` for reconciliation;
  `(userId,connectionId,processedAt)` for bounded status/audit lookups.
- fromNs < toNs and a bounded snapshot window/count. No per-day uniqueness or
  value/time similarity key that could merge different sources.

## 3. Transactions, module boundaries and recovery

Health Sync controller → application service → own repository → Prisma.
Use Auth's exported live account/session/serialized ownership boundary; Health
Sync never reads Auth or other health modules' tables through ad hoc Prisma.
If a shared transaction interface needs expansion, document it before coding.
No network/Health Connect request inside a database transaction.

A batch transaction checks session and connection scope/version; reads a receipt
by owner/key; checks exact digest/sequence; validates source items; applies
accepted upserts/tombstones; inserts a bounded receipt and advances sequence
atomically. Individual source rejection can commit as a documented outcome;
database failure rolls everything back. Serialize stream mutation/consent changes
with consistent lock ordering. Avoid global locks across users.

Snapshot batches mark seen identities while applying accepted source rows.
Completion rechecks owner/session/consent/scope, every receipt and counts. Only
then mark missing comparable-window records SNAPSHOT_ABSENT and commit its
coverage/finalization receipt atomically. Source deletion uses SOURCE_DELETED;
preserve source revision floors and sequence so old retries cannot resurrect.
A failed/aborted/incomplete snapshot never performs absence deletion. Rows outside
coverage remain retained and cannot be presented as freshly verified.

No unbounded select or payload logging in reconciliation. Use indexed queries
and a tested transaction timeout; if completion cannot finish atomically within
the approved bound, return sanitized failure rather than partial deletion.

## 4. Android persistence review boundary

Android Owner proposes the concrete Room migration after contract approval:
account/installation/connection binding, per-type stream sequence and tokens,
encrypted pending batch/payload and baseline read/checkpoint state. Encryption
uses platform Keystore/AES-GCM with account/connection/type as authenticated
binding, separate purpose from session keys. Existing backup exclusion remains.
Do not place clear health JSON or Changes tokens into generic plain Room fields.
Queue quota is 25 MiB; on full queue pause reads with visible pending/error state.
ACK cleanup removes only acknowledged temporary payloads after durable checkpoint;
never clear an existing account's user data to make a migration or test pass.

No Android schema version or implementation is changed by this Backend proposal.
Loss of installation binding means a new connection after explicit confirmation;
no silent merge with the previous phone/store. Multi-device source equivalence
and merging are deferred, not claimed solved by an installation UUID.

## 5. Migration acceptance after explicit approval

1. Read-only existing row counts, migration status/diff and invalid-new-field
   preflight; print aggregates only. Compare Prisma/lockfile baseline.
2. Create an additive migration adding only these tables/indexes/constraints and
   required relations. Review SQL for no destructive operations or original-row
   rewrites; no renaming/reinterpreting HealthSyncRecord.
3. Apply existing + proposed SQL to fresh isolated schemas. Seed representative
   legacy rows first, including all prior phase sources, nulls and sub-ms times;
   compare every original column afterward.
4. Exercise constraints, partial uniques, cross-owner/type FKs, nanosecond bounds,
   JSON/scalar precision, source namespaces, receipt/sequence rollback/races,
   consent fencing and snapshot failure/absence deletion safeguards.
5. Run all existing tests, new PostgreSQL/HTTP tests, schema validation, OpenAPI
   drift and Android local migration/encryption/device checks. Retain synthetic
   artifacts; no unapproved reset/drop/recursive cleanup.
6. Apply locally only if separately approved and the synthetic tests pass;
   verify counts, migrate status and zero diff. Production migration/deployment
   is not authorized by a local Phase 6 approval.

Backend evidence: the additive migration was tested with legacy rows in an isolated
schema, then deployed locally. Seven migrations are applied; Prisma diff is empty;
all 28 pre-existing local tables retain their row counts and content fingerprints.
See the [Phase 6 handoff](../../development/backend-phase-6-handoff.md) for commands
and test evidence. Android local migration/encryption/device acceptance and
production deployment remain **NOT VERIFIED**.
