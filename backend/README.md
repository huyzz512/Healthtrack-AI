# HealthTrack AI Backend

NestJS modular monolith with the verified Foundation baseline and a Backend
Phase 1 Auth/Users integration candidate. UC-01 login, UC-02 registration and
supporting session/recovery/profile endpoints are implemented. Backend Phase 2
adds UC-03 private medical documents and UC-04 structured health profiles.
Phase 3 adds UC-05 body measurements/server BMI and UC-06 vital signs with
versioned manual edits, retry keys, provenance-aware history and soft delete.
CCR-004/DB-P3-001 have Backend and Android approval; Android/device runtime
acceptance is pending. Phase 4 adds UC-07–UC-10 typed reminders, delayed outcome
validation and explicit water intake/totals under approved CCR-005/DB-P4-001.
Android local notifications and joint runtime acceptance remain pending.
Phase 5 adds manual nutrition and private mood journals, exact daily kcal and
descriptive mood trends under approved CCR-006/DB-P5-001. Android runtime
acceptance remains pending. Other business modules remain Foundation shells.

See [Auth run/handoff guide](../docs/development/backend-auth-handoff.md) for
secrets, mock OTP limitations, contract and integration instructions.
See [Phase 2 handoff](../docs/development/backend-phase-2-handoff.md) for
profile versions, multipart/binary formats, retry keys and retention limits.
See [Phase 3 handoff](../docs/development/backend-phase-3-handoff.md) for
measurement units/UTC, nullable history, retries, edits and client integration.
See [Phase 4 handoff](../docs/development/backend-phase-4-handoff.md) for IANA/DST,
notification ownership, retained offline context, water logs/totals and review state.
See [Phase 5 handoff](../docs/development/backend-phase-5-handoff.md) for food units,
total kcal, captured mood time, local-day aggregates and offline retry/conflict rules.

## Commands

```text
npm ci
npm run lint
npm run typecheck
npm test
npm run build
npm run openapi:check
npm run start:dev
```

The process reads configuration from `../.env` when run from the repository root or from `backend/.env` when run inside this directory. Never commit real credentials.

Swagger is exposed at `/api/docs`; the Foundation health endpoint is `GET /api/v1/health`.

Database/integration verification additionally requires local PostgreSQL:

```text
npm run prisma:generate
npm run prisma:validate
npm exec prisma migrate deploy
npm exec prisma migrate status
npm run integration:verify
npm run test:auth:integration
npm run test:phase2:integration
npm run test:phase3:integration
npm run test:phase4:integration
npm run test:phase5:integration
```

Regenerate the committed OpenAPI artifact with `npm run openapi:generate`. Private S3-compatible storage can be checked with `npm run storage:verify` while the local Silo service is running.

`npm run test:phase2:storage` additionally tests real Phase 2 HTTP uploads,
authorized downloads, private bucket access and soft deletion against Silo.
Integration suites use fresh synthetic schemas and retain their artifacts;
they do not reset existing application data.
