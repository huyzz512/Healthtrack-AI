# Architecture Decision Records

ADRs use `ADR-xxx-title.md` and contain Status, Context, Decision, Alternatives, Consequences, and Impact. Accepted ADRs are not silently changed; superseding decisions create a new ADR and link the prior record.

Accepted on 2026-12-05: [ADR-009 — typed Health Connect import store and bounded foreground sync](ADR-009-health-connect-import-store.md).
The user confirmed both owners' approval, including local migration. ADR-004's
ownership boundary remains in force; Android runtime acceptance is separate.

Accepted on 2026-12-05: [ADR-010 — Activity history and explicit single-source goal progress](ADR-010-activity-goal-progress.md).
The user confirmed Backend/Android/architecture/security/privacy approval of
CCR-009 / DB-ACT-001 / ADR-010, including local migration. Backend is implemented;
see the [handoff](../../development/backend-activity-goals-handoff.md).
Android/device and joint acceptance are separate and remain pending.

Accepted on 2026-12-05: [ADR-011 — authorized analytics and private report generation](ADR-011-analytics-private-reports.md).
The user confirmed both owners' architecture/security/privacy/dependency/schema
and local migration approval under CCR-010 / DB-P8-001 / DR-002. Backend is
implemented; see the [Phase 8 handoff](../../development/backend-phase-8-handoff.md).
Android/device/joint acceptance and production deployment remain separate.

Accepted: [ADR-012 — consent-bound AI context and optional private history](ADR-012-ai-consent-context-privacy.md),
under approved CCR-011 / DB-P9-001 / DR-003 and D-038. Both owners approved the
real provider/privacy/budget and local migration. See the
[Phase 9 handoff](../../development/backend-phase-9-handoff.md); Android/device
and joint acceptance remain separate.

Implemented for Backend under D-040:
[ADR-013 — configured informational smart alerts](ADR-013-configured-smart-alerts.md),
with CCR-012 / DB-P10-001. The user instructed implementation after the concrete
package. Android review/joint acceptance remain pending; this is not medical approval.
