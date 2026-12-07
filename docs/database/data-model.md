# Database foundation

Status: **APPROVED FOR INITIAL LOCAL MIGRATION — 2026-11-19**  
Schema: `backend/prisma/schema.prisma`  
Source: approved Business Analysis v0.2 and Foundation integration contract.

The user approved creation and local application of the initial migration on 2026-11-19 under D-017 and D-022.

## Design goals

- PostgreSQL is the primary store; Prisma owns the server persistence mapping.
- Every user-owned health record carries `userId`; repositories must always scope access to the authenticated owner.
- Health measurements and workouts retain event time, source type, original source identifier, source application, and source device when available.
- Health Connect imports are idempotent through unique source/client identifiers.
- Medical objects and generated reports remain private in S3-compatible storage; PostgreSQL stores metadata and object keys only.
- Passwords, OTPs, and refresh tokens are represented only by hashes.
- Approved CCR-007 (2026-12-02) permits `ACTIVE` accounts with null contact verification timestamps. Optional registration supplies the status explicitly; the schema default remains `PENDING_VERIFICATION`. Deferred contact proof uses existing `REGISTRATION` challenges and updates only the matching verification timestamp. No migration or backfill is needed.
- AI consent is explicit; AI messages never modify source health records.
- Audit metadata must be sanitized and must not contain passwords, OTPs, tokens, files, or raw sensitive payloads.

## Ownership map

| Module | Primary models |
|---|---|
| Auth / Users | `User`, `UserCredential`, `RefreshToken`, `OtpChallenge` |
| Health Profile | `HealthProfile` |
| Medical Records | `MedicalDocument` |
| Body Metrics | `BodyMetric` |
| Vital Signs | `VitalSign` |
| Reminders | `Reminder`, `ReminderOccurrence`, `MedicationSchedule`, `Appointment`, `WaterIntakeLog` |
| Smart Alerts | `SmartAlert` |
| Nutrition / Mood | `FoodEntry`, `MoodEntry` |
| Health Sync | `HealthSyncRecord` |
| Activity | `ActivityGoal`, `WorkoutSession`, `ExerciseRecommendation` |
| AI Assistant | `AIConversation`, `AIMessage`, `UserConsent` |
| Reports | `Report` |
| Governance | `AuditLog` |

Cross-module consumers use exported application/domain interfaces and do not query another module's tables directly.

## Canonical representations

- Instants use PostgreSQL `timestamptz(6)` and are exchanged as ISO 8601 UTC.
- Calendar-only values use PostgreSQL `date`.
- Body metrics use explicit canonical fields: centimetres, kilograms, and kg/m².
- Vital signs use explicit canonical fields: bpm, mmHg, Celsius, percent, and breaths/minute.
- Water is stored in millilitres; nutrition and workout energy use kcal.
- Flexible reminder recurrence remains `schedule` JSON until the shared reminder DTO is separately approved. Backend validation must enforce the later contract.

## Application-enforced invariants

Prisma cannot express every business check. The application layer and tests must enforce:

- a user has at least one normalized identifier (`email` or `phone`);
- email/phone uniqueness applies to active registration semantics;
- a body/vital row contains at least one measurement;
- numeric health, water, nutrition, goal, and workout values are within approved ranges;
- `endDate`/`periodTo`/`endedAt` is not earlier than its start value;
- medication and appointment rows have the same owner as their parent reminder;
- reminder schedule JSON matches the approved type-specific schema and IANA timezone;
- Health Connect records are immutable from manual edit flows;
- `CRITICAL` smart alerts remain informational and do not claim diagnosis or emergency dispatch;
- consent state is checked immediately before sharing minimum necessary AI context;
- `AuditLog.metadata` is sanitized.

## Additional supporting models

The proposal adds `OtpChallenge`, `ReminderOccurrence`, `WaterIntakeLog`, and `ExerciseRecommendation` beyond the minimum entity list because Business Analysis v0.2 explicitly requires OTP verification, reminder completion/progress, water-intake logging, and exercise suggestions.

## Initial migration record

The approved schema was materialized as:

- Migration: `backend/prisma/migrations/20261119033127_foundation_initial/migration.sql`
- Target: local Foundation PostgreSQL database only
- Prisma status: one migration applied; schema is up to date
- SQL inspection: 25 tables, 21 enum types, 42 indexes, and 29 foreign keys
- Destructive-statement inspection: no `DROP`, `TRUNCATE`, `DELETE FROM`, or `ALTER TABLE ... DROP`
- Generated client: Prisma Client 7.10.1 under the ignored `backend/src/generated/prisma` build output
- Runtime connection: `PrismaService` with the approved PostgreSQL driver adapter

Initial migration status: **APPLIED AND VERIFIED LOCALLY — 2026-11-19**.

## Foundation contract-alignment migration

The non-destructive `20261120090000_align_foundation_contract_enums` migration aligns persistence terminology with CCR-001 by renaming the enum type/value labels `SourceType` → `DataSource`, `OTHER` → `IMPORTED`, `NEUTRAL` → `NORMAL`, `URGENT` → `CRITICAL`, `PENDING` → `REQUESTED`, and `COMPLETED` → `READY`, then adding `SYSTEM_GENERATED`. PostgreSQL retains existing rows and references during these enum renames. Application migrations must be applied with `prisma migrate deploy`; destructive database resets are not part of Foundation verification.

Contract-alignment migration status: **APPLIED AND VERIFIED LOCALLY — 2026-11-20**.
Database schema status: **2 MIGRATIONS APPLIED; IN SYNC FOR THE LOCAL FOUNDATION DATABASE**.

## Backend Phase 2 additive migration — 2026-11-30

D-030 and [DB-P2-001](proposals/DB-P2-001-health-profile-medical-records.md)
record the user's follow-up authorization after the proposal/gate report.
`20261130090000_phase2_profiles_documents` adds HealthProfileEntry,
MedicalUploadOperation, two private persistence enums and HealthProfile.version.
Legacy arrays remain intact and backfill preserves order; preflight refuses
unrepresentable values without truncation. MedicalDocument storage remains
private and only metadata is soft-deleted; OQ-005 physical retention is open.

Migration status: **APPLIED LOCALLY — 3 MIGRATIONS; PRISMA DIFF EMPTY** on
localhost:5432/healthtrack, schema public. The Foundation two-migration status
above is historical. Isolated migration/backfill/preflight tests and owner/
concurrency/recovery evidence are in the [Phase 2 report](../development/backend-phase-2.md).
No reset, destructive cleanup or shared history rewrite was performed.

## Backend Phase 3 additive migration — 2026-11-30

D-031 and [DB-P3-001](proposals/DB-P3-001-measurement-version-idempotency.md)
record the user's confirmation that Backend and Android approved the concrete
proposals. `20261130120000_phase3_measurement_metadata` adds version (default 1),
deletedAt, idempotencyKey and immutable creationDigest to BodyMetric/VitalSign.
Each table retains source deduplication and measuredAt indexes and gains owner/
retry-key uniqueness plus positive-version and paired manual-metadata checks.
Existing numeric values, nulls, provenance and timestamps are not rewritten.

Migration status: **APPLIED LOCALLY — 4 MIGRATIONS; PRISMA DIFF EMPTY** on
localhost:5432/healthtrack, schema public. Prior counts above are historical.
Migration preservation is tested on synthetic partial records from all four
sources, including timestamps with microsecond precision. No physical purge,
reset or destructive cleanup was performed. See the
[Phase 3 verification](../development/backend-phase-3.md).

## Backend Phase 4 additive migration — 2026-11-30

D-032 and [DB-P4-001](proposals/DB-P4-001-reminder-revisions-water-intake.md)
record confirmed Backend/Android approval. Migration
`20261130150000_phase4_reminder_revisions_water` adds retry/version/deletion
metadata to Reminder/WaterIntakeLog, review-state metadata to Reminder, optional
legacy-safe action metadata to ReminderOccurrence and one minimal effective
ReminderScheduleRevision table. Revision contents exclude medication dose,
instructions, names, notes and location. One open revision per reminder,
ordered effective intervals, metadata checks and nullable revision FK are enforced.

Reminder.title widens from 120 to the approved API capacity 150. New water
updatedAt is initialized from its own createdAt without altering the originals.
Existing JSON, statuses, children, quantities, nulls, unique task keys and
microsecond timestamps remain intact. Uncontracted old schedules require an
explicit reviewed edit; no historical revision/delivery is fabricated.

Migration status: **APPLIED LOCALLY — 5 MIGRATIONS; PRISMA DIFF EMPTY** on
localhost:5432/healthtrack, schema public. Earlier phase counts are historical.
All existing Reminders table row counts remained zero and the new revision
table is empty. No reset or purge. Complete preservation/constraint and real
transaction evidence: [Phase 4 report](../development/backend-phase-4.md).

## Backend Phase 5 additive migration — 2026-11-30

D-033 and [DB-P5-001](proposals/DB-P5-001-nutrition-mood-metadata.md) record
confirmed Backend/Android approval. Migration
`20261130180000_phase5_nutrition_mood_metadata` adds version (default 1),
deletedAt, idempotencyKey and creationDigest to FoodEntry and MoodEntry.
Each table gains owner/key uniqueness, positive-version and paired-key/digest
checks. Existing Decimal(10,2), portion-unit strings, MealType/MoodType, notes,
owner/time indexes and timestamps remain intact; no original-value backfill.

Migration status: **APPLIED LOCALLY — 6 MIGRATIONS; PRISMA DIFF EMPTY** on
localhost:5432/healthtrack, schema public. Food/mood row counts remained zero;
synthetic migrations verify all original columns including invalid legacy
business values and microseconds. No stored totals/mood scores or physical purge.
See the [Phase 5 report](../development/backend-phase-5.md).

## Backend Phase 8 additive migration — 2026-12-05

Current local state supersedes historical migration counts above: **9 applied
migrations, zero Prisma drift**, localhost:5432/healthtrack/public. Intermediate
Health Connect and Activity migrations are documented in
[DB-P6-001](proposals/DB-P6-001-health-connect-sync.md) and
[DB-ACT-001](proposals/DB-ACT-001-activity-goals.md).

D-037 / [DB-P8-001](proposals/DB-P8-001-report-generation.md) authorize additive
Report metadata and ReportGenerationAttempt, migration
`20261205040000_analytics_reports`. Original Report columns/statuses/AI marker/
timestamps remain intact. contractVersion null marks legacy incomplete rows;
managed rows add selection, owner/key/digest, version/attempt number, timestamps
and private artifact MIME/length/SHA. No aggregate health snapshot is persisted.
Attempts record initiating family/authorization deadline, status, lease nonce,
candidate private key and failure metadata; same-owner composite FK and unique/
CHECK constraints enforce valid managed states. Legacy rows are not backfilled.

Local domain table count is 36; all 35 pre-existing tables retain row counts and
fingerprints. Synthetic rehearsal verifies all four legacy statuses/arbitrary
sections/AI flags/microseconds and failure/rollback/claim/retry constraints.
No reset, drop or object/data purge. See the
[Phase 8 handoff](../development/backend-phase-8-handoff.md); production retention
and Android/device/joint acceptance remain separate gates.

## Phase 9 AI persistence — approved DB-P9-001

Additive migration `20261205060000_ai_assistant` preserves all legacy chat and
consent columns/values. Existing conversations gain version, opt-in policy, mode
and creation/deletion retry metadata; managed messages store AES-256-GCM envelopes
with owner/turn bindings. Legacy consent revision 0 is ineffective until explicit
new grant. New tables ai_turns, ai_consent_events and ai_usage_windows contain
request HMAC/status/authorization/cost metadata, consent receipts and persistent
quotas. Temporary prompt/answer/facts have no persistence columns. See
[DB-P9-001](proposals/DB-P9-001-ai-consent-chat.md) and the
[handoff](../development/backend-phase-9-handoff.md) for constraints and verification.


## Phase 10 additive schema (2026-12-07)

D-040 implementation adds SmartAlertRule, SmartAlertRuleRevision,
SmartAlertCooldown, SmartAlertEvaluation, SmartAlertSourceChange,
SmartAlertMutation and SmartAlertAudit; SmartAlert gains nullable v1 provenance,
validity, expiry and version metadata. Legacy alert rows are preserved and not
exposed by v1 APIs. Composite FKs guard owner-consistent references; partial
unique index allows one non-deleted rule per owner/metric. Application numeric
validation follows CCR-004 technical ranges, without medical defaults.

[DB-P10-001](proposals/DB-P10-001-smart-alerts.md) documents managed SQL constraints
and replay/privacy behavior. Migration 20261207090000_smart_alerts applied locally:
11 migrations, zero drift, 46 data tables; all 39 old data tables preserve
counts/fingerprints. Android/joint acceptance and retention OQ-005 remain separate.
