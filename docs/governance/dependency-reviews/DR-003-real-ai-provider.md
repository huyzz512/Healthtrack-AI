# DR-003 — Real AI provider, configuration and cost controls

Status: **APPROVED — IMPLEMENTED; LIVE BLOCKED BY CREDIT**, 2026-12-05.
Backend approval: APPROVED. Android/architecture/security/privacy: APPROVED.
Related: [Phase 9](../../development/phase-9-proposal.md),
[CCR-011](../contract-changes/CCR-011-ai-assistant.md),
[ADR-012](../../architecture/decisions/ADR-012-ai-consent-context-privacy.md).
User confirmed “tôi và android duyệt, triển khai ai thật đi” for the named package:
OpenAI GPT-6.1 Terra, USD 10/month and USD 1/day app budget, <=USD 0.50 synthetic
live acceptance, local configuration and migration after tests are approved.
This does not grant health-context consent on behalf of individual app users.

## Proposed selection and alternatives

Propose `AI_PROVIDER=openai`, exact configured model ID `gpt-6.1-terra`, text-only
foreground Responses API. Current official model page describes text output,
structured outputs and Standard input/output prices of USD 1/5 per million tokens.
Use that conservative Standard quote, not Batch/Flex prices. No dated immutable
snapshot is established here; pin the documented ID and re-evaluate behavior
after provider changes. Model metadata access is verified; Responses is blocked by exhausted credit.
Production account/region/limits remain unverified.
[Official model documentation](https://developers.openai.com/api/docs/models/gpt-6.1-terra).

Alternative: Gemini Paid `gemini-3.5-flash-lite`, USD 0.30 input / 2.50 output
per million tokens under Standard. Google's price page distinguishes Free data
use for product improvement from Paid; this proposal excludes Free for health
data. This is a cost alternative, not a measured medical-quality comparison.
[Official pricing](https://aistudio.google.com/docs/pricing#gemini-3.5-flash-lite),
[model](https://aistudio.google.com/docs/models/gemini-3.5-flash-lite).

No automatic vendor failover. A different provider/model/region/purpose requires
review, disclosure/policy version update and applicable renewed consent.
Model names and prices verified 2026-12-05; recheck before activation/payment.

## Dependencies and transport

Use existing Node 24 built-in fetch/AbortController/crypto and current lockfile;
**no new npm/Android dependency is proposed**. Alternatives: official SDK would
reduce response mapping work but adds a versioned dependency; a gateway adds
another processor. Neither is approved by this package. Test REST request/
response parsing, size/deadline/retry behavior instead of assuming SDK guarantees.

Allow only HTTPS `https://api.openai.com/v1/responses`; client cannot set baseURL,
model, prompt instructions, tools, remote URLs/files, sampling or spend limits.
No provider I/O in DB transactions. Explicit store=false, background=false,
stream=false, tools omitted, no previous_response_id/provider conversation.
For Terra use reasoning.effort=low initially, max_output_tokens=2048; output
cap includes billable reasoning. Confirm supported payload against official API
reference during implementation before any live request; no stale SDK examples.

Internal port must accept app-controlled mode/messages/context labels, signal/
deadline and return text/model/provider/usage/refusal/completion status. Keep mock
available explicitly for offline tests; never silently replace failed real AI.
Bound request JSON 48 KiB, response transfer 256 KiB, visible answer 8,000 Unicode
characters, 30 second deadline clipped by initiating access-token expiry.
No automatic POST retries: timeout/lost ACK may already have incurred a charge.

## Data handling and activation gate

OpenAI documents API data is not used for training by default unless opted in;
default abuse-monitoring retention can be up to 30 days. Responses application
storage and model prompt caching have separate rules. Set store=false and avoid
cloud conversations/files, but do not call this zero retention, no caching or
instant provider erasure. ZDR/region options require account-specific review.
[Official data controls](https://developers.openai.com/api/docs/guides/your-data).

Before activation, record actual account/project, billing owner, data processor,
endpoint/region, applicable retention and opt-in settings in an ignored local
checklist; put only non-secret conclusions in handoff. Disclosure must state
that typed prompts and selected health aggregates go to this provider, and that
not saving Backend history does not change provider retention. If the owner
does not accept these conditions, keep real egress disabled and revisit vendor/
account controls. No health payload is sent simply to test credentials.

## Approved local configuration

- AI_PROVIDER=mock remains default; openai requires explicit activation and valid
  current provider policy/version. Failure to configure returns AI_PROVIDER_UNAVAILABLE.
- OPENAI_API_KEY: server-only; no hardcoded fallback. Model fixed as above, not
  supplied by Android. Template AI_REAL_ENABLED=false; approved local trial enabled, with output
  acceptance blocked by provider credit and never reported PASS.
- AI_PROVIDER_POLICY_VERSION, AI_CONTEXT_POLICY_VERSION, AI_HISTORY_POLICY_VERSION:
  server-controlled versions displayed by options and bound to requests/consents.
- AI_IDEMPOTENCY_SECRET: independent random >=32 bytes for HMAC of sensitive
  requests. Do not reuse JWT/refresh/storage credentials or publish plain prompt hashes.
- AI_HISTORY_KEY_ID + AI_HISTORY_KEY_BASE64: independent AES-256-GCM key (32 bytes)
  for new saved message content; fixed key ID validated, never in DB/log/Git.
  No live key rotation/destructive re-encryption in this package. Missing key
  fails saved-history writes closed; temporary mode still requires HMAC secret.
- AI_PROJECT_MONTH_BUDGET_USD=10; AI_PROJECT_DAY_BUDGET_USD=1 at initial approval;
  the daily ceiling was explicitly increased to USD 2 on 2026-12-08 in
  [AI recovery](../../development/ai-night-recovery-2026-12-08.md); quotas and concurrency
  per CCR-011. These caps are approved for the local trial; auto top-up is not authorized.

## Cost calculation and enforcement

Illustration, excluding tax/cache/premium/unknown charges and automatic retries:
1,000 calls × (2,000 input × USD 1/M + 800 total billable output × USD 5/M) =
USD 6. Gemini alternative at quoted Paid rates is USD 2.60. These are arithmetic
scenarios, not measured Vietnamese token usage or a promise of request capacity.

Propose USD 10/project/UTC month, USD 1/UTC day; synthetic live acceptance up to
USD 0.50 within those limits, no auto top-up. Key must be dedicated to this app.
Persistent reservation must cover conservative input/format/cache overhead and
maximum billable output, not just visible text or average USD 0.006/call.
Initial conservative reserve: USD 0.25 per dispatched call under the above byte/
output caps; hold it in full if usage or bill categories are missing/uncertain.
This is an app-side accounting bound requiring calibration, not a vendor invoice
guarantee. Retain the higher reserve or block dispatch when cost cannot be bounded.

Before sending: atomically reserve day/month spend and concurrency in Postgres.
Known pre-dispatch failure releases spend reservation; dispatched/timeout/unknown
keeps it, including after restart. Reconcile from verified provider usage/prices
only when all relevant billing categories are known; never refund unknown usage.
Reject next call if reservations+settled spend exceed configured app budget.
Use integer micro-USD, record model/rate version and billed usage; no prompt or
answer in cost logs. Provider billing alerts are supplementary, not the app gate.
If external usage/calibration exceeds reserve, fail activation and revise limits;
do not increase budget silently. Account use outside this app is not capped here.

## Required evidence and exclusions

Deterministic transport tests (headers with synthetic keys, strict JSON, refusal/
incomplete/error/429/5xx/timeout/size, abort and redaction); no real calls in CI.
Synthetic live eval and actual usage reconciliation within proposed spend cap;
Vietnamese task quality/safety/privacy evaluation, not self-reported model claims.
Build/type/lint/full regression, current advisory scans and unchanged lockfile.
Baseline critical cross-spawn remediation remains a separate reviewed task.

This review does not approve payment/account creation, key upload in chat,
production health-data processing, medical-file parsing, AI PDF summaries, new
dependencies, new clinical rules or guarantees of medical accuracy/compliance.

## Implementation and live evidence — 2026-12-05

No new package/SDK/lockfile change. Adapter/transport/privacy tests and full
regression: 549 PASS. Current full audit remains 18 moderate/2 high/1 critical,
with baseline critical cross-spawn; CI audit gate retained.

Model metadata HTTP 200; live Responses HTTP 429 credit_balance_exhausted,
insufficient_quota. Two synthetic attempts, no successful answer or usage to
reconcile; total conservative reservation USD 0.50 retained across isolated
trial schemas. No provider body/prompt/key was logged. No automatic top-up,
retry or key change. Vietnamese quality/refusal and actual cost: NOT VERIFIED.

All dispatched USD 0.25 reservations stay held, even with returned token usage,
until billing reconciliation is verified: at most four real attempts/day and
forty/month under approved caps, potentially fewer after failure. Account invoice
for external key usage is not capped by this application. See
[handoff](../../development/backend-phase-9-handoff.md) for exact remaining gates.
