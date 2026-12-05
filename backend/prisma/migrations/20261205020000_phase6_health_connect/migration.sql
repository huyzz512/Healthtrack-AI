BEGIN;

-- CreateTable
CREATE TABLE "health_sync_connections" (
    "id" UUID NOT NULL,
    "userId" UUID NOT NULL,
    "installationId" UUID NOT NULL,
    "status" VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    "version" INTEGER NOT NULL DEFAULT 1,
    "allowedDataTypes" JSONB NOT NULL,
    "consentPolicyVersion" VARCHAR(64) NOT NULL,
    "consentRecordedAt" TIMESTAMPTZ(6) NOT NULL,
    "creationKey" UUID NOT NULL,
    "creationDigest" CHAR(64) NOT NULL,
    "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMPTZ(6) NOT NULL,

    CONSTRAINT "health_sync_connections_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "health_sync_consent_events" (
    "id" UUID NOT NULL,
    "userId" UUID NOT NULL,
    "connectionId" UUID NOT NULL,
    "connectionVersion" INTEGER NOT NULL,
    "allowedDataTypes" JSONB NOT NULL,
    "status" VARCHAR(20) NOT NULL,
    "consentPolicyVersion" VARCHAR(64) NOT NULL,
    "recordedAt" TIMESTAMPTZ(6) NOT NULL,

    CONSTRAINT "health_sync_consent_events_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "health_sync_streams" (
    "id" UUID NOT NULL,
    "userId" UUID NOT NULL,
    "connectionId" UUID NOT NULL,
    "recordType" VARCHAR(20) NOT NULL,
    "nextSequence" BIGINT NOT NULL DEFAULT 1,
    "latestOutcomes" JSONB,
    "lastAcknowledgedBatchAt" TIMESTAMPTZ(6),
    "lastCompletedSnapshotAt" TIMESTAMPTZ(6),
    "coverageState" VARCHAR(30) NOT NULL DEFAULT 'NEVER_SYNCED',
    "verifiedFromNs" DECIMAL(30,0),
    "verifiedToNs" DECIMAL(30,0),

    CONSTRAINT "health_sync_streams_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "health_sync_batches" (
    "id" UUID NOT NULL,
    "userId" UUID NOT NULL,
    "connectionId" UUID NOT NULL,
    "streamId" UUID NOT NULL,
    "recordType" VARCHAR(20) NOT NULL,
    "idempotencyKey" UUID NOT NULL,
    "sequence" BIGINT NOT NULL,
    "requestDigest" CHAR(64) NOT NULL,
    "connectionVersion" INTEGER NOT NULL,
    "snapshotId" UUID,
    "receipt" JSONB NOT NULL,
    "processedAt" TIMESTAMPTZ(6) NOT NULL,

    CONSTRAINT "health_sync_batches_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "health_sync_imported_records" (
    "id" UUID NOT NULL,
    "userId" UUID NOT NULL,
    "connectionId" UUID NOT NULL,
    "streamId" UUID NOT NULL,
    "recordType" VARCHAR(20) NOT NULL,
    "sourceRecordId" VARCHAR(255) NOT NULL,
    "sourceApp" VARCHAR(255),
    "sourceDeviceType" INTEGER,
    "sourceModifiedNs" DECIMAL(30,0),
    "eventStartNs" DECIMAL(30,0),
    "eventEndNs" DECIMAL(30,0),
    "payload" JSONB,
    "payloadDigest" CHAR(64),
    "version" INTEGER NOT NULL DEFAULT 1,
    "lastAppliedSequence" BIGINT NOT NULL,
    "lastSeenSnapshotId" UUID,
    "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMPTZ(6) NOT NULL,
    "lastVerifiedAt" TIMESTAMPTZ(6),
    "deletedAt" TIMESTAMPTZ(6),
    "deleteReason" VARCHAR(30),

    CONSTRAINT "health_sync_imported_records_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "health_sync_reconciliations" (
    "id" UUID NOT NULL,
    "userId" UUID NOT NULL,
    "connectionId" UUID NOT NULL,
    "streamId" UUID NOT NULL,
    "recordType" VARCHAR(20) NOT NULL,
    "scopeConnectionVersion" INTEGER NOT NULL,
    "fromNs" DECIMAL(30,0) NOT NULL,
    "toNs" DECIMAL(30,0) NOT NULL,
    "state" VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    "seenCount" INTEGER NOT NULL DEFAULT 0,
    "rejectedCount" INTEGER NOT NULL DEFAULT 0,
    "startSequence" BIGINT NOT NULL,
    "creationKey" UUID NOT NULL,
    "creationDigest" CHAR(64) NOT NULL,
    "finalizationKey" UUID,
    "finalizationDigest" CHAR(64),
    "completionReceipt" JSONB,
    "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "finalizedAt" TIMESTAMPTZ(6),

    CONSTRAINT "health_sync_reconciliations_pkey" PRIMARY KEY ("id")
);

-- CreateIndex
CREATE INDEX "health_sync_connections_userId_createdAt_idx" ON "health_sync_connections"("userId", "createdAt");

-- CreateIndex
CREATE UNIQUE INDEX "health_sync_connections_id_userId_key" ON "health_sync_connections"("id", "userId");

-- CreateIndex
CREATE UNIQUE INDEX "health_sync_connections_userId_creationKey_key" ON "health_sync_connections"("userId", "creationKey");

-- CreateIndex
CREATE UNIQUE INDEX "health_sync_consent_events_connectionId_connectionVersion_key" ON "health_sync_consent_events"("connectionId", "connectionVersion");

-- CreateIndex
CREATE UNIQUE INDEX "health_sync_streams_connectionId_recordType_key" ON "health_sync_streams"("connectionId", "recordType");

-- CreateIndex
CREATE UNIQUE INDEX "health_sync_streams_id_userId_connectionId_recordType_key" ON "health_sync_streams"("id", "userId", "connectionId", "recordType");

-- CreateIndex
CREATE INDEX "health_sync_batches_userId_connectionId_processedAt_idx" ON "health_sync_batches"("userId", "connectionId", "processedAt");

-- CreateIndex
CREATE UNIQUE INDEX "health_sync_batches_connectionId_idempotencyKey_key" ON "health_sync_batches"("connectionId", "idempotencyKey");

-- CreateIndex
CREATE UNIQUE INDEX "health_sync_batches_streamId_sequence_key" ON "health_sync_batches"("streamId", "sequence");

-- CreateIndex
CREATE INDEX "health_sync_imported_records_userId_connectionId_recordType_idx" ON "health_sync_imported_records"("userId", "connectionId", "recordType", "eventStartNs", "id");

-- CreateIndex
CREATE INDEX "health_sync_imported_records_streamId_lastSeenSnapshotId_ev_idx" ON "health_sync_imported_records"("streamId", "lastSeenSnapshotId", "eventStartNs");

-- CreateIndex
CREATE UNIQUE INDEX "health_sync_imported_records_connectionId_recordType_source_key" ON "health_sync_imported_records"("connectionId", "recordType", "sourceRecordId");

-- CreateIndex
CREATE UNIQUE INDEX "health_sync_reconciliations_id_streamId_userId_connectionId_key" ON "health_sync_reconciliations"("id", "streamId", "userId", "connectionId", "recordType");

-- CreateIndex
CREATE UNIQUE INDEX "health_sync_reconciliations_connectionId_creationKey_key" ON "health_sync_reconciliations"("connectionId", "creationKey");

-- CreateIndex
CREATE UNIQUE INDEX "health_sync_reconciliations_connectionId_finalizationKey_key" ON "health_sync_reconciliations"("connectionId", "finalizationKey");

-- AddForeignKey
ALTER TABLE "health_sync_connections" ADD CONSTRAINT "health_sync_connections_userId_fkey" FOREIGN KEY ("userId") REFERENCES "users"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "health_sync_consent_events" ADD CONSTRAINT "health_sync_consent_events_connectionId_userId_fkey" FOREIGN KEY ("connectionId", "userId") REFERENCES "health_sync_connections"("id", "userId") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "health_sync_streams" ADD CONSTRAINT "health_sync_streams_connectionId_userId_fkey" FOREIGN KEY ("connectionId", "userId") REFERENCES "health_sync_connections"("id", "userId") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "health_sync_batches" ADD CONSTRAINT "health_sync_batches_streamId_userId_connectionId_recordTyp_fkey" FOREIGN KEY ("streamId", "userId", "connectionId", "recordType") REFERENCES "health_sync_streams"("id", "userId", "connectionId", "recordType") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "health_sync_batches" ADD CONSTRAINT "health_sync_batches_snapshotId_streamId_userId_connectionI_fkey" FOREIGN KEY ("snapshotId", "streamId", "userId", "connectionId", "recordType") REFERENCES "health_sync_reconciliations"("id", "streamId", "userId", "connectionId", "recordType") ON DELETE NO ACTION ON UPDATE NO ACTION;

-- AddForeignKey
ALTER TABLE "health_sync_imported_records" ADD CONSTRAINT "health_sync_imported_records_streamId_userId_connectionId__fkey" FOREIGN KEY ("streamId", "userId", "connectionId", "recordType") REFERENCES "health_sync_streams"("id", "userId", "connectionId", "recordType") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "health_sync_imported_records" ADD CONSTRAINT "health_sync_imported_records_lastSeenSnapshotId_streamId_u_fkey" FOREIGN KEY ("lastSeenSnapshotId", "streamId", "userId", "connectionId", "recordType") REFERENCES "health_sync_reconciliations"("id", "streamId", "userId", "connectionId", "recordType") ON DELETE NO ACTION ON UPDATE NO ACTION;

-- AddForeignKey
ALTER TABLE "health_sync_reconciliations" ADD CONSTRAINT "health_sync_reconciliations_streamId_userId_connectionId_r_fkey" FOREIGN KEY ("streamId", "userId", "connectionId", "recordType") REFERENCES "health_sync_streams"("id", "userId", "connectionId", "recordType") ON DELETE RESTRICT ON UPDATE CASCADE;

-- Scope and lifecycle constraints supplement Prisma's additive schema.
CREATE UNIQUE INDEX "health_sync_one_active_connection" ON "health_sync_connections" ("userId") WHERE "status" = 'ACTIVE';
CREATE UNIQUE INDEX "health_sync_one_open_snapshot" ON "health_sync_reconciliations" ("streamId") WHERE "state" = 'OPEN';

ALTER TABLE "health_sync_connections" ADD CONSTRAINT "health_sync_connection_valid" CHECK (
  "status" IN ('ACTIVE','DISCONNECTED') AND "version" > 0
  AND "creationDigest" ~ '^[0-9a-f]{64}$'
  AND "consentPolicyVersion" = 'health-connect-upload-v1'
  AND jsonb_typeof("allowedDataTypes") = 'array' AND jsonb_array_length("allowedDataTypes") <= 6
  AND "allowedDataTypes" <@ '["STEPS","HEART_RATE","SLEEP","EXERCISE","WEIGHT","HEIGHT"]'::jsonb
);
ALTER TABLE "health_sync_consent_events" ADD CONSTRAINT "health_sync_consent_valid" CHECK (
  "connectionVersion" > 0 AND "status" IN ('ACTIVE','DISCONNECTED')
  AND "consentPolicyVersion" = 'health-connect-upload-v1'
  AND jsonb_typeof("allowedDataTypes") = 'array' AND jsonb_array_length("allowedDataTypes") <= 6
  AND "allowedDataTypes" <@ '["STEPS","HEART_RATE","SLEEP","EXERCISE","WEIGHT","HEIGHT"]'::jsonb
);
ALTER TABLE "health_sync_streams" ADD CONSTRAINT "health_sync_stream_valid" CHECK (
  "recordType" IN ('STEPS','HEART_RATE','SLEEP','EXERCISE','WEIGHT','HEIGHT')
  AND "nextSequence" BETWEEN 1 AND 9007199254740991
  AND "coverageState" IN ('NEVER_SYNCED','COMPLETE_WITHIN_WINDOW','PARTIAL','REBASE_REQUIRED')
  AND (("verifiedFromNs" IS NULL AND "verifiedToNs" IS NULL) OR
    ("verifiedFromNs" IS NOT NULL AND "verifiedToNs" IS NOT NULL AND "verifiedFromNs" < "verifiedToNs"))
);
ALTER TABLE "health_sync_batches" ADD CONSTRAINT "health_sync_batch_valid" CHECK (
  "sequence" BETWEEN 1 AND 9007199254740990 AND "connectionVersion" > 0
  AND "requestDigest" ~ '^[0-9a-f]{64}$' AND jsonb_typeof("receipt") = 'object'
);
ALTER TABLE "health_sync_imported_records" ADD CONSTRAINT "health_sync_observation_valid" CHECK (
  "version" > 0 AND "lastAppliedSequence" BETWEEN 1 AND 9007199254740991
  AND ("sourceDeviceType" IS NULL OR "sourceDeviceType" >= 0)
  AND (("deletedAt" IS NULL AND "deleteReason" IS NULL) OR
    ("deletedAt" IS NOT NULL AND "deleteReason" IS NOT NULL AND "deleteReason" IN ('SOURCE_DELETED','SNAPSHOT_ABSENT')))
  AND (("payload" IS NULL AND "payloadDigest" IS NULL AND "sourceModifiedNs" IS NULL AND "eventStartNs" IS NULL AND "eventEndNs" IS NULL AND "deletedAt" IS NOT NULL) OR
    ("payload" IS NOT NULL AND jsonb_typeof("payload") = 'object' AND "payloadDigest" IS NOT NULL AND "payloadDigest" ~ '^[0-9a-f]{64}$'
      AND "sourceApp" IS NOT NULL AND length("sourceApp") > 0 AND "sourceModifiedNs" IS NOT NULL AND "eventStartNs" IS NOT NULL
      AND "sourceModifiedNs" BETWEEN -62135596800000000000 AND 253402300799999999999
      AND "eventStartNs" BETWEEN -62135596800000000000 AND 253402300799999999999
      AND (("recordType" IN ('WEIGHT','HEIGHT') AND "eventEndNs" IS NULL) OR
        ("recordType" IN ('STEPS','HEART_RATE','SLEEP','EXERCISE') AND "eventEndNs" IS NOT NULL AND "eventEndNs" > "eventStartNs" AND "eventEndNs" <= 253402300799999999999))))
);
ALTER TABLE "health_sync_reconciliations" ADD CONSTRAINT "health_sync_snapshot_valid" CHECK (
  "state" IN ('OPEN','COMPLETED','ABORTED') AND "scopeConnectionVersion" > 0
  AND "fromNs" >= -62135596800000000000 AND "toNs" <= 253402300799999999999
  AND "fromNs" < "toNs" AND "toNs" - "fromNs" <= 2592000000000000
  AND "seenCount" BETWEEN 0 AND 100000 AND "rejectedCount" >= 0
  AND "startSequence" BETWEEN 1 AND 9007199254740991 AND "creationDigest" ~ '^[0-9a-f]{64}$'
  AND (("finalizationKey" IS NULL AND "finalizationDigest" IS NULL AND "completionReceipt" IS NULL) OR
    ("finalizationKey" IS NOT NULL AND "finalizationDigest" IS NOT NULL AND "finalizationDigest" ~ '^[0-9a-f]{64}$' AND "completionReceipt" IS NOT NULL))
  AND (("state" = 'OPEN' AND "finalizedAt" IS NULL) OR ("state" <> 'OPEN' AND "finalizedAt" IS NOT NULL))
  AND ("state" <> 'COMPLETED' OR "finalizationKey" IS NOT NULL)
);

COMMIT;
