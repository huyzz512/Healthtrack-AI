BEGIN;

-- AlterTable
ALTER TABLE "reports" ADD COLUMN     "attemptNumber" INTEGER NOT NULL DEFAULT 0,
ADD COLUMN     "byteCount" INTEGER,
ADD COLUMN     "contentType" VARCHAR(100),
ADD COLUMN     "contractVersion" INTEGER,
ADD COLUMN     "creationDigest" CHAR(64),
ADD COLUMN     "dataAsOf" TIMESTAMPTZ(6),
ADD COLUMN     "idempotencyKey" UUID,
ADD COLUMN     "request" JSONB,
ADD COLUMN     "requestedAt" TIMESTAMPTZ(6),
ADD COLUMN     "sha256" CHAR(64),
ADD COLUMN     "startedAt" TIMESTAMPTZ(6),
ADD COLUMN     "timezone" VARCHAR(100),
ADD COLUMN     "updatedAt" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
ADD COLUMN     "version" INTEGER NOT NULL DEFAULT 1;

-- CreateTable
CREATE TABLE "report_generation_attempts" (
    "id" UUID NOT NULL,
    "userId" UUID NOT NULL,
    "reportId" UUID NOT NULL,
    "number" INTEGER NOT NULL,
    "operation" VARCHAR(10) NOT NULL,
    "requestKey" UUID NOT NULL,
    "requestDigest" CHAR(64) NOT NULL,
    "requestedFamilyId" UUID NOT NULL,
    "authorizedUntil" TIMESTAMPTZ(6) NOT NULL,
    "status" "ReportStatus" NOT NULL DEFAULT 'REQUESTED',
    "leaseToken" UUID,
    "leaseExpiresAt" TIMESTAMPTZ(6),
    "candidateStorageKey" VARCHAR(512),
    "errorCode" VARCHAR(100),
    "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "startedAt" TIMESTAMPTZ(6),
    "finishedAt" TIMESTAMPTZ(6),

    CONSTRAINT "report_generation_attempts_pkey" PRIMARY KEY ("id")
);

-- CreateIndex
CREATE UNIQUE INDEX "report_generation_attempts_candidateStorageKey_key" ON "report_generation_attempts"("candidateStorageKey");

-- CreateIndex
CREATE INDEX "report_generation_attempts_status_leaseExpiresAt_createdAt_idx" ON "report_generation_attempts"("status", "leaseExpiresAt", "createdAt");

-- CreateIndex
CREATE UNIQUE INDEX "report_generation_attempts_reportId_number_key" ON "report_generation_attempts"("reportId", "number");

-- CreateIndex
CREATE UNIQUE INDEX "report_generation_attempts_userId_reportId_operation_reques_key" ON "report_generation_attempts"("userId", "reportId", "operation", "requestKey");

-- CreateIndex
CREATE INDEX "reports_status_requestedAt_id_idx" ON "reports"("status", "requestedAt", "id");

-- CreateIndex
CREATE INDEX "reports_userId_status_createdAt_idx" ON "reports"("userId", "status", "createdAt");

-- CreateIndex
CREATE UNIQUE INDEX "reports_id_userId_key" ON "reports"("id", "userId");

-- CreateIndex
CREATE UNIQUE INDEX "reports_userId_idempotencyKey_key" ON "reports"("userId", "idempotencyKey");

-- AddForeignKey
ALTER TABLE "report_generation_attempts" ADD CONSTRAINT "report_generation_attempts_reportId_userId_fkey" FOREIGN KEY ("reportId", "userId") REFERENCES "reports"("id", "userId") ON DELETE RESTRICT ON UPDATE CASCADE;



-- Managed metadata is conditional: every original legacy value remains valid.
ALTER TABLE "reports" ADD CONSTRAINT "reports_version_positive" CHECK ("version">0 AND "attemptNumber">=0);
ALTER TABLE "reports" ADD CONSTRAINT "reports_retry_pair" CHECK (
 ("idempotencyKey" IS NULL AND "creationDigest" IS NULL) OR
 ("idempotencyKey" IS NOT NULL AND "creationDigest" IS NOT NULL AND "creationDigest" ~ '^[0-9a-f]{64}$'
));
ALTER TABLE "reports" ADD CONSTRAINT "reports_managed" CHECK ("contractVersion" IS NULL OR (
 "contractVersion"=1 AND "attemptNumber">0 AND "idempotencyKey" IS NOT NULL AND "creationDigest" IS NOT NULL
 AND "timezone" IS NOT NULL AND "requestedAt" IS NOT NULL AND "request" IS NOT NULL
 AND jsonb_typeof("request")='object' AND "request"->'includeAiSummary'='false'::jsonb
 AND "request" ?& ARRAY['startDate','endDate','timezone','sections','includeAiSummary']
 AND ("request" - ARRAY['startDate','endDate','timezone','sections','includeAiSummary','bodySource','vitalsSource','activitySource','sleepSource','goalIds'])='{}'::jsonb
 AND jsonb_typeof("request"->'startDate')='string' AND jsonb_typeof("request"->'endDate')='string'
 AND jsonb_typeof("request"->'timezone')='string' AND jsonb_typeof("request"->'sections')='array'
 AND "request"->>'timezone'="timezone" AND "request"->'sections'=to_jsonb("selectedSections")
 AND cardinality("selectedSections") BETWEEN 1 AND 7 AND "selectedSections" <@ ARRAY['BODY_METRICS','VITAL_SIGNS','ACTIVITY','NUTRITION','MOOD','GOALS','SLEEP']::text[]
 AND "periodFrom"<"periodTo" AND "aiSummaryIncluded"=false
 AND ( (status='READY' AND "generatedAt" IS NOT NULL AND "dataAsOf" IS NOT NULL AND "storageKey" IS NOT NULL
     AND "contentType" IS NOT NULL AND "contentType"='application/pdf' AND "byteCount" IS NOT NULL AND "byteCount" BETWEEN 1 AND 10000000
     AND "sha256" IS NOT NULL AND "sha256" ~ '^[0-9a-f]{64}$'
 AND "errorCode" IS NULL)
   OR (status<>'READY' AND "storageKey" IS NULL AND "contentType" IS NULL AND "byteCount" IS NULL AND "sha256" IS NULL AND "generatedAt" IS NULL))
));
ALTER TABLE "report_generation_attempts" ADD CONSTRAINT "report_attempt_values" CHECK (
 "number">0 AND "operation" IN ('CREATE','RETRY') AND "requestDigest" ~ '^[0-9a-f]{64}$'

 AND ("startedAt" IS NULL OR "startedAt">="createdAt") AND ("finishedAt" IS NULL OR "finishedAt">="createdAt")
 AND ("startedAt" IS NULL OR "finishedAt" IS NULL OR "finishedAt">="startedAt")
 AND ("leaseExpiresAt" IS NULL OR "leaseExpiresAt"<="authorizedUntil")
 AND ((status='REQUESTED' AND "leaseToken" IS NULL AND "leaseExpiresAt" IS NULL AND "startedAt" IS NULL AND "finishedAt" IS NULL AND "errorCode" IS NULL)
   OR (status='GENERATING' AND "leaseToken" IS NOT NULL AND "leaseExpiresAt" IS NOT NULL AND "startedAt" IS NOT NULL AND "leaseExpiresAt">"startedAt" AND "finishedAt" IS NULL AND "candidateStorageKey" IS NOT NULL AND "errorCode" IS NULL)
   OR (status='READY' AND "leaseToken" IS NOT NULL AND "startedAt" IS NOT NULL AND "finishedAt" IS NOT NULL AND "candidateStorageKey" IS NOT NULL AND "errorCode" IS NULL)
   OR (status='FAILED' AND "finishedAt" IS NOT NULL AND "errorCode" IS NOT NULL))
);

COMMIT;
