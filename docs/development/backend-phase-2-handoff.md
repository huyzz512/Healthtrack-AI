# Backend Phase 2 — run and Android handoff

Status: **Backend integration candidate — Android review/acceptance pending**.
Contract: [CCR-003](../governance/contract-changes/CCR-003-health-profile-medical-records.md).
Design/migration: [DB-P2-001](../database/proposals/DB-P2-001-health-profile-medical-records.md).
Verification/status: [Phase 2 report](backend-phase-2.md).

## Run

Use the existing PostgreSQL/Silo services and ignored local configuration from
[getting started](getting-started.md) and the [Auth handoff](backend-auth-handoff.md).
Phase 2 reuses the live Bearer session; no client-supplied owner ID is accepted.
No new dependency, production provider or Android source change is required by
this Backend workstream.

From `backend/`, with DATABASE_URL and existing private storage settings set:

```text
npm run prisma:generate
npm run prisma:validate
npm exec prisma migrate deploy
npm exec prisma migrate status
npm run build
npm run start:dev
```

Migration `20261130090000_phase2_profiles_documents` retains the legacy profile
arrays, backfills ordered structured entries and adds a version and durable
upload intents. It refuses legacy data that cannot fit the candidate contract,
without printing or truncating values. If preflight fails, obtain a mapping
decision; do not reset the database or delete/replace existing migrations.
Old binaries reading only legacy arrays are not a safe rollback after new edits.

## Operations

All paths start with `/api/v1`; all eight operations require Bearer auth.

| Method/path | Integration behavior |
|---|---|
| GET /health-profile | Empty unsaved profile has version 0, null timestamps and empty arrays |
| PATCH /health-profile | expectedVersion + changed fields; arrays replace whole groups; 409 VERSION_CONFLICT requires reload/review |
| GET /medical-records | Flat data[] + meta; title/type/document-date filters and deterministic pagination |
| POST /medical-records | multipart file/title/type/optional documentDate; required Idempotency-Key UUID |
| GET /medical-records/{id} | Metadata only; no object key, owner ID or storage URL |
| PATCH /medical-records/{id} | title/type/documentDate only; original file is immutable |
| DELETE /medical-records/{id} | 204 soft delete; own repeated delete also 204 |
| GET /medical-records/{id}/content | Authorized raw binary attachment, not a JSON data envelope |

Synthetic request/response and error fixtures:
`backend/test/fixtures/phase2-contract.json`. Generated schemas and supported
HTTP responses are in `docs/api/openapi.json` and `/api/docs`.

## Android review points

- Profile entries are objects with required name and optional notes; medication
  dates are optional strict calendar dates. Responses always include nullable
  notes/dates. Label these fields as user-provided. Original medical files and
  any supposed clinician verification are outside the profile edit operation.
- Omitted top-level fields remain unchanged; explicit null clears nullable
  scalar fields; [] clears a group. Do not retry a version conflict with a newer
  version automatically. Dates stay YYYY-MM-DD without timezone conversion;
  instants use UTC. Non-future birth/document dates use the UTC day boundary.
- New candidate enums are HealthSex and MedicalDocumentType. Handle unknown
  values safely. Confirm demographic scope and the proposed blood-type choices.
- Use Storage Access Framework, canonical MIME and PDF/JPG/JPEG/PNG; the exact
  inclusive file cap is **10,000,000 bytes**, not 10 MiB. The server also checks
  signatures, extension, byte count, metadata and filenames. Signature checks
  are not malware scanning or proof of medical authenticity.
- Retain the same UUID idempotency key, original metadata, filename and bytes
  for uncertain retries. Completed retries return the same resource; different
  input with the same key returns IDEMPOTENCY_CONFLICT. Another active writer
  returns UPLOAD_IN_PROGRESS; a retry may resume an uncertain prior writer.
  Deleted completed uploads return 410 RESOURCE_DELETED and cannot resurrect.
- Two file transfers per Backend process are allowed. FILE_TRANSFER_LIMITED is
  HTTP 429 with Retry-After: 5. Storage calls have a 30-second local deadline.
  A network timeout alone does not establish whether the upload committed.
- Foreign, missing and deleted documents are 404 for metadata/content/edit;
  do not distinguish another account's IDs. Storage failures are 503
  FILE_STORAGE_UNAVAILABLE, and database failures are 503 DATABASE_UNAVAILABLE.
- Keep temporary downloaded files in private app storage and manage their
  lifecycle. The API sends no-store and safe attachment headers. Profile JSON
  is capped at 256 KiB; other JSON routes keep 100 KiB; multipart text is 16 KiB.

## Verification and operational limits

```text
npm run lint
npm run typecheck
npm test
npm run test:auth:integration
npm run test:phase2:integration
npm run test:phase2:storage
npm run openapi:check
```

The PostgreSQL suites create fresh synthetic schemas, retained for inspection.
`test:phase2:integration` uses a controllable in-memory object provider to prove
storage failures, rollback, lost commit ACK, late writes, lock loss, concurrent
uploads and session revocation. `test:phase2:storage` needs the actual local
Silo/private bucket and exercises the real HTTP/database/object-storage chain,
including anonymous storage denial. Its synthetic object is retained privately.

No online orphan purger, idempotency expiry or physical document purge is
implemented. Failed/abandoned upload objects remain private and traceable by
their durable intent; identical replay can recover them. OQ-005 needs a separate
retention/maintenance decision. Production distributed throttling, malware
scanning, provider controls and resource sizing are not established by local
tests. Android mock/UI/device work and joint acceptance remain with the collaborator.
