BEGIN;
-- AlterTable
ALTER TABLE "smart_alerts" ADD COLUMN     "contractVersion" INTEGER,
ADD COLUMN     "evaluatedAt" TIMESTAMPTZ(6),
ADD COLUMN     "expiresAt" TIMESTAMPTZ(6),
ADD COLUMN     "invalidationReason" VARCHAR(30),
ADD COLUMN     "lastObservedAt" TIMESTAMPTZ(6),
ADD COLUMN     "metric" VARCHAR(40),
ADD COLUMN     "notificationEligibleAt" TIMESTAMPTZ(6),
ADD COLUMN     "ruleId" UUID,
ADD COLUMN     "ruleRevision" INTEGER,
ADD COLUMN     "sourceId" UUID,
ADD COLUMN     "sourceVersion" INTEGER,
ADD COLUMN     "validity" VARCHAR(20),
ADD COLUMN     "version" INTEGER NOT NULL DEFAULT 1;

-- CreateTable
CREATE TABLE "smart_alert_rules" (
    "id" UUID NOT NULL,
    "userId" UUID NOT NULL,
    "metric" VARCHAR(40) NOT NULL,
    "lower" DECIMAL(8,2),
    "upper" DECIMAL(8,2),
    "enabled" BOOLEAN NOT NULL DEFAULT false,
    "notificationsEnabled" BOOLEAN NOT NULL,
    "policyVersion" VARCHAR(50) NOT NULL,
    "version" INTEGER NOT NULL,
    "effectiveAt" TIMESTAMPTZ(6) NOT NULL,
    "createdAt" TIMESTAMPTZ(6) NOT NULL,
    "updatedAt" TIMESTAMPTZ(6) NOT NULL,
    "deletedAt" TIMESTAMPTZ(6),

    CONSTRAINT "smart_alert_rules_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "smart_alert_rule_revisions" (
    "id" UUID NOT NULL,
    "userId" UUID NOT NULL,
    "ruleId" UUID NOT NULL,
    "version" INTEGER NOT NULL,
    "configuration" JSONB NOT NULL,
    "createdAt" TIMESTAMPTZ(6) NOT NULL,

    CONSTRAINT "smart_alert_rule_revisions_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "smart_alert_cooldowns" (
    "id" UUID NOT NULL,
    "userId" UUID NOT NULL,
    "ruleId" UUID NOT NULL,
    "lastTriggeredAt" TIMESTAMPTZ(6) NOT NULL,
    "alertId" UUID NOT NULL,

    CONSTRAINT "smart_alert_cooldowns_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "smart_alert_evaluations" (
    "id" UUID NOT NULL,
    "userId" UUID NOT NULL,
    "ruleId" UUID NOT NULL,
    "ruleVersion" INTEGER NOT NULL,
    "sourceId" UUID NOT NULL,
    "sourceVersion" INTEGER NOT NULL,
    "outcome" VARCHAR(30) NOT NULL,
    "alertId" UUID,
    "evaluatedAt" TIMESTAMPTZ(6) NOT NULL,

    CONSTRAINT "smart_alert_evaluations_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "smart_alert_source_changes" (
    "id" UUID NOT NULL,
    "userId" UUID NOT NULL,
    "sourceId" UUID NOT NULL,
    "sourceVersion" INTEGER NOT NULL,
    "changeType" VARCHAR(10) NOT NULL,
    "occurredAt" TIMESTAMPTZ(6) NOT NULL,
    "status" VARCHAR(10) NOT NULL DEFAULT 'PENDING',
    "attempts" INTEGER NOT NULL DEFAULT 0,
    "leaseToken" UUID,
    "leaseUntil" TIMESTAMPTZ(6),
    "completedAt" TIMESTAMPTZ(6),
    "errorCode" VARCHAR(40),

    CONSTRAINT "smart_alert_source_changes_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "smart_alert_mutations" (
    "id" UUID NOT NULL,
    "userId" UUID NOT NULL,
    "operation" VARCHAR(100) NOT NULL,
    "requestKey" UUID NOT NULL,
    "digest" CHAR(64) NOT NULL,
    "result" JSONB NOT NULL,
    "createdAt" TIMESTAMPTZ(6) NOT NULL,

    CONSTRAINT "smart_alert_mutations_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "smart_alert_audits" (
    "id" UUID NOT NULL,
    "userId" UUID NOT NULL,
    "entityId" UUID NOT NULL,
    "action" VARCHAR(40) NOT NULL,
    "version" INTEGER NOT NULL,
    "createdAt" TIMESTAMPTZ(6) NOT NULL,

    CONSTRAINT "smart_alert_audits_pkey" PRIMARY KEY ("id")
);

-- CreateIndex
CREATE INDEX "smart_alert_rules_userId_deletedAt_idx" ON "smart_alert_rules"("userId", "deletedAt");

-- CreateIndex
CREATE UNIQUE INDEX "smart_alert_rules_userId_id_key" ON "smart_alert_rules"("userId", "id");

-- CreateIndex
CREATE UNIQUE INDEX "smart_alert_rule_revisions_userId_ruleId_version_key" ON "smart_alert_rule_revisions"("userId", "ruleId", "version");

-- CreateIndex
CREATE UNIQUE INDEX "smart_alert_cooldowns_userId_ruleId_key" ON "smart_alert_cooldowns"("userId", "ruleId");

-- CreateIndex
CREATE UNIQUE INDEX "smart_alert_evaluation_identity" ON "smart_alert_evaluations"("userId", "ruleId", "ruleVersion", "sourceId", "sourceVersion");

-- CreateIndex
CREATE INDEX "smart_alert_source_changes_status_leaseUntil_occurredAt_idx" ON "smart_alert_source_changes"("status", "leaseUntil", "occurredAt");

-- CreateIndex
CREATE UNIQUE INDEX "smart_alert_source_changes_userId_sourceId_sourceVersion_key" ON "smart_alert_source_changes"("userId", "sourceId", "sourceVersion");

-- CreateIndex
CREATE UNIQUE INDEX "smart_alert_mutations_userId_operation_requestKey_key" ON "smart_alert_mutations"("userId", "operation", "requestKey");

-- CreateIndex
CREATE INDEX "smart_alert_audits_userId_entityId_createdAt_idx" ON "smart_alert_audits"("userId", "entityId", "createdAt");

-- CreateIndex
CREATE INDEX "smart_alerts_userId_sourceId_idx" ON "smart_alerts"("userId", "sourceId");

-- CreateIndex
CREATE INDEX "smart_alerts_userId_ruleId_idx" ON "smart_alerts"("userId", "ruleId");

-- CreateIndex
CREATE INDEX "smart_alerts_contractVersion_validity_expiresAt_idx" ON "smart_alerts"("contractVersion", "validity", "expiresAt");

-- CreateIndex
CREATE UNIQUE INDEX "smart_alerts_userId_id_key" ON "smart_alerts"("userId", "id");

-- AddForeignKey
ALTER TABLE "smart_alerts" ADD CONSTRAINT "smart_alerts_userId_ruleId_ruleRevision_fkey" FOREIGN KEY ("userId", "ruleId", "ruleRevision") REFERENCES "smart_alert_rule_revisions"("userId", "ruleId", "version") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "smart_alert_rules" ADD CONSTRAINT "smart_alert_rules_userId_fkey" FOREIGN KEY ("userId") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "smart_alert_rule_revisions" ADD CONSTRAINT "smart_alert_rule_revisions_userId_ruleId_fkey" FOREIGN KEY ("userId", "ruleId") REFERENCES "smart_alert_rules"("userId", "id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "smart_alert_cooldowns" ADD CONSTRAINT "smart_alert_cooldowns_userId_ruleId_fkey" FOREIGN KEY ("userId", "ruleId") REFERENCES "smart_alert_rules"("userId", "id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "smart_alert_cooldowns" ADD CONSTRAINT "smart_alert_cooldowns_userId_alertId_fkey" FOREIGN KEY ("userId", "alertId") REFERENCES "smart_alerts"("userId", "id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "smart_alert_evaluations" ADD CONSTRAINT "smart_alert_evaluations_userId_ruleId_ruleVersion_fkey" FOREIGN KEY ("userId", "ruleId", "ruleVersion") REFERENCES "smart_alert_rule_revisions"("userId", "ruleId", "version") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "smart_alert_evaluations" ADD CONSTRAINT "smart_alert_evaluations_userId_alertId_fkey" FOREIGN KEY ("userId", "alertId") REFERENCES "smart_alerts"("userId", "id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "smart_alert_source_changes" ADD CONSTRAINT "smart_alert_source_changes_userId_fkey" FOREIGN KEY ("userId") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "smart_alert_mutations" ADD CONSTRAINT "smart_alert_mutations_userId_fkey" FOREIGN KEY ("userId") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "smart_alert_audits" ADD CONSTRAINT "smart_alert_audits_userId_fkey" FOREIGN KEY ("userId") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- Managed constraints: personal settings only, never medical default seeds.
CREATE UNIQUE INDEX smart_alert_active_rule_metric ON smart_alert_rules ("userId",metric) WHERE "deletedAt" IS NULL;
ALTER TABLE smart_alert_rules ADD CONSTRAINT smart_alert_rule_bounds CHECK (
 version > 0 AND metric IN ('heartRateBpm','systolicMmHg','diastolicMmHg','bodyTemperatureCelsius','respiratoryRatePerMin','oxygenSaturationPercent')
 AND ("lower" IS NOT NULL OR "upper" IS NOT NULL)
 AND ("lower" IS NULL OR "upper" IS NULL OR "lower" < "upper")
 AND ("deletedAt" IS NULL OR enabled = false));
ALTER TABLE smart_alerts ADD CONSTRAINT smart_alert_v1_shape CHECK ("contractVersion" IS NULL OR (
 "contractVersion" = 1 AND "ruleId" IS NOT NULL AND "ruleRevision" IS NOT NULL AND "ruleRevision" > 0 AND "sourceId" IS NOT NULL AND "sourceVersion" IS NOT NULL AND "sourceVersion" > 0
 AND metric IS NOT NULL AND severity = 'INFO' AND version > 0 AND "evaluatedAt" IS NOT NULL AND "lastObservedAt" IS NOT NULL AND "expiresAt" IS NOT NULL
 AND validity IS NOT NULL AND validity IN ('VALID','INVALIDATED') AND ((validity='VALID' AND "invalidationReason" IS NULL) OR (validity='INVALIDATED' AND "invalidationReason" IN ('SOURCE_CHANGED','SOURCE_DELETED','RULE_CHANGED','RULE_DISABLED','RULE_DELETED','DATA_EXPIRED')))
 AND evidence IS NOT NULL AND jsonb_typeof(evidence)='object'));
ALTER TABLE smart_alert_source_changes ADD CONSTRAINT smart_alert_job_state CHECK (
 "sourceVersion">0 AND attempts BETWEEN 0 AND 5 AND "changeType" IN ('CREATE','UPDATE','DELETE')
 AND status IN ('PENDING','RUNNING','DONE','FAILED')
 AND (status <> 'RUNNING' OR ("leaseToken" IS NOT NULL AND "leaseUntil" IS NOT NULL)));
ALTER TABLE smart_alert_rule_revisions ADD CONSTRAINT smart_alert_revision_shape CHECK (version>0 AND jsonb_typeof(configuration)='object');
ALTER TABLE smart_alert_evaluations ADD CONSTRAINT smart_alert_evaluation_shape CHECK ("ruleVersion">0 AND "sourceVersion">0 AND outcome IN ('SOURCE_CHANGED','STALE_OR_FUTURE','BEFORE_RULE','MISSING','WITHIN_BOUNDS','COOLDOWN','CREATED'));

COMMIT;
