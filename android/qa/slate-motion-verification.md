# HealthTrack UI and motion verification — 13 December 2026

The active ProductExperience frontend received a presentation-only refresh. The
connected frontend shares the updated native palette, Inter typography and theme
timing. The existing preview/connected switch, fixtures, state models, ViewModels,
API services, contracts, business rules and tests were not changed in this pass.
No backend, Prisma, env, dependency, suppression or lint-baseline changes were made.

## Visual audit and implementation

The seven initial findings and tokens are in [the design specification](slate-motion-design.md).

- Replace competing green surfaces with a slate canvas, white/slate cards and
  restrained teal. Use a separate accessible teal ink for small text and white
  button labels; preserve darker secondary ink on the connected UI's mint cards.
- Use 20dp card radius/padding, hairline borders and 1dp elevation. Add 8dp gaps
  between wrapped chips and reduce oversized screen headings.
- Keep prominent tabular Inter numbers, single-column metrics at large text, and
  add progress from the existing metric value/target.
- Make metric cards tappable; add 0.97 press feedback with damped spring release
  to cards, buttons, chips and navigation. Keep all touch targets at least 48dp.
- Reveal line/area charts with a finite clip animation; retain independent
  segments for nullable observations and the existing chart semantics.
- Animate onboarding steps, timeline entries and chat bubbles with 160–280ms
  fades/slides. Rings, counters and progress updates use 280ms transitions.
- Replace perpetual loading animation with a finite sheen. Typing feedback uses
  a finite pulse. Observe animator duration scale once at the theme and suppress
  decorative motion at zero; Compose handles non-zero platform scaling.
- Add sender cues and readable chat bubbles. Pin a compact input row below the
  scrolling history, with IME/navigation insets and fewer visible lines at 200%
  text size. Preserve draft/send/consent callbacks and validation.

## Build and protected code

| Check | Result |
|---|---|
| assembleDebug | PASS |
| testDebugUnitTest | 180 tests, 0 failures, 0 errors, 0 skipped |
| lintDebug | 0 errors; 12 existing warnings |
| validateReleaseApi with example HTTPS URL | PASS, offline configuration check |
| git diff --check | PASS; Git printed existing LF/CRLF conversion notices |
| Protected source comparison | 77 monitored feature/VM/API/repository/fixture files unchanged |
| Existing assertions, dependencies, suppressions/baselines | Unchanged |

Lint warning IDs and messages match the captured baseline: OldTargetApi (1),
GradleDependency (1), ModifierParameter (7), DataExtractionRules (1),
ObsoleteSdkInt (2). No new warning remains.

The final APK was installed on LDPlayer and all four bottom tabs were smoke
checked with system animations disabled. Its SHA-256 is
`2D5E525F34CBB724273229EA6373817904C3F6674ECD1FA93B60435F09AFA475`.

Local evidence: [test/lint/hash summary](../build/motion-qa/final-validation.json),
[lint report](../app/build/reports/lint-results-debug.html),
[unit test report](../app/build/reports/tests/testDebugUnitTest/index.html),
[APK](../app/build/outputs/apk/debug/app-debug.apk).

## LDPlayer matrix

Device: `127.0.0.1:5555`, Android API 28, 1080 × 1920. Density 480 gives 360dp;
density 540 gives 320dp. Each main run used animator scale 1 and passed onboarding,
consent, overview/hero/metrics, timeline, month/year analytics, profile, water
quick-add, all five mood choices/save, weight form, local chat, offline retry and
empty-state assertions. No paid AI was called.

| Configuration | Main flow |
|---|---|
| Light · 360dp · fontScale 1.0 | PASS |
| Dark · 360dp · fontScale 1.0 | PASS |
| Light · 320dp · fontScale 2.0 | PASS |
| Dark · 320dp · fontScale 2.0 | PASS |

Focused checks confirmed reply scrolling in all four configurations and saving
60.5 kg then displaying `60,5 kg` in both Light text sizes. Navigation and chart
selection worked with animator scale 0. The touch-bound inspection examined 87
captured hierarchies: 485 fully visible interactive node instances, zero candidates
below 48dp. It conservatively excluded 122 viewport-edge instances whose bounds
could be clipped; those counts are instances, not unique controls.

[Touch-bound evidence](../build/motion-qa/touch-targets.json),
[reviewed focused results](../build/ui-polish-qa/motion-device-smoke-reviewed.json).
The older raw focused JSON's `KeyboardShown` field only observed an IME signal;
it is not accepted as evidence of software keyboard rendering. The script now
names that check `KeyboardRequested` and explicitly leaves overlap unverified.

## Screenshots

| Configuration | Metrics | Chat reply | Mood |
|---|---|---|---|
| Light 360dp | [Metrics](../build/ui-polish-qa/motion-light-standard-metric-detail.png) | [Chat](../build/ui-polish-qa/motion-light-standard-chat-reply.png) | [Mood](../build/ui-polish-qa/motion-light-standard-mood-form.png) |
| Dark 360dp | [Metrics](../build/ui-polish-qa/motion-dark-standard-metric-detail.png) | [Chat](../build/ui-polish-qa/motion-dark-standard-chat-reply.png) | [Mood](../build/ui-polish-qa/motion-dark-standard-mood-form.png) |
| Light 320dp / 200% | [Metrics](../build/ui-polish-qa/motion-light-large-metric-detail.png) | [Chat](../build/ui-polish-qa/motion-light-large-chat-reply.png) | [Mood](../build/ui-polish-qa/motion-light-large-mood-form.png) |
| Dark 320dp / 200% | [Metrics](../build/ui-polish-qa/motion-dark-large-metric-detail.png) | [Chat](../build/ui-polish-qa/motion-dark-large-chat-reply.png) | [Mood](../build/ui-polish-qa/motion-dark-large-mood-form.png) |

[Final installed overview](../build/ui-polish-qa/motion-light-standard-final-installed-home.png),
[large-text weight saved](../build/ui-polish-qa/motion-light-large-weight-saved.png),
[reduced-motion analytics](../build/ui-polish-qa/motion-dark-large-reduced-motion.png).

## Verification limits

Software keyboard overlap is **NOT VERIFIED**. LDPlayer's sole Pinyin IME reports
Active/Visible and accepts input, but no software keyboard is drawn in the
screenshots, including a probe before typing with both hardware-keyboard display
preferences enabled. The implementation uses IME insets, but those flags cannot
prove overlap behavior. Repeat this check on a phone/emulator with a rendered
software keyboard. [Probe screenshot](../build/ui-polish-qa/motion-ime-probe-before-typing.png).

Physical haptic feel, TalkBack traversal and Android API 31–34+ platform behavior
are **NOT VERIFIED** in this pass. Health Connect/provider sync, notification and
exact-alarm permissions remain device-dependent and were outside this visual
refactor. This is not a full WCAG certification or a backend integration retest.

All emulator overrides used by QA were restored: density 480, fontScale 1.0,
Light mode, original animator setting and keyboard preferences. Reverse mapping
`tcp:3001 → tcp:3000` remains. The final APK is open on Overview.

## Files created or edited in this pass

Application presentation:

- [ProductDesign.kt](../app/src/main/java/com/healthtrackai/app/ui/product/ProductDesign.kt) — tokens and reusable components.
- [ProductMotion.kt](../app/src/main/java/com/healthtrackai/app/ui/product/ProductMotion.kt) — new motion preference/press/entrance/typing helpers.
- [ProductExperience.kt](../app/src/main/java/com/healthtrackai/app/ui/product/ProductExperience.kt) — shell, transitions, navigation and composer placement.
- [ProductScreens.kt](../app/src/main/java/com/healthtrackai/app/ui/product/ProductScreens.kt) — all product screen presentation.
- [HealthTrackTheme.kt](../app/src/main/java/com/healthtrackai/app/core/designsystem/HealthTrackTheme.kt) — 280ms theme timing.
- [HealthTypography.kt](../app/src/main/java/com/healthtrackai/app/core/designsystem/HealthTypography.kt) — existing bundled Inter with tabular numbers.
- [HealthPalette.kt](../app/src/main/java/com/healthtrackai/app/ui/theme/HealthPalette.kt) — connected-mode slate/teal tokens.
- [strings.xml](../app/src/main/res/values/strings.xml) — goal/input labels; remove obsolete chat label.

QA/documentation:

- [product-device-qa.ps1](product-device-qa.ps1) — animation-enabled matrix, scoped slower gestures, screenshots/hierarchies and mood/weight checks.
- [motion-device-smoke.ps1](motion-device-smoke.ps1) — focused reply, input, weight and reduced-motion checks.
- [inspect-motion-hierarchies.ps1](inspect-motion-hierarchies.ps1) — conservative 48dp bound inspection.
- [slate-motion-design.md](slate-motion-design.md) — audit and design specification.
- This verification report.

No ViewModel, service, fixture or test assertion was edited. Other dirty files
already present in the workspace were preserved.

## Reproduce

From `android/`, using the installed JDK 21:

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug --offline --max-workers=2 --no-daemon
.\gradlew.bat :app:validateReleaseApi -PhealthtrackApiBaseUrl=https://example.com/api/v1/ --offline --max-workers=2
```

From the repository root, with LDPlayer connected and the debug APK installed:

```powershell
& ([scriptblock]::Create((Get-Content android/qa/product-device-qa.ps1 -Raw -Encoding UTF8))) -Mode light -Layout standard
```

Repeat with `-Mode dark` and `-Layout large` for the matrix. The scripts restore
device settings in `finally`. Screenshots and result JSON/XML live under the
ignored `android/build/ui-polish-qa/` directory.
