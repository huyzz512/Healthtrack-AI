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
