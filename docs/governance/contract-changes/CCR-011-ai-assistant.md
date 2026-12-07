# [CONTRACT] CCR-011 — AI Assistant, consent and private chat

Status: **APPROVED; BACKEND IMPLEMENTED; LIVE CREDIT BLOCKED**, 2026-12-05.
UC/Feature: Phase 9 / UC-15; first release includes text GENERAL/HEALTH_CONTEXT/PERSONAL_SUMMARY.
Type: NON-BREAKING additions; Android contract approval confirmed.
Current contract: AI/consent boundaries and persistence enums only; no AI routes.
Proposed contract: eleven private operations, scoped consent, optional encrypted
history, temporary requests, explicit real provider and bounded billable turns.
Reason: implement UC-15 without silently sharing health data or saving chat.
Backend impact: AI application/repository/provider, authorized context projection,
consent/version/receipts/quotas, request lifecycle and sanitized private HTTP.
Android impact: modes, preview/consent/disclosures, opt-in history, chat/retry states.
Migration: [DB-P9-001](../../database/proposals/DB-P9-001-ai-consent-chat.md).
Backward compatibility: preserve existing routes/enums/rows/providers' mock default;
Reports.includeAiSummary=false and medical upload behavior unchanged.
Tests required: P9-01–15 in [proposal](../../development/phase-9-proposal.md).
Backend approval: **APPROVED**. Android approval: **APPROVED**.
Architecture/security/privacy/provider/budget/local migration approval: **APPROVED**.
Evidence: user confirmed “tôi và android duyệt, triển khai ai thật đi” after the
named CCR-011 / DB-P9-001 / ADR-012 / DR-003 package and OpenAI/budget proposal.

## Operations

Prefix `/api/v1`; existing Bearer/live account/session, object/list/error envelopes.
All successes/errors are no-store, including parser/unmatched AI routes. Redact
entire `/ai` suffix/query, prompt/history/context/provider request/response/key.
Missing/foreign/deleted owner resource → uniform 404 RESOURCE_NOT_FOUND.
Reject unknown body/query fields, repeated query keys, invalid types/UUIDs with
400 VALIDATION_FAILED; retain the existing 100 KiB JSON parser cap.

| Method | Path | Success |
|---|---|---|
| GET | /ai/options | 200; modes/capabilities/limits and current disclosures/policies |
| GET | /ai/consents | 200; all three existing purposes, grant/effective/scope/revision |
| PUT | /ai/consents/{type} | 200; explicit grant/revoke using CAS and UUID key |
| POST | /ai/context/preview | 200; owned selected minimized facts; no provider call |
| POST | /ai/conversations | 201; explicit saved-history choice and UUID key |
| GET | /ai/conversations | 200; owned active history pages |
| GET | /ai/conversations/{id} | 200; metadata/current version/mode |
| GET | /ai/conversations/{id}/messages | 200; owned validated USER/ASSISTANT history pages |
| DELETE | /ai/conversations/{id} | 204; expectedVersion body + UUID key; soft delete |
| POST | /ai/turns | 200; one bounded foreground completion; UUID key required |
| GET | /ai/turns/{id} | 200; status/usage metadata; saved result when authorized |

No SSE/background completion/push/webhooks or client provider calls. Detail/PUT/
DELETE/options/consents/turns accept no query; lists use page=1..1000000 and
pageSize=1..100, defaults 1/20. Conversation order updatedAt/id descending;
message order createdAt/id ascending; each accepted turn reserves one ordered
USER/ASSISTANT pair. Expected-version fields are integers 1..2147483646; absent
consent starts revision=0, existing legacy rows also appear ineffective revision=0.

Response shapes reuse existing object/list envelopes; list meta is
`{page,pageSize,total}`. New metadata DTOs:

- Options: `{modes,capabilities,limits,policies}`. Capabilities include
  realProviderConfigured, provider/model, temporary=true, savedHistory=true,
  medicalDocuments=false, reportSummary=false, streaming=false. Configuration
  does not assert provider availability, initiate a paid probe or expose keys.
  Policies give current version plus user-readable purpose/scope/provider/
  retention/history/delete disclosures; no blanket consent booleans.
- Conversation: `{id,title,mode:null|string,version,dataState,
  saveHistory:true|null,historyPolicyVersion:null|string,
  providerPolicyVersion:null|string,createdAt,updatedAt}`. dataState is
  VALID/LEGACY_INCOMPLETE; legacy mode/saveHistory/policies are null when unknown.
  Temporary conversations do not appear. No owner/key/digest/cipher internals.
- Message: `{id,conversationId,turnId:null|string,role,content,createdAt,
  dataState,isAiGenerated,isMock:null|boolean,provider:null|string,
  model:null|string,contextCategories}`. USER isAiGenerated=false;
  ASSISTANT=true for managed provider answers. Legacy isAiGenerated=null when
  provenance cannot be proved. Content is authorized decrypted managed text or
  explicitly labeled legacy original text, never an encryption envelope or raw
  newly rejected provider output. No providerMessageId/nonce/key ID is exposed.

## Modes, consent and policies

GENERAL never calls a health reader or accepts context/previewToken. It may send
the user's typed text, which can itself contain personal information. UI says
“Không tự đọc dữ liệu sức khỏe trong ứng dụng; nội dung bạn nhập sẽ gửi tới AI”.
It does not claim that arbitrary typed text is anonymous.

HEALTH_CONTEXT and PERSONAL_SUMMARY require current effective AI_HEALTH_CONTEXT.
Grant PUT body: `{status:"GRANTED",expectedRevision,policyVersion,
providerPolicyVersion,allowedSections:[...]}`. Revoke: `{status:"REVOKED",
expectedRevision}`. UUID Idempotency-Key for both. Server-approved sections are
BODY_METRICS/VITAL_SIGNS/ACTIVITY/NUTRITION/MOOD/GOALS/SLEEP; grant nonempty unique
subset, never implicit all. Canonical section order. Changing scope requires a
new GRANTED revision, not a hidden union of permissions. Revocation invalidates
active leases, not just UI state. No granting on GET or account registration.

Keep ConsentType and ConsentStatus as released. GET consent item:
`{type,status:null|GRANTED|REVOKED,revision,policyVersion:null|string,
providerPolicyVersion:null|string,allowedSections,effective,reason,
grantedAt,revokedAt}`. `effective` requires managed grant, exact current purpose/
provider policies and permitted scope. reason is NOT_GRANTED/REVOKED/
POLICY_CHANGED/LEGACY_INCOMPLETE/null; this does not invent a new persisted status.
AI_MEDICAL_DOCUMENT/AI_REPORT_SUMMARY are advertised disabled; grant/use returns
422 AI_FEATURE_UNAVAILABLE. Never reinterpret consent for another purpose.

Every new real request includes current providerPolicyVersion. Changing vendor/
disclosure or context policy invalidates old applicable grants; saved history
policy is separate from health-context consent. Consent revoke prevents future
egress; it does not claim removal of already sent provider data or erase stored
owned history. User can separately delete history under the disclosed policy.

## Context preview and selection

POST preview `{mode,context,providerPolicyVersion}` for the two health modes.
`context` reuses the strict CCR-010 AnalyticsQuery selection shape (dates/IANA/
sections/conditional source/goal IDs), but caps range to 31 days and five goals.
Sources remain explicit; selected sections must be a subset of consent scope.
No client userId/raw context/documentId/provider parameters are accepted.

Check live session and effective consent before any cross-module read. Use
authorized exported module interfaces. Return `{mode,context,asOf,coverage,
facts,previewToken,expiresAt}`; facts are minimized typed summaries/daily values,
units/exact quantities/states and ephemeral sourceRef, not raw records/notes/
contacts. Strip user/connection/goal/revision/record IDs and source app/device
names from the outbound model; mapping remains Backend-side for UI provenance.
Missing stays null, exact/unit rules unchanged; no useful observations gives
422 AI_NO_CONTEXT_DATA. A failed reader gives 422 AI_CONTEXT_UNAVAILABLE;
partial/conflicted quality stays labeled and is not promoted to factual numbers.

Preview token: signed/HMAC protected, owner+mode+normalized selection+consent
revision+fact fingerprint+provider policy, <=5 minutes, not an authorization
grant or provider input. Persist no preview facts. Fingerprint covers selected
fact values/states/units/provenance and excludes only volatile clock-only asOf/
observedTo fields. A turn re-reads under current authority; changed facts/scope/
policy/source or expired preview → 409 AI_CONTEXT_CHANGED and a new preview.
Do not silently substitute another source or send facts different from preview.
Current asOf is reported; this does not claim an immutable historical snapshot.

## Saved history versus temporary requests

POST conversation body `{mode,saveHistory:true,historyPolicyVersion,
providerPolicyVersion}`; generic server title “Cuộc hội thoại AI”, no automatic
symptom-derived title. Mode/history policy are immutable; a different mode needs
a new conversation. Saving is never enabled by default or inferred from consent.
New saved message content uses approved application encryption at rest; key
missing/unavailable returns 503 AI_HISTORY_UNAVAILABLE rather than plaintext.
Existing legacy conversation/message values are not migrated or guessed valid;
expose dataState=LEGACY_INCOMPLETE, allow owned reads/soft deletion, and disallow
new generation/appending/provider history reuse on those legacy conversations.

Temporary turn has saveHistory=false and conversationId=null. Prompt, answer,
raw context and history are never persisted, including logs/audit/receipts.
Only keyed HMAC and non-content state/cost/owner metadata survive the request.
No Backend history does not mean no provider retention; UI must make this clear.

DELETE uses `{expectedVersion}` and a UUID key; mark deleted, increment version,
invalidate current generation and hide child reads immediately. Replays with
same owner/key/body return 204; foreign/missing unknown key gives uniform 404.
No restore/purge/backup erasure claim. Physical retention remains OQ-005.

## Turn request, output and retries

POST body: `{mode,prompt,providerPolicyVersion,saveHistory,conversationId,
expectedConversationVersion,includeHistory,context?,previewToken?,retryOfTurnId?}`.
All first seven fields required. prompt is NFC nonblank text 1..4,000 Unicode
code points, <=16 KiB UTF-8; no control characters except newline/tab.
Temporary: expectedConversationVersion=null, includeHistory=false.
Saved: conversationId owned/mode-matched, expectedConversationVersion required.
Health modes require context+previewToken; GENERAL rejects both.

includeHistory defaults false in UI but explicit in DTO. True selects at most
the latest three completed USER/ASSISTANT pairs, server-side only. GENERAL can
only use GENERAL pairs. Health pairs require exact current selection fingerprint
and consent revision/policy; no stale/revoked/wider-scope generated text may be
silently re-sent. If any candidate is incompatible, return AI_CONTEXT_CHANGED;
user can preview/send with includeHistory=false. No client message arrays or
system/developer-role content, no automatic cross-conversation memory.

Output `{data:{turnId,conversationId,mode,status,version,answer:null|string,
isAiGenerated:true,isMock,provider,model,disclaimer,contextAsOf,contextSummary,
usage:null|{inputTokens,outputTokens},errorCode,createdAt,completedAt}}`.
Provider output is untrusted plain text after validation, never executable HTML,
automatic links/tools or a measurement DTO. isMock must reflect actual execution.
Turn statuses REQUESTED/GENERATING/SUCCEEDED/FAILED/CANCELLED are new AI-local
contract values, not replacements for AIMessageRole/ReportStatus. Unsafe raw
provider text is neither returned nor saved; only safe application error text.

Idempotency uses UUID key + owner/operation + keyed HMAC of immutable normalized
input. Same key/changed input → IDEMPOTENCY_CONFLICT. Replays do not call provider:
saved SUCCEEDED returns stored safe result; temporary SUCCEEDED cannot replay
answer and returns 409 AI_EPHEMERAL_RESULT_UNAVAILABLE with turnId only. Pending
returns 409 AI_REQUEST_IN_PROGRESS + Retry-After:1; failed/cancelled returns
409 AI_TURN_FAILED with turnId/errorCode. GET temporary turn never contains answer.
Client retains UUID/body during uncertain connectivity, not automatic new keys.

There is no hidden transport retry. Explicit user retry creates a new turn/key
with retryOfTurnId, max three linked attempts, only an owned FAILED/CANCELLED
parent; revalidate current policies/session/consent/preview and obtain any needed
new saved-conversation version. Changed questions create an unrelated new turn.
Rate/cost accounting applies to every actual dispatch; receipt replays consume
request-rate allowance but never a new paid dispatch. Temporary lost result needs
explicit user decision to make a new billable request, not automatic recovery.

## Lifecycle, limits and errors

Authorize/reserve/CAS in a short DB transaction; read selected context under
authorized scope, recheck live session/consent/policy/generation immediately
before dispatch. Provider fetch outside transaction, deadline <=30s and access
expiry. Before accepting any answer or storing/releasing it, recheck authority,
consent revision, conversation state/version and nonce. Deleted/revoked/expired/
late result is discarded. Revocation can abort an active fetch best-effort; it
cannot recall a request that already crossed the network boundary.

Persist REQUESTED/GENERATING receipts before I/O. A maintenance pass expires
orphaned requests without regenerating them; never replay paid work after crash.
Budget/cost reservations unknown after dispatch survive expiry/restart. Limits:
6 requests/account/minute and 30/day UTC; one active request/account, two/project;
31 selected days, five goals, 48 KiB full provider input, 256 KiB provider transfer,
8,000-character safe answer. No truncating/guessing selected facts; overflow 422.
Persistent counters and budget from DR-003 apply across processes and restarts.

| HTTP | Code |
|---|---|
| 400 | VALIDATION_FAILED |
| 401/403 | Existing auth/account errors; AI_CONSENT_REQUIRED=403 |
| 404 | RESOURCE_NOT_FOUND |
| 409 | IDEMPOTENCY_CONFLICT, RESOURCE_VERSION_CONFLICT, AI_CONSENT_CHANGED, AI_CONTEXT_CHANGED, AI_REQUEST_IN_PROGRESS, AI_EPHEMERAL_RESULT_UNAVAILABLE, AI_TURN_FAILED |
| 422 | AI_FEATURE_UNAVAILABLE, AI_NO_CONTEXT_DATA, AI_CONTEXT_UNAVAILABLE, AI_CONTEXT_TOO_LARGE, AI_OUTPUT_REJECTED; existing analytics range/source/limit errors |
| 429 | AI_RATE_LIMITED, AI_BUDGET_EXCEEDED, AI_CAPACITY_UNAVAILABLE; Retry-After seconds |
| 503 | AI_PROVIDER_UNAVAILABLE, AI_HISTORY_UNAVAILABLE, DATABASE_UNAVAILABLE |
| 504 | AI_PROVIDER_TIMEOUT |

Persisted turn errors also include AI_AUTHORIZATION_EXPIRED and AI_TURN_CANCELLED;
do not fabricate an HTTP success answer from an error. Error details allow only
safe turnId/errorCode/retryAfterSeconds, never input/provider body/token/key.
No canonical contract/error registry/OpenAPI release until this CCR is approved;
then update all together with fixtures/mocks/acceptance tests.

## Implementation evidence — 2026-12-05

Backend and shared OpenAPI/fixtures implemented; 549 automated tests PASS. Local
additive migration applied, ten migrations, zero drift and 36 old table fingerprints
preserved. See [handoff](../../development/backend-phase-9-handoff.md). Real model
metadata is accessible, but Responses returns credit_balance_exhausted /
insufficient_quota; live output/quality and Android/device/joint acceptance remain
NOT VERIFIED. Every dispatched real call retains its USD 0.25 reservation even
when token usage exists, until all billing categories can be reconciled; current
effective capacity is at most four attempts/day and forty/month. Concurrency is
counted from durable current turn leases under a project transaction lock.
