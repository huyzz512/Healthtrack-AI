---
name: healthtrack-contract-change
description: >-
  Contract Change Request (CCR) and cross-owner alignment workflow for
  HealthTrack AI. Activate whenever a task proposes adding or changing API
  paths, DTO fields, shared enums, error codes, auth/session behavior,
  date/time/unit rules, Health Connect sync, uploads, AI consent, or reports.
---

# HealthTrack AI Contract Change Workflow

Enforces `AGENTS.md`, `docs/governance/collaboration-rules.md`, and `ADR-008`.

## 1. When a CCR Is Mandatory

Open a CCR BEFORE implementing code whenever a change touches:
- API paths, HTTP methods, status codes, pagination, or idempotency keys
- Request/response DTO fields (even optional fields require compatibility review)
- Shared enums or error codes
- Auth/session/JWT/OTP semantics
- Date/time/timezone/DST or unit/precision semantics
- Health Connect sync provenance or conflict semantics
- Medical file upload/download or private storage access
- AI consent/preview/history/budget or report generation behavior

## 2. Step-by-Step Procedure

1. **Check existing CCRs** in `docs/governance/contract-changes/` (`CCR-001`..`CCR-012`+) and `docs/governance/open-questions.md` to determine the next `CCR-NNN` number and avoid duplicating open proposals.
2. **Draft the CCR** using the exact required template:
   - Title: `[CONTRACT] <title>`
   - Fields: `UC/Feature`, `Type (NON-BREAKING / BREAKING)`, `Current contract`, `Proposed contract`, `Reason`, `Backend impact`, `Android impact`, `Migration`, `Backward compatibility`, `Tests required`, `Backend approval`, `Android approval`.
3. **Gate on Approval**: STOP before writing production code or migrations until BOTH `Backend approval` and `Android approval` are explicitly confirmed.
4. **Synchronize All Contract Artifacts Together** (after approval):
   - `docs/api/integration-contract.md`
   - `docs/governance/contract-changelog.md`
   - `docs/governance/contract-changes/CCR-NNN-*.md`
   - `docs/api/openapi.json` (regenerate via `cd backend; npm run openapi:generate`, verify via `npm run openapi:check`)
   - Database proposal in `docs/database/proposals/` (if schema changes)
   - Mocks, contract alignment tests, and Android/Backend tests
5. **Cross-Owner Verification**: Never patch the other owner's codebase just to silence a mismatch; document the handoff in `docs/development/` with exact verification commands and `NOT VERIFIED` items.
