# AI recovery — 2026-12-08

Project Owner explicitly requests a USD 2/day project AI limit and a usable
assistant tonight. This supersedes the previous USD 1/day maximum in DR-003 for
this backend; USD 10/month, UTC windows, quotas and per-turn reservation remain.
Record the decision before implementation. No reservation deletion or reset is
authorized. Failed dispatched turns retain their conservative reservation.

The same request authorizes narrowly fixing the observed AI client defects so
the existing contract works on the connected phone: parse existing API errors,
reload actual conversation versions, and recover failed turn state without
automatic paid retries. Android was previously assigned to the collaborator;
this is a specific user-directed repair for the diagnosed AI failures, not a
general reassignment. No API/DTO/schema/auth/consent change is proposed.

Evidence: model GET succeeds with the latest key. Earlier upstream generation
returned 429 credit_balance_exhausted. Four failed dispatched turns reserve
USD 1 total. Android drops API error codes and retains a stale conversation
version after failure. A successful saved turn increments the server version
twice, so the client must read it rather than guess by adding one.

Verification plan: backend checks and existing AI transaction regression; bounded
synthetic real generation through the normal budgeted application service; client
failure/version regression, debug build/lint and installation on the connected
phone. Never print real keys, user prompts or medical facts. Paid acceptance uses
synthetic GENERAL questions only, no health context, at most two calls (USD 0.50
maximum conservative reservation) unless separately approved.

## Implemented and verified

- Environment validation accepts daily budgets up to USD 2 and rejects 2.01,
  negative/NaN budgets and monthly budgets over USD 10. The local ignored env
  now sets USD 2/day; default omitted daily budget remains conservative USD 1.
- Android uses existing API error envelopes instead of throwing generic HTTP
  failures. Failed turns clear retry state only for known definitive outcomes;
  no automatic new paid request is sent. An uncertain network outcome preserves
  the exact key/body. A pending turn is polled using its existing ID.
- Conversation version is loaded from the server before each new saved turn and
  after completion. Mode changes start a separate conversation. No version is
  guessed from the turn status.
- Backend lint/typecheck/build and 360 Jest tests PASS. Existing 33 Phase 9
  PostgreSQL integration tests PASS; OpenAPI unchanged.
- Android debug APK built, 4 new AI ViewModel tests PASS, lint PASS. Full Android
  suite run before the new test compilation: 118/119 PASS; pre-existing
  FeatureAvailabilityTest still expects integrated features to be unavailable.
  It was not disabled, changed or counted as a pass.
- Two bounded real GENERAL calls through normal HTTP auth/budget checks PASS:
  temporary and encrypted saved history. Both return SUCCEEDED/provider=openai,
  219 input/68 output tokens. Only lengths/token counts are recorded in ignored
  evidence; no real patient data was sent. Saved version is 3 from initial 1,
  confirming why adding only 1 on Android was incorrect.
- Backend restarted with network access and latest key, healthy on port 3001.
  APK installed with `adb install -r` and launched on connected SM-G990E;
  USB reverse tcp:3001 remains required. User confirmed “đã có câu trả lời” after
  sending a general question in the installed app on 2026-12-08: basic real AI
  phone acceptance PASS. Saved-history continuation and health-context consent
  flows on the phone still need separate acceptance; do not infer them from this.

Evidence: ignored `tmp/phase11/tonight-live.json` and Gradle/Jest reports.
Current conservative daily reservation after those calls is USD 1.50, including
the USD 1 retained for prior failures. This is an application cap, not a claim
of provider billing. No ledger entries or user data were deleted.
