# ADR-012: Consent-bound AI context and optional private history

## Status

**ACCEPTED**, 2026-12-05. Backend + Android + architecture/security/privacy approval
confirmed by user “tôi và android duyệt, triển khai ai thật đi” for CCR-011 /
DB-P9-001 / DR-003, including the proposed real provider and bounded local budget.
App users must still explicitly grant health-context and saved-history choices.

## Context

UC-15 distinguishes general questions, selected personal data, summary and a
choice not to save chat. Existing provider/module/persistence are foundations;
they do not enforce consent, bound egress/cost or supply history guarantees.
Raw chat and AI-derived health text are sensitive even without record attachments.
Sending historical answers can resend health information after scope revocation.

## Accepted decision

Controller → AI application service → AI repository → Prisma/PostgreSQL.
Context comes only from authorized exported Analytics/domain interfaces. Provider
adapter never queries DB, reads file storage or chooses another module's tables.
Refactor the internal report-specific access-expiry helper only as a private
server-grant abstraction if needed; keep JWT/wire/session contracts unchanged.

Each request has explicit mode, current provider disclosure, immutable owner/key
HMAC, saved-history choice, source selection and applicable current consent.
GENERAL performs zero health reads. Health modes require effective purpose,
policy/provider versions and selected scope before preparation; a preview binds
selection/facts with a short-lived HMAC token, not an authorization bearer.
Re-read facts and check token before sending; changed facts require user review.

Project context excludes contacts/profile notes/food names/raw HC samples/device
and account identifiers. Use allowlisted aggregate facts with units/exactness/
missing quality and sourceRef; bound 31 days/five goals/48 KiB. Prompt and prior
text remain untrusted; the user may voluntarily type sensitive data even in
GENERAL. Do not claim universal PII removal or anonymity.

History storage consent is independent. Default temporary retains no prompt,
answer or raw context in DB/logs/receipts; retain keyed request digest and
non-content cost/state metadata only. It cannot guarantee repeat delivery of a
lost response. Saved conversations opt in explicitly; encrypt managed messages
using Node crypto AES-256-GCM, random 96-bit nonce, stable key ID and binding AAD.
Keys stay outside DB/Git/Android; lost key may make saved content unreadable.
Legacy plaintext stays untouched/read-only, never silently treated as compliant
new consent/history or automatically submitted to AI.

No automatic chat memory. includeHistory explicitly requests bounded last three
completed pairs from the same mode. Health history must match current selected
scope/facts and consent revision/policy; otherwise reject, do not silently trim
context in ways the UI cannot explain. GENERAL never includes health-mode text.

Provider I/O runs outside transactions with fixed approved endpoint/model and
app-owned instructions. Set store=false, no cloud conversation/files, no tools,
retrieval, uploads, URL fetch or automatic POST retries. Context is only in
memory. Input instructions/history/facts are separated, never trusted as system
authority. Receipt nonce/conversation version/session/access deadline/consent
revision must pass before read, immediately before egress, and before publication.
Consent/delete/logout invalidates generation; abort I/O best-effort and discard
late output. A network send cannot be made atomic with a DB revoke or recalled
after dispatch; define the latest committed pre-dispatch authorization check as
the send decision and test each side of that boundary.

Persisted REQUESTED/GENERATING receipts are expired by maintenance; restart never
regenerates paid work. Backend quotas, concurrency and conservative micro-USD
reservations are durable across processes. Keep unknown dispatched cost reserved;
reconcile only complete verified usage. Never equate a timeout with no charge.

## Output and safety boundary

Only validated provider completion text becomes visible; no partial streaming.
Validate response schema/completion/refusal/length/control characters; reject
unsafe or malformed output using sanitized app errors. Store only validated safe
answers if history was chosen. Android renders plain text, no HTML/WebView/auto
link fetching or tool execution. Fixed application policy refuses diagnosis as
certainty, prescriptions/dose changes and requests for autonomous source edits.
Show AI/model/disclaimer and distinguish actual app facts from AI commentary.

Filters/prompts are risk reduction, not a proof of clinical accuracy or universal
jailbreak resistance. Authorization, scope, endpoint allowlists, storage and
write permissions must remain enforced in code independent of model behavior.
LLM has no tool capabilities to create alerts/workouts/goals/records/reminders.
Own inference from [OWASP prompt-injection guidance](https://genai.owasp.org/llmrisk/llm01-prompt-injection/):
limiting model privileges and testing adversarial inputs is required in addition
to prompting. No claim of complete prevention, clinical validation or compliance.

## Alternatives considered

| Alternative | Decision |
|---|---|
| Android calls provider | Reject: secret exposure and bypass of server ownership/consent |
| Mock only | User selected real AI; keep mock for deterministic tests, with honest labels |
| Persist all requests for easier retry | Reject: violates explicit no-history choice |
| Stateless-only chat without any history support | Incomplete UC-15 normal/history branch; offer opt-in saved conversations |
| Always forward chat history | Reject: old scope/health-derived text could cross current consent boundary |
| Provider threads/files/tools or broad RAG | Defer: extra retention/attack surface and processor behavior |
| Store new chat plaintext | Prefer local application encryption, document key recovery/rotation limits |
| Automatically retry timeouts or use another vendor | Reject: unknown paid work/data processor and unreviewed egress |
| Keep transaction/locks across LLM request | Reject: long I/O harms account operations and prevents timely revoke |

## Consequences and acceptance

Costs: consent/preview/UI steps, HMAC/encryption key handling, durable receipt and
budget accounting, temporary lost-response limitation, safety/live eval work.
Local app deletion is soft deletion; OQ-005 physical retention/backup policy stays
open. Application encryption does not protect against a compromised running
server, prove full disk/backup encryption or imply regulatory certification.

Benefits: independent explicit scope/storage choices, minimized egress, no hidden
provider memory/paid retries, no model-issued source mutations and inspectable
failure states. Real provider quality/availability/billing/retention and phone
acceptance must be measured, not inferred from mock PASS.

Required evidence: P9-01–15, source fixtures, legacy preservation, record-reader
spies on GENERAL, captured outbound payload allowlists, revoke/expiry/delete at
each barrier, budget/cipher/key corruption/rollback/restart, adversarial output
and Vietnamese synthetic live eval. Production and joint acceptance remain
unverified; preserve the existing critical dependency audit gate.

## Implementation evidence

Implemented with no authentication wire changes: AI reuses the private
expiry-preserving Auth reportGrant/runReportAuthorized capability. Provider I/O
is outside transactions. Concurrent capacity derives from durable turn leases
under the project lock; quotas commit separately so rejected replays also count.
Full dispatched spend reservations remain held pending verified reconciliation.
549 tests PASS; live output remains blocked by exhausted OpenAI credit, and
Android/device/joint acceptance is NOT VERIFIED. See the
[handoff](../../development/backend-phase-9-handoff.md).
