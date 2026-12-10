BEGIN;
-- DropIndex
DROP INDEX "smart_alert_evaluation_identity";

-- DropIndex
DROP INDEX "smart_alert_source_changes_userId_sourceId_sourceVersion_key";

-- AlterTable
ALTER TABLE "health_sync_streams" ADD COLUMN     "lastCompletedSnapshotId" UUID;

-- AlterTable
ALTER TABLE "smart_alert_evaluations" ADD COLUMN     "sampleKey" VARCHAR(64) NOT NULL DEFAULT '',
ADD COLUMN     "sourceKind" VARCHAR(20) NOT NULL DEFAULT 'MANUAL_VITAL';

-- AlterTable
ALTER TABLE "smart_alert_rules" ADD COLUMN     "connectionId" UUID,
ADD COLUMN     "sourceApp" VARCHAR(255),
ADD COLUMN     "sourceScopeKey" VARCHAR(64) NOT NULL DEFAULT 'manual',
ADD COLUMN     "sourceType" VARCHAR(20) NOT NULL DEFAULT 'USER_INPUT';

-- AlterTable
ALTER TABLE "smart_alert_source_changes" ADD COLUMN     "nextSampleIndex" INTEGER NOT NULL DEFAULT 0,
ADD COLUMN     "sourceKind" VARCHAR(20) NOT NULL DEFAULT 'MANUAL_VITAL';

-- AlterTable
ALTER TABLE "smart_alerts" ADD COLUMN     "connectionId" UUID,
ADD COLUMN     "measuredAtNs" DECIMAL(30,0),
ADD COLUMN     "sampleKey" VARCHAR(64),
ADD COLUMN     "sourceApp" VARCHAR(255),
ADD COLUMN     "sourceKind" VARCHAR(20);

-- CreateTable
CREATE TABLE "smart_alert_hc_scans" (
    "id" UUID NOT NULL,
    "userId" UUID NOT NULL,
    "connectionId" UUID NOT NULL,
    "streamId" UUID NOT NULL,
    "snapshotId" UUID NOT NULL,
    "recordType" VARCHAR(20) NOT NULL DEFAULT 'HEART_RATE',
    "afterRecordId" UUID,
    "status" VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    "attempts" INTEGER NOT NULL DEFAULT 0,
    "leaseToken" UUID,
    "leaseUntil" TIMESTAMPTZ(6),
    "completedAt" TIMESTAMPTZ(6),
    "errorCode" VARCHAR(40),
    "createdAt" TIMESTAMPTZ(6) NOT NULL,

    CONSTRAINT "smart_alert_hc_scans_pkey" PRIMARY KEY ("id")
);

-- CreateIndex
CREATE INDEX "smart_alert_hc_scans_status_leaseUntil_createdAt_idx" ON "smart_alert_hc_scans"("status", "leaseUntil", "createdAt");

-- CreateIndex
CREATE UNIQUE INDEX "smart_alert_hc_scans_userId_snapshotId_key" ON "smart_alert_hc_scans"("userId", "snapshotId");

-- CreateIndex
CREATE UNIQUE INDEX "smart_alert_evaluation_identity" ON "smart_alert_evaluations"("userId", "ruleId", "ruleVersion", "sourceKind", "sourceId", "sourceVersion", "sampleKey");

-- CreateIndex
CREATE UNIQUE INDEX "smart_alert_source_identity" ON "smart_alert_source_changes"("userId", "sourceKind", "sourceId", "sourceVersion");

-- AddForeignKey
ALTER TABLE "smart_alert_rules" ADD CONSTRAINT "smart_alert_rules_connectionId_userId_fkey" FOREIGN KEY ("connectionId", "userId") REFERENCES "health_sync_connections"("id", "userId") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "smart_alert_hc_scans" ADD CONSTRAINT "smart_alert_hc_scans_streamId_userId_connectionId_recordTy_fkey" FOREIGN KEY ("streamId", "userId", "connectionId", "recordType") REFERENCES "health_sync_streams"("id", "userId", "connectionId", "recordType") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "smart_alert_hc_scans" ADD CONSTRAINT "smart_alert_hc_scans_snapshotId_streamId_userId_connection_fkey" FOREIGN KEY ("snapshotId", "streamId", "userId", "connectionId", "recordType") REFERENCES "health_sync_reconciliations"("id", "streamId", "userId", "connectionId", "recordType") ON DELETE RESTRICT ON UPDATE CASCADE;

-- Preserve the manual scope and add independently bound HC rules.
DROP INDEX smart_alert_active_rule_metric;
CREATE UNIQUE INDEX smart_alert_active_rule_metric ON smart_alert_rules ("userId",metric,"sourceScopeKey") WHERE "deletedAt" IS NULL;
ALTER TABLE smart_alert_rules ADD CONSTRAINT smart_alert_source_binding CHECK (
 ("sourceType"='USER_INPUT' AND "connectionId" IS NULL AND "sourceApp" IS NULL AND "sourceScopeKey"='manual') OR
 ("sourceType"='HEALTH_CONNECT' AND "connectionId" IS NOT NULL AND "sourceApp" IS NOT NULL AND length("sourceApp")>0 AND "sourceScopeKey" ~ '^[a-f0-9]{64}$' AND metric='heartRateBpm'));

-- Keep the v1 shape and its invalidation enum intact. Only v2 accepts source loss.
ALTER TABLE smart_alerts DROP CONSTRAINT smart_alert_v1_shape;
ALTER TABLE smart_alerts ADD CONSTRAINT smart_alert_v1_shape CHECK ("contractVersion" IS NULL OR (
 "contractVersion" IN (1,2) AND "ruleId" IS NOT NULL AND "ruleRevision" IS NOT NULL AND "ruleRevision">0 AND "sourceId" IS NOT NULL AND "sourceVersion" IS NOT NULL AND "sourceVersion">0
 AND metric IS NOT NULL AND severity='INFO' AND version>0 AND "evaluatedAt" IS NOT NULL AND "lastObservedAt" IS NOT NULL AND "expiresAt" IS NOT NULL
 AND validity IS NOT NULL AND validity IN ('VALID','INVALIDATED')
 AND ((validity='VALID' AND "invalidationReason" IS NULL) OR (validity='INVALIDATED' AND ("invalidationReason" IN ('SOURCE_CHANGED','SOURCE_DELETED','RULE_CHANGED','RULE_DISABLED','RULE_DELETED','DATA_EXPIRED') OR ("contractVersion"=2 AND "invalidationReason"='SOURCE_UNAVAILABLE'))))
 AND evidence IS NOT NULL AND jsonb_typeof(evidence)='object'
 AND (("contractVersion"=1 AND "sourceKind" IS NULL AND "connectionId" IS NULL AND "sourceApp" IS NULL AND "sampleKey" IS NULL AND "measuredAtNs" IS NULL)
 OR ("contractVersion"=2 AND "sourceKind" IS NOT NULL AND "sourceKind"='HC_HEART_RATE' AND metric='heartRateBpm' AND "connectionId" IS NOT NULL AND "sourceApp" IS NOT NULL AND "sampleKey" IS NOT NULL AND "sampleKey" ~ '^[a-f0-9]{64}$' AND "measuredAtNs" IS NOT NULL))));

ALTER TABLE smart_alert_source_changes DROP CONSTRAINT smart_alert_job_state;
ALTER TABLE smart_alert_source_changes ADD CONSTRAINT smart_alert_job_state CHECK (
 "sourceVersion">0 AND attempts BETWEEN 0 AND 5 AND "nextSampleIndex">=0
 AND (("sourceKind"='MANUAL_VITAL' AND "changeType" IN ('CREATE','UPDATE','DELETE') AND "nextSampleIndex"=0)
 OR ("sourceKind"='HC_HEART_RATE' AND "changeType" IN ('CREATE','UPDATE','DELETE','SNAPSHOT')))
 AND status IN ('PENDING','RUNNING','DONE','FAILED') AND (status<>'RUNNING' OR ("leaseToken" IS NOT NULL AND "leaseUntil" IS NOT NULL)));
ALTER TABLE smart_alert_evaluations ADD CONSTRAINT smart_alert_sample_identity CHECK (
 ("sourceKind"='MANUAL_VITAL' AND "sampleKey"='') OR ("sourceKind"='HC_HEART_RATE' AND "sampleKey" ~ '^[a-f0-9]{64}$'));
ALTER TABLE smart_alert_hc_scans ADD CONSTRAINT smart_alert_hc_scan_state CHECK (
 "recordType"='HEART_RATE' AND attempts BETWEEN 0 AND 5 AND status IN ('PENDING','PROCESSING','COMPLETE','SUPERSEDED','FAILED')
 AND ((status='PROCESSING' AND "leaseToken" IS NOT NULL AND "leaseUntil" IS NOT NULL) OR (status<>'PROCESSING' AND "leaseToken" IS NULL AND "leaseUntil" IS NULL))
 AND ((status IN ('COMPLETE','SUPERSEDED','FAILED') AND "completedAt" IS NOT NULL) OR (status IN ('PENDING','PROCESSING') AND "completedAt" IS NULL)));
COMMIT;

