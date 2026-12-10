# [CONTRACT] CCR-015 — Manual body measurements as the current body source

Status: APPROVED — implemented and locally verified, 2026-12-08.
The user explicitly selected “Phê duyệt và triển khai CCR-015” for both Backend
and Android after reviewing this proposal. No user-data migration is authorized
or needed; existing imported and manual records must be preserved.

The user reports different height/weight values across Profile, Analytics and
Overview, and requests that users enter these measurements manually instead of
using synced measurements. This supersedes the body-source presentation choice
in CCR-013. The existing USER_INPUT endpoints and source policy are
sufficient; no new DTO fields, database columns or dependencies are proposed.

```text
UC/Feature: Current body measurements / Profile / Overview / Analytics
Type: BREAKING Android consumer/source-default behavior; API schema unchanged
Current contract: BODY_METRICS may follow a selected USER_INPUT or HEALTH_CONNECT
  source; observed latest values and period aggregates are different views
Proposed contract: Current height/weight/BMI use the same latest USER_INPUT body
  record across Profile, Overview and Analytics. Body trends use USER_INPUT and
  remain explicitly labeled period aggregates, separate from current values.
Reason: Prevent differing sources and averages from appearing as conflicting
  current measurements; honor the user's request for manual body entry
Backend impact: Review existing manual list/filter/order and Analytics behavior;
  retain existing aggregate rules, validation, ownership and BMI calculation
Android impact: One shared current-body state; explicit USER_INPUT filtering,
  shared formatting and timestamp, CRUD refresh, manual body source selection;
  remove synced height/weight from current body cards and profile detail header
Migration: No database migration; retain all manual/imported records. Change
  only BODY_METRICS default selection to manual, visibly, on the approved client.
  Preserve other source preferences and shared rolling date behavior.
Backward compatibility: Existing clients/API responses remain supported;
  no rewriting old reports, goal bindings, saved history or imported records
Tests required: Newer import versus older manual record, current versus mean,
  nullable fields, empty manual history, CRUD invalidation, same-account refresh,
  account switching, unavailable sources, consistent values across three tabs
Backend approval: CONFIRMED by explicit user approval, 2026-12-08
Android approval: CONFIRMED by explicit user approval, 2026-12-08
```

## Confirmed cause in the current Android code

* Profile's main height/weight/BMI card uses `DashboardUiState.latestBodyMetric`,
  loaded through `BodyMetricsRepository.latest()` from the original body list.
  That repository currently does not explicitly request USER_INPUT.
* Overview's top `LatestMeasurementsSummary` instead takes independent height
  and weight observations from shared, date-limited health history. The selected
  BODY_METRICS source may be Health Connect. A separate Overview body shortcut
  still uses the Dashboard record, allowing two body values on the same screen.
* Analytics body series come from the selected source and use Backend MEAN over
  the selected period. A mean can legitimately differ from the latest record.
* Health Profile detail also prepends a latest-observations panel, repeating the
  synced-source presentation before the separate declared profile form.

These are distinct queries and meanings, not evidence that the server stored
one user's manual entry incorrectly. The presentation did not make the
distinction sufficiently clear.

## Exact intended behavior

1. Use the newest accessible, non-deleted USER_INPUT body record under existing
   measuredAt/ID ordering for current height, weight and server-supplied BMI.
   Request the explicit source filter and reject imported records defensively.
   Use one record/version across all three screens, not independently chosen
   height and weight records. Preserve null fields rather than inventing values.
2. Current measurements do not change when the seven-day analysis window rolls
   forward or a historical analysis range is selected. Show the record's actual
   measurement time and the label "Bạn tự nhập". Period/date-limited summaries
   remain separate and clearly labeled as averages or daily history.
3. If no manual record exists, display an empty state with "Nhập số đo". Do not
   substitute synced values, copy imported records into manual history, or
   create demo/manual data without a separate user instruction.
4. Use the existing body-entry flow and validation. After an acknowledged create,
   edit or user-confirmed delete, refresh the shared current record and invalidate
   relevant existing queries/previews. All consumers switch to the same result.
   Preserve the last confirmed value only within the same account during a
   temporary refresh failure; clear on sign-out/account or authorization loss.
5. Make the manual BODY_METRICS binding visible in the shared controls. Existing
   requests for body Analytics, new Reports and consented AI preview resolve that
   explicit manual selection; their calculators, allowedSections consent and
   preview rules do not change. Existing previews are invalidated by the existing
   selection revision mechanism; generated PDFs remain immutable.
6. Heart rate, activity and sleep retain their existing selected sources. BMI is
   never recomputed on Android from mixed/manual/imported values. Health Profile
   DTO remains unchanged; height/weight are stored in the existing body records.
7. Keep all old synced records available in explicitly labeled imported/all-source
   history. This proposal does not remove Health Connect permissions, change its
   sync protocol, delete imports or backfill manual values from devices.

## Acceptance and verification plan

Create synthetic test fixtures where the latest manual weight differs from a
newer synced weight and from the seven-day manual average. Assert that all three
current-value presentations use the exact same manual record while the expanded
period view retains the correct Backend average and source label. Assert that a
missing manual record remains empty even if an imported record is available.

Run relevant Android repository/ViewModel/presentation tests, all unit tests,
debug assembly and lint. Review contract selection examples/mocks and confirm
existing source/consent/ownership tests remain valid. On the connected phone,
compare the three displayed current values and timestamps using read-only
navigation. Do not press save/delete or create synthetic health entries as part
of that check.

## Implementation and verification results

Android now requests the explicit USER_INPUT filter for the current body record,
rejects imported results defensively and shares the Dashboard record across
Overview, Profile and Analytics. The shared manual card also appears in Health
Profile. Current values use the actual measurement timestamp and shared formatting;
entry prefills preserve decimal precision. Period means/history are separate and
initially collapsed in Analytics. Only the BODY_METRICS source preference migrates
to manual; other sources and dates remain intact. Existing invalidation refreshes
the current record after manual changes, with account/request guards and same-owner
temporary-error retention. Imported history remains accessible and read-only.

Completed checks:

* Android `assembleDebug testDebugUnitTest lintDebug`: PASS, 172 unit tests,
  zero failures/errors; lint zero errors and 29 existing warnings.
* Backend `npm run lint`, `npm run typecheck`, `npm test` (including the pretest
  build), and `npm run openapi:check`: PASS, 369 unit tests; OpenAPI is unchanged
  by CCR-015 and up to date.
* `node --test test/phase8.postgres.integration.mjs`: PASS, 35 cases. The added
  synthetic fixture distinguishes the latest manual record from a newer import
  and from the manual period mean. The isolated test schema was retained.
* Final debug APK installed on Samsung SM-G990E. Read-only phone smoke confirms
  matching current height/weight across all three tabs, manual provenance, a
  separate collapsed period view, the visible manual binding and access to
  all-source history. Screenshots were visually reviewed. No health-data save,
  create or delete action was pressed during device checks.

Large-font/landscape and the extended offline/account-switch device matrix remain
NOT VERIFIED. Unit tests cover delayed account/sign-out reads, same-owner failures,
manual-only selection and nullable/empty records. No database migration, user-data
rewrite, dependency or API schema change was needed. See the
[handoff](../../development/system-wide-health-data-handoff.md).
