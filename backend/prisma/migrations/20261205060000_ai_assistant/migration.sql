BEGIN;
-- Additive Phase 9 migration. Legacy rows retain all original values.
-- AlterTable
ALTER TABLE "ai_conversations" ADD COLUMN     "contractVersion" INTEGER,
ADD COLUMN     "creationDigest" CHAR(64),
ADD COLUMN     "creationKey" UUID,
ADD COLUMN     "deletionDigest" CHAR(64),
ADD COLUMN     "deletionKey" UUID,
ADD COLUMN     "historyGrantedAt" TIMESTAMPTZ(6),
ADD COLUMN     "historyPolicyVersion" VARCHAR(50),
ADD COLUMN     "mode" VARCHAR(30),
ADD COLUMN     "providerPolicyVersion" VARCHAR(50),
ADD COLUMN     "version" INTEGER NOT NULL DEFAULT 1;

-- AlterTable
ALTER TABLE "ai_messages" ADD COLUMN     "contentFormat" VARCHAR(30),
ADD COLUMN     "contentKeyId" VARCHAR(50),
ADD COLUMN     "turnId" UUID,
ADD COLUMN     "userId" UUID;

-- AlterTable
ALTER TABLE "user_consents" ADD COLUMN     "allowedSections" JSONB,
ADD COLUMN     "contractVersion" INTEGER,
ADD COLUMN     "providerPolicyVersion" VARCHAR(50),
ADD COLUMN     "revision" INTEGER NOT NULL DEFAULT 0;

-- CreateTable
CREATE TABLE "ai_turns" (
    "promptDigest" CHAR(64) NOT NULL,
    "id" UUID NOT NULL,
    "userId" UUID NOT NULL,
    "conversationId" UUID,
    "retryOfTurnId" UUID,
    "retryNumber" INTEGER NOT NULL DEFAULT 1,
    "contractVersion" INTEGER NOT NULL DEFAULT 1,
    "version" INTEGER NOT NULL DEFAULT 1,
    "requestKey" UUID NOT NULL,
    "requestDigest" CHAR(64) NOT NULL,
    "digestKeyId" VARCHAR(50) NOT NULL,
    "mode" VARCHAR(30) NOT NULL,
    "saveHistory" BOOLEAN NOT NULL,
    "includeHistory" BOOLEAN NOT NULL,
    "contextSelection" JSONB,
    "factDigest" CHAR(64),
    "contextAsOf" TIMESTAMPTZ(6),
    "consentId" UUID,
    "consentRevision" INTEGER,
    "providerPolicyVersion" VARCHAR(50) NOT NULL,
    "historyPolicyVersion" VARCHAR(50),
    "status" VARCHAR(20) NOT NULL DEFAULT 'REQUESTED',
    "generationNonce" UUID NOT NULL,
    "conversationVersion" INTEGER,
    "requestedFamilyId" UUID NOT NULL,
    "authorizedUntil" TIMESTAMPTZ(6) NOT NULL,
    "expiresAt" TIMESTAMPTZ(6) NOT NULL,
    "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "startedAt" TIMESTAMPTZ(6),
    "completedAt" TIMESTAMPTZ(6),
    "dispatchedAt" TIMESTAMPTZ(6),
    "errorCode" VARCHAR(100),
    "provider" VARCHAR(30) NOT NULL,
    "model" VARCHAR(100) NOT NULL,
    "rateVersion" VARCHAR(50) NOT NULL,
    "inputTokens" INTEGER,
    "outputTokens" INTEGER,
    "reservedMicroUsd" BIGINT NOT NULL DEFAULT 0,
    "settledMicroUsd" BIGINT NOT NULL DEFAULT 0,
    "usageCertain" BOOLEAN NOT NULL DEFAULT false,
    "dayWindow" VARCHAR(10) NOT NULL,
    "monthWindow" VARCHAR(7) NOT NULL,

    CONSTRAINT "ai_turns_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "ai_consent_events" (
    "id" UUID NOT NULL,
    "userId" UUID NOT NULL,
    "consentId" UUID NOT NULL,
    "revision" INTEGER NOT NULL,
    "type" "ConsentType" NOT NULL,
    "status" "ConsentStatus" NOT NULL,
    "policyVersion" VARCHAR(50) NOT NULL,
    "providerPolicyVersion" VARCHAR(50),
    "allowedSections" JSONB,
    "requestKey" UUID NOT NULL,
    "requestDigest" CHAR(64) NOT NULL,
    "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "ai_consent_events_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "ai_usage_windows" (
    "id" VARCHAR(150) NOT NULL,
    "scope" VARCHAR(10) NOT NULL,
    "subject" VARCHAR(50) NOT NULL,
    "userId" UUID,
    "kind" VARCHAR(30) NOT NULL,
    "window" VARCHAR(25) NOT NULL,
    "count" INTEGER NOT NULL DEFAULT 0,
    "reservedMicroUsd" BIGINT NOT NULL DEFAULT 0,
    "settledMicroUsd" BIGINT NOT NULL DEFAULT 0,
    "version" INTEGER NOT NULL DEFAULT 1,
    "updatedAt" TIMESTAMPTZ(6) NOT NULL,

    CONSTRAINT "ai_usage_windows_pkey" PRIMARY KEY ("id")
);

-- CreateIndex
CREATE INDEX "ai_turns_status_expiresAt_idx" ON "ai_turns"("status", "expiresAt");

-- CreateIndex
CREATE INDEX "ai_turns_conversationId_status_idx" ON "ai_turns"("conversationId", "status");

-- CreateIndex
CREATE INDEX "ai_turns_userId_createdAt_idx" ON "ai_turns"("userId", "createdAt");

-- CreateIndex
CREATE UNIQUE INDEX "ai_turns_id_userId_key" ON "ai_turns"("id", "userId");

-- CreateIndex
CREATE UNIQUE INDEX "ai_turns_id_userId_conversationId_key" ON "ai_turns"("id", "userId", "conversationId");

-- CreateIndex
CREATE UNIQUE INDEX "ai_turns_userId_requestKey_key" ON "ai_turns"("userId", "requestKey");

-- CreateIndex
CREATE UNIQUE INDEX "ai_turns_retryOfTurnId_key" ON "ai_turns"("retryOfTurnId");

-- CreateIndex
CREATE INDEX "ai_consent_events_userId_type_createdAt_idx" ON "ai_consent_events"("userId", "type", "createdAt");

-- CreateIndex
CREATE UNIQUE INDEX "ai_consent_events_userId_type_requestKey_key" ON "ai_consent_events"("userId", "type", "requestKey");

-- CreateIndex
CREATE UNIQUE INDEX "ai_consent_events_consentId_revision_key" ON "ai_consent_events"("consentId", "revision");

-- CreateIndex
CREATE UNIQUE INDEX "ai_usage_windows_scope_subject_kind_window_key" ON "ai_usage_windows"("scope", "subject", "kind", "window");

-- CreateIndex
CREATE UNIQUE INDEX "ai_conversations_id_userId_key" ON "ai_conversations"("id", "userId");

-- CreateIndex
CREATE UNIQUE INDEX "ai_conversations_userId_creationKey_key" ON "ai_conversations"("userId", "creationKey");

-- CreateIndex
CREATE UNIQUE INDEX "ai_messages_turnId_role_key" ON "ai_messages"("turnId", "role");

-- CreateIndex
CREATE UNIQUE INDEX "user_consents_id_userId_key" ON "user_consents"("id", "userId");

-- AddForeignKey
ALTER TABLE "ai_messages" ADD CONSTRAINT "ai_messages_conversationId_userId_fkey" FOREIGN KEY ("conversationId", "userId") REFERENCES "ai_conversations"("id", "userId") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "ai_messages" ADD CONSTRAINT "ai_messages_turnId_userId_conversationId_fkey" FOREIGN KEY ("turnId", "userId", "conversationId") REFERENCES "ai_turns"("id", "userId", "conversationId") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "ai_turns" ADD CONSTRAINT "ai_turns_userId_fkey" FOREIGN KEY ("userId") REFERENCES "users"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "ai_turns" ADD CONSTRAINT "ai_turns_conversationId_userId_fkey" FOREIGN KEY ("conversationId", "userId") REFERENCES "ai_conversations"("id", "userId") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "ai_turns" ADD CONSTRAINT "ai_turns_retryOfTurnId_userId_fkey" FOREIGN KEY ("retryOfTurnId", "userId") REFERENCES "ai_turns"("id", "userId") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "ai_consent_events" ADD CONSTRAINT "ai_consent_events_userId_fkey" FOREIGN KEY ("userId") REFERENCES "users"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "ai_consent_events" ADD CONSTRAINT "ai_consent_events_consentId_userId_fkey" FOREIGN KEY ("consentId", "userId") REFERENCES "user_consents"("id", "userId") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "ai_usage_windows" ADD CONSTRAINT "ai_usage_windows_userId_fkey" FOREIGN KEY ("userId") REFERENCES "users"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

ALTER TABLE ai_conversations ADD CONSTRAINT ai_conversations_managed_check CHECK (
 "version">0 AND ("contractVersion" IS NULL OR COALESCE(
 "contractVersion"=1 AND mode IN ('GENERAL','HEALTH_CONTEXT','PERSONAL_SUMMARY')
 AND "historyPolicyVersion" IS NOT NULL AND "historyGrantedAt" IS NOT NULL
 AND "providerPolicyVersion" IS NOT NULL AND "creationKey" IS NOT NULL
 AND "creationDigest" ~ '^[a-f0-9]{64}$',false))
 AND (("deletionKey" IS NULL AND "deletionDigest" IS NULL) OR
 COALESCE("deletedAt" IS NOT NULL AND "deletionKey" IS NOT NULL AND "deletionDigest" ~ '^[a-f0-9]{64}$',false)));
ALTER TABLE ai_messages ADD CONSTRAINT ai_messages_managed_check CHECK (
 ("contentFormat" IS NULL AND "contentKeyId" IS NULL AND "userId" IS NULL AND "turnId" IS NULL)
 OR COALESCE("contentFormat"='AES_256_GCM_V1' AND "contentKeyId" IS NOT NULL
 AND "userId" IS NOT NULL AND "turnId" IS NOT NULL AND content LIKE 'v1.%',false));
ALTER TABLE user_consents ADD CONSTRAINT user_consents_managed_check CHECK (
 ("contractVersion" IS NULL AND revision=0) OR COALESCE("contractVersion"=1
 AND revision>0 AND "providerPolicyVersion" IS NOT NULL AND jsonb_typeof("allowedSections")='array'
 AND "allowedSections" <@ '["BODY_METRICS","VITAL_SIGNS","ACTIVITY","NUTRITION","MOOD","GOALS","SLEEP"]'::jsonb
 AND (status='REVOKED' OR ("grantedAt" IS NOT NULL AND jsonb_array_length("allowedSections")>0)),false));
ALTER TABLE ai_turns ADD CONSTRAINT ai_turns_managed_check CHECK (COALESCE(
 "contractVersion"=1 AND version>0 AND "retryNumber" BETWEEN 1 AND 3
 AND ("retryOfTurnId" IS NOT NULL OR "retryNumber"=1)
 AND "retryOfTurnId" IS DISTINCT FROM id
 AND mode IN ('GENERAL','HEALTH_CONTEXT','PERSONAL_SUMMARY')
 AND status IN ('REQUESTED','GENERATING','SUCCEEDED','FAILED','CANCELLED')
 AND provider IN ('mock','openai')
 AND "requestDigest" ~ '^[a-f0-9]{64}$' AND "promptDigest" ~ '^[a-f0-9]{64}$'
 AND "reservedMicroUsd">=0 AND "settledMicroUsd">=0
 AND ("inputTokens" IS NULL OR "inputTokens" BETWEEN 0 AND 100000)
 AND ("outputTokens" IS NULL OR "outputTokens" BETWEEN 0 AND 2048)
 AND "expiresAt"<="authorizedUntil" AND "expiresAt">"createdAt"
 AND "expiresAt"<="createdAt"+interval '30 seconds'
 AND (("saveHistory" AND "conversationId" IS NOT NULL AND "conversationVersion">0 AND "historyPolicyVersion" IS NOT NULL)
 OR (NOT "saveHistory" AND "conversationId" IS NULL AND "conversationVersion" IS NULL AND "historyPolicyVersion" IS NULL AND NOT "includeHistory"))
 AND ((mode='GENERAL' AND "contextSelection" IS NULL AND "factDigest" IS NULL AND "consentId" IS NULL AND "consentRevision" IS NULL AND "contextAsOf" IS NULL)
 OR (mode<>'GENERAL' AND jsonb_typeof("contextSelection")='object' AND "factDigest" ~ '^[a-f0-9]{64}$' AND "consentId" IS NOT NULL AND "consentRevision">0 AND "contextAsOf" IS NOT NULL))
 AND ((status IN ('REQUESTED','GENERATING') AND "completedAt" IS NULL AND "errorCode" IS NULL)
 OR (status='SUCCEEDED' AND "completedAt" IS NOT NULL AND "dispatchedAt" IS NOT NULL AND "errorCode" IS NULL)
 OR (status IN ('FAILED','CANCELLED') AND "completedAt" IS NOT NULL AND "errorCode" IS NOT NULL)),false));
ALTER TABLE ai_consent_events ADD CONSTRAINT ai_consent_events_managed_check CHECK (COALESCE(
 revision>0 AND "requestDigest" ~ '^[a-f0-9]{64}$' AND "providerPolicyVersion" IS NOT NULL
 AND jsonb_typeof("allowedSections")='array',false));
ALTER TABLE ai_usage_windows ADD CONSTRAINT ai_usage_windows_managed_check CHECK (
 count>=0 AND version>0 AND "reservedMicroUsd">=0 AND "settledMicroUsd">=0
 AND ((scope='USER' AND "userId" IS NOT NULL AND subject="userId"::text AND kind IN ('REQUESTS_MINUTE','REQUESTS_DAY'))
 OR (scope='PROJECT' AND "userId" IS NULL AND subject='project' AND kind IN ('SPEND_DAY','SPEND_MONTH'))));
COMMIT;
