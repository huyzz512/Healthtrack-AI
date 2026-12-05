# Decision register

| ID | Decision | Status | Source |
|---|---|---|---|
| D-001 | One monorepo for Android, Backend, infrastructure, and documentation | Approved | Foundation Governance v1.0 |
| D-002 | Backend is a modular monolith | Approved | Foundation Governance v1.0 / ADR-001 |
| D-003 | Android is native Kotlin + Compose with package-based boundaries in a single `:app` module for Foundation | Approved | User approval / ADR-002 |
| D-004 | PostgreSQL is the primary database | Approved | Foundation Governance v1.0 / ADR-003 |
| D-005 | Health Connect access remains on Android | Approved | Business Analysis v0.2 / ADR-004 |
| D-006 | External AI is accessed only through Backend | Approved | Business Analysis v0.2 / ADR-005 |
| D-007 | Medical files use private S3-compatible object storage | Approved | Business Analysis v0.2 / ADR-006 |
| D-008 | External integrations are mock-first | Approved | Foundation Governance v1.0 / ADR-007 |
| D-009 | Android–Backend contract changes require dual review | Approved | Foundation Governance v1.0 / ADR-008 |
| D-010 | Android application ID is `com.healthtrackai.app` | Approved | User approval |
| D-011 | Android baseline is minSdk 28, compileSdk 36, targetSdk 36 | Approved | User approval |
| D-012 | Backend uses npm, ESM, and Jest | Approved | User approval |
| D-013 | Android JSON mapping uses Kotlinx Serialization | Approved | User approval |
| D-014 | Access tokens expire after 15 minutes; refresh tokens after 30 days with rotation and hashed server storage | Approved for contract foundation | User approval |
| D-015 | Unit representation is hybrid and must be explicit per DTO | Approved | User approval / Business Analysis v0.2 |
| D-016 | Database-unavailable health checks return HTTP 503 error envelope | Approved | User approval |
| D-017 | Initial Prisma migration requires a separate schema approval | Approved | User approval |
| D-018 | Local Foundation would use legacy MinIO Quay image `RELEASE.2025-09-07T16-13-09Z` | Superseded because the registry rejected anonymous pulls | User approval / verification result |
| D-019 | Local Foundation uses maintained Silo image `docker.io/pgsty/silo:RELEASE.2026-11-12T00-00-00Z` through its MinIO-compatible S3 surface | Approved | User approval |
| D-020 | Backend uses `@aws-sdk/client-s3@3.1169.0` for the Silo/S3-compatible adapter instead of the vulnerable MinIO JavaScript SDK dependency | Approved | User approval / npm audit |
| D-021 | Backend test foundation pins Jest `29.7.0` instead of Jest 30.5.2 to remove the audited vulnerable tooling chain | Approved | User approval / npm audit |
| D-022 | Prisma Foundation schema with 25 models and 21 enums is approved for initial migration on the local Foundation database | Approved | User approval, 2026-11-19 |
| D-023 | Foundation external capabilities use DI-owned interfaces; AI, OTP, notification, and PDF default to non-echoing mocks while private local object storage uses the AWS SDK against Silo | Approved by ADR-006/ADR-007 and implemented | Foundation Governance v1.0 / Phase H |
| D-024 | Android Foundation pins AGP 9.5.1, Gradle 9.9.1, Kotlin/Compose Compiler 2.4.21, KSP 2.3.14, Java target 17, SDK 36, Compose BOM 2026.06.01, Hilt 2.60.1, Room 2.8.5, Health Connect 1.1.0, Retrofit 3.0.0, OkHttp 4.12.1, Coroutines 1.11.0, and Serialization 1.11.0 | Approved | User approval, 2026-11-19 |
| D-025 | Keep compileSdk/targetSdk 36 for the approved Foundation checkpoint. Defer the optional AndroidX Hilt Navigation Compose 1.4.0 adapter because its published AAR requires compileSdk 37 and upgrades Lifecycle transitively; use Dagger Hilt core without the unused navigation adapter | Approved under the user's standing approval of the recommended Foundation corrections; verified by AAR metadata | Android build verification, 2026-11-19 |
| D-026 | Release the Foundation shared enum registry with `DataSource`, `NORMAL`, `CRITICAL`, `REQUESTED`/`READY`, explicit provenance values, and the existing AI consent types/statuses; align Prisma using a non-destructive enum-rename migration and Android using unknown-safe mappings | Approved for Backend + Android under the user's explicit Foundation-completion delegation | CCR-001, 2026-11-20 |
| D-027 | Foundation CI runs Backend, PostgreSQL migration/integration, OpenAPI drift, and Android build/test/lint checks on pushes and pull requests; external provider production verification remains outside Foundation | Approved under the user's explicit Foundation-completion delegation | Foundation completion, 2026-11-20 |
| D-028 | Override Prisma CLI's transitive `effect` dependency from vulnerable 3.20.0 to patched same-major 3.22.5; retain Prisma 7.10.1 and verify generate/validate/migrations/build/tests | Approved under the user's explicit Foundation-completion delegation | DR-001, 2026-11-20 |
| D-029 | Implement Backend Phase 1 after the user's explicit follow-up instruction; retain existing schema/dependencies and document candidate auth/security choices in CCR-002; Android remains the collaborator's work | Backend implementation authorized; Android contract review and joint acceptance PENDING | User instruction to proceed after the gate report, 2026-11-25; CCR-002 |
| D-030 | Implement Backend Phase 2 after the user's explicit follow-up to the CCR-003/DB-P2-001 gate report; use additive structured-profile/version/upload-intent persistence, identical-byte recovery, bounded private transfers and no online purge; retain existing dependencies | Backend candidate and additive local migration authorized; Android review and joint acceptance PENDING | User: "triển khai phase 2", 2026-11-30; CCR-003, DB-P2-001 |
| D-031 | Implement Phase 3 Backend UC-05/UC-06 under CCR-004 and DB-P3-001: canonical measurements/BMI, UTC history, manual-only versions, immutable retry digest and soft delete; additive migration and existing dependencies | Backend and Android proposal approval confirmed; implementation/local migration authorized; runtime joint acceptance pending | User: "Cả Backend và Android đã duyệt hai đề xuất", 2026-11-30, answering the CCR-004/DB-P3-001 review request |
| D-032 | Implement Phase 4 Backend under CCR-005/DB-P4-001: typed IANA schedules, immutable effective revisions, explicit outcomes, water logs/totals, versions/retries and soft delete; preserve shared enums/dependencies and widen title to honor approved 150-character contract | Backend and Android approval confirmed; implementation/local migration authorized; joint runtime acceptance pending | User: "Cả Backend và Android đã duyệt CCR-005/DB-P4-001", 2026-11-30 |
| D-033 | Implement Phase 5 manual food/mood journals with explicit portion units and total kcal, private timestamped moods, descriptive daily aggregates, retry/version metadata and soft deletion | APPROVED; Backend/Android confirmed by user; implementation and additive local migration authorized; runtime acceptance pending | User: "Cả Backend và Android đã duyệt CCR-006/DB-P5-001", 2026-11-30 |
| D-034 | Implement CCR-007 on Backend and Android: optional registration with honest verification timestamps, voluntary owner-scoped contact OTP, verified-contact recovery eligibility, reversible policy for new registrations; no migration or new dependency | APPROVED; both owners confirmed by user | User: "đã duyệt", responding to the explicit Backend + Android CCR-007 approval request, 2026-12-02 |
| D-035 | Implement CCR-008 / DB-P6-001 / ADR-009: six typed Health Connect imports, foreground one-way sync, bounded reconciliation and private source-aware storage | APPROVED; both owners and local migration confirmed; joint runtime acceptance pending | User: "Cả hai đã duyệt, gồm migration local", responding to the named Health Connect package, 2026-12-05 |
