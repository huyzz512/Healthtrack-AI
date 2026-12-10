# AI explanations briefings and meal photos handoff

Implemented locally on 2026-12-08 under D-047 and
[CCR-016](../governance/contract-changes/CCR-016-ai-insights-meal-photos.md).
The project owner explicitly authorized all three selected features across
Backend and Android. Existing app-user consent and the USD 2/day, USD 10/month
project limits remain in force. No dependency, migration, real-user data rewrite
or deletion was introduced.

## Delivered behavior

Overview has one compact AI briefing card with Today and Last 7 Days actions.
The user previews selected facts and explicitly sends a request; simply opening
Overview never calls paid AI. The confirmed briefing remains stable during follow-up questions, in memory with an
as-of timestamp and can reopen the shared chat. Context/account/source changes
invalidate it. This is not scheduled generation or persistent briefing history.

Analytics exposes explanation actions for each group and metric. They open the
existing compact/full-screen assistant with the selected section/metric, shared
sources/date range and a prepared question. Existing health consent is checked;
the compact view can explicitly grant the displayed scope and preview facts
before sending. It does not silently grant consent or save conversation history.

Backend signs insight selection into the preview and includes the current manual
body snapshot separately from period means. It reads that snapshot only when the
body section is selected/consented and the user separately selects the initially
unchecked option to include current manual values outside the analysis dates.
This choice is signed into the preview and turn, not inferred from older consent.
Comparison values/deltas are computed by code;
a rolling week compares completed dates against an equal preceding period and
labels both ranges. Partial/missing source values do not become zero or current
facts. An extra numeric output filter blocks unsupported values while retaining
date/decimal formatting. It does not prove clinical accuracy or every association
between a value and its metric; users can inspect the source facts.

Nutrition has Add meal with AI photo. Camera, Photo Picker and OpenDocument feed
the same bounded image normalization. The device redraws into sRGB JPEG, strips
encoder APP/ICC/EXIF/comment metadata, limits dimensions to 512 and bytes to 64 KiB.
Backend independently validates the JPEG and explicit image-purpose acceptance.
Images are sent inline through the existing Backend provider/budget/idempotency
path, not saved in storage/chat/logs. They are temporary GENERAL turns, with no
health context or prior messages. The existing provider remains pinned; no new
file/thread/tool or provider memory is enabled.

AI returns up to six editable food suggestions, English lookup terms, estimated
grams and a note. It cannot provide authoritative kcal or create food entries.
The user can edit/remove/add dishes, search USDA FoodData Central, select an exact
reference and confirm grams. Kcal is calculated in decimal with half-up rounding
from kcal/100 g. Missing/ambiguous references retain manual entry, not invented
zero. The exact USDA-estimate saved name is shown before confirmation. Existing
food creates and the durable local queue use stable item UUIDs; saved/pending
rows lock, partial saves remain visible and uncertain work is not resent with
new keys. Closing an unconfirmed draft creates no journal data.

## Main implementation files

Backend: `modules/ai-assistant/ai.insights.ts`, `ai.context.ts`, `ai.meal-photo.ts`,
`ai.food-reference.ts`, input/service/controller/DTO/module wiring and the existing
OpenAI/mock adapters. Body Metrics exports an authorized current-manual reader;
no module queries another module's tables directly. `NUTRITION_FDC_API_KEY` is
optional and server-only; the example environment is updated.

Android: `feature/aiassistant/AiInsights.kt`, shared assistant state/bubble,
Analytics callbacks, compact Overview card and
`feature/nutrition/MealPhotoRepository.kt`, `MealPhotoViewModel.kt`,
`MealPhotoScreen.kt` plus Nutrition/PhaseApi wiring. The source/date/account
context remains shared. Request and multi-item save guards reject account changes.

Shared contract, changelog, generated OpenAPI, Swagger lookup example, mock and
`backend/test/fixtures/ai-insights-meals.json` are updated together.

## Verification

* Backend lint, typecheck, build and unit tests PASS: **380 tests, 30 suites**.
  OpenAPI generation/check PASS.
* Phase 9 PostgreSQL/HTTP integration PASS: **37 cases**. Includes signed insight
  tampering, current manual data outside the selected period, changed-manual
  preview invalidation, explicit temporary photo requests, no image/draft/message
  persistence, replay without redispatch, private reference lookup and zero
  automatic journal writes. Legacy and early additive request-digest replay also
  pass without a second provider dispatch or rewriting production receipts. The final isolated schema
  `phase9_test_b6c38bbdc2ed4dfd9c00d9eb1166a773` is retained.
* Android assembleDebug/testDebugUnitTest/lintDebug PASS: **180 tests**, zero
  failures/errors; lint **zero errors, 29 existing warnings**. New tests cover
  signed insight propagation, no automatic dispatch, daily period selection,
  decimal portion calculations, confirmation-only writes, queued partial saves,
  account changes, encoder metadata removal, default-off out-of-period body choice
  and dropping a delayed preview after the user changes the insight selection.
* Two real OpenAI insight calls PASS using a separate synthetic account through
  the normal running Backend and normal project budget: metric explanation and
  weekly briefing. Synthetic account fixture writes are isolated by ownership;
  existing user records were not changed. Initial invalid fixture password was
  fixed before any provider call. One earlier dispatched answer was rejected by
  a date-token filter defect; its reservation was retained. Regression tests now
  preserve ISO-to-Vietnamese date formatting and negative deltas.
* Final APK is installed on the connected Samsung SM-G990E. Phone smoke PASS for
  briefing/explanation entries, actual consent gating, camera/picker entry and
  the alternate document picker. No personal health-context consent was granted
  by the agent for these phone checks.
* One real image-recognition turn PASS on Android using a public food sample,
  returning editable Vietnamese food names and estimated grams. USDA live lookup
  PASS, including changing the lookup term to raw avocado and receiving distinct
  source choices with kcal/100 g. No food save action was pressed on the phone.

The live text receipt is in ignored `tmp/ccr016-insights-live.json`; phone
screenshots and diagnostic data are ignored local artifacts. The photo sample
was downloaded from a public Unsplash image endpoint for this local smoke only;
it is not bundled or represented as a personal meal. No personal image was sent.
The system Photo Picker crashed with a duplicate-key error in its own package
on the phone; the OpenDocument route was exercised successfully. Android's JPEG
encoder also inserted an ICC APP2 header despite drawing a fresh bitmap. A native
public-image probe reproduced this, and the production normalization now strips
that header while Backend metadata rejection remains strict.

The four CCR-016 provider dispatches comprise the retained rejected text attempt,
two successful synthetic text calls and one successful public-image call. They
reserve USD 1 total at the existing conservative rate. Including earlier project
activity, the local UTC-day reservation was USD 1.50, under the USD 2 cap; this
is not a provider invoice or a change to the USD 10 monthly cap. The rejected
pre-dispatch image did not call the provider. No reservation was purged/refunded
to permit tests, and no automatic paid retry was introduced.

## Operational limits

The USDA DEMO_KEY is currently the fallback and has upstream request limits.
Configure a project-owned `NUTRITION_FDC_API_KEY` for regular use without putting
the key in Android or Git. Source choices require human review: search results
can include sauces/prepared products rather than the pictured ingredient. English
lookup terms are editable; lack of Vietnamese recipe coverage is visible through
manual fallback. Calories/portions remain estimates, not measurements.

Large-font/landscape acceptance, camera capture quality, all supported Android
versions, the planned independent 60-image/20-Vietnamese-dish benchmark and
extended offline/process-death device coverage are **NOT VERIFIED**. Unit and
integration tests cover the defined account/queue/replay contracts; a single
public-image success is not an image-accuracy benchmark. Hosting, production,
scheduled briefings, macro nutrients and medical document processing are outside
this delivery. The local API continues to use USB forwarding on port 3001.

## Briefing output rejection follow-up — 2026-12-08

The phone reported `AI_OUTPUT_REJECTED` for the default weekly briefing. The
original rejected output was not retained, so its exact triggering fragment
cannot be established retrospectively. Synthetic reproduction found false
rejections for equivalent grouped decimals (`1.250,5` / `1,250.5`) and UTC
timestamps displayed in the selected timezone. The numeric validator now accepts
these equivalent representations, including day rollover and typographic minus
signs. Malformed groups, invented quantities, changed signs and unsupported
rounding remain rejected. This is a private validation correction; no API field,
consent scope, date range, model, budget, dependency or persistence schema changed.

Insight instructions also require copying existing numeric facts without new
targets, reference thresholds, unit conversions, percentages or quantitative
habit advice. General chat and photo instructions retain their existing scope.

Validation after the correction: Backend lint, typecheck and build PASS; all
395 unit tests across 30 suites PASS; all 37 Phase 9 PostgreSQL integration tests
PASS using retained isolated schema
`phase9_test_c59d082c517d4ff18a3ac2f251e51345`. No Android code changed in this
follow-up; its build/lint/unit suite was not rerun.

The user explicitly authorized one additional real weekly-briefing dispatch.
An expired preview first returned `AI_CONTEXT_CHANGED` before dispatch; refreshing
the same preview scope did not call AI. The one subsequent provider dispatch
completed successfully with both text and numeric checks passing. On the phone,
the assistant bubble and answer body appeared, the prompt cleared, and neither
output-rejection nor preview-expiry errors remained. No raw prompt, facts or
answer were recorded in diagnostic logs; no user journal entry was changed.
The successful call used the final USD 0.25 daily reservation slot, without any
budget increase, deleted receipt, refund or automatic paid retry.

## Compact assistant workspace — 2026-12-09

Compact and fullscreen chat now share one workspace with a pinned composer and
one task/date summary. Mode selection, source/section configuration, privacy,
history options and policy refresh live in a separate options sheet. The data
sheet retains the selected scope, explicit consent, the optional current manual
body checkbox, preview refresh and expandable numeric/source evidence. Opening
either sheet does not grant consent, generate a preview or call AI automatically.
Long user messages can be expanded; repeated role labels and the separate answer
snackbar were removed. Prepared questions use concise Vietnamese wording instead
of exposing internal comparison instructions and metric identifiers in the draft.
No Backend, API, consent rule, history default or dependency changed in this UI
follow-up.

Final Android `assembleDebug`, `testDebugUnitTest` and `lintDebug` PASS: 180 tests,
zero failures/errors; lint has zero errors and the existing 29 warnings. The final
APK was installed on the connected Samsung SM-G990E. Compact/fullscreen chat,
options/data sheets, consented preview, expandable evidence and the unchecked
current-body opt-in were verified on that phone. The sheets size to their content
and the duplicate preparation card was removed after visual inspection. Device
checks performed zero AI sends, consent changes or journal writes. General
large-font/landscape and additional device coverage remain NOT VERIFIED.
