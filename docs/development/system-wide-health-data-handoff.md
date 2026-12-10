# System-wide health-data handoff — 2026-12-08

Approved under CCR-013 / ADR-014 / DB-INT-001. Backend and Android now share
source-aware imported histories and account-scoped date/source selection across
Body/Vitals, Activity/Goals, Profile, Today/Home, Analytics, Reports, AI context
and personal heart-rate alerts. Imported records remain read-only and preserve
source precision; all-source history is a union, not an aggregate.

The local additive migration is applied; Prisma status and schema drift pass.
An isolated migration rehearsal compares original columns across 47 tables.
The 36 synthetic phone records also match before/after migration and repeat sync.
The full public database before/after fingerprint is NOT VERIFIED: baseline
capture failed before application. No database reset or fixture deletion occurred.

Completed checks: Backend lint/typecheck/build and OpenAPI check; 368 unit tests;
182 PostgreSQL integration cases across Health Connect, manual alerts, measurements,
activity, analytics/PDF, AI and the new integration suite. The latter verifies
36-record equivalence through history, analytics, real PDF and mock AI context.
Android: 149 unit tests, lint 0 errors/29 warnings, debug assembly. The final rerun
also passes all Backend unit/OpenAPI checks, all 14 new integration cases and
Android test/lint/assemble.

A debug APK is installed on Samsung R5CW2128AJL. The shared selection uses
Health Connect Toolbox and 2026-11-29 through 2026-12-07 for all four health sections.
Home phone smoke renders numeric activity and sleep totals for that completed-date
window. The full dataset contains 46,200 steps and 49 hours of sleep through
2026-12-08. A query ending today can remain PARTIAL when its observed endpoint
exceeds the last verified snapshot; the earlier Home wording then said no data.
The Android refinement below distinguishes partial from empty data. Profile phone smoke shows 65.125 kg and no
connection error. Full device acceptance is NOT VERIFIED.

AI health context requires explicit in-app consent for the selected sections;
no real-phone consent was granted automatically and no paid AI calls were made
for this integration verification. Imported heart-rate alerts are disabled by
default, require personal thresholds and emit INFO; they are not clinically
validated warnings. Nutrition and mood continue using their existing sources.

Per the user's request for immediate delivery, defer the complete permission,
account/lifecycle and device acceptance matrix, extended regression checks and
documentation polish. No staging/production rollout, commit or push is claimed.

## Android selection refinement — 2026-12-08

The user requested a compact shared selector and explicitly chose a default of
the latest seven calendar days ending today. Android now restores only explicit,
account-scoped source choices. Saved historical dates and timezones are ignored
on a new session; the current device date/timezone determines the initial window.
Foreground resume and the local midnight boundary refresh the shared date window;
clock/timezone changes are checked at least once a minute while resumed. These
checks do not periodically reload observations when the date has not changed.

The source/date controls open from one compact row. Profile measurement summaries
no longer repeat the selector. Historical dates remain an explicit in-session
choice, with a button to return to the latest seven days; a new day, timezone,
account switch, or process restart restores the current seven-day window. Source
choices never silently fall back to another provider. API schemas, date boundary
conversion, consent requirements and observation timestamps are unchanged.

The user also queried the empty Activity/Sleep cards after selecting a window
ending today. A read-only local check found seven step and seven sleep records
for the selected demo source, with verified endpoints around 10:44 local time.
The current query extends beyond those endpoints. Backend intentionally returns
PARTIAL with no numeric total, whereas Home previously mapped every missing
total to an empty-data label. Home now distinguishes PARTIAL, source unavailable,
conflicted, unsupported, out-of-range and load-error states per metric. No client
totals are inferred and no Backend completeness rules are changed.

Verification for this refinement: Android assembleDebug, testDebugUnitTest
(152 tests, zero failures), lintDebug (zero errors, 29 warnings) pass. The APK is
installed and running on the connected Samsung phone. Phone screenshots confirm
the 2026-12-02 through 2026-12-08 window, the compact selector and PARTIAL labels.
Midnight, restart and timezone behavior are covered by unit tests; a real device
midnight/timezone acceptance run is NOT VERIFIED.

## Last-known values, today's demo and Profile refinement — 2026-12-08

The user explicitly approved [CCR-014](../governance/contract-changes/CCR-014-last-known-health-summary.md)
for both owners. Analytics now provides an optional display-only confirmed
summary through verified coverage, while leaving the original current-window
summary/state and report/AI/goal/alert behavior unchanged. Android keeps values
during same-account/source/window refresh and shows the confirmed update time.

Six additional synthetic records were created in the existing Toolbox source and
synced through Android on the connected Samsung: weight 65.2 kg, height 171.5 cm,
3,200 steps over two hours, ten generated heart-rate samples around a 74 bpm test
input, a seven-hour sleep session and a thirty-minute walk. All observed source
timestamps were verified to lie on 08/12/2026 in Asia/Ho_Chi_Minh, with intervals
already ended. This is fixture data, not measurements from a real wearable.

A read-only before/after comparison preserves all 44 old imported records,
including payload/version/source-time fingerprints; exactly six new rows were
added, one per approved type. The separate 250 ml water entry from the earlier
UI check remains as explicitly requested by the user. No user data was deleted.

Phone smoke shows the latest-seven-day totals (44,900 steps; 49 hours of sleep)
with update time 08/12/2026 14:15. Profile now shows three compact measurement
cards, with no raw sample counters or package identifiers. Backend: lint,
typecheck, build, 369 unit tests, 34 Analytics/Reports integration cases, 14 owned
health-data integration cases and OpenAPI check pass. Android: assembly, 156 unit
tests, lint zero errors/29 warnings pass. No paid AI calls or dependency/migration
changes were made. Full device access-loss/offline acceptance remains NOT VERIFIED.

## Compact Overview measurements — 2026-12-08

At the user's request, the Profile tab's latest-measurements block moved to
Overview, immediately below the header. `LatestMeasurementsSummary.kt` renders
weight, height and heart rate in one compact three-column card, with units,
individual observation times and a friendly source label. Narrow widths and
large text use rows. Overview reuses its existing ViewModel state; no API,
source/date policy, dependency or persistence changes were needed.

Android `assembleDebug testDebugUnitTest lintDebug` passes: 156 tests, zero
failures; lint zero errors/29 warnings. The APK is installed on the Samsung.
Phone smoke confirms all three values on Overview, no duplicate block on the
Profile tab and working local API access after restoring USB port forwarding.
Manual large-font device acceptance is NOT VERIFIED.

## In-app AI chat bubble — 2026-12-08

At the user's request, Dashboard now exposes a round AI bubble above the bottom
navigation. Both the bubble and the Overview assistant entry open a compact chat
panel. The panel can expand to the existing full-screen options/chat view and
minimize again. Both presentations share the existing ViewModel, keeping the
draft and current transcript while changing presentation. Full-screen mode
choices now wrap with Vietnamese labels instead of squeezing English enum names.

The transcript contains at most 20 messages in memory. It is cleared with the
existing account/context/mode invalidation; it is not new persistent history.
Server history and sharing previous messages remain explicit existing choices.
The compact send action uses the same consent/preview requirements, API calls,
idempotency keys and polling as the full-screen action. No API, dependency,
database, Android permission or system overlay changes were introduced.

Verification: Android `assembleDebug testDebugUnitTest lintDebug`, 158 unit tests
with zero failures, lint zero errors/29 existing warnings. Mock-based tests cover
transcript ordering, retry deduplication, the 20-message limit, opt-in server
history and shared consent/preview gating. On the connected Samsung, compact and
full-screen controls preserve a test draft across minimizing/reopening; the test
draft was then cleared. The bubble opens on Profile too, and the Overview entry
opens the compact panel. No AI send button was pressed on the phone. Real provider
responses, background/process-death recovery, landscape and large-font device
acceptance remain NOT VERIFIED.

## Analytics and Today usability — 2026-12-08

The user requested clearer, more complete UI for Analytics and Today after the
AI bubble work. Analytics now uses Vietnamese section/metric/state/unit labels,
explicit total/average captions, source labels and compact result cards. The
shared source/date control remains the only source picker. Group choices are
collapsed initially and wrap when expanded; defaults include nutrition, mood and
the health groups for which the user already explicitly selected a source.
Unavailable metrics can be expanded separately. Daily detail lists retain missing
states and use relative bars for supported numeric metrics. Mood reuses existing
labels; goal-period responses are rendered without last-known fallbacks.

Display summaries reuse the approved CCR-014 helper and preserve the supplied
update timestamp. Equal timestamps within one card appear once; different metric
timestamps remain separate. No client totals are calculated from daily buckets,
and unknown/missing values are not replaced with zero. The presentation tests
cover confirmed fallback timestamps, unavailable/unknown states, actual zero,
mood labels and average captions.

Today now focuses on the selected day's water, food and chronological journal.
The ambiguous seven-cell weekday strip was replaced with previous/next day,
direct date selection and a return-to-today action. Opening food from this screen
passes that selected date to the existing food journal. Loading, offline, pending
sync and future-day states have clear text. The mixed seven-day raw health block
was replaced with navigation to Analytics, whose shared rolling date range is
unchanged. AI remains available; on detail screens its bubble uses the left side
to leave the existing primary action on the right.

No Backend, API contract, consent, dependency, persistence or canonical unit/time
semantics changed. Device checks navigate and read only; they do not press water
creation, food creation/save or AI send actions.

Final verification: `assembleDebug testDebugUnitTest lintDebug` passes; 163 tests,
zero failures/errors; lint zero errors and 29 existing warnings. The final APK is
installed on the connected Samsung. Phone smoke passes date navigation, returning
to today, opening food on 07/12 instead of 08/12, expanding/collapsing analysis
choices, the confirmed 44,900-step value with its 14:15 timestamp and daily detail
bars. Screenshots confirm separate timestamps when metrics differ and the AI
bubble clear of the food creation button. The phone was returned to Today.
An initial lint internal error while source edits were in progress was resolved
by finishing edits and rerunning the required checks without weakening them.
Manual large-font/landscape and extended offline/account-switch device acceptance
remain NOT VERIFIED.

## Manual current body measurements — CCR-015, 2026-12-08

The user approved CCR-015 for both Backend and Android (D-046). Previously Profile
used a body record, Overview used independent synced observations and Analytics
showed a period mean. The client now requests the existing explicit USER_INPUT
body filter and shares one Dashboard current-body record across all three tabs.
The Health Profile header uses the same manual card. Values, server-supplied BMI,
nullable fields and actual measurement time use common presentation helpers;
editor prefills preserve decimal precision. Current values are independent of
the selected analysis period. The body period mean and history remain available
in a separate, initially collapsed Analytics section.

Only the account-scoped BODY_METRICS preference is normalized to manual, visibly
in shared settings. Other sources and the rolling seven-day range are preserved.
Existing context invalidation refreshes the current record after manual changes
and invalidates dependent previews. Account/request guards reject stale reads;
temporary failures retain confirmed values only for the same account. The existing
all-source history still exposes imported records as read-only. There is no new
API/schema, dependency, Health Connect protocol or database migration, and no
conversion of imported observations into manual entries.

Verification completed:

* Android `assembleDebug testDebugUnitTest lintDebug`: 172 tests, zero failures
  or errors; lint zero errors/29 existing warnings. Regressions cover manual-only
  filtering, empty/null records, decimal precision, refresh/invalidation, account
  and sign-out read races, temporary failures and source-preference migration.
* Backend lint/typecheck/unit/pretest-build/OpenAPI checks: PASS, 369 unit tests;
  generated OpenAPI remains current with no CCR-015 schema change.
* Phase 8 PostgreSQL integration: 35 PASS. The synthetic fixture differentiates
  current manual weight, a newer imported weight and period mean; imported history
  remains read-only. Isolated schema `phase8_test_ccc6e1c99a154a91bdd97288962cf21a`
  was retained; no reset/drop or real user-data deletion was performed.
* The final debug APK is installed on Samsung SM-G990E, with USB API forwarding
  restored. Read-only phone navigation confirms matching current height/weight
  across Overview, Profile and Analytics, manual provenance, collapsed period
  details, visible manual binding and accessible all-source history. Final
  screenshots were visually reviewed. No real health-data creation, save or
  deletion action was pressed.

Large-font/landscape and the full offline/account-switch device matrix remain
NOT VERIFIED. Existing backend APIs remain compatible with older clients, while
this approved Android client binds current body values and new body selections
to manual input. Existing reports, goals and historical imports are preserved.
