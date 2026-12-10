# [CONTRACT] CCR-016 — AI explanations briefings and meal photos

Status: APPROVED for Backend and Android implementation, 2026-12-08.
Approval: user requests complete sequential implementation of all three selected
features, including Android, and explicitly exercises project ownership. This
approves the scoped roadmap implementation; individual app-user consent remains
required. Existing USD 2/day and USD 10/month limits remain in force.

```text
UC/Feature: AI metric explanations, daily/weekly briefings, meal photo drafts
Type: NON-BREAKING optional fields and authenticated endpoints
Current contract: Three text modes; scoped health preview; manual food journal
Proposed contract: Optional insight selection on health preview/turns, server
  comparison facts and current manual body facts; private meal recognition and
  food-reference search. No source mutations by the model.
Backend impact: Reuse consent, authorization, quota, durable AI turn reservation
  and idempotency; validate image and model output; FoodData Central lookup.
Android impact: Contextual bubble entry, compact briefing, camera/photo picker,
  explicit image consent, editable review, confirmed idempotent food writes.
Migration: None. Images and meal drafts are request-memory only. Existing food
  creates retain their metadata and USER_INPUT origin after human confirmation.
Backward compatibility: Existing requests omit new optional fields and retain
  old behavior. No released enum, existing unit or date semantics changes.
Tests required: Source/numeric/selection consistency, consent/account fences,
  comparison coverage, malformed/oversized/metadata-bearing JPEG rejection,
  photo output validation, no image persistence, quota/replay, confirmed saves.
Backend approval: CONFIRMED by explicit project-owner implementation instruction
Android approval: CONFIRMED by explicit project-owner implementation instruction
```

Design decision: extend the existing modular monolith/provider interface; no new
dependency, schema or direct provider calls on Android. A normalized JPEG up to
64 KiB and 512 px per side fits within the existing 100 KiB API parser envelope.
Reject metadata-bearing images server-side. Transmit inline with detail=low,
store=false, no files/threads/tools/provider memory. Keep the existing conservative
USD 0.25 real-turn reservation, text/output caps and project spend gates; measure
live image cost before claiming capacity. Request body cap does not increase.

Image purpose policy `meal-photo-v1` is a separate per-request explicit acceptance,
returned in AI options. It discloses OpenAI image processing and provider retention,
and optional food-name searches sent to USDA. Images are never saved to Backend,
chat history or logs; the image request only contributes to keyed request digests.
No health-context consent is implied. Photo turns are GENERAL, temporary and
without history, health preview or context. Replays retain existing temporary
result limitations and cannot dispatch twice with the same idempotency key.

FoodData Central public CC0 API is the approved initial reference, with a bounded
server request, server-side optional API key and DEMO_KEY fallback/rate limits.
No registration/payment is performed. Users explicitly select a reference and
confirm grams; kcal is computed from reference kcal/100 g. Missing references
allow manual kcal with a visible manual label, never invented zero. AI-suggested
grams are estimates requiring review. MVP does not claim broad Vietnamese-recipe
coverage. Multiple confirmed dishes use the existing durable Android food-create
queue and stable per-item keys; partial/pending saves remain visible and are not
resent with new keys. Old journal entries are unchanged.

Insight kind is EXPLAIN or BRIEFING, with optional selected section/metric and
`includeCurrentBody` (default false). An explicit checkbox permits the latest
manual body snapshot even when outside the analysis dates; existing health
consent alone does not imply that expansion. The choice is signed into preview
and turn digests, and BODY_METRICS must still be selected and consented.
Selection is validated and signed into preview tokens and request digests.
Backend computes previous-period comparisons only for completed, comparable data;
  rolling windows compare their completed subset with an equal preceding period,
  exposing both date ranges; today-only remains unavailable. Latest USER_INPUT
height/weight/server BMI are separate from period means and consent-scoped.
No Health Connect fallback, no missing-to-zero or last-known-to-current promotion.
Android requires preview and selected existing health consent before sending,
never calls paid AI merely by rendering, and clears results on context/account
changes. Briefings and chat remain memory-only unless the existing explicit chat
history choice is used. This release does not add scheduled AI or notifications.

Reference: [roadmap](../../development/roadmap-ai-insights-meal-photos.md),
[OpenAI image inputs](https://developers.openai.com/api/docs/guides/images-vision),
[USDA API](https://fdc.nal.usda.gov/api-guide/).
Implementation and local core acceptance PASS. Backend 380 unit tests and 37
Phase 9 integration cases, Android 180 tests/assembly/lint and OpenAPI checks pass.
Real text calls on a synthetic account and photo recognition/USDA lookup on the
phone pass. No personal health consent was granted by the agent and no phone
journal save was pressed. Extended benchmarks/device matrix remain NOT VERIFIED;
see [handoff](../../development/ai-insights-meal-photos-handoff.md).

Released no-feature idempotency digests are preserved. Earlier additive-null
receipts remain accepted only for the same normalized request; changed requests
still conflict. Existing turns are not rewritten and replay never redispatches.
