# Phase 11 backend security and resilience review

Date: 2026-12-07. Scope: existing contracts through Phase 10, no penetration-test
or production-security certification claim. Review and regression use synthetic
accounts and isolated PostgreSQL schemas; no external AI call is made.

| Boundary | Evidence |
|---|---|
| Authentication | Phase 11 enumerates current OpenAPI bearer operations: 103/103 return 401 anonymously; existing Auth tests cover refresh replay, lockout, OTP races and session revocation |
| Ownership | New cross-feature test checks vitals, alerts and report metadata/content for foreign owner; existing feature suites cover every module's own operations and transactional authorization |
| Private files | Real PDF through local Silo, owner-only access and logout denial; Phase 2 storage tests cover medical documents; recovery copy rejects anonymous HTTP with 403 |
| AI privacy | Phase 9 regression covers consent before reads, revocation during generation, temporary storage, encrypted opt-in history, tampering, source minimization and no duplicate paid dispatch |
| Log sanitization | Fixed unknown-route suffix leak in non-private error logs and Nest default 404 messages; explicit resource codes/fields/status unchanged. Route templates replace arbitrary unmatched paths; 404 generic errors no longer echo URL |
| Durable work | Existing report/AI/alert suites cover CAS, concurrency, expired leases, bounded retry, stale publication and rollback. New restarted-worker scenario exercises persisted alert lease; lifecycle tests cover coalescing, cancellation and recovery after DB outage |
| Dependencies | DR-004: production 0 advisories; full tree 18 moderate through legacy Jest/Glob, 0 high/critical; no audit suppression |

The generic error-message fix enforces the existing no-sensitive-error/log rule;
it adds no endpoint, DTO field, enum or error code. OpenAPI drift check is clean.
No Android implementation, database migration, medical threshold or external
provider configuration is changed.

Remaining release gates: shared proxy/rate-limit design before multiple replicas;
real OTP provider and delivery; live AI acceptance after provider budget is
available and within existing approval; private target infrastructure/TLS review;
retention and offsite recovery policy; external penetration/security assessment
when release scope requires it. Moderate Jest/Glob advisories remain actionable
development-tool debt, not a waiver or a clean full-tree audit.
