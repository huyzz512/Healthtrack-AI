# Phase 11 — Backend integration and release hardening

Date: 2026-12-07. Baseline: `333baf9`.
Status: BACKEND LOCALLY AND HOSTED-CI VERIFIED; STAGING PREPARATION COMPLETE. Project Owner explicitly requested implementation of items
1–6 after the concrete scope discussion. Android implementation remains with
the collaborator. This does not assert Android review or production acceptance.

## Authorized work, in order

1. Inspect hosted CI and dependency audit, apply documented same-major patches
   under [DR-004](../governance/dependency-reviews/DR-004-phase11-security-patches.md).
2. Review and verify existing ownership, session, private files/PDF, AI consent
   and sanitized logging boundaries. Fix violations of the existing contracts.
3. Exercise worker recovery, retries, concurrent claims and stale publication.
4. Measure synthetic workloads, query plans and pagination before optimization.
5. Prepare staging configuration validation and operational runbooks for existing
   Node/PostgreSQL/private S3 architecture, migration, backup and restore.
6. Run full regression and produce backend handoff and remaining acceptance gates.

No new user-facing API, medical thresholds, schema migration, major dependency,
provider purchase, public deployment or Android code is included. Changes to
these boundaries still need their concrete shared/deployment decision. Staging
preparation uses synthetic data and existing architecture; infrastructure target,
secrets, TLS termination and production storage must be supplied before hosting.
The user subsequently confirmed there is no staging server/domain yet and asked
for configuration/instructions only; external hosting is not part of completion.
Tests must use isolated schemas and preserve existing public data. No resets or
cleanup of existing schemas/files are authorized.

## Initial evidence

CI [47770873411](https://github.com/huyzz512/Healthtrack-AI/actions/runs/47770873411)
on `333baf9`: backend failed at audit; later integration steps skipped; Android
build/test/lint passed. Local Docker PostgreSQL and Silo healthy. Current npm full
audit: 18 moderate, 2 high, 1 critical. See DR-004 for remediation and residual risk.

## Verification

Implementation and final evidence: [Phase 11 handoff](backend-phase-11-handoff.md).
Hosted CI on `04320b8` passed both jobs:
[run 47815413923](https://github.com/huyzz512/Healthtrack-AI/actions/runs/47815413923).
External staging, live AI/OTP and device/joint acceptance are NOT VERIFIED;
the user selected configuration/instructions only for staging.
