-- Approved CCR-005 / DB-P4-001 and D-032. Preserve legacy schedules/outcomes.
BEGIN;

ALTER TABLE "reminders"
  ALTER COLUMN "title" TYPE VARCHAR(150),
  ADD COLUMN "version" INTEGER NOT NULL DEFAULT 1,
  ADD COLUMN "deletedAt" TIMESTAMPTZ(6),
  ADD COLUMN "idempotencyKey" UUID,
  ADD COLUMN "creationDigest" CHAR(64),
  ADD COLUMN "scheduleContractVersion" INTEGER,
  ADD CONSTRAINT "reminders_version_positive" CHECK ("version" > 0),
  ADD CONSTRAINT "reminders_contract_version" CHECK ("scheduleContractVersion" IS NULL OR "scheduleContractVersion" = 1),
  ADD CONSTRAINT "reminders_creation_metadata" CHECK (
    ("idempotencyKey" IS NULL AND "creationDigest" IS NULL) OR
    ("idempotencyKey" IS NOT NULL AND "creationDigest" IS NOT NULL AND "creationDigest" ~ '^[0-9a-f]{64}$')
  );
CREATE UNIQUE INDEX "reminders_userId_idempotencyKey_key" ON "reminders"("userId", "idempotencyKey");

ALTER TABLE "water_intake_logs"
  ADD COLUMN "version" INTEGER NOT NULL DEFAULT 1,
  ADD COLUMN "deletedAt" TIMESTAMPTZ(6),
  ADD COLUMN "idempotencyKey" UUID,
  ADD COLUMN "creationDigest" CHAR(64),
  ADD COLUMN "updatedAt" TIMESTAMPTZ(6),
  ADD CONSTRAINT "water_intake_logs_version_positive" CHECK ("version" > 0),
  ADD CONSTRAINT "water_intake_logs_creation_metadata" CHECK (
    ("idempotencyKey" IS NULL AND "creationDigest" IS NULL) OR
    ("idempotencyKey" IS NOT NULL AND "creationDigest" IS NOT NULL AND "creationDigest" ~ '^[0-9a-f]{64}$')
  );
-- Only the new metadata column is backfilled. Quantities and event times stay intact.
UPDATE "water_intake_logs" SET "updatedAt" = "createdAt" WHERE "updatedAt" IS NULL;
ALTER TABLE "water_intake_logs" ALTER COLUMN "updatedAt" SET NOT NULL;
CREATE UNIQUE INDEX "water_intake_logs_userId_idempotencyKey_key" ON "water_intake_logs"("userId", "idempotencyKey");

CREATE TABLE "reminder_schedule_revisions" (
  "reminderId" UUID NOT NULL,
  "version" INTEGER NOT NULL,
  "type" "ReminderType" NOT NULL,
  "status" "ReminderStatus" NOT NULL,
  "timezone" VARCHAR(100) NOT NULL,
  "schedule" JSONB NOT NULL,
  "startDate" DATE,
  "endDate" DATE,
  "effectiveFrom" TIMESTAMPTZ(6) NOT NULL,
  "effectiveTo" TIMESTAMPTZ(6),
  CONSTRAINT "reminder_schedule_revisions_pkey" PRIMARY KEY ("reminderId", "version"),
  CONSTRAINT "reminder_schedule_revisions_version_positive" CHECK ("version" > 0),
  CONSTRAINT "reminder_schedule_revisions_ordered" CHECK ("effectiveTo" IS NULL OR "effectiveTo" >= "effectiveFrom"),
  CONSTRAINT "reminder_schedule_revisions_reminderId_fkey" FOREIGN KEY ("reminderId") REFERENCES "reminders"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE INDEX "reminder_schedule_revisions_effective_idx" ON "reminder_schedule_revisions"("reminderId", "effectiveFrom", "effectiveTo");
CREATE UNIQUE INDEX "reminder_schedule_revisions_one_open" ON "reminder_schedule_revisions"("reminderId") WHERE "effectiveTo" IS NULL;

ALTER TABLE "reminder_occurrences"
  ADD COLUMN "reminderVersion" INTEGER,
  ADD COLUMN "actedAt" TIMESTAMPTZ(6),
  ADD COLUMN "actionDigest" CHAR(64),
  ADD CONSTRAINT "reminder_occurrences_revision_fkey" FOREIGN KEY ("reminderId", "reminderVersion") REFERENCES "reminder_schedule_revisions"("reminderId", "version") ON DELETE NO ACTION ON UPDATE CASCADE,
  ADD CONSTRAINT "reminder_occurrences_action_metadata" CHECK (
    ("reminderVersion" IS NULL AND "actedAt" IS NULL AND "actionDigest" IS NULL) OR
    ("reminderVersion" IS NOT NULL AND "reminderVersion" > 0 AND "actedAt" IS NOT NULL AND "actionDigest" IS NOT NULL
      AND "actionDigest" ~ '^[0-9a-f]{64}$' AND "status" IN ('COMPLETED','SKIPPED','MISSED') AND "scheduledAt" <= "actedAt"
      AND (("status" = 'COMPLETED' AND "completedAt" IS NOT NULL AND "completedAt" = "actedAt")
        OR ("status" <> 'COMPLETED' AND "completedAt" IS NULL)))
  );

COMMIT;
