# Health Connect stabilization — 2026-12-08

Scope: user requested that the existing Health Connect feature work reliably
before expanding the wearable roadmap. D-043 authorizes repairs under CCR-008,
not a change to the released protocol or joint acceptance of new functionality.

Findings before implementation:

- Android computes snapshot `from` and `to` with separate `Instant.now()` calls.
  The resulting duration exceeds 30 elapsed days; Backend correctly rejects it.
- Imported-record list summaries expose values and sample/stage counts at the
  top level. Android reads `payload`, which exists only in the detail response.
- Sync failures are immediately cleared by refresh; rejected items can still
  produce a successful-looking completion message.
- Android must enforce the existing local installation, live permission,
  account, foreground and serialized-stream boundaries when retrying uploads.

Implementation plan: fix the interval using one server-adjusted clock instant;
use a small injectable device adapter to test SDK boundaries without new
dependencies; retain exact queued requests after uncertain transport outcomes;
display partial results and server summaries accurately; stop work when leaving
the foreground. Keep the six approved record types and existing APIs/storage.

Verification started: Backend Phase 6 PostgreSQL/HTTP suite **29 PASS**, no skips.
Isolated synthetic schema retained: `phase6_test_c839a72af0cc43b28998f1d9d718170d`.
The Samsung phone is connected and has the six read permissions granted. No
health values were read or printed by those initial permission diagnostics.

## Changes completed

- Snapshot bounds now share one server-adjusted instant and remain exactly
  30 elapsed days. Resuming uses the existing snapshot's immutable bounds.
- List summaries display the released top-level values/counts, all six types
  are reachable in a horizontally scrolling selector, and record pagination
  and historical disconnected records are accessible.
- A small injected device adapter isolates SDK reads/permissions and preserves
  the existing installation ID preference. No new dependency or local schema.
- Sync checks installation binding, current OS grants and account identity
  before queued uploads and subsequent requests. Responses are discarded if
  the account changes while a request is in flight.
- One sync runs at a time. Leaving the screen/background cancels work; returning
  refreshes state without automatically resuming uploads.
- Uncertain uploads retain their exact encrypted key/body for replay. Old-consent
  queued requests remain stored and are reported as deferred, not uploaded
  under a new scope or silently discarded.
- Rejected/stale items cause ABORT and a visible partial outcome. The Backend's
  refusal to complete an earlier dirty snapshot is respected; no forced
  completion or absence deletion is introduced. Sync errors survive refresh.
- The old feature-availability test still expected already-integrated Phase
  6–10 routes to be unavailable. Updated it to assert their availability and
  retain the unavailable guard for standalone Sleep. No production feature
  availability was changed and no test was skipped or disabled.

## Final verification

| Check | Result |
|---|---|
| `backend`: `npm.cmd run test:phase6:integration` (includes build) | **29 PASS**, no skips; schema above retained |
| `android`: `gradlew.bat assembleDebug testDebugUnitTest lintDebug` | **PASS**; 140 tests, 0 failures/errors |
| New Health Connect regression tests | **17 PASS**: interval, empty read, partial/stale outcomes, exact lost-ACK replay, permission revocation, account changes during reads/requests, installation binding, cancellation, stale consent queue, concurrency, batch limits, dirty snapshot, summaries, error persistence, pagination |
| Android lint | 0 errors, 29 warnings; dependency/target suggestions and existing UI/manifest/resource warnings; no dependency changes |
| Backend health / USB routing | `/api/v1/health` HTTP 200; `tcp:3001` reverse present |
| Final debug APK installed on connected Samsung phone | **PASS**, `adb install -r`; app data retained |
| Health Connect Toolbox 2.3.5 installed/launched | **PASS**; no permission grants or Health Connect writes performed by agent |
| Toolbox → Health Connect → Android → Backend → phone display, Weight | **PASS for the corrected synthetic fixture**, user confirmed 65.125 kg and no duplicates on repeat; Backend read-back confirms one identity/version 1 and complete-window coverage |
| Provider change-token sync, physical wearable integration, full six-type phone matrix | **NOT VERIFIED / pending**, outside the completed repair evidence |

Installed debug APK SHA-256:
`670AD6DD659425DAF24B691A665A0BFBCC263B4814F530D5B6AF20761AB18E87`.

The user selected “Chưa có dữ liệu — chuẩn bị cách tạo dữ liệu thử trước”.
[Phone test instructions](../android/health-connect-local-test.md) provide a
manual 65.125 kg fixture, repeat-sync expectation and further scenarios. No
data was fabricated in the Backend to substitute for a provider read. Bounded foreground
snapshots remain the implementation; the approved incremental Changes portion
of CCR-008 is still pending. Do not equate automated tests with full joint
acceptance or validated real-device/medical behavior.

## Phone observation and Toolbox unit correction

The user reported a visible imported weight of `0.065125 kg` after entering
`65.125` in Toolbox. The original instructions incorrectly assumed a kg input.
The Toolbox 2.3.5 form only labels the field `weight`; its actual Mass unit is
grams. Read-only inspection of the official APK's `InsertRecordViewModel`
confirms `Mass.getGrams()` and `Length.getMeters()` for its field values.

A read-only Backend query restricted to active `WEIGHT` records from
`androidx.health.connect.client.devtool` found the synthetic values `0.065125`
and `0.065` kg (version 1). No account identifiers, credentials, other source
records or sensitive metadata were output. This agrees with the phone report
and Android's existing `weight.inKilograms` conversion. No compensating
1,000-times display/storage change was made.

Corrected fixture: enter **65125 grams** in Toolbox for **65.125 kg** in
HealthTrack. Height input in this Toolbox version is **1.715 metres** for
**171.5 cm**, not `171.5` in the input field. Updated the guide and asked the
user to retry the corrected weight fixture and repeat sync. Agent navigation only opened/read Toolbox forms; no SAVE, source
edit/delete or automatic permission grant was performed.

The user subsequently confirmed “Hiện đúng 65.125 kg, đồng bộ lại không bị
trùng”. Final read-only Backend assertions restricted to that synthetic
Toolbox weight passed: exactly **one** live imported identity for 65.125 kg,
version **1**, associated stream coverage **COMPLETE_WITHIN_WINDOW**. The repeat
sync neither duplicated the record nor incremented its source version. This
accepts the tested Weight path; Height, Steps, Heart Rate, Sleep and Exercise
still require their own phone scenarios. The two earlier wrong-unit fixtures
were retained; no automatic source or Backend deletion was performed.
