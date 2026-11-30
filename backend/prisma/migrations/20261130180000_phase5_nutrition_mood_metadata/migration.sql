-- Approved CCR-006 / DB-P5-001. Preserve every original journal value.
BEGIN;

ALTER TABLE "food_entries"
  ADD COLUMN "version" INTEGER NOT NULL DEFAULT 1,
  ADD COLUMN "deletedAt" TIMESTAMPTZ(6),
  ADD COLUMN "idempotencyKey" UUID,
  ADD COLUMN "creationDigest" CHAR(64),
  ADD CONSTRAINT "food_entries_version_positive" CHECK ("version" > 0),
  ADD CONSTRAINT "food_entries_creation_metadata" CHECK (
    ("idempotencyKey" IS NULL AND "creationDigest" IS NULL) OR
    ("idempotencyKey" IS NOT NULL AND "creationDigest" IS NOT NULL
      AND "creationDigest" ~ '^[0-9a-f]{64}$')
  );
CREATE UNIQUE INDEX "food_entries_userId_idempotencyKey_key" ON "food_entries"("userId", "idempotencyKey");

ALTER TABLE "mood_entries"
  ADD COLUMN "version" INTEGER NOT NULL DEFAULT 1,
  ADD COLUMN "deletedAt" TIMESTAMPTZ(6),
  ADD COLUMN "idempotencyKey" UUID,
  ADD COLUMN "creationDigest" CHAR(64),
  ADD CONSTRAINT "mood_entries_version_positive" CHECK ("version" > 0),
  ADD CONSTRAINT "mood_entries_creation_metadata" CHECK (
    ("idempotencyKey" IS NULL AND "creationDigest" IS NULL) OR
    ("idempotencyKey" IS NOT NULL AND "creationDigest" IS NOT NULL
      AND "creationDigest" ~ '^[0-9a-f]{64}$')
  );
CREATE UNIQUE INDEX "mood_entries_userId_idempotencyKey_key" ON "mood_entries"("userId", "idempotencyKey");

COMMIT;
