# Android instructions

The root `AGENTS.md` (including single full-stack ownership and all permanent UI/UX, copywriting, formatting, and motion standards) applies to every file under `android/`.

## Scope & Responsibilities

`android/` implements Kotlin, Compose Material 3, MVVM/UDF, navigation, ViewModels, Retrofit/OkHttp clients, Room, DataStore, Health Connect reads, WorkManager, notifications, AlarmManager scheduling, Android permissions, and client UI/UX.

Server persistence, Prisma schema, API responses, JWT policy, backend authorization, private storage, and external AI calls remain in `backend/`. Coordinated full-stack changes across `android/`, `backend/`, `docs/api/`, and tests are permitted whenever they fix a root-cause defect or genuinely simplify UX.

## Architecture & UI/UX Boundaries

- Follow Presentation → Domain → Data.
- Composables are primarily stateless; ViewModels own exposed `StateFlow` state.
- UI never calls Retrofit, Room, or Health Connect directly.
- Handle loading, empty, error, offline, unavailable Health Connect, and unknown enum values without crashing.
- Local reminder scheduling remains on Android; Backend persists and validates configuration.
- Enforce root `AGENTS.md` UI/UX standards on every screen, dialog, and bottom sheet:
  - `≤ 12` words inline copy budget (details behind compact `Icons.Outlined.Info` `20dp` / `48dp` target sheets; one plain-language inline consent line allowed next to data/AI consent checkboxes).
  - Zero raw dev jargon (`API`, `Backend`, `máy chủ` in casual UI, `xóa mềm`, raw enum names, raw IANA timezones, raw ISO dates).
  - Strict `dd/MM/yyyy` dates, `HH:mm · dd/MM/yyyy` timestamps, Vietnamese locale `,`, `tnum` numerals, integer `%` (1 decimal only for tiny non-zero deltas like `-0,5%`).
  - Crisp `16dp` bordered cards (`#FFFFFF` / `#E2E8F0` on `#F8FAFC` Light; `#1E293B` / `#334155` on `#0B1120` Dark; no card-in-card), `ModalBottomSheet` with `imePadding()` over oversized `AlertDialog`, ≥ `48dp` targets, ≥ `96dp` FAB clearance, and full 320dp & 200% font scale support.

## Contract rules

Keep API mapping synchronized with `docs/api/integration-contract.md`, generated OpenAPI, and `backend/`. Whenever an endpoint, DTO, enum, or error code changes, update `backend/`, `docs/api/`, `android/`, and tests together in the same change.

## Forbidden changes

- Do not place OpenAI, MinIO, S3, or other server credentials in the application.
- Do not treat Health Connect data as user input, merge them, coerce missing observations to `0`, or silently edit imported records.
- Do not introduce complex Gradle multi-module architecture without an approved ADR.
- Do not weaken functional/security/validation tests or swallow exceptions to make a build green.

## Required checks

From `android/` run:

```text
.\gradlew.bat --no-daemon assembleDebug testDebugUnitTest lintDebug
```
