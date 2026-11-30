# Backend Phase 2 — Health Profile & Medical Records

Status: **BACKEND IMPLEMENTED — integration candidate; Android review pending**.
Date: 2026-11-30.

The user requested Phase 2, then requested pulling the collaborator's Git
changes first. The pull completed by fast-forward from `833c4ff` to `42023fc`
on `feature/backend-phase-1-auth`. All three incoming commits, including
`0109f63` from `feature/android-wip`, are included. The existing untracked
roadmap DOCX was preserved. No commit or push is part of this kickoff.

Backend remains this workstream; Android implementation belongs to the
collaborator. After the initial proposal/gate report, the user explicitly
instructed "triển khai phase 2", then "tiếp tục triển khai phase 2". D-030 records
authorization for this Backend candidate and its additive local migration;
Android approval and joint acceptance are not inferred. Implementation is on
`feature/backend-phase-2-health-records`, based on the pulled `42023fc`.
No dependency or Android implementation change, commit or push was made.

## Sources and traceability

The approved business analysis was read directly, and its hash matches the
Phase 1 source record:

```text
File: HealthTrack_AI_Hoan_thien_phan_tich_v0.2.docx
Local source: C:/Users/nhath/Downloads/HealthTrack_AI_Hoan_thien_phan_tich_v0.2.docx
SHA256: 6167C1C9C82B300ED130390AFB275631114F45AFC68DFE4E2F830DEECEC84380

Planning material: Tai_lieu_trien_khai_Backend_Android_phu_hop_du_an.docx
Local source: repository root; existing untracked file, not added or modified
SHA256: 6B33721D8E69E1DB553EF701CE28AD3FA302CAB7C43975A6B54ADDBD0CE26199
```

The roadmap identifies Phase 2 as UC-03 and UC-04. It explicitly requires scope,
contract, schema review where needed, verification, and joint acceptance. It is
supporting planning material, not a replacement for the approved analysis.

| Requirement | Business source | Consequence |
|---|---|---|
| List, search, view, upload, edit metadata, delete own documents | UC-03 normal flow and alternatives 3.1–3.4 | Owner-scoped queries and authenticated download |
| PDF/JPG/JPEG/PNG, maximum 10 MB | UC-03 BR2; released contract | Enforce bytes and content, not only client MIME/extension; exact byte interpretation needs review |
| Required title/type, title 1–150 characters; optional non-future document date | UC-03 BR1/BR3 | Explicit DTO and calendar-date validation |
| Metadata and private object form one complete resource | UC-03 BR4–BR7 and E5/E6 | No published partial records; durable reconciliation after failures |
| Self-reported history, allergies, medications and notes | UC-04 normal flow and BR1/BR2/BR5 | Named structured entries; no clinician-verification claim |
| Optional entry notes and medication dates; start not after end | UC-04 BR2–BR4 and E2 | Plain string arrays do not cover the approved requirement |
| Detect edits from another session | UC-04 normal flow step 8, E4 and BR7 | Atomic optimistic concurrency; stale edits return VERSION_CONFLICT |
| Do not modify original medical files through profile updates | UC-04 BR6 | Separate module/repository responsibilities |
| Birth date, sex and blood type | Roadmap Phase 2 and existing Foundation schema | Supporting scope proposed for confirmation; not stated in the UC-04 core flow |

## Kickoff gap assessment

This table records the starting gaps. Their Backend resolutions are implemented
and tested as described below; Android contract review remains pending.

| Existing asset | Gap / proposed resolution |
|---|---|
| Empty HealthProfileModule and MedicalRecordsModule | Implement controller → application service → repository/provider after approval |
| HealthProfile has String[] history/allergies/medications | Structured entry notes and medication dates need an additive schema proposal; do not hide them in strings |
| HealthProfile.updatedAt without a version column | Add integer version and conditional writes; do not truncate timestamp precision into a concurrency token |
| MedicalDocument has ownership, metadata, private key and deletedAt | Reuse; hide internal keys; soft delete first; OQ-005 retention remains open |
| FileStorage supports private put/get/delete | Reuse; DB/object storage are not one transaction; persist upload/reconciliation intent before an object write |
| No durable upload retry/reconciliation record | Propose owner-scoped idempotency and persisted operation state; no success based on in-memory cleanup only |
| AccessGuard and account/session interfaces | Reuse authenticated principal; agree write-time session recheck through exported interfaces |
| Released contract reserves no UC-03/UC-04 paths or DTOs | Review CCR-003 before adding executable routes or generated OpenAPI |
| CCR-002 Android approval is still PENDING in documentation | Pulled Android code is implementation evidence, not recorded reviewer approval or Phase 1 joint acceptance |

Concrete proposals:

- [CCR-003: API, validation, ownership, retry and file lifecycle](../governance/contract-changes/CCR-003-health-profile-medical-records.md).
- [DB-P2-001: structured profiles and upload consistency](../database/proposals/DB-P2-001-health-profile-medical-records.md).

The additive migration was created after the explicit follow-up and preserves
legacy values. Its preflight/backfill and failure behavior were tested on
synthetic data before local application. Retention and production provider
selection remain separate decisions; no online purge is included.

## Delivery and acceptance

| ID | Deliverable | Entry condition | Status |
|---|---|---|---|
| BE-P2-01 | Read source, sync collaborator changes, assess gaps, draft contract/schema | User kickoff | DONE |
| BE-P2-02 | Record scope/date/size/retry/privacy design in CCR-003 + DB-P2-001 | User follow-up after gate report | Backend AUTHORIZED; Android review PENDING |
| BE-P2-03 | Add schema, non-destructive migration, repositories and transaction tests | Backend authorization | IMPLEMENTED; applied locally after preflight |
| BE-P2-04 | Health-profile read/update with named entries and atomic version check | BE-P2-03 | IMPLEMENTED; unit/HTTP/PostgreSQL evidence |
| BE-P2-05 | Medical metadata/list/upload/download/delete and durable failure recovery | BE-P2-03 | IMPLEMENTED; failure/concurrency and real-storage evidence |
| BE-P2-06 | Generate OpenAPI, fixtures, contract tests and Android handoff | Backend implementation | IMPLEMENTED; candidate artifacts |
| BE-P2-07 | Backend/Android integration, CI and acceptance evidence | Both implementations | PENDING |

Backend acceptance must cover two-account isolation for every operation;
unauthenticated/revoked sessions; invalid/extra fields; calendar dates; competing
profile updates; exact upload size boundaries; mismatched file content; private
downloads; duplicate/uncertain upload retries; storage and metadata failures;
process interruption and reconciliation; soft-deleted content; and absence of
sensitive payloads, filenames, tokens and object keys in logs/errors.

Android review should cover DTO serialization, self-report labeling, stale
edits, date-only display, Storage Access Framework, progress/cancel/retry,
private file cache, deleted documents and unknown enum/error fallback. The
collaborator owns implementation and device evidence.

## Kickoff verification — 2026-11-30

These checks verify the pulled baseline, not Phase 2 feature behavior.

| Check | Result |
|---|---|
| git pull --ff-only origin feature/backend-phase-1-auth | PASS; 3 commits, HEAD 42023fc; local/remote divergence 0/0 after pull |
| npm.cmd run lint | PASS |
| npm.cmd run typecheck | PASS |
| npm.cmd test | PASS; production build and 4 suites / 45 tests |
| npm.cmd run openapi:check | PASS; production build and no contract drift |
| Android assembleDebug / testDebugUnitTest / lintDebug | PASS with installed JDK 17.0.19; 4 suites / 11 tests; no failures or skips |
| Documentation relative links / whitespace / code fences; git diff --check | PASS |
| PostgreSQL integration / private storage round-trip | NOT VERIFIED in this kickoff; no data or schema changes |
| Hosted CI / Android device integration | NOT VERIFIED in this kickoff |
| Phase 2 implementation / acceptance | NOT VERIFIED; review gate pending |

The first Android attempt was blocked by sandbox access to Java's security
configuration; rerunning with approved build/cache access succeeded. That run
used the machine's default Java 25, so the full command was then repeated with
JAVA_HOME pointing to the already installed `C:/Users/nhath/.jdks/ms-17.0.19`.
The JDK 17 run passed, matching the documented toolchain; no Java or dependency
upgrade was made. Android lint reports 20 warnings and 6 hints, no errors.
Warnings include dependency/version suggestions, app icon/backup configuration
and Compose modifier conventions. No collaborator implementation was changed
to suppress findings. Device integration and hosted CI remain NOT VERIFIED.

## Implementation files and behavior

| Area | Created/modified files |
|---|---|
| Profile | health-profile controller, DTOs, port, application service, Prisma repository and module under backend/src/modules/health-profile/ |
| Documents | medical-records controller, DTOs, port, application service, Prisma repository, pg-medical-upload.lock.ts, medical-transfer.interceptor.ts and module |
| Shared HTTP/security | common/http/private-resource.ts, common/validation/health-input.ts; app.setup.ts, response-envelope.interceptor.ts, api-exception.filter.ts |
| Module/provider boundaries | auth.service.ts exported authorized transaction callbacks; file-storage.ts and s3-file.storage.ts optional abort/bounded-read support |
| Database | Prisma schema; 20261130090000_phase2_profiles_documents/migration.sql |
| Tests and client handoff | phase2.spec.mjs, phase2-contract.spec.mjs, phase2.postgres.integration.mjs, phase2.storage.integration.mjs; fixtures/phase2-contract.json |
| Tooling/docs | package.json scripts, foundation-ci.yml, Backend README; candidate contract/changelog/decisions/status, database design, this report, handoff and verification guide; generated OpenAPI |

Eight authenticated operations implement UC-03/UC-04. The controller/service/
repository boundary is retained. Feature modules use Auth's exported application
callbacks for live-session rechecks and atomic owner-scoped writes, never query
its tables directly. Profile arrays contain named structured entries, optional
notes/medication dates and an atomic integer version. Original document content
is immutable; metadata changes and soft deletion are separate operations.

Upload intent/fingerprint is durable before storage writes. Healthy writers use
owner/key advisory locks; lost/uncertain writes recover by identical-byte replay
to the same private key. Completed replay returns the same resource. Tests cover
lost locks, late writes, revoked sessions, transaction rollback and lost commit
acknowledgement. There is no online orphan purger or physical document deletion.
Abandoned private objects remain traceable pending OQ-005 maintenance policy.
Transfers are bounded to two per process and 30-second storage I/O, with SDK
abort signals, guarded response buffers and bounded object reads.

## Implementation verification — 2026-11-30

| Executed check | Result |
|---|---|
| npm.cmd run lint / npm.cmd run typecheck | PASS |
| npm.cmd test, including npm run build | PASS; 6 suites / 90 tests |
| node --test test/auth.postgres.integration.mjs | PASS; 9 tests, zero skipped |
| npm run test:phase2:integration; final node --test test/phase2.postgres.integration.mjs after build | PASS; 23 final tests, zero skipped |
| node --test test/phase2.storage.integration.mjs | PASS; 3 tests against actual PostgreSQL/Silo, zero skipped |
| npm exec prisma format / npm run prisma:generate / npm run prisma:validate | PASS |
| npm exec prisma migrate deploy / migrate status | PASS; 3 migrations applied to verified localhost:5432/healthtrack, schema public |
| prisma migrate diff --from-config-datasource --to-schema prisma/schema.prisma --exit-code | PASS; no difference |
| npm run openapi:generate | PASS; generated candidate schemas, no hand editing |
| npm run openapi:check / node scripts/verify-integration.mjs | PASS; no drift; real local health and Swagger endpoints verified |
| Documentation links/formatting / git diff --check | PASS; 11 changed Markdown files, JSON artifacts and non-destructive SQL checked |
| Hosted CI / Phase 2 Android implementation or device integration | NOT VERIFIED; collaborator review pending |

The first new unit run exposed synchronous throws from a method declared to
return Promise. The service now returns a rejected Promise consistently; the
expectations were retained and the complete suite passed. Schema preflight tests
prove unrepresentable legacy values are rejected without truncation or partial
schema changes. No test was disabled or expectation weakened.

Local migration preflight used aggregate counts only: public users/documents/
profiles were each zero, with zero incompatible profiles/entries. Migration
creation/deployment used no reset, DROP, TRUNCATE, user-data deletion or history
rewrite. Post-migration users/documents/profiles remain zero, as do new entries
and upload intents; synthetic tests stayed in their own schemas. The original
DOCX remains untracked and unchanged.

Retained synthetic artifacts from verification:

- Auth: auth_test_44e7cc5781e64de8884f8a6c87f901a8.
- Phase 2 initial: phase2_test_1f7309924bd6415d83b23b3c18b80cbe.
- Phase 2 final: phase2_test_2022e3b9304249bc997d4605d0007b7a and its _preflight schema.
- Real storage: phase2_storage_19aec74d9b89438484aa4025948f4570 and phase2_storage_69df7dd242984a13beac1e2dc73442fa; two synthetic objects retained privately.

Next: collaborator reviews CCR-003, imports fixtures and integrates Android using
the [handoff](backend-phase-2-handoff.md). Record Android/CI/device evidence
before joint acceptance. Phase 1 joint acceptance remains separate; neither
phase is declared jointly complete by Backend checks alone.
