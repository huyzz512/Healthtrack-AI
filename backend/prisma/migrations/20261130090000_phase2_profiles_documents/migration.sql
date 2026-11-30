-- Backend Phase 2 candidate authorized after DB-P2-001 review/gate report.
-- Additive migration. Legacy arrays are retained; never truncate health values.
-- Run in a transaction so a failed preflight/backfill leaves the baseline intact.
BEGIN;

DO $$
BEGIN
  IF EXISTS (
    SELECT 1 FROM "health_profiles" p
    WHERE cardinality(p."allergies") > 50
       OR cardinality(p."medicalHistory") > 50
       OR cardinality(p."currentMedications") > 50
       OR char_length(p."notes") > 1000
       OR (p."bloodType" IS NOT NULL AND p."bloodType" NOT IN ('A+', 'A-', 'B+', 'B-', 'AB+', 'AB-', 'O+', 'O-'))
       OR p."birthDate" > (CURRENT_TIMESTAMP AT TIME ZONE 'UTC')::date
  ) OR EXISTS (
    SELECT 1 FROM "health_profiles" p
    CROSS JOIN LATERAL unnest(p."allergies" || p."medicalHistory" || p."currentMedications") AS entry(value)
    WHERE entry.value IS NULL OR char_length(btrim(entry.value)) = 0 OR char_length(entry.value) > 150
  ) THEN
    RAISE EXCEPTION 'Phase 2 preflight failed: legacy profile values require an explicit mapping decision; no values are printed or truncated.';
  END IF;
END $$;

CREATE TYPE "HealthProfileEntryKind" AS ENUM ('ALLERGY', 'MEDICAL_HISTORY', 'MEDICATION');
CREATE TYPE "MedicalUploadState" AS ENUM ('WRITING', 'UNCERTAIN', 'RETRYABLE', 'COMPLETED');

ALTER TABLE "health_profiles" ADD COLUMN "version" INTEGER NOT NULL DEFAULT 1;
ALTER TABLE "health_profiles" ADD CONSTRAINT "health_profiles_version_positive" CHECK ("version" > 0);

CREATE TABLE "health_profile_entries" (
  "id" UUID NOT NULL,
  "profileId" UUID NOT NULL,
  "kind" "HealthProfileEntryKind" NOT NULL,
  "position" INTEGER NOT NULL,
  "name" VARCHAR(150) NOT NULL,
  "notes" VARCHAR(1000),
  "startDate" DATE,
  "endDate" DATE,
  CONSTRAINT "health_profile_entries_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "health_profile_entries_position_nonnegative" CHECK ("position" >= 0),
  CONSTRAINT "health_profile_entries_name_nonempty" CHECK (char_length(btrim("name")) > 0),
  CONSTRAINT "health_profile_entries_medication_dates" CHECK ("kind" = 'MEDICATION' OR ("startDate" IS NULL AND "endDate" IS NULL)),
  CONSTRAINT "health_profile_entries_date_order" CHECK ("startDate" IS NULL OR "endDate" IS NULL OR "startDate" <= "endDate")
);

CREATE TABLE "medical_upload_operations" (
  "id" UUID NOT NULL,
  "userId" UUID NOT NULL,
  "idempotencyKey" UUID NOT NULL,
  "requestDigest" CHAR(64) NOT NULL,
  "storageKey" VARCHAR(512) NOT NULL,
  "title" VARCHAR(150) NOT NULL,
  "type" "MedicalDocumentType" NOT NULL,
  "documentDate" DATE,
  "originalName" VARCHAR(255) NOT NULL,
  "contentType" VARCHAR(100) NOT NULL,
  "sizeBytes" BIGINT NOT NULL,
  "state" "MedicalUploadState" NOT NULL DEFAULT 'WRITING',
  "documentId" UUID,
  "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "updatedAt" TIMESTAMPTZ(6) NOT NULL,
  CONSTRAINT "medical_upload_operations_pkey" PRIMARY KEY ("id"),
  CONSTRAINT "medical_upload_operations_size_bounds" CHECK ("sizeBytes" BETWEEN 1 AND 10000000),
  CONSTRAINT "medical_upload_operations_digest_shape" CHECK ("requestDigest" ~ '^[0-9a-f]{64}$'),
  CONSTRAINT "medical_upload_operations_completion" CHECK (("state" = 'COMPLETED') = ("documentId" IS NOT NULL))
);

CREATE UNIQUE INDEX "health_profile_entries_profileId_kind_position_key" ON "health_profile_entries"("profileId", "kind", "position");
CREATE UNIQUE INDEX "medical_upload_operations_storageKey_key" ON "medical_upload_operations"("storageKey");
CREATE UNIQUE INDEX "medical_upload_operations_documentId_key" ON "medical_upload_operations"("documentId");
CREATE INDEX "medical_upload_operations_state_updatedAt_idx" ON "medical_upload_operations"("state", "updatedAt");
CREATE UNIQUE INDEX "medical_upload_operations_userId_idempotencyKey_key" ON "medical_upload_operations"("userId", "idempotencyKey");

ALTER TABLE "health_profile_entries" ADD CONSTRAINT "health_profile_entries_profileId_fkey" FOREIGN KEY ("profileId") REFERENCES "health_profiles"("id") ON DELETE CASCADE ON UPDATE CASCADE;
ALTER TABLE "medical_upload_operations" ADD CONSTRAINT "medical_upload_operations_userId_fkey" FOREIGN KEY ("userId") REFERENCES "users"("id") ON DELETE RESTRICT ON UPDATE CASCADE;
ALTER TABLE "medical_upload_operations" ADD CONSTRAINT "medical_upload_operations_documentId_fkey" FOREIGN KEY ("documentId") REFERENCES "medical_documents"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

INSERT INTO "health_profile_entries" ("id", "profileId", "kind", "position", "name")
SELECT gen_random_uuid(), p."id", groups.kind, (entry.ordinality - 1)::integer, btrim(entry.value)
FROM "health_profiles" p
CROSS JOIN LATERAL (VALUES
  ('ALLERGY'::"HealthProfileEntryKind", p."allergies"),
  ('MEDICAL_HISTORY'::"HealthProfileEntryKind", p."medicalHistory"),
  ('MEDICATION'::"HealthProfileEntryKind", p."currentMedications")
) AS groups(kind, names)
CROSS JOIN LATERAL unnest(groups.names) WITH ORDINALITY AS entry(value, ordinality);

COMMIT;
