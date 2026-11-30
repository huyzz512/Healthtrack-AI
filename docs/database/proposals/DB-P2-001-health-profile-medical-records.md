# DB-P2-001 — Structured health profiles and upload consistency

Status: **AUTHORIZED FOR BACKEND CANDIDATE — 2026-11-30**.

The user explicitly instructed implementation after the concrete proposal/gate
report. The additive migration is authorized for creation, isolated synthetic
verification and non-destructive local application after preflight. Test setup
never changes existing application schemas/data.
Android review and joint acceptance remain pending. The final recovery policy
uses identical-byte replay and retains uncertain objects privately; it never
deletes an object while a late write may still finish. No online purge is added.
Date: 2026-11-30. Owner: Backend. Review: database/security/privacy and Android
contract reviewer for the affected DTO and retry semantics.

Related: [Phase 2 scope](../../development/backend-phase-2.md) and
[CCR-003](../../governance/contract-changes/CCR-003-health-profile-medical-records.md).

## Problem and alternatives

Approved UC-04 BR2–BR4 requires named self-reported entries, optional notes,
medication dates and concurrent-edit detection. Foundation HealthProfile has
three String[] columns and updatedAt. String arrays cannot store entry details;
millisecond-rounded timestamps are an unsafe substitute for an atomic version.
UC-03 E5/E6 requires consistent metadata/object failure cleanup. Existing
MedicalDocument and FileStorage do not durably track an interrupted upload.

Alternatives considered: omit entry details (fails approved analysis); encode
JSON inside String[] (ambiguous and hides a data-model change); use typed JSON
columns (possible, but pushes structural constraints into application code);
use normalized child rows (recommended). In-memory upload compensation alone
cannot recover after process termination. Keep the existing provider interface
and introduce persistent operation tracking rather than a new queue dependency.

## Implemented additive design

| Area | Proposed representation / invariants |
|---|---|
| HealthProfile | Add version Int, default 1 for stored profiles; API version 0 means no row |
| HealthProfileEntry | New UUID id, profileId foreign key, kind, position, name varchar(150), nullable notes varchar(1000), nullable startDate/endDate as PostgreSQL date |
| Entry kind | Private persistence enum ALLERGY / MEDICAL_HISTORY / MEDICATION; no extra shared wire enum |
| Entry ownership/order | Ownership inherited through HealthProfile; unique(profileId, kind, position); non-negative positions; dates only for MEDICATION; start <= end |
| Existing profile arrays | Retain columns and values during the additive migration; backfill child rows in original order without dropping data |
| MedicalDocument | Reuse all existing columns, private storageKey and deletedAt; no file bytes or credentials in PostgreSQL |
| MedicalUploadOperation | UUID id, userId foreign key, idempotencyKey UUID, requestDigest, unique independent storageKey, original metadata/name/MIME/size snapshot, nullable documentId, state, timestamps |
| Operation constraints | Unique(userId, idempotencyKey), unique(storageKey), documentId unique when set; document owner must match operation owner |
| Operation state | Private persistence enum WRITING / UNCERTAIN / RETRYABLE / COMPLETED; completion requires a documentId; no public provider errors or file content |

Use the existing userId and (userId, documentDate) indexing for initial document
queries. Evaluate indexes for deterministic pagination and recovery scans after
the query plan/volume is known; do not add infrastructure or cross-owner changes
implicitly. Add operation state/updatedAt indexing for bounded reconciliation.

The profile update transaction checks the expected version, replaces only
supplied entry groups, updates nullable scalar fields, and increments the version
once. A competing create/update must return VERSION_CONFLICT without a partial
entry replacement. New nested rows do not need public IDs because the proposed
wire contract replaces an entire submitted group.

Legacy arrays remain preserved but cease to be the source of new reads/writes
after verified backfill and application cutover. A rollback must account for
new structured data; running old binaries against stale legacy arrays is not a
safe rollback. Do not drop legacy columns or flatten new notes/dates as part of
this phase. Roll forward to repair structured-data problems; do not downgrade
to a binary that reads only the legacy arrays after new edits have been saved.

## Upload transaction and recovery design

1. Authenticate, bound/validate the upload, and compute its fingerprint without
   logging input. Reserve the owner/key operation before any object write.
2. Serialize healthy writers with pg_try_advisory_lock scoped to the owner/key.
   A competing holder returns UPLOAD_IN_PROGRESS immediately. The dedicated pool
   has two connections, a three-second connect timeout, and finally-release.
   Prisma retains its existing five-connection pool. No transaction spans storage
   I/O. At most two HTTP file transfers are active per process; disconnected
   clients retain their slot until application work ends. Response completion
   also bounds buffers held by slow download clients.
3. Persist WRITING before the private object write. After storage succeeds,
   create MedicalDocument and set COMPLETED/documentId in one transaction.
4. On storage timeout/error, lost lock, or metadata failure, retain intent as
   UNCERTAIN (or the previously committed WRITING state if recording the error
   is itself unavailable). Never delete a potentially late object. Storage calls
   time out after 30 seconds and abort the local S3 request; cancellation does
   not prove that a remote write could not have finished. Downloads pass an
   explicit byte cap to the existing adapter before buffering response bytes.
5. Recovery is a same-key, same-payload retry under a fresh advisory lock.
   Canonical metadata/name/MIME/size plus SHA-256 of bytes form the immutable
   fingerprint. Different input conflicts. A committed completion returns its
   existing document without another PUT. Otherwise repeat only identical bytes
   to the same key, then publish metadata atomically. Even if an old writer lost
   its lock and finishes later, it can only write identical private bytes. A
   revoked session cannot publish; a new eligible session of the same owner may
   recover the intent. Do not infer that a writer is dead from elapsed time.
6. Retain completed idempotency records until an explicit expiry/retention policy
   is approved. Completed retries never recreate soft-deleted documents.

Failure-injection tests terminate only the synthetic writer's advisory-lock
connection while its fake storage request remains pending, recover the upload,
soft-delete it, and complete the late write. They verify identical object bytes,
no metadata resurrection and a terminal deleted replay. Lost commit ACK,
transaction rollback, storage failure and logout races have separate tests.
There is no online orphan purger. A user who abandons an uncertain upload leaves
a private, traceable object/intent until a later separately approved maintenance
policy reconciles it. This operational limitation is explicit, not a cleanup
success claim. Retention/purge and production resource sizing remain open.

## Migration and privacy approval checklist

- Preflight counts and aggregate length/date/duplicate checks only; never print
  real health values. Stop on legacy names beyond proposed bounds or other
  unrepresentable data; request a mapping decision rather than truncate or drop.
- Review generated SQL before application: additive table/enum/column/index and
  deterministic backfill; preserve original arrays; no reset, DROP, TRUNCATE,
  user-data DELETE or migration-history rewrite.
- Test existing-profile backfill, empty profiles, order, defaults, two competing
  writes, transaction rollback, two-account ownership, upload replay, uncertain
  commit, interrupted write and late completion on isolated synthetic
  PostgreSQL data. Compare aggregate before/after counts.
- Approve operational upload limits/timeout/recovery behavior and metadata
  privacy controls. No malware-safety or production-readiness claim follows.
- Physical deletion/retention of user documents remains OQ-005. Do not choose a
  retention interval, purge files, or delete existing local data under this proposal.

Backend/database/security approval: **AUTHORIZED for Backend candidate by the user's follow-up after the gate report**.
Android review of contract impact: **PENDING**.
Migration creation/local application: **AUTHORIZED for additive local migration after preflight; no reset or purge**.
Migration: `20261130090000_phase2_profiles_documents`; execution evidence is in the Phase 2 report.
