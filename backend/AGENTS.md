# Backend instructions

The root `AGENTS.md` (including single full-stack ownership and user-facing copy/error formatting standards) applies to every file under `backend/`.

## Scope & Responsibilities

`backend/` implements NestJS, PostgreSQL/Prisma, authentication and authorization, server business rules, object storage, AI/OTP/notification/PDF provider abstractions, analytics, reports, Swagger/OpenAPI, Docker, and infrastructure.

Compose UI, Android lifecycle/state, Health Connect reads, Android permission flows, and local reminder scheduling remain in `android/`. Coordinated full-stack changes across `backend/`, `android/`, `docs/api/`, and tests are permitted whenever they fix a root-cause defect or genuinely simplify UX.

## Architecture Boundaries

- Keep the backend a modular monolith: Controller → application service → repository → Prisma → PostgreSQL.
- Controllers and DTOs contain no business logic and never access Prisma directly.
- Prisma is isolated behind infrastructure repositories/services.
- Cross-module reads go through an exported module interface.
- The authenticated principal is the ownership source; never trust client-supplied `userId` for authorization.
- Provider adapters do not query domain tables directly.
- User-facing messages and consent disclosures returned by the API must use natural Vietnamese free of raw internal jargon (`Backend`, raw enum names, stack details).

## Contract & Database Discipline

- Keep endpoints, DTOs, enums, error semantics, and `docs/api/integration-contract.md` / generated OpenAPI synchronized with `android/` and tests in the same change.
- Only change API contracts when it fixes a root-cause defect or meaningfully improves UX/maintainability.
- Keep Prisma schema and migrations safe and additive; never run destructive database resets or modify already-applied migrations.

## Forbidden changes

- Do not expose private object-storage credentials or permanent public URLs.
- Do not put secrets, tokens, OTPs, medical files, or sensitive health payloads in logs.
- Do not run destructive resets or edit applied migrations without explicit approval.
- Do not weaken functional, security, or validation tests to make a build green.

## Required checks

From `backend/` run:

```text
npm run lint
npm run typecheck
npm test
npm run build
```

For database work also run Prisma formatting and validation before creating any additive migration.
