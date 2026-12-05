BEGIN;

-- AlterEnum
ALTER TYPE "ActivityGoalType" ADD VALUE 'WORKOUT_SESSIONS';

-- AlterTable
ALTER TABLE "activity_goals" ADD COLUMN     "contractVersion" INTEGER,
ADD COLUMN     "creationDigest" CHAR(64),
ADD COLUMN     "endedAt" TIMESTAMPTZ(6),
ADD COLUMN     "idempotencyKey" UUID,
ADD COLUMN     "sourcePolicy" JSONB,
ADD COLUMN     "status" VARCHAR(20),
ADD COLUMN     "timezone" VARCHAR(100),
ADD COLUMN     "version" INTEGER NOT NULL DEFAULT 1;

-- AlterTable
ALTER TABLE "workout_sessions" ADD COLUMN     "contractVersion" INTEGER,
ADD COLUMN     "creationDigest" CHAR(64),
ADD COLUMN     "deletedAt" TIMESTAMPTZ(6),
ADD COLUMN     "idempotencyKey" UUID,
ADD COLUMN     "note" TEXT,
ADD COLUMN     "version" INTEGER NOT NULL DEFAULT 1;

-- AlterTable
ALTER TABLE "exercise_recommendations" ADD COLUMN     "choice" JSONB,
ADD COLUMN     "contractVersion" INTEGER,
ADD COLUMN     "creationDigest" CHAR(64),
ADD COLUMN     "idempotencyKey" UUID,
ADD COLUMN     "updatedAt" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
ADD COLUMN     "version" INTEGER NOT NULL DEFAULT 1;

-- CreateTable
CREATE TABLE "activity_goal_revisions" (
    "id" UUID NOT NULL,
    "userId" UUID NOT NULL,
    "goalId" UUID NOT NULL,
    "version" INTEGER NOT NULL,
    "effectiveDate" DATE NOT NULL,
    "configuration" JSONB NOT NULL,
    "createdAt" TIMESTAMPTZ(6) NOT NULL,

    CONSTRAINT "activity_goal_revisions_pkey" PRIMARY KEY ("id")
);

-- CreateIndex
CREATE INDEX "activity_goal_revisions_userId_goalId_effectiveDate_version_idx" ON "activity_goal_revisions"("userId", "goalId", "effectiveDate", "version");

-- CreateIndex
CREATE UNIQUE INDEX "activity_goal_revisions_goalId_version_key" ON "activity_goal_revisions"("goalId", "version");

-- CreateIndex
CREATE INDEX "health_sync_activity_source_idx" ON "health_sync_imported_records"("userId", "connectionId", "recordType", "sourceApp", "eventStartNs");

-- CreateIndex
CREATE UNIQUE INDEX "activity_goals_id_userId_key" ON "activity_goals"("id", "userId");

-- CreateIndex
CREATE UNIQUE INDEX "activity_goals_userId_idempotencyKey_key" ON "activity_goals"("userId", "idempotencyKey");

-- CreateIndex
CREATE INDEX "workout_sessions_userId_endedAt_idx" ON "workout_sessions"("userId", "endedAt");

-- CreateIndex
CREATE UNIQUE INDEX "workout_sessions_userId_idempotencyKey_key" ON "workout_sessions"("userId", "idempotencyKey");

-- CreateIndex
CREATE UNIQUE INDEX "exercise_recommendations_userId_idempotencyKey_key" ON "exercise_recommendations"("userId", "idempotencyKey");

-- AddForeignKey
ALTER TABLE "exercise_recommendations" ADD CONSTRAINT "exercise_recommendations_activityGoalId_userId_fkey" FOREIGN KEY ("activityGoalId", "userId") REFERENCES "activity_goals"("id", "userId") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "activity_goal_revisions" ADD CONSTRAINT "activity_goal_revisions_goalId_userId_fkey" FOREIGN KEY ("goalId", "userId") REFERENCES "activity_goals"("id", "userId") ON DELETE RESTRICT ON UPDATE CASCADE;


-- Metadata constraints preserve every original legacy value.
ALTER TABLE "activity_goals" ADD CONSTRAINT "activity_goal_retry_valid" CHECK (
 "version">0 AND ("contractVersion" IS NULL OR "contractVersion"=1) AND
 (("idempotencyKey" IS NULL AND "creationDigest" IS NULL) OR
 ("idempotencyKey" IS NOT NULL AND "creationDigest" IS NOT NULL AND "creationDigest" ~ '^[0-9a-f]{64}$')));
ALTER TABLE "workout_sessions" ADD CONSTRAINT "activity_workout_retry_valid" CHECK (
 "version">0 AND ("contractVersion" IS NULL OR "contractVersion"=1) AND
 (("idempotencyKey" IS NULL AND "creationDigest" IS NULL) OR
 ("idempotencyKey" IS NOT NULL AND "creationDigest" IS NOT NULL AND "creationDigest" ~ '^[0-9a-f]{64}$')));
ALTER TABLE "exercise_recommendations" ADD CONSTRAINT "activity_suggestion_retry_valid" CHECK (
 "version">0 AND ("contractVersion" IS NULL OR "contractVersion"=1) AND
 (("idempotencyKey" IS NULL AND "creationDigest" IS NULL) OR
 ("idempotencyKey" IS NOT NULL AND "creationDigest" IS NOT NULL AND "creationDigest" ~ '^[0-9a-f]{64}$')));
ALTER TABLE "workout_sessions" ADD CONSTRAINT "activity_workout_managed_valid" CHECK (
 "contractVersion" IS NULL OR (
 "sourceType"::text='USER_INPUT' AND "durationSeconds" IS NOT NULL AND "durationSeconds" BETWEEN 1 AND 604800
 AND "endedAt" IS NOT NULL AND "endedAt"="startedAt"+"durationSeconds"*INTERVAL '1 second'
 AND "activityType" IN ('WALKING','RUNNING','CYCLING','SWIMMING','STRENGTH_TRAINING','YOGA','OTHER')
 AND ("note" IS NULL OR char_length("note")<=1000)
 AND ("steps" IS NULL OR "steps">=0)
 AND ("distanceMeters" IS NULL OR "distanceMeters" BETWEEN 0 AND 9999999999.99)
 AND ("caloriesBurnedKcal" IS NULL OR "caloriesBurnedKcal" BETWEEN 0 AND 9999999999.99)));
ALTER TABLE "activity_goals" ADD CONSTRAINT "activity_goal_managed_valid" CHECK (
 "contractVersion" IS NULL OR (
 "timezone" IS NOT NULL AND length("timezone")>0 AND "status" IS NOT NULL AND "status" IN ('ACTIVE','PAUSED','ENDED')
 AND "active"=("status"='ACTIVE') AND "targetValue">0 AND "targetValue"<=9999999999.99
 AND ("endDate" IS NULL OR "endDate">="startDate")
 AND (("status"='ENDED' AND "endedAt" IS NOT NULL) OR ("status"<>'ENDED' AND "endedAt" IS NULL))
 AND (("type"::text='STEPS' AND "unit"='STEPS' AND trunc("targetValue")="targetValue")
 OR ("type"::text='WORKOUT_SESSIONS' AND "unit"='SESSIONS' AND trunc("targetValue")="targetValue")
 OR ("type"::text='ACTIVE_MINUTES' AND "unit"='MINUTES') OR ("type"::text='DISTANCE' AND "unit"='METERS')
 OR ("type"::text='CALORIES_BURNED' AND "unit"='KCAL'))
 AND "sourcePolicy" IS NOT NULL AND jsonb_typeof("sourcePolicy")='object' AND (
 "sourcePolicy"='{"sourceType":"USER_INPUT"}'::jsonb OR (
 "sourcePolicy" ?& ARRAY['sourceType','connectionId','sourceApp']
 AND "sourcePolicy"-ARRAY['sourceType','connectionId','sourceApp']='{}'::jsonb
 AND "sourcePolicy"->>'sourceType'='HEALTH_CONNECT'
 AND "sourcePolicy"->>'connectionId' ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
 AND jsonb_typeof("sourcePolicy"->'sourceApp')='string' AND length("sourcePolicy"->>'sourceApp') BETWEEN 1 AND 255
 AND "type"::text IN ('STEPS','ACTIVE_MINUTES','WORKOUT_SESSIONS')))));
ALTER TABLE "activity_goal_revisions" ADD CONSTRAINT "activity_revision_valid" CHECK (
 "version">0 AND jsonb_typeof("configuration")='object');
ALTER TABLE "exercise_recommendations" ADD CONSTRAINT "activity_suggestion_managed_valid" CHECK (
 "contractVersion" IS NULL OR ("choice" IS NOT NULL AND jsonb_typeof("choice")='object'
 AND "choice" ?& ARRAY['activityType','durationMinutes','intensity','goalVersion','rationaleCode','contextState','mode','isMock','catalogVersion']
 AND "choice"->>'mode'='MOCK' AND "choice"->'isMock'='true'::jsonb AND "choice"->>'catalogVersion'='activity-demo-v1'
 AND "choice"->>'activityType' IN ('WALKING','CYCLING','YOGA') AND "choice"->>'intensity' IN ('LOW','MODERATE')
 AND jsonb_typeof("choice"->'durationMinutes')='number' AND ("choice"->>'durationMinutes')::numeric BETWEEN 1 AND 1440
 AND trunc(("choice"->>'durationMinutes')::numeric)=("choice"->>'durationMinutes')::numeric AND "expiresAt" IS NULL));
COMMIT;
