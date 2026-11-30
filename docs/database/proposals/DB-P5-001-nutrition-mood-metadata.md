# DB-P5-001 — Nutrition and mood journal metadata

Status: **APPROVED for implementation/local application — 2026-11-30**.
Owner: Backend. Review: Backend + Android; schema/security/privacy.
Related: [CCR-006](../../governance/contract-changes/CCR-006-nutrition-mood.md),
[Phase 5 plan](../../development/backend-phase-5.md).

## Existing schema and proposed additions

Nutrition owns FoodEntry: foodName varchar(150), portion/caloriesKcal
Decimal(10,2), portionUnit varchar(40), existing MealType, consumedAt,
createdAt/updatedAt timestamptz(6), userId/UUID primary key and owner/time index.
Mood owns MoodEntry: existing MoodType, nullable Text note, recordedAt,
createdAt/updatedAt timestamptz(6), userId/UUID primary key and owner/time index.
Both currently lack retry keys, versions and soft deletion.

Add the same four columns to each table (eight columns total):

| Column | Definition |
|---|---|
| version | Int NOT NULL DEFAULT 1 |
| deletedAt | nullable timestamptz(6) |
| idempotencyKey | nullable UUID |
| creationDigest | nullable char(64) |

Each table gains unique (userId, idempotencyKey), CHECK version > 0, and CHECK
that key/digest are both null or both present with lowercase 64-hex SHA-256.
Use an explicit all-present branch so SQL NULL does not bypass the paired check.
Two unique indexes and four checks total. Preserve existing owner/time indexes,
foreign keys and deletion policy; no new model/enum/provider/dependency.

Legacy rows get version 1 and null new optional fields. Do not generate fake
keys/digests or change any original data. Existing Decimal types already cover
the proposed bounds. Keep portionUnit as varchar to preserve old arbitrary
values; enforce new G/ML/SERVING values at the application boundary. Do not add
global legacy-breaking unit/positive-kcal/note-length checks or truncate old
notes. No stored summaries, numerical mood score or per-day uniqueness.

## Persistence and concurrency

Use Controller -> application service -> repository -> Prisma -> PostgreSQL.
Repositories access only their module's own table. Auth exports the existing
live account/session boundary and serialized account transaction for mutations
and multi-batch aggregates. No network/provider work inside transactions.

Create stores immutable normalized input digest and row atomically. A retry
finds by owner/key inside the same authorized transaction. Compare original
digest before returning the current row, including edits/deletion. PATCH/DELETE
use owner + id + expectedVersion CAS. Soft deletion increments version, retains
retry metadata, and excludes the row from ordinary reads/aggregates. No purge.

Use Prisma Decimal for persisted values, exact integer hundredths for sums and
the CCR-006 lossless JSON conversion check. Local-day filtering uses shared pure
time utilities and bounded cursor batches under the account lock. No module
queries reminder tables. Preserve microsecond legacy timestamps in storage;
wire timestamps continue existing JavaScript millisecond representation.

Alternatives considered: physical delete loses retry identity and journal
recovery; last-write-wins loses offline edits; adding a retry table duplicates
lifecycle and retention; enum-converting portionUnit risks legacy loss; stored
totals can drift. Existing-table additive metadata is the narrower design.

## Approval and migration acceptance

Backend/schema/security/privacy approval: **APPROVED**.
Android contract approval: **APPROVED**.
Migration creation and local application approval: **APPROVED**.
Approval of this package authorizes creating and validating an additive migration
then applying it to the local development database after the checks below.
It does not authorize production deployment, cleanup, purge or resets.

1. Read only aggregate row/invalid-value counts in the current local database;
   never print names, calories, moods or notes. Check migration status/diff.
2. After approval, inspect transactional additive SQL: eight columns, two unique
   indexes, four checks; no original-value UPDATE, DROP, TRUNCATE or DELETE.
3. Apply migrations to fresh isolated schemas, seed all MealType/MoodType values,
   null/long notes, arbitrary legacy units, decimal boundaries, invalid legacy
   business values and microsecond timestamps before the new migration.
4. Compare every original column before/after; verify version/null metadata,
   owner/key uniqueness, independent collection keys and CHECK enforcement.
5. Verify ownership/revocation, parallel same-key POST, CAS update/delete,
   lost ACK replay, rollback and exact totals after edits/deletes; preserve
   prior Auth and Phases 2–4 behavior with regression suites.
6. Apply locally only after approval and successful synthetic validation; compare
   counts, migration status and Prisma diff. Retain synthetic schemas rather
   than performing unapproved destructive cleanup.

Approval evidence: user confirmed "Cả Backend và Android đã duyệt CCR-006/DB-P5-001".
Additive migration creation, validation and local application are authorized.

Implementation: `20261130180000_phase5_nutrition_mood_metadata` applied locally
after synthetic legacy-preservation, constraints and transaction tests passed.
Six migrations applied; Prisma diff empty. See the [Phase 5 report](../../development/backend-phase-5.md).
