# DB-P3-001 — Measurement versions, retries and soft deletion

Status: **APPROVED for implementation and local application — 2026-11-30**.
Owner: Backend. Review: database/security/privacy; Android for contract impact.
Related: [CCR-004](../../governance/contract-changes/CCR-004-body-metrics-vital-signs.md)
and [Phase 3 plan](../../development/backend-phase-3.md).

## Existing schema and gap

BodyMetric and VitalSign already contain canonical values, owner, measuredAt,
DataSource, source identifiers and creation/update timestamps. Existing numeric
columns support the approved UC-05/UC-06 technical input limits. Reuse them.

There is no integer version, manual request key/digest or deletion marker.
updatedAt is stored with six fractional digits while JavaScript exposes three;
using it as a version would lose precision. Existing sourceRecordId belongs to
provenance/deduplication and must not be overloaded with a new manual retry key.
Recomputing a creation digest from a row after edits would break safe replay.

## Proposed additive changes

Add the following to each of BodyMetric and VitalSign:

| Field / constraint | Definition and purpose |
|---|---|
| version | Int, default 1, positive; conditional edit/delete writes |
| deletedAt | Nullable timestamptz(6); preserve original readings/provenance |
| idempotencyKey | Nullable UUID; owner/collection-scoped manual create retry |
| creationDigest | Nullable char(64); immutable SHA-256 of canonical creation input |
| Unique index | (userId, idempotencyKey); multiple legacy null keys allowed |
| Metadata check | Key/digest are both null for legacy rows, or both present with valid digest; manual-key rows use USER_INPUT |

Retain all current columns, precisions, source enum values, source deduplication
keys and measuredAt indexes. No new table, enum, dependency or physical purge
is proposed. Existing rows receive version 1 with null new metadata/deletedAt;
no clinical value, provenance or measurement time is rewritten. Future Health
Connect sync remains a separate contract and is not implemented here.

Manual create, patch and soft delete reuse Auth's authorized account transaction.
Creates find/reserve the owner/key inside that transaction, compare the immutable
digest, and insert once. Edits retain key/digest; CAS checks version and deletedAt.
Non-manual rows are read-only. No database transaction spans provider I/O.

Alternatives: timestamp concurrency (precision risk); reuse sourceRecordId
(changes provenance semantics); digest current values (breaks replay after edit);
separate generic idempotency service/table (unneeded for these transactional
resources). The additive row metadata is the smallest consistent design.

## Migration and validation before local application

1. Create migration SQL only after approval. Inspect it for additive columns,
   unique indexes and metadata checks; no reset, DROP, TRUNCATE, row deletion or
   history rewrite. Use a transaction so any failure is atomic.
2. Read aggregate counts only before deployment. Preserve body/vital row counts,
   numeric values, nulls, source metadata and times. Never print real readings.
3. Test migration on fresh synthetic schemas containing manual, imported,
   Health Connect and system-generated rows, including partial/null readings.
   Verify version defaults, preserved values and existing unique source keys.
4. Test concurrent same-key creation, distinct owners/collections, lost commit
   acknowledgement, edits before replay, stale versions, rollback, soft delete
   replay and all non-manual edit/delete denials.
5. After approved local deployment, run migrate status and Prisma schema diff;
   compare aggregate row counts. Retain synthetic schemas for inspection.

The migration proposal does not grant approval to delete existing measurements
or run retention cleanup. Proposed DELETE behavior is application soft deletion
of the authenticated user's own USER_INPUT row and requires CCR-004 approval.

Backend/database/security approval: **APPROVED**.
Android contract review: **APPROVED**.
Migration creation/local application approval: **APPROVED**.
Evidence: user answered the concrete CCR-004/DB-P3-001 review request with
"Cả Backend và Android đã duyệt hai đề xuất", 2026-11-30. Migration must still
pass the synthetic preservation/constraint tests above before local deployment.

Implementation record: `20261130120000_phase3_measurement_metadata` passed SQL
inspection and synthetic legacy/constraint tests before application to local
development `public`. Four migrations are applied and Prisma diff is empty.
Pre/post aggregate counts were unchanged. See the
[verification report](../../development/backend-phase-3.md); no reset or purge.
