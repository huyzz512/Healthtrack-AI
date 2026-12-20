---
name: healthtrack-backend-dev
description: >-
  Backend development, architecture enforcement, database/storage safety, and
  verification runbook for the HealthTrack AI NestJS 12 + Prisma 7 + PostgreSQL 18
  modular monolith. Activate when modifying code, tests, providers, OpenAPI, or
  Prisma files under backend/.
---

# HealthTrack AI Backend Development Workflow

Applies `AGENTS.md` and `backend/AGENTS.md`. Never edit `android/` to compensate for a backend mismatch.

## 1. Architecture & Security Guardrails

- **Layering**: `Controller → Application Service → Repository / Provider Interface → Prisma → PostgreSQL`.
  - Controllers and DTOs contain zero business logic and never import/call Prisma directly.
  - Cross-module reads go through exported module application/domain interfaces — never query another module's tables directly.
  - Provider adapters (AI, OTP, PDF, S3/Silo, notifications) do not query domain tables directly.
- **Ownership & Privacy**:
  - Derive ownership strictly from the authenticated server principal; never trust client-supplied `userId`.
  - Private object storage only; no permanent public URLs or storage keys leaked to clients.
  - External AI runs ONLY after explicit scoped consent and data minimization.
  - Never log passwords, OTPs, JWTs, medical files, or raw sensitive health payloads.
- **Provenance & Data Integrity**:
  - Preserve `HEALTH_CONNECT` vs `USER_INPUT` provenance; imported Health Connect records are read-only.
  - Do not create or run a new Prisma migration until its schema proposal (`docs/database/proposals/`) is approved.
  - Never run destructive resets (`prisma migrate reset`, dropping user tables, deleting migrations).

## 2. Local Infrastructure

From repository root (preserve existing `.env` / `backend/.env` keys — overwriting breaks encrypted AI history):

```powershell
node scripts/setup-local-env.mjs
docker compose up -d postgres minio
docker compose ps
```

- PostgreSQL: `127.0.0.1:5434`
- Silo S3 API / Console: `127.0.0.1:9000` / `9001`
- Backend API / Swagger: `http://localhost:3000/api/v1` / `http://localhost:3000/api/docs`

## 3. Targeted Test Execution (Save Time & Tokens)

From `backend/`:
- Single Jest test file: `npm test -- <path-or-pattern>`
- Targeted Postgres integration suite (uses isolated `*_test_*` schemas; requires local PostgreSQL running and `DATABASE_URL` set):
  - `npm run test:auth:integration`
  - `npm run test:phase2:integration` / `npm run test:phase2:storage` (requires Silo)
  - `npm run test:phase3:integration` .. `test:phase6:integration`
  - `npm run test:activity:integration`
  - `npm run test:phase8:integration` .. `test:phase11:integration`

## 4. Required Verification Gate (Before Claiming Done)

Run from `backend/` (report `NOT VERIFIED` for any command not executed):

```powershell
npm run prisma:validate
npm run lint
npm run typecheck
npm test
npm run build
npm run openapi:check
```

When changing approved OpenAPI docs, regenerate and review before committing:

```powershell
npm run openapi:generate
npm run openapi:check
```

When touching DB/storage/runtime wiring, also run:

```powershell
npm exec prisma migrate status
npm run integration:verify
npm run storage:verify
```

For release/staging readiness checks:
- `npm audit --omit=dev --audit-level=high`
- `npm run staging:check`
