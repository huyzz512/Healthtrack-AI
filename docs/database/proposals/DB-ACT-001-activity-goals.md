# DB-ACT-001 — Activity & Goals persistence and migration

Status: **APPROVED — 2026-12-05; implemented and applied locally**.
Owner: Backend; review Backend + Android + architecture/security/privacy.
Related: [CCR-009](../../governance/contract-changes/CCR-009-activity-goals.md),
[ADR-010](../../architecture/decisions/ADR-010-activity-goal-progress.md),
[development plan](../../development/activity-goals-proposal.md).

Backend/schema/security/privacy approval: **APPROVED**.
Android contract approval: **APPROVED**.
Migration creation and local application approval: **APPROVED**.
Evidence: user confirmed “Cả hai đã duyệt, gồm migration local” for the named
CCR-009 / DB-ACT-001 / ADR-010 package, including local migration after tests.
No production migration, reset, purge or dependency change is included.

## 1. Existing schema and read-only preflight

Activity owns ActivityGoal, WorkoutSession and ExerciseRecommendation. They have
owner IDs and source fields but no managed retry/version metadata. Goal active
boolean cannot represent paused versus ended, source policy/timezone are absent,
and workout note/revisions are absent. ExerciseRecommendation's single-column
goal FK does not enforce equal owners. Existing Health Sync owns imported payloads.

Read-only local preflight on 2026-12-05, verified target localhost healthtrack/public:

| Table | Rows | Invalid/incomplete fields or owner binding |
|---|---|---|
| activity_goals | 0 | 0 nonpositive target/reversed dates |
| workout_sessions | 0 | 0 incomplete/reversed interval; 0 non-USER_INPUT rows |
| exercise_recommendations | 0 | 0 mismatched goal owners |

Only aggregate counts were printed; no health values/notes/source app strings.
Re-run before any approved migration. A zero local count does not authorize
assuming empty production or dropping legacy columns/rows.

## 2. Proposed additive changes

Keep all original columns, types, values, foreign keys and existing uniques.
Add version Int NOT NULL DEFAULT 1, nullable UUID idempotencyKey and nullable
char(64) creationDigest to all three tables. Each gets unique(userId,idempotencyKey),
CHECK version>0 and explicit all-null/all-present lowercase SHA-256 paired check.
Add nullable contractVersion Int to all three; null marks legacy, new writes use 1.
Do not backfill generated retry keys, digests, source choices or timezone guesses.

WorkoutSession additions:

- deletedAt nullable timestamptz(6), note nullable Text;
- conditional checks for contractVersion=1: completed USER_INPUT interval,
  duration 1..604800, endedAt-startedAt equals duration, supported activityType,
  optional scalar ranges under CCR-009 and note <=1000 code points;
- checks allow null contractVersion legacy values unchanged. New edit of a
  legacy USER_INPUT row validates/corrects required fields and sets contractVersion=1;
  no migration-time correction, inferred calories or source rewrite;
- owner/endedAt index for overlap scans, retaining owner/startedAt and source unique.

ActivityGoal additions:

- timezone nullable varchar(100), status nullable varchar(20), sourcePolicy nullable
  JSONB, endedAt nullable timestamptz(6);
- retain existing active boolean. New writes keep active=(status=ACTIVE); PAUSED
  and ENDED set false. Legacy active remains untouched and is not a source of
  invented managed status/timezone;
- conditional checks for contractVersion=1: positive bounded target, type/unit
  pairing, integer steps/session target, sourcePolicy strict tagged shape,
  nonnull timezone/status, ordered dates and ENDED/endedAt consistency;
- append WORKOUT_SESSIONS to existing ActivityGoalType. Keep all existing values
  and column type; no enum removal/rename or global normalization of legacy units;
- unique(id,userId) to support same-owner child bindings. No one-active-goal unique:
  CCR-009 allows explicit overlapping goals, with conflict checks in account transactions.

New ActivityGoalRevision table:

| Field | Definition |
|---|---|
| id | UUID PK |
| userId, goalId | required UUID; composite FK (goalId,userId) -> ActivityGoal(id,userId), RESTRICT |
| version | Int >0; unique(goalId,version) |
| effectiveDate | date NOT NULL |
| configuration | JSONB NOT NULL, strict CCR-009 configuration snapshot |
| createdAt | timestamptz(6) NOT NULL |

Index (userId,goalId,effectiveDate,version). Each managed create/real edit appends
one revision atomically with goal version update. Revisions are never updated or
deleted by public API. JSON is a bounded typed application snapshot, not arbitrary
client/SDK metadata. No precomputed progress/clinical score or source payload cache.

ExerciseRecommendation additions:

- updatedAt timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP (new metadata only),
  choice nullable JSONB storing the typed mock selection/context in CCR-009;
- choice includes activityType, durationMinutes, intensity, goalVersion nullable,
  rationaleCode, contextState, mode=MOCK, isMock=true, catalogVersion; no medical
  caution flag, workout notes, raw records or external provider identifiers;
- conditional managed checks: choice shape/version, allowed types/intensities,
  requested duration 1..1440, supported existing status, null expiresAt;
- add composite FK (activityGoalId,userId) -> ActivityGoal(id,userId), RESTRICT,
  retaining old FK. Preflight all legacy bindings before validation; mismatches
  halt the migration for explicit remediation, never delete/reassign old rows.

Health Sync-owned read index only: (userId,connectionId,recordType,sourceApp,eventStartNs)
on imported records to support source selection and bounded per-source scans.
No typed payload/identity/receipt/snapshot change and no physical Activity projection.

## 3. Precision, isolation and legacy data

New manual event fields use existing timestamptz(6), with CCR-009's millisecond
input/wire convention. SQL comparisons/scans preserve existing microsecond values.
When event fields are omitted during edit, do not round-trip them through Date
and overwrite stored precision. Imported instants stay Decimal(30,0) nanoseconds
inside Health Sync. Activity receives bigint/rational values through the exported
application interface; no SDK JSON replication or direct imported-table query.

Use Decimal/integer hundredths for manual money-like quantities and target values;
bigint nanoseconds for durations. Exact values drive percentages before rounding.
No raw floating accumulation and no stored aggregates that could drift after edits.

Account authorization/serialization is the existing Auth application interface
and AccountUnitOfWork. Same-owner predicates apply in every repository method,
including child reads, CAS, legacy reads and retry lookup. Source/type/window
queries occur in one authorized account context; each repository owns its tables.
No network calls or long provider operations inside transactions.

Legacy goals are readable but unconfigured for progress, not silently upgraded;
users can create an explicit managed successor. Legacy suggestions retain old
text/status/times and show unknown generation mode. Invalid legacy intervals
remain visible as incomplete and are excluded from quantitative progress.
Do not use new global checks that make otherwise untouched old data invalid.

## 4. Alternatives and migration acceptance

Rejected alternatives: repurpose active as ENDED (loses pause meaning), rewrite
legacy goals with a guessed timezone/source, physically delete workouts (loses
retry identity), copy every HC record into WorkoutSession (duplicate ownership
and time precision), stored goal totals (can drift), client-computed trusted
progress, or silent auto-merging of source apps/devices.

After explicit approval of this schema and local application:

1. Re-run counts, source/goal-owner/legacy checks, Prisma status/diff and legacy
   fingerprints. Confirm local target and additive SQL; original values stay unchanged.
2. Generate the migration from the approved schema only. Enum addition and DDL
   are transactional where PostgreSQL permits; do not reference a newly added enum
   value as an enum literal before commit. Review failure/rollback behavior.
3. Apply all migrations in a fresh isolated schema. Seed valid/invalid legacy
   goals, arbitrary units/types, imported/user workouts, nullable metrics,
   microsecond times, long notes and suggestions before applying this addition.
4. Assert every original column unchanged. Invalid legacy owner bindings must
   block/roll back constraint application without erasing/reassigning anything.
5. Test same-owner FKs, conditional checks, immutable digests/revisions, CAS/races,
   transaction rollback/lost ACK and revocation after guard. Verify no activity
   query bypasses Health Sync's exported boundary or includes tombstones.
6. Run required Backend lint/typecheck/tests/build, new PostgreSQL suite, previous
   regressions, Prisma format/validate and OpenAPI drift. Android reviews new enum,
   nullable legacy/read-only/source and offline behavior on the same contract.
7. Apply locally only after synthetic verification passes and local application
   is explicitly approved; compare old counts/fingerprints, status and zero drift.
   Retain synthetic schemas; do not reset/drop or clean user data to pass.

Implementation and migration rehearsal PASS, including preservation of every
original legacy column and rollback of enum/DDL when a foreign-owner binding
blocks the new FK. Migration `20261205030000_activity_goals` is applied locally
after synthetic tests. Eight migrations are current; Prisma reports zero drift.
All 34 old public tables retain their counts/fingerprints; one revision table is
added. Full Backend verification: 431 tests PASS, no skipped tests. See the
[handoff](../../development/backend-activity-goals-handoff.md).
Android/device, hosted CI for this working tree and production migration remain
**NOT VERIFIED**. No reset, purge, dependency change or production deployment occurred.
