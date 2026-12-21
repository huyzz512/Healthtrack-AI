# HealthTrack AI repository instructions

These instructions apply to the entire repository. More specific `AGENTS.md` files may add module rules but may not override shared governance without explicit user approval.

## Mission, scope, and ownership

HealthTrack AI is an active full-stack personal health application (`android/` Kotlin + Compose Material 3, `backend/` NestJS + Prisma + PostgreSQL, `docs/api/` contracts). The repository operates under **single full-stack ownership**: coordinated changes across `android/`, `backend/`, `docs/api/`, and tests are permitted whenever they fix root-cause bugs or genuinely simplify UX.

Keep backend/API and database changes disciplined:
- Only change backend endpoints, DTOs, or contracts when it fixes a root-cause defect or meaningfully improves UX/maintainability.
- Keep Prisma schemas and existing migrations safe and additive; never run destructive resets or edit already-applied migrations.
- When changing a contract, update the backend, OpenAPI/integration docs, Android mapping, and tests together in the same change.

## Source of truth

Use this order when resolving requirements:

1. Approved HealthTrack AI business analysis and explicit user specifications.
2. Android–Backend integration contract (`docs/api/integration-contract.md`) and generated OpenAPI.
3. ADRs and architecture documentation.
4. Database schema and documentation.
5. Code.
6. Tests.

Report conflicts. Do not silently redefine released behavior without updating the contract and tests together.

## Architecture constraints

- Backend is a modular monolith: Controller → application service → repository → Prisma → PostgreSQL.
- Controllers and DTOs contain no business logic. Controllers do not access Prisma directly.
- Modules do not query another module's tables directly; use an exported application/domain interface.
- Android follows Presentation → Domain → Data with MVVM/UDF. UI does not call Retrofit, Room, or Health Connect directly.
- External AI is called only by Backend after consent and data minimization.
- Health Connect access exists only on Android; Backend owns authorization, validation, idempotency, and persistence. Never merge `HEALTH_CONNECT` and `USER_INPUT` data or coerce missing observations to `0`.

## Permanent UI/UX, Copywriting, Formatting, and Motion Standards

All Android screens, dialogs, bottom sheets, and user-facing backend messages MUST follow these rules:

### 1. Copywriting & Information Density
- **Strict copy budget:** No inline explanatory paragraphs longer than **12 words** on main screens, dialogs, or bottom sheets. Move detailed explanations, policies, and how-it-works notes behind a compact `(i)` info icon that opens an on-demand sheet/dialog. **Safety exception:** Data/AI consent checkboxes must keep a single concise plain-language disclosure visible inline (e.g., clearly naming what data leaves the device), with full legal/provider details behind `"Xem chi tiết"` or `(i)`.
- **Zero raw developer jargon in UI:** Never display `API`, `Backend`, `JSON`, `capturedAt`, `connection`, `provenance`, `USER_INPUT`, raw enum names (`WALKING`, `G/ML/SERVING`), `"dữ liệu mẫu"`, raw IANA timezone IDs (`Asia/Ho_Chi_Minh`, `Asia/Saigon`), internal version numbers, or online server-ready banners (`Máy chủ sẵn sàng`). Only surface connectivity status when offline or degraded.
- **Concise Vietnamese:** Use natural, calm, everyday Vietnamese. Every screen has one clear primary action; disabled buttons explain briefly why they are disabled when not obvious.

### 2. Data Formatting
- **Dates & times:** Always display dates as **`dd/MM/yyyy`** (never raw ISO `YYYY-MM-DD` or mixed month abbreviations) and timestamps as **`HH:mm · dd/MM/yyyy`** (or `dd/MM` on compact chart ticks).
- **Numbers & units:** Use Vietnamese locale (`vi-VN`, comma decimal separator `,`). Keep value and unit on the **same baseline** with tabular numerals (`fontFeatureSettings = "tnum"`). Round percentages cleanly to integers (`14%`, not `13,89%`), except allow 1 decimal place when a tiny non-zero delta would misleadingly round to `0%` (e.g., `-0,5%`). Avoid noisy extra decimals elsewhere (e.g., max 1 decimal for BMI/weight/deltas, integers for BP/HR/kcal).

### 3. Visual System & Layout
- **Surface hierarchy:** Crisp white cards (`#FFFFFF`) with subtle hairline borders (`#E2E8F0`) on a soft neutral canvas (`#F8FAFC`) and primary teal accent (`#0D9488`) in Light Mode; cohesive slate surfaces (`#1E293B` cards, `#334155` borders, `#0B1120` canvas) with calm teal accents (`#26A69A`, or lighter teal verified for ≥ 4.5:1 contrast on `#1E293B`) in Dark Mode. Avoid muted lavender-gray default cards and **never nest bordered cards inside bordered cards**.
- **Spacing & geometry:** Follow an **8dp spacing grid** (`8 / 12 / 16 / 24 dp`), consistent rounded corners (`16dp` cards, `12dp` chips/controls, `24dp` pills/sheets), and balanced grids (true `Row` 2-column grids on normal phones, 1-column stack at `<360dp` or `fontScale ≥ 1.3f`).
- **Sheets over oversized dialogs:** Use scrollable `ModalBottomSheet` with sticky action footers and `imePadding()` instead of oversized centered `AlertDialog` pickers or multi-field forms.
- **Zero overlap & accessibility:** Floating Action Buttons (FABs) must **never** overlap primary buttons, text, switches, Snackbars, or chart axis labels/values. Remove global AI FAB from detail screens; dock/shrink or move AI entry to TopAppBar/card actions where needed, and maintain ≥ `96dp` bottom scroll clearance whenever a FAB is present. Enforce ≥ `48dp` touch targets and full legibility at **320dp width** and **200% system font scale** (keeping BottomBar labels visible and stacking horizontal `[Text | Button]` rows vertically).

### 4. Motion & Interaction Feedback
- Use subtle, calming transitions (150–300ms ease-out) that never block fast daily logging.
- Strictly respect Android **Reduce Motion** (`animator_duration_scale = 0`) and avoid infinite looping animations (e.g., pulsing icons or stuck refresh spinners) that stall accessibility or UI automation idle states.
- Show at most **one** loading indicator per screen/refresh cycle; never stack PullToRefresh + LinearProgressIndicator + placeholder text simultaneously.

## Security and privacy

Health and medical data are sensitive. Enforce authenticated ownership on the server, private storage, least access, explicit consent, data provenance, sanitized logs, and minimum necessary AI context. Never log passwords, OTPs, tokens, medical files, or raw sensitive payloads.

Do not commit real secrets. Do not claim HIPAA compliance, medical-grade behavior, full security, or production readiness without evidence.

## Dependency and version governance

Use only dependencies recorded in project documentation and lockfiles. A new dependency needs a documented purpose, alternatives, security/maintenance impact, and approval. Do not silently upgrade major versions or use dynamic dependency versions.

## Verification and testing

- Run the relevant lint, typecheck, tests, and build before claiming success. If a command was not run, report `NOT VERIFIED`.
- When verbose or technical UI copy is intentionally simplified, **update stale UI-text test assertions to match the improved copy** — never weaken functional, security, validation, or business-logic assertions, and never disable tests or swallow exceptions to make a build green.

## Prohibited destructive actions

Do not run destructive database resets, delete migrations, rewrite shared Git history, force-push shared branches, delete user data, or perform recursive cleanup without explicit approval and verified targets.

