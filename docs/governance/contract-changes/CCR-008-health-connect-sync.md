# [CONTRACT] CCR-008 — Health Connect import and synchronization

Status: **APPROVED — 2026-12-05; Backend implemented, Android acceptance pending**.

UC/Feature: UC-14, Phase 6.
Type: NON-BREAKING addition; both owners' review confirmed below.
Pre-change contract: ADR-004 and the integration contract reserve the Android/read
and Backend/validation boundary, provenance and sync error names; no sync DTO or
business operation is released.
Approved addition: the nine operations, six imported record types and protocol below.
Reason: permission-scoped import, visible outcomes, repeat sync, source updates/deletes.
Backend impact: owned import store, live authorization, consent, streams/receipts,
bounded payload parser, privacy redaction, reconciliation and private read APIs.
Android impact: permission/consent UI, readers, encrypted queue, paging/Changes,
checkpoints, source display and account isolation.
Migration: [DB-P6-001](../../database/proposals/DB-P6-001-health-connect-sync.md).
Backward compatibility: existing API paths/DTOs/enums/manual data remain unchanged;
new read/write schemas and local Room additions need explicit review.
Tests required: HC-01–HC-12 in the [proposal](../../development/phase-6-proposal.md),
plus parser, transaction, migration, concurrency and exact wire fixtures.
Backend approval: **APPROVED**, confirmed by the user on 2026-12-05.
Android approval: **APPROVED**, confirmed by the user on 2026-12-05.

Approval evidence: the user answered “Cả hai đã duyệt, gồm migration local”
to the question explicitly naming CCR-008 / DB-P6-001 / ADR-009 and creation
and application of the local migration. Production deployment and dependency
changes are outside this approval.

Architecture/privacy decision: [ADR-009](../../architecture/decisions/ADR-009-health-connect-import-store.md),
also approved. Update the integration contract, OpenAPI, fixtures and tests with
the Backend implementation; Android runtime acceptance remains separate.

## 1. Operations

All paths below have `/api/v1` prefix, existing Bearer/live-account authorization,
principal-derived ownership, private responses and `Cache-Control: no-store`.
Missing/foreign connection, snapshot or record IDs return the same 404.

| Method | Path | Success / purpose |
|---|---|---|
| POST | /health-sync/connections | 201; explicit upload consent and installation binding |
| GET | /health-sync/connections | 200; paginated own connections, including historical disconnected ones |
| PATCH | /health-sync/connections/{id} | 200; consent scope/status update with expectedVersion |
| GET | /health-sync/connections/{id}/status | 200; streams, sequence, snapshot, outcomes and coverage |
| POST | /health-sync/connections/{id}/batches | 200; bounded changes, per-item outcomes and persisted receipt |
| POST | /health-sync/connections/{id}/reconciliations | 201; start a bounded authoritative snapshot |
| POST | /health-sync/connections/{id}/reconciliations/{snapshotId}/complete | 200; COMPLETE or ABORT a snapshot |
| GET | /health-sync/records | 200; paginated imported-record summaries |
| GET | /health-sync/records/{id} | 200; one full typed record, including permitted samples/stages |

Single objects use `{data: ...}`; lists use `{data: [], meta:{page,pageSize,total}}`.
UUID resource IDs are server IDs, distinct from source record IDs. No mutation of
imported health values via PATCH/DELETE is exposed. Editing happens at the source.

## 2. Connections, consent and accounts

Connection create requires a UUID `Idempotency-Key` and exactly:

```json
{
  "installationId": "11111111-1111-4111-8111-111111111111",
  "allowedDataTypes": ["WEIGHT", "HEIGHT"],
  "consentPolicyVersion": "health-connect-upload-v1"
}
```

`installationId` is an app-generated random ID, not Android ID/serial/advertising
ID. It binds a local queue/store; it does not prove physical-device identity.
Types are a unique subset of STEPS, HEART_RATE, SLEEP, EXERCISE, WEIGHT, HEIGHT.
Create requires at least one type. Record the server time/policy/scope of explicit
consent. The server cannot independently attest Health Connect grants or prove
that submitted source metadata came from Health Connect; this is client-reported
provenance, not a verified medical-device claim.

Return id, installationId, status ACTIVE/DISCONNECTED, version, allowedDataTypes,
consentPolicyVersion, consentRecordedAt, createdAt, updatedAt. One ACTIVE
connection per account; another create returns 409 VERSION_CONFLICT, without
silently disconnecting the old device. Same key/body replays the stored create
identity/current state; changed body gives 409 IDEMPOTENCY_CONFLICT. Replay does
not reconnect a disconnected connection.

PATCH requires expectedVersion plus status and/or the complete allowedDataTypes
set. Every effective change increments the connection version and records a
minimal consent event. Empty types are allowed and stop all uploads. Transition
to ACTIVE requires a nonempty set and renewed explicit consent. Reconnect uses
the same connection only while the local installation binding survives.
Retain historical records on disconnect; do not imply OS permission revocation
was performed by a server PATCH. Guide the user to revoke it on Android.

Check current connection version, status and per-type consent before every
batch/reconciliation inside the authorized transaction. A reduced scope fences
old queued work. OS permission revocation while offline is immediately enforced
by Android; the server can enforce it only once informed. A previously committed
upload cannot be undone retroactively by cancelling its request.

The Android queue is bound to account + connection + type and must never use a
new account's credentials to flush old work. Existing OS grants after account
switch do not constitute the new account's upload consent. Require a new clear
confirmation that the phone's health data is intended for the selected account.

## 3. Typed observations, metadata and units

UPSERT identity: `(owner, connectionId, recordType, sourceRecordId)`. A deletion
needs that identity only: do not require dataOrigin on a DeletionChange. Preserve
dataOrigin package as sourceApp on UPSERT and refuse a different origin for an
already-known identity. Do not dedupe different apps by equal timestamp/value.

UPSERT requires sourceRecordId (nonblank, <=255 code points), sourceApp (nonblank,
<=255), nullable sourceDeviceType (integer SDK type, not a hardware identifier),
sourceModifiedAt, and exactly one matching payload below. sourceType is always
assigned HEALTH_CONNECT by the server. Optional metadata must be explicit null
on reads. Do not send source free-text titles/notes, GPS routes or arbitrary SDK
metadata blobs.

| recordType | Payload, in addition to source metadata |
|---|---|
| WEIGHT | `time`, `weightKg` |
| HEIGHT | `time`, `heightCm` |
| STEPS | `startTime`, `endTime`, `count` |
| HEART_RATE | `startTime`, `endTime`, `samples:[{time,bpm}]` |
| SLEEP | `startTime`, `endTime`, `stages:[{startTime,endTime,stageCode}]` |
| EXERCISE | `startTime`, `endTime`, `exerciseTypeCode` |

This proposal uses JSON numbers for finite physical values; preserve their
normalized decimal representation in JSONB without forcing existing manual
Decimal(7,2) columns. No rounding to two decimals. Android converts SDK mass to
kg and length to cm, explicitly; canonical digest normalizes equivalent decimal
spellings. Reject values that cannot round-trip through the agreed JSON number
representation rather than silently truncate. Proposed technical bounds:
`0 < weightKg <= 1000`, `0 < heightCm <= 300`, safe integer `0 <= count <=
Number.MAX_SAFE_INTEGER`, integer `0 <= bpm <= 1000`. These are transport bounds,
not clinical classifications or imported manual-entry ranges.

Stage/exercise codes are nonnegative 32-bit integers from the pinned SDK; unknown
codes are retained/displayed as unknown, not silently remapped. Stage intervals
must be within the session, ordered and non-overlapping; empty stages are valid.
Heart samples must be within the interval, time-ordered; preserve equal-time
samples as supplied, not an invented average. Empty heart samples are rejected.
Intervals require start < end. Completed events and sourceModifiedAt must not
exceed server now; retry never replaces event time with upload time.

**New-path precision decision needing approval:** source instants use strict
four-digit-year UTC Z, 0–9 fractional digits. Parse and compare with integer
nanoseconds; preserve exact precision, do not pass through JS Date for ordering.
Response source instants normalize to nine fractional digits. Server-created
timestamps retain existing millisecond UTC format. Existing API date validators
and DTOs do not change. Query bounds on new record reads use the new precision.

Imported summary responses: id, connectionId, recordType, sourceType, sourceApp,
sourceDeviceType, sourceRecordId, sourceModifiedAt, time or startTime/endTime,
version, createdAt, updatedAt, lastVerifiedAt, plus scalar values or sample/stage
counts as appropriate. Detail adds the full payload. Lists never inline large
sample arrays. No internal digest, queue/token, batch key or owner ID is returned.
No automatic BMI, daily totals, calories or health interpretation is introduced.

## 4. Batch commit, retry and ordering

One batch contains one recordType, connectionVersion, positive safe-integer
sequence, nullable snapshotId and 0–100 changes. An empty batch is a durable
acknowledgement/checkpoint when a completed read has no new changes; it does not
prove complete history coverage. Each change has a UUID changeId unique within
that request,
operation UPSERT/DELETE/SKIP, and sourceRecordId. UPSERT adds metadata/payload;
DELETE adds no health payload. SKIP adds only a bounded reason enum
RECORD_TOO_LARGE / UNSUPPORTED_SOURCE_VALUE / SOURCE_READ_FAILED; it records an
explicit rejection when Android cannot safely serialize an oversized/invalid
source record. It must not masquerade as a successful import or deletion.

POST requires UUID Idempotency-Key scoped to the connection. A normalized digest
covers all body fields, ordered changes and metadata. In one transaction: check
live account/connection/consent, find matching receipt, check sequence, validate
and apply items, persist receipt, increment nextSequence once. No SDK/network
operation occurs in that transaction. Same key/body returns the stored receipt
without any second mutation; changed body gives 409 IDEMPOTENCY_CONFLICT. Reusing
a sequence for another key, skipping a sequence or stale connectionVersion gives
409 VERSION_CONFLICT; client reloads status. Authorization/consent is rechecked
even for receipt access after revocation.

Unknown envelope fields/malformed identifiers/unsupported type fail the entire
request with 400 and do not consume sequence. Well-formed individual source data
can be rejected while valid peers commit. Persistence failure rolls back records,
receipt and sequence together and returns 503. The receipt has batchId, sequence,
nextSequence, processedAt, counts, results in request order; each result has
changeId, outcome, nullable resourceId and nullable errorCode. No health values
or provider exception text appear in a rejection result.

Outcomes: APPLIED, UNCHANGED, DELETED, ALREADY_DELETED, STALE, REJECTED.
Unknown DELETE creates an identity tombstone. Older sourceModifiedAt is STALE;
equal modification time + equal digest is unchanged; equal time + different
digest is REJECTED/HEALTH_SYNC_REJECTED. A later source version updates the same
resource. Stream sequence fences late batches; exact old receipt replay cannot
resurrect a deletion. A fresh, higher-sequence source observation may restore a
snapshot-absent row; an equal/older version must not revive a source-deleted row.
Such cases require reconciliation rather than last-arrival-wins.

HTTP 200 means the batch receipt was committed, **not** all items succeeded.
Any REJECTED/SKIP is visible partial sync. Android persists next Changes token
only after the relevant receipts/checkpoint are durably stored locally. Rejected
items stay visible for review; do not loop forever or silently lose them.

Synthetic example after a baseline (not an executed request):

```json
{
  "recordType": "WEIGHT",
  "connectionVersion": 1,
  "sequence": 2,
  "snapshotId": null,
  "changes": [{
    "changeId": "22222222-2222-4222-8222-222222222222",
    "operation": "UPSERT",
    "sourceRecordId": "synthetic-weight-001",
    "sourceApp": "example.synthetic.healthsource",
    "sourceDeviceType": null,
    "sourceModifiedAt": "2026-12-01T03:01:00.000000000Z",
    "payload": {"time": "2026-12-01T03:00:00.123456789Z", "weightKg": 68.5123}
  }]
}
```

Successful receipt shape for that example:

```json
{
  "data": {
    "batchId": "33333333-3333-4333-8333-333333333333",
    "sequence": 2,
    "nextSequence": 3,
    "processedAt": "2026-12-01T03:02:00.000Z",
    "counts": {"applied": 1, "unchanged": 0, "deleted": 0, "alreadyDeleted": 0, "stale": 0, "rejected": 0},
    "results": [{
      "changeId": "22222222-2222-4222-8222-222222222222",
      "outcome": "APPLIED",
      "resourceId": "44444444-4444-4444-8444-444444444444",
      "errorCode": null
    }]
  }
}
```

## 5. Initial read, Changes and reconciliation

Android keeps independent Changes/page tokens for each type, encrypted locally.
Starting a manual sync requires the app in foreground. Moving to background
cancels further reads and queue processing; resume is explicit on the next open.
Already committed requests remain committed. No WorkManager/background-read or
extended-history permission is introduced by this proposal.
Capture the Changes token before the initial paginated read, take a bounded
snapshot, ACK its batches, finalize it, then drain captured Changes. Serialize
each stream. Do not infer completion from one page; handle both null and empty
terminal page tokens as supported by the pinned SDK. Regaining a removed type
requires a new baseline, not an assumption that its old token remains valid.

Start reconciliation with UUID Idempotency-Key and {recordType,
connectionVersion, from, to}; require from < to <= server now and duration <=
30 elapsed days, within OS-readable history. Response includes snapshotId and
the immutable scope. Snapshot membership uses instant `time`, or interval
`startTime`, in `[from,to)`; do not promise interval-overlap coverage. A stream
has at most one open snapshot and accepts only its SNAPSHOT batches while open.
Android must filter consistently if the SDK read returns a broader set.

Complete requires a UUID key and {connectionVersion, expectedNextSequence,
action: COMPLETE|ABORT, observedRecordCount}. COMPLETE is allowed only after all
pages and batches are acknowledged, no source read/permission error or rejected
item, and observed count matches server distinct seen identities. Reject an
incomplete/invalid completion without deletion. In the successful transaction,
mark comparable previously imported records absent from this complete snapshot
as soft-deleted, finalize its coverage and receipt. A zero count can be valid
only after a genuinely successful full empty read, never on an exception.
ABORT closes without absence deletion and records incomplete coverage. Applied
UPSERTs remain visible as partial results. Start/finish key replays are stable;
consent changes abort the open snapshot before accepting a new scope.

Token expiry/invalidity starts this bounded reconciliation and captures a fresh
token; it does not trigger reset/delete-and-reimport of account data. Source
changes captured during the read are drained after finalization. Data outside
the comparable readable window is retained with unverified freshness; no claim
of complete historical deletion detection is permitted. A snapshot cannot prove
coverage for a different connection/type/permission scope.

Status includes connection version/status/types and per-type nextSequence,
openSnapshot, latest batch outcomes, lastAcknowledgedBatchAt,
lastCompletedSnapshotAt, verifiedFrom/to,
coverageState (NEVER_SYNCED / COMPLETE_WITHIN_WINDOW / PARTIAL / REBASE_REQUIRED),
and latest batch rejection count. Android combines its persisted read progress
and all receipts to show a completed sync time; a received batch alone must not
be labeled a completed SDK read. Empty success is distinct from never synced.
Coverage describes a completed observation at a point in time, not live access
or proof that all past data remains current.

## 6. Read queries, limits, errors and privacy

Lists use page 1..1000000, pageSize 1..100 (defaults 1/20). Record list requires
connectionId and recordType; optional from/to select the same instant/startTime
semantics, ordered event instant then id descending. Exclude tombstones.
Connection lists order createdAt/id descending. Old connection data is explicitly
historical; do not combine its samples into a new connection's totals.

Approved resource limits: batch body 1,048,576 bytes, individual serialized
UPSERT 524,288 bytes, 100 changes, 100,000 distinct records per snapshot, encrypted
local unacknowledged queue 25 MiB. Mutations are limited to 60 requests per
authenticated account per minute, including replays; 429 includes Retry-After
seconds and leaves sequence/state unchanged. Implementation must bound ingress
concurrency and limiter memory rather than allocate one unlimited buffer/bucket
per caller; local process throttling is not a distributed production guarantee.
A single overlarge source record is SKIP with
visible rejection, never split/truncated/averaged without a later contract.
When a queue or snapshot limit is reached stop reading and show partial status.
No automatic discard of unacknowledged payloads. ACKed payload cache can be
removed after its receipt/checkpoint is committed; retain minimal mapping needed
for deletes and recovery. Android changes remain its owner's implementation.

| HTTP | Code | Approved behavior |
|---|---|---|
| 400 | VALIDATION_FAILED | Invalid envelope/query/shape; sequence unchanged |
| 401/403 | Existing auth codes | Existing session/account rules; no sync bypass |
| 403 | HEALTH_CONNECT_CONSENT_REQUIRED | Disconnected/not allowed to upload this type |
| 404 | RESOURCE_NOT_FOUND | Unknown/foreign connection, snapshot or visible record |
| 409 | IDEMPOTENCY_CONFLICT | Key/body mismatch |
| 409 | VERSION_CONFLICT | Stale scope/sequence, another active device or snapshot conflict |
| 413 | REQUEST_TOO_LARGE | Batch parser limit; no commit |
| 422 | HEALTH_SYNC_REJECTED | Invalid reconciliation semantics/resource bound; no false completion |
| 429 | HEALTH_SYNC_RATE_LIMITED | New code for this prefix; bounded retry after indicated delay |
| 503 | DATABASE_UNAVAILABLE | Entire transaction rolled back |

Per-item REJECTED uses HEALTH_SYNC_REJECTED, without echoing submitted values.
HEALTH_SYNC_DUPLICATE remains registered; ordinary repeat synchronization is
UNCHANGED, not an HTTP failure. No new medical/source verification claim or
change to existing auth, errors outside this prefix or manual units is implied.
HEALTH_SYNC_RATE_LIMITED is added to the shared registry/fixtures/tests under this
approval; existing registered sync errors receive the semantics defined here.
Existing endpoints outside this prefix retain their behavior.

Use a dedicated bounded parser for this prefix; do not raise other routes' caps.
Redact arbitrary suffixes, query/body/header values and parse failures under
`/health-sync`. Encrypted local queue/checkpoints use Keystore-backed AES-GCM
with account/connection/type binding; never log payloads, source IDs, source app
lists, tokens or permissions history. Keep existing backup exclusion. Server
uses private database access; infrastructure encryption-at-rest is not claimed
without independent evidence. Debug USB is a local test transport, not a
production TLS/deployment decision.

## 7. Approval and implementation deliverables

Approval must cover all proposed operations/enums/precision/limits, retained
history on disconnect, one active device and bounded expired-token recovery.
After approval, update integration contract, changelog, generated OpenAPI,
synthetic fixtures, mocks and both sides' meaningful tests together. Verify the
SDK spike before locking DTO fixtures; any resulting material change returns
for review. Create/apply migrations only under the separately approved DB plan.
Production deployment, new dependencies, background/history permissions and
manual health-data APIs are outside this request.
