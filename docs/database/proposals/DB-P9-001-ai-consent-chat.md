# DB-P9-001 — AI consent, chat and bounded turn metadata

Status: **APPROVED — IMPLEMENTED AND APPLIED LOCALLY**, 2026-12-05.
Owner: Backend; Backend/Android/architecture/security/privacy review APPROVED.
Related: [CCR-011](../../governance/contract-changes/CCR-011-ai-assistant.md),
[ADR-012](../../architecture/decisions/ADR-012-ai-consent-context-privacy.md),
[DR-003](../../governance/dependency-reviews/DR-003-real-ai-provider.md).
Additive migration creation/rehearsal/local application after tests are approved. User confirmed “tôi và android duyệt, triển khai ai thật đi” for the named
package; additive migration creation/rehearsal/local application are approved.
No reset, purge, backfill or production deployment is authorized.

## Existing state

Read-only preflight localhost/healthtrack/public: nine applied migrations; zero
AIConversation, AIMessage and UserConsent rows. Schema still supports legacy rows:
conversation has owner/title/createdAt/updatedAt/deletedAt; message has role,
plaintext content/contextCategories/providerMessageId/createdAt and parent;
consent is unique(userId,type), policy version, GRANTED/REVOKED and timestamps.
Preserve every original column, value, role/enum and microsecond timestamp.

## Proposed additions

| Existing model | Additive managed metadata |
|---|---|
| AIConversation | contractVersion nullable; version default 1; mode nullable; historyPolicyVersion/historyGrantedAt/providerPolicyVersion nullable; owner-scoped UUID creationKey + keyed creationDigest, deletionKey/deletionDigest for soft-delete replay; unique(id,userId) |
| AIMessage | userId/turnId nullable; contentFormat/contentKeyId nullable; managed format AES_256_GCM_V1; unique(turnId,role) and same-owner parent/turn FKs for managed rows |
| UserConsent | contractVersion nullable; revision default 0; providerPolicyVersion nullable; allowedSections JSON nullable; policy remains existing version string |

New saved-message content uses an AES-GCM envelope in the existing content Text
column; format/key ID distinguish it from untouched legacy plaintext. Ciphertext
contains no key. AAD binds owner/conversation/message/role/contract version; fresh
nonce per message. No migration-time encryption/backfill of existing data. New
conversation titles are generic; no plaintext prompt-derived title or summary.

Three new tables (Prisma schema and migration verified):

### AiTurn

- UUID id/userId; nullable conversationId and retryOfTurnId; contractVersion=1,
  version, operation-scoped UUID requestKey and request HMAC/digestKeyId and a separate keyed promptDigest for bounded explicit retry.
- mode/saveHistory/includeHistory, normalized context selection metadata only
  (no values), preview fact HMAC, policy versions, captured consentId/revision.
- status REQUESTED/GENERATING/SUCCEEDED/FAILED/CANCELLED as constrained AI-local
  string; generation nonce, createdAt/startedAt/completedAt, access deadline,
  initiating familyId, expiresAt, dispatchedAt, safe error code.
- provider/model/rate version, nullable usage, reservation/settled micro-USD,
  usage certainty and budget-window references. No API/access/refresh key/token.
- Prompt/answer have no columns here. Saved text lives only in encrypted owned
  AIMessage rows after history opt-in. Temporary text/context never enters DB.
  A digest is keyed HMAC, not a public guessable SHA of a health question.
- One turn is one outbound completion attempt. Explicit retry creates a new
  owner-linked turn, <=3 attempts and one unique retry child per parent, no paid automatic rerun after restart.

### AiConsentEvent

- UUID id/userId, existing ConsentType, consentId/revision, action GRANTED/REVOKED,
  policy/provider versions, allowed-section metadata, timestamp, UUID key/HMAC.
- Unique(owner,type,key), unique(consentId,revision); immutable receipt supports
  replay/CAS and history of explicit choices. No prompt/content/health values.
- Current grant row plus event write atomic; absent row CAS revision 0.
  Legacy GRANTED with contractVersion null is ineffective under the new policy;
  no silent upgrade or fabricated event. No enum value removal/renaming.

### AiUsageWindow

- Deterministic primary key for scope PROJECT/USER, subject identifier, kind
  REQUESTS_MINUTE/REQUESTS_DAY/SPEND_DAY/SPEND_MONTH and UTC boundary.
- Nullable owner FK when scope USER; stable project sentinel for PROJECT.
  Counters, reserved/settled micro-USD, version/updatedAt; quantities nonnegative.
  Concurrent leases are indexed durable AiTurn states, counted under the same
  project transaction lock; no redundant CONCURRENT counter can drift.
- Reserve locks are short and ordered consistently; provider I/O is outside
  transactions. Request replay consumes request quota only, not new spend.
- Usage uncertainty after dispatch keeps full spend reservation; concurrency
  lease may expire without refunding unknown spend. Old windows are retained;
  no automated purge is included before retention approval.

## Constraints, indexes and lifecycle

Managed CHECKs are conditional on contractVersion/contentFormat, so original
legacy rows remain valid. Key/digest pairs require explicit non-null together,
valid UUID/HMAC metadata and positive versions. Consent allowed sections must be
supported nonempty array scope when GRANTED; application validation enforces uniqueness; REVOKED cannot authorize use.
Mode/selection/history/policy combinations follow CCR-011; no consent inferred
from a nullable field or an old policy version.

Owner-scoped request uniqueness; same-owner conversation/turn/retry FKs; deleted
parents do not permit reads/generation. At most one USER and one validated
ASSISTANT message per managed saved turn. No message for temporary turns; enforce
with repository atomic transitions plus integration/constraint tests where a
row-level CHECK cannot express the parent relation. Existing cascades remain
untouched for legacy relations; new references use RESTRICT where appropriate.

Indexes: conversation(owner,updatedAt,id); message(parent,createdAt,id); turn
(owner,key), (status,expiresAt), (conversation,status), (owner,createdAt); consent
event(owner,type,time), usage window(scope,subject,kind,start). No index on raw
prompt/answer or provider output, no full-text/vector search.

Request quota commits in a separate short authorized transaction, so failed
replays also count. Accepting a turn: budget reserve, conversation CAS and receipt
in one subsequent authorized transaction.
Finalization: current generation + owner/live auth/consent/conversation checks,
safe result encryption/write, receipt and verified usage update atomic. Failed
finalization rolls back every message/status change; it must not make success
visible. Orphan expiry fails closed without reconstructing missing temporary
input or repeating a paid call. Cleanup/abort cannot refund dispatched unknown
cost. Request/consent receipts remain immutable except allowed status metadata.

DELETE conversation sets deletedAt/version, fences active generation, makes child
reads unavailable. Ciphertext/receipts/backup data may remain; UI must not promise
physical erasure. Local retention is a proposal, OQ-005 production remains open;
no chat/report/medical/audit physical purge authorized by this migration.

## Rehearsal and local application gate

1. Obtain explicit approval of CCR-011/DB-P9-001/ADR-012/DR-003 first.
2. Recheck local target, all 36 old tables/counts/fingerprints and nine migration
   checksums. Capture no raw values in reports; retain existing migration files.
3. Generate only additive SQL, rehearse with populated legacy conversations,
   arbitrary plaintext/context categories, both roles, all consent types/statuses,
   null/non-null dates and microseconds. Compare every original column.
4. Verify owner/FK/null/JSON checks, unique keys, concurrent CAS, rollback of
   consent/accept/result, temporary no-content invariant, nonce/AAD/wrong-key,
   no plaintext fallback, deletion/revoke/restart and persistent budget limits.
5. Run full Backend regression, Prisma format/validate, OpenAPI/fixtures and real
   provider tests on synthetic data under a separately approved paid-call cap.
6. Apply local only after synthetic PASS and explicit migration authority;
   compare fingerprints/status/drift. No reset/drop/purge/production deploy.

Implementation, migration generation/rehearsal/application and key handling:
**NOT VERIFIED**. Proposed additive design is not an executed migration.

## Verification result

Migration `20261205060000_ai_assistant` applied locally after passing rehearsal:
10 migrations, 39 tables, zero drift; counts/fingerprints of all 36 old tables
unchanged. Legacy migration and managed CHECK/FK/unique/rollback/encryption/
privacy tests PASS. See [handoff](../../development/backend-phase-9-handoff.md).
Real-call reservations remain held in full pending verified billing reconciliation;
no automatic settlement refund or data purge is implemented.
