# DB-P4-001 — Reminder revisions, outcomes and intake metadata

Status: **APPROVED for implementation/local application — 2026-11-30**.
Owner: Backend. Review: Backend + Android for CCR-005; database/security/privacy.
Related: [CCR-005](../../governance/contract-changes/CCR-005-reminders-water-intake.md),
[Phase 4 plan](../../development/backend-phase-4.md).

## Existing schema

Reminders already owns Reminder, ReminderOccurrence, MedicationSchedule,
Appointment and WaterIntakeLog. Reminder has generic schedule JSON, timezone,
date bounds and status; occurrence has unique (reminderId, scheduledAt).
Medication/appointment duplicate owner IDs; enforce parent ownership through
the module boundary. None of the tables contains the retry/version metadata
needed for the proposed create/edit/delete semantics. A mutable JSON schedule
alone cannot validate delayed offline actions after a timezone/configuration edit.

## Additions proposed for approval

| Table | Additions |
|---|---|
| Reminder | version Int default 1; deletedAt nullable timestamptz(6); idempotencyKey nullable UUID; creationDigest nullable char(64); scheduleContractVersion nullable Int |
| WaterIntakeLog | version Int default 1; deletedAt nullable timestamptz(6); idempotencyKey nullable UUID; creationDigest nullable char(64); updatedAt timestamptz(6) |
| ReminderOccurrence | reminderVersion nullable Int; actedAt nullable timestamptz(6); actionDigest nullable char(64) |
| ReminderScheduleRevision (new table) | reminderId UUID; version Int; type existing ReminderType; status existing ReminderStatus; timezone varchar(100); schedule JSON; startDate/endDate nullable date; effectiveFrom timestamptz(6); effectiveTo nullable timestamptz(6) |

Revision primary key: (reminderId, version); FK to Reminder; index by reminderId
and effective interval; at most one open revision per reminder via partial unique
index on reminderId where effectiveTo IS NULL. Positive version and ordered
effective bounds checks. Snapshot scheduling JSON is private and typed by the
approved application validator. Appointment revision JSON includes its explicit
due UTC instant; snapshots exclude medication name/dose/instructions, title,
location and notes. No unnecessary duplicate clinical context is introduced.

An occurrence's optional (reminderId, reminderVersion) references its revision.
Legacy null reminderVersion continues to satisfy this nullable foreign key.
The existing (reminderId, scheduledAt) uniqueness remains. New action metadata
must be all present with a valid SHA-256 digest and positive reminderVersion,
terminal status, due <= actedAt, and completedAt=actedAt only for COMPLETED.
Legacy all-null action metadata remains allowed without rewriting old statuses.

Reminder/WaterIntakeLog each gain unique (userId, idempotencyKey), positive
version and paired key/digest checks (both null for legacy, or both present with
valid lowercase 64-hex digest). scheduleContractVersion is null for all existing
reminders and 1 for reviewed CCR-005 configurations. No new enum or dependency.
MedicationSchedule and Appointment need no column additions; scoped adapters
keep child userId and canonical title/notes consistent in the authorized write.

## Transactions and legacy behavior

Use Auth's existing serialized authorized account transaction. Create reminder,
type-specific child and initial ACTIVE/PAUSED/ARCHIVED revision atomically.
Edits validate merged state, CAS the parent version, update child fields, close
the prior revision and open the replacement. Soft delete closes the open
revision and increments version. No transaction spans provider/network I/O.
Snapshots of inactive versions cannot authorize outcomes. Outcome insertion
checks owned parent/revision, effective interval, exact eligible slot and
immutable natural-key replay inside the same transaction.

Legacy records receive version 1, null deletedAt/retry/action metadata and null
scheduleContractVersion. No revision is fabricated from uncontracted JSON.
WaterIntakeLog.updatedAt is backfilled from its own createdAt before NOT NULL
is enforced; clinical quantity/consumedAt/createdAt do not change. Legacy child
rows and existing JSON are preserved. Full explicit reviewed configuration edit
begins the first revision at that edit time, with no retroactive delivery claims.

Read adapters must not return a nested child belonging to another owner even
if legacy references are inconsistent. Surface an explicit review/integrity
failure; do not repair another owner's rows or expose their data. Preflight
reports only aggregate counts of such inconsistencies for owner review. Do not
truncate, delete or silently normalize legacy content to make migration pass.

Alternative 1: only current mutable schedule plus version. Smaller schema, but
rejects genuine delayed actions after any edit and loses the original timezone
basis. Alternative 2: trust arbitrary client scheduledAt. Cannot validate
recurrence or stale future notifications. Alternative 3: pre-materialize every
future notification/server scheduler. Unnecessary delivery ownership and I/O.
Minimal immutable scheduling revisions preserve offline validation while Android
continues local scheduling. No server dispatch table or clinical snapshot.

## Migration and acceptance gates

Do not create migration SQL or modify Prisma schema until this proposal is
approved. After approval, migration is additive/transactional; no DROP, resets,
row deletion, enum replacement or data purge. Preserve all existing indexes,
source tables, owners, status values, schedule JSON and event timestamps.

Before local application:

1. Inspect generated/hand-reviewed SQL and Prisma diff. Read aggregate counts
   and child-owner integrity counts only; never print schedule/dose/location data.
2. Apply to fresh synthetic schemas seeded with all reminder types/statuses,
   arbitrary legacy JSON, medication/appointment children, scheduled/terminal
   outcomes and water logs. Compare every original column/null/time value.
3. Verify updatedAt=createdAt backfill, null legacy metadata, uniqueness/FKs/
   positive versions/metadata checks, one-open-revision constraint and rollback.
4. Test owner and child ownership, revocation, simultaneous create/replay/CAS,
   lost ACK, revision interval boundaries, old valid offline actions, rejected
   stale future actions, no duplicate outcomes/water totals, and soft deletion.
5. After approved local deployment, compare aggregates, migration status and
   Prisma schema diff. Retain synthetic artifacts; no recursive cleanup.

Backend/database/security/privacy approval: **APPROVED**.
Android contract approval: **APPROVED**.
Migration creation and local application approval: **APPROVED**.
Evidence: user answered the concrete review request with "Cả Backend và Android
đã duyệt CCR-005/DB-P4-001", 2026-11-30.

Capacity alignment discovered during implementation: existing Reminder.title is
varchar(120), while the approved CCR-005 requires 150 code points. Widen this
column to varchar(150) as necessary to honor the approved wire contract. This
is additive capacity, preserves existing values, and must be tested with a title
longer than 120. Do not lower the approved API limit to match the old column.

Implementation record: `20261130150000_phase4_reminder_revisions_water` passed
legacy preservation, metadata/revision constraints and capacity tests before
local application. Five migrations are applied and Prisma diff is empty.
Existing table counts remained unchanged. Evidence:
[Phase 4 report](../../development/backend-phase-4.md). No reset or purge.
