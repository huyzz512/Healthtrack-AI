---
name: healthtrack-android-dev
description: >-
  Android development, Compose MVVM/UDF architecture, Health Connect boundaries,
  local emulator/adb wiring, and Gradle verification runbook for HealthTrack AI
  (Kotlin 2.4, Compose Material 3, Hilt, Room, Retrofit 3). Activate when
  modifying code, resources, or tests under android/.
---

# HealthTrack AI Android Development Workflow

Applies `AGENTS.md` and `android/AGENTS.md`. Never edit `backend/` to compensate for an Android mismatch.

## 1. Architecture & Safety Guardrails

- **Layering**: `Presentation → Domain → Data` (MVVM / UDF).
  - Composables stay stateless; ViewModels own exposed `StateFlow` (`UiState`, `UiEvent`, `UiEffect`).
  - UI never calls Retrofit, Room, or Health Connect directly.
  - Handle loading, empty, error, offline, unavailable Health Connect, and unknown enum values gracefully without crashing.
  - Keep single-module Gradle layout (`:app`) unless an approved ADR authorizes multi-module.
- **Contract & Data Integrity**:
  - Map ONLY fields, enums, errors, units, and paths defined in `docs/api/integration-contract.md` and `docs/api/openapi.json`.
  - Never merge `HEALTH_CONNECT` and `USER_INPUT` sources or treat Health Connect imports as editable user input.
  - Missing/conflicting analytics data must NOT be coerced to `0`.
  - Never embed OpenAI, MinIO/S3, or server secrets in Android code/resources.
  - Local reminder scheduling (AlarmManager/notifications) stays on Android; Backend stores and validates configuration.
- **UI/UX & Release Rules** (see `docs/android/requirements-and-ux.md`):
  - Touch targets ≥ 48dp; support light/dark theme, 320dp widths, and 200% font scale without overlapping content.
  - Release builds MUST provide an explicit HTTPS `/api/v1/` base URL (never package `api.invalid`).
  - Do not add dependencies to `android/gradle/libs.versions.toml` without a documented Dependency Review and approval.

## 2. Local Emulator / Device API Wiring

Debug builds default to `http://127.0.0.1:3001/api/v1/`. Forward host backend port before running on emulator/device:

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb reverse tcp:3001 tcp:3000
```

Custom API URL override:
```powershell
.\gradlew.bat --no-daemon assembleDebug -PhealthtrackApiBaseUrl=https://your-api-host/api/v1/
```

## 3. Targeted Test Execution (Save Time & Tokens)

From `android/`:
- Single unit test class:
  `.\gradlew.bat --no-daemon :app:testDebugUnitTest --tests "com.healthtrackai.app.<Package>.<TestClass>"`

## 4. Required Verification Gate (Before Claiming Done)

Run from `android/` (note: CI uses JDK 17; ensure `JAVA_HOME` is compatible if Gradle fails on newer JDKs):

```powershell
.\gradlew.bat --no-daemon assembleDebug testDebugUnitTest lintDebug
```

If R8/Hilt build-cache issues appear on release builds, verify with:
```powershell
.\gradlew.bat --no-daemon clean assembleRelease --no-build-cache --rerun-tasks
```

Report `NOT VERIFIED` for any device/emulator, API 31+ exact-alarm, Health Connect permission, or E2E check not actually executed.
