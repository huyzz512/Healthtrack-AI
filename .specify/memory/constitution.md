# HealthTrack AI Constitution

> Distilled from `AGENTS.md`, `backend/AGENTS.md`, `android/AGENTS.md`, and `docs/governance/collaboration-rules.md`. On any conflict, follow the Source of Truth hierarchy below.

## Core Principles

### I. Source-of-Truth & Contract-First Governance (NON-NEGOTIABLE)
Resolve requirements strictly in order:
1. Approved HealthTrack AI business analysis.
2. Approved Android–Backend integration contract (`docs/api/integration-contract.md`).
3. Generated OpenAPI (`docs/api/openapi.json`).
4. ADRs & architecture docs (`docs/architecture/`).
5. Database docs (`docs/database/`).
6. Code.
7. Tests.

Never silently pick a lower-priority source or redefine a released contract. Any change to API paths, DTO fields, shared enums, error codes, auth, date/time, units, Health Connect sync, uploads, AI consent, reports, or breaking behavior requires an approved Contract Change Request (`[CONTRACT] <title>` per `docs/governance/collaboration-rules.md`) with explicit Backend + Android approval before implementation.

### II. Strict Ownership Boundaries
- **Backend Owner**: `backend/`, NestJS, Prisma/PostgreSQL, auth/ownership, storage, AI/OTP/notification/PDF providers, Swagger, OpenAPI, Docker, `infra/`, root contracts, integration CI.
- **Android Owner**: `android/`, Kotlin, Compose/Material 3, MVVM/UDF, Navigation, Hilt, Room, DataStore, Health Connect reads, WorkManager/AlarmManager/notifications, Android permissions, UI/UX.
- **Shared Ownership**: `docs/api/`, shared enums/errors, integration semantics.

Never edit the other owner's implementation merely to make a build pass; report the failing contract/owner instead.

### III. Clean Modular Architecture
- **Backend (Modular Monolith)**: `Controller → Application Service → Repository/Provider Interface → Prisma → PostgreSQL`. Controllers/DTOs hold zero business logic and never access Prisma directly. Cross-module reads MUST use exported application/domain interfaces (never query another module's tables directly).
- **Android (Presentation → Domain → Data, MVVM/UDF)**: Stateless Composables; ViewModels expose `StateFlow`; UI never calls Retrofit, Room, or Health Connect directly. Every feature follows `UiState`, `UiEvent`, `UiEffect`, ViewModel, Screen conventions and handles loading, empty, error, offline, unavailable Health Connect, and unknown enum values gracefully. Do not introduce multi-module Gradle without an approved ADR.

### IV. Health Data Security, Privacy & Provenance (NON-NEGOTIABLE)
- Authenticated server principal is the sole ownership source — never trust client-supplied `userId`.
- Private object storage only (no permanent public URLs or storage credentials on Android).
- External AI is called ONLY by Backend after explicit user consent and data minimization; never place OpenAI/S3/server secrets in Android.
- Health Connect reads live only on Android; Backend validates, deduplicates/enforces idempotency, and preserves read-only provenance (`HEALTH_CONNECT` vs `USER_INPUT` — never merge or silently overwrite imported records).
- Never log passwords, OTPs, tokens, medical files, or raw sensitive health payloads. Never claim HIPAA compliance, medical-grade accuracy, or production readiness without verified evidence.

### V. Dependency, Migration & Verification Discipline
- Use only dependencies recorded in docs and lockfiles (`backend/package-lock.json`, `android/gradle/libs.versions.toml`). Any new dependency requires a documented Dependency Review (`docs/governance/dependency-reviews/`) and approval. No silent major upgrades or dynamic versions.
- Create/apply Prisma migrations only after schema proposal approval. Never run destructive DB resets, delete migrations, rewrite shared Git history, or force-push `main`/`develop`.
- Verification is mandatory before claiming completion. Never disable tests, weaken assertions, or ignore exceptions. Report `NOT VERIFIED` for any check not actually run.

## Technical Constraints & Verification Gates

- **Backend stack**: Node.js 24, NestJS 12, TypeScript 6, Prisma 7, PostgreSQL 18, S3/Silo, Jest + `node --test`.
  - Required static checks (`backend/`): `npm run prisma:validate`, `npm run lint`, `npm run typecheck`, `npm test`, `npm run build`, `npm run openapi:check`.
  - Integration checks (when DB/Silo affected): `npm exec prisma migrate status`, `npm run integration:verify`, `npm run storage:verify`, relevant `npm run test:*:integration`.
- **Android stack**: Kotlin 2.4, AGP 9.5, Gradle 9.9.1 Wrapper, JDK 17 (CI), Compose BOM 2026.06.01, Hilt, Room, Retrofit 3, Health Connect 1.1.
  - Required checks (`android/`): `.\gradlew.bat --no-daemon assembleDebug testDebugUnitTest lintDebug`.
- **Branches & Commits**: `main`, `develop`, `feature/backend-*`, `feature/android-*`, `hotfix/*`. Conventional Commits (`feat(backend): ...`, `feat(android): ...`, `fix(api): ...`, `docs(contract): ...`, etc.).

## Governance

This constitution mirrors the repository governance in `AGENTS.md`. Amendments require updating the authoritative governance docs and explicit owner approval. All `/speckit-plan`, `/speckit-tasks`, `/speckit-analyze`, and `/speckit-implement` phases MUST verify compliance with Principles I–V.

**Version**: 1.0.0 | **Ratified**: 2026-12-20 | **Last Amended**: 2026-12-20
