-- Approved CCR-004 / DB-P3-001. Additive metadata only; preserve readings,
-- provenance, source uniqueness and existing timestamps.
BEGIN;

ALTER TABLE "body_metrics"
  ADD COLUMN "version" INTEGER NOT NULL DEFAULT 1,
  ADD COLUMN "deletedAt" TIMESTAMPTZ(6),
  ADD COLUMN "idempotencyKey" UUID,
  ADD COLUMN "creationDigest" CHAR(64),
  ADD CONSTRAINT "body_metrics_version_positive" CHECK ("version" > 0),
  ADD CONSTRAINT "body_metrics_creation_metadata" CHECK (
    ("idempotencyKey" IS NULL AND "creationDigest" IS NULL) OR
    ("idempotencyKey" IS NOT NULL AND "creationDigest" IS NOT NULL
      AND "creationDigest" ~ '^[0-9a-f]{64}$' AND "sourceType" = 'USER_INPUT')
  );

ALTER TABLE "vital_signs"
  ADD COLUMN "version" INTEGER NOT NULL DEFAULT 1,
  ADD COLUMN "deletedAt" TIMESTAMPTZ(6),
  ADD COLUMN "idempotencyKey" UUID,
  ADD COLUMN "creationDigest" CHAR(64),
  ADD CONSTRAINT "vital_signs_version_positive" CHECK ("version" > 0),
  ADD CONSTRAINT "vital_signs_creation_metadata" CHECK (
    ("idempotencyKey" IS NULL AND "creationDigest" IS NULL) OR
    ("idempotencyKey" IS NOT NULL AND "creationDigest" IS NOT NULL
      AND "creationDigest" ~ '^[0-9a-f]{64}$' AND "sourceType" = 'USER_INPUT')
  );

CREATE UNIQUE INDEX "body_metrics_userId_idempotencyKey_key" ON "body_metrics"("userId", "idempotencyKey");
CREATE UNIQUE INDEX "vital_signs_userId_idempotencyKey_key" ON "vital_signs"("userId", "idempotencyKey");

COMMIT;
