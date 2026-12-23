-- Additive migration for manual USER_INPUT sleep sessions (kept strictly separate from HEALTH_CONNECT imported sleep).
CREATE TABLE IF NOT EXISTS "sleep_sessions" (
    "id" UUID NOT NULL,
    "userId" UUID NOT NULL,
    "startedAt" TIMESTAMPTZ(6) NOT NULL,
    "endedAt" TIMESTAMPTZ(6) NOT NULL,
    "durationMinutes" INTEGER NOT NULL,
    "quality" VARCHAR(24),
    "note" VARCHAR(500),
    "sourceType" "DataSource" NOT NULL DEFAULT 'USER_INPUT',
    "version" INTEGER NOT NULL DEFAULT 1,
    "createdAt" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "deletedAt" TIMESTAMPTZ(6),
    "idempotencyKey" UUID,
    "creationDigest" CHAR(64),

    CONSTRAINT "sleep_sessions_pkey" PRIMARY KEY ("id")
);

CREATE UNIQUE INDEX IF NOT EXISTS "sleep_sessions_userId_idempotencyKey_key" ON "sleep_sessions"("userId", "idempotencyKey");
CREATE INDEX IF NOT EXISTS "sleep_sessions_userId_endedAt_idx" ON "sleep_sessions"("userId", "endedAt");

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'sleep_sessions_userId_fkey'
    ) THEN
        ALTER TABLE "sleep_sessions"
            ADD CONSTRAINT "sleep_sessions_userId_fkey"
            FOREIGN KEY ("userId") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE;
    END IF;
END $$;
