# Project documentation

Project documentation is organized by governance, architecture, API, database, domain, security, and development concerns.

Current selected AI roadmap (implementation approved by D-047 / CCR-016):
[health briefings, metric explanations and meal photos](development/roadmap-ai-insights-meal-photos.md).
It prioritizes shared evidence and explanations, compact personal briefings,
then reviewed photo-to-food journaling. All three are implemented locally; see
the [AI feature handoff](development/ai-insights-meal-photos-handoff.md) for test,
live/device evidence and remaining acceptance. The wider wearable roadmap remains
an extension backlog.

Proposed next roadmap (not implementation approval):
[V2 — AI and wearable vitals](development/roadmap-ai-wearables-v2.md),
including device feasibility, imported-vital alerts, personal summaries, habit
coaching, meal photos and structured lab documents.

Health Connect: [phone test guide without a watch](android/health-connect-local-test.md),
[stabilization work record](development/health-connect-stabilization-2026-12-08.md)
and [six-type synthetic dataset](development/health-connect-demo-dataset-2026-12-08.md).

Approved and implemented locally:
[system-wide health-data integration](development/system-wide-health-data-integration.md)
with CCR-013 / ADR-014 / DB-INT-001. Shared source/date selection now feeds the
relevant histories, dashboards, goals, analytics, reports, AI context and alerts.
See the [handoff](development/system-wide-health-data-handoff.md) for verified
coverage and remaining device acceptance; staging and production are not verified.

Latest backend hardening: [Phase 11 handoff](development/backend-phase-11-handoff.md),
[security review](security/phase-11-review.md), [staging runbook](development/staging-runbook.md).
618 local tests PASS; production audit clean, full tree has 18 moderate advisories.
Published code `04320b8` has successful Backend and Android
[hosted CI](https://github.com/huyzz512/Healthtrack-AI/actions/runs/47815413923).
This supersedes older dependency-audit blocker statements below. Staging
configuration/instructions are complete; no server deployment was requested.

- `api/` — released integration contract, conventions, and generated OpenAPI.
- `architecture/` — system/Android/Backend boundaries, dependency rules, provider abstractions, and ADRs.
- `database/` — approved Prisma/PostgreSQL foundation and migrations.
- `development/` — local setup and verification commands.
- `domain/` — use-case/module maps and data provenance.
- `governance/` — ownership, decisions, contract changes, status, and Foundation acceptance.
- `security/` — Foundation security and privacy baseline.

Current integration evidence: [Backend verification at `32aaf57`](development/integration-verification-32aaf57.md)
and [Android E2E handoff checklist](development/android-e2e-handoff-32aaf57.md).

Approved scope: [Phase 6 — Health Connect / UC-14](development/phase-6-proposal.md),
with CCR-008, DB-P6-001 and ADR-009. The user confirmed both owners' approval,
including local migration. See the [Backend Phase 6 handoff](development/backend-phase-6-handoff.md)
for implementation, verification and Android acceptance work remaining.

Approved and implemented on Backend:
[Activity & Goals / UC-16–18](development/activity-goals-proposal.md), under
CCR-009 / DB-ACT-001 / ADR-010, including local migration. See the
[Backend handoff](development/backend-activity-goals-handoff.md): 18 operations,
431 tests PASS, eight applied migrations and zero drift. Android integration,
phone E2E and joint acceptance remain pending; dependency audit remains blocked.

Approved and implemented on Backend:
[Phase 8 — Dashboard, Analytics & Reports / UC-19–20](development/phase-8-proposal.md),
under CCR-010 / DB-P8-001 / ADR-011 / DR-002. See the
[Phase 8 handoff](development/backend-phase-8-handoff.md): eight APIs, private
real PDFs, durable authorized attempts, 485 tests PASS and nine local migrations
with zero drift. Android/device/joint acceptance and hosted CI remain unverified;
the baseline dependency audit blocker remains open.

Approved Phase 9 scope: [real AI Assistant / UC-15](development/phase-9-proposal.md),
CCR-011 / DB-P9-001 / ADR-012 / DR-003, confirmed by both owners (D-038).
Eleven private APIs, consent-bound aggregate context, temporary or encrypted
opt-in history, and capped OpenAI GPT-6.1 Terra calls. See the
[Backend handoff](development/backend-phase-9-handoff.md) for evidence and the
Android checklist. Device/joint acceptance and production remain separate.

Phase 10 Backend implemented and locally verified under D-040:
[Smart Alerts / UC-11](development/phase-10-proposal.md), CCR-012 / DB-P10-001 /
ADR-013. Personal configured INFO thresholds implement the selected roadmap
exception; medical rules still require OQ-007. See the
[handoff](development/backend-phase-10-handoff.md): 598 tests PASS, 11 local
migrations, zero drift. Android review/joint acceptance and audit closure remain open.
