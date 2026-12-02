# [CONTRACT] CCR-007 — Optional registration OTP and later contact verification

Status: **APPROVED — Backend and Android approval confirmed — 2026-12-02**.

The user requested registration without OTP and explicitly selected voluntary
verification later from Account. In response to the explicit request for both
Backend and Android approval of CCR-007, the user confirmed “đã duyệt” on
2026-12-02. This authorizes the contract/security decisions and implementation
on both platforms below. Runtime verification is recorded separately.

```text
UC/Feature: UC-02 registration, UC-01 login eligibility, Account contact verification
Type: BREAKING (registration response and contact-verification/security behavior)
Current contract: Registration returns Challenge; pending accounts cannot log in;
                  OTP activates the account before the user proceeds to login.
Proposed contract: Configurable required/optional registration verification;
                   optional registration allows login with unverified contact;
                   authenticated voluntary contact verification from Account.
Reason: User wants to use the application before choosing to verify contact.
Backend impact: Registration policy, Accounts interface, authenticated verification,
                recovery eligibility, DTOs, OpenAPI, fixtures and regression tests.
Android impact: Registration response/navigation, Account verification UI/state,
                repository mappings, mocks and tests.
Migration: None; existing status, verification timestamps and OTP rows suffice.
Backward compatibility: Existing Android registration decoder cannot read the new
                        response; coordinate client/server release before enabling.
Tests required: Both policy modes, ownership, OTP limits/races, recovery, rollback,
                HTTP/OpenAPI fixtures, Android decoding/navigation and device flow.
Backend approval: APPROVED — confirmed by user on 2026-12-02.
Android approval: APPROVED — confirmed by user on 2026-12-02.
```

## Source conflict and scope

[CCR-002](CCR-002-auth-session.md), the
[integration contract](../../api/integration-contract.md), and the UC-02 source
trace in [Backend Phase 1](../../development/backend-phase-1.md) require OTP
before activation. This approved CCR explicitly authorizes the requested UC-02
exception; existing source documents are not reinterpreted as having already
permitted it before this approval.

The confirmed scope is voluntary verification of the original registration
email or phone. There is no deadline or automatic lock after a period of use.
Contact replacement/linking, identity-document verification, MFA, new OTP
vendors and unrelated business flows are outside this proposal.

## Registration and account states

- Add server configuration `REGISTRATION_VERIFICATION_MODE=required|optional`.
  Omission defaults to `required`; other values fail startup validation. Set
  `optional` in the intended environment only after coordinated approval and
  client deployment. No per-request override is accepted.
- `required`: create `PENDING_VERIFICATION`, issue/deliver registration OTP and
  retain the existing verify/resend behavior and limits.
- `optional`: create `ACTIVE` with both verification timestamps null, hash the
  password normally, and create/deliver no OTP. Registration must succeed even
  when OTP delivery is unavailable. Do not call the existing `activate` method,
  because it also marks contact as verified.
- Registration does not issue a session. Android returns to Sign In with the
  registered identity and a success message. The user can immediately log in
  using their password without an OTP step. Clear password/confirmation state.
- `ACTIVE` means eligible to use the application; `emailVerifiedAt` and
  `phoneVerifiedAt` independently record proven contact ownership. Do not
  populate these dates merely because OTP was skipped.
- Existing pending accounts retain their pending state and original verification
  flow. Duplicate registration cannot overwrite or activate them. No bulk data
  update or automatic promotion is authorized.
- Switching back to `required` affects new registrations only. Existing active
  unverified users can still log in, refresh and voluntarily verify. Locked,
  disabled and deleted accounts remain ineligible in either mode.

## Wire contract

All paths below use `/api/v1`; normal envelopes, UTC timestamps, validation and
`Cache-Control: no-store` apply. Existing Registration, Challenge, Me and
Verification fields are as specified by CCR-002 unless stated here.

`POST /auth/register` keeps the request fields and HTTP 201, but returns a new
RegistrationResult in both modes:

```json
{
  "data": {
    "verificationRequired": false,
    "challenge": null
  }
}
```

Both fields are required. In required mode `verificationRequired` is `true`
and `challenge` contains the existing four-field Challenge object. In optional
mode it is `false` and `challenge` is explicitly null. No fabricated challenge,
OTP, verified flag or session is returned. Android must reject inconsistent
combinations instead of treating an unrecognized result as registration success.

| New endpoint | Authorization / body | Success |
|---|---|---|
| POST /auth/contact-verification/request | Bearer; empty JSON object | 200 Challenge for caller's original, unverified contact |
| POST /auth/contact-verification/resend | Bearer; `{ challengeId: UUID }` | 200 Challenge |
| POST /auth/contact-verification/confirm | Bearer; `{ challengeId: UUID, code: six-digit string }` | 200 `{ verified: true }` |

No endpoint accepts an owner ID, email, phone, channel, status or verification
timestamp. The server derives the account/contact from the live session.
`GET /users/me` retains its existing fields; Android refetches it after success.

Public `/auth/verify-otp` and `/auth/resend-otp` remain restricted to pending
registrations. They must reject challenges for active accounts. Password reset
handles remain unusable on every contact-verification route.

## Verification lifecycle and errors

- Reuse purpose `REGISTRATION` for proving the original registration contact,
  including deferred verification. This meaning change is explicitly included
  in the approval; no new database/shared enum is added. The account state and
  authenticated ownership checks distinguish public and authenticated routes.
- Request, resend and confirm require a live session and an active account;
  recheck both under the existing account transaction lock before mutation.
  Cross-account, wrong-purpose or missing challenge IDs return
  `422 AUTH_OTP_INVALID` without revealing their owner or incrementing another
  user's failure count.
- Request creates one challenge if none exists. Repeated requests return the
  existing unconsumed challenge without redelivery, resetting counters or
  changing its ID. The user uses resend to obtain another code.
- Codes retain six digits, five-minute TTL, five failed attempts, 60-second
  resend cooldown and at most three resends. Resend replaces the hash, resets
  failed attempts, restarts TTL and increments the persistent resend count.
- A fresh request may replace an old unconsumed challenge only after 15 minutes
  without a send attempt. Derive the last attempt from `expiresAt - five minutes`,
  as in the existing implementation; invalidate the predecessor atomically.
  Requests alone do not extend this waiting period or bypass the resend budget.
- Delivery happens after commit, with the existing bounded timeout and sanitized
  failure. Failure invalidates only the still-current code and returns
  `503 AUTH_OTP_UNAVAILABLE` with its challengeId. Failed sends count toward
  cooldown/budget. Verification failure never disables the active account.
- Keep existing wrong-code, expiry, attempt-limit, resend-limit and rate-limit
  errors. Include `attemptsRemaining` only for the caller's wrong code. During
  cooldown return `429 AUTH_RATE_LIMITED` with `retryAfterSeconds` and Retry-After.
  The three new operations use the existing per-operation IP limiter as well.
- Add `409 AUTH_CONTACT_ALREADY_VERIFIED` with null details when the original
  contact is already verified, after validating caller ownership for operations
  containing a challenge ID. Android refreshes Me and shows the verified state.
  For an owned challenge, check this before consumption/expiry so a retry after
  successful confirmation can recover the UI state. If contact is still
  unverified, a consumed/invalidated confirmation returns `422 AUTH_OTP_INVALID`;
  an invalidated delivery can be retried only through the controlled resend flow.
- On valid confirmation, consume the challenge and update only the matching
  verification timestamp in one transaction. Invalidate other outstanding
  REGISTRATION challenges for that account. Keep status ACTIVE, password and
  sessions unchanged. Concurrent confirmations cannot write multiple timestamps
  or reactivate a disabled/locked account.

## Recovery and sensitive data

Optional registration permits a mistyped or third-party contact to be attached
to an account that already holds health data. The current recovery service sends
codes even for active accounts whose contact is unverified; retaining that rule
would let the contact holder reset the password and read that account's data.

Approved security decision: an `ACTIVE` account becomes eligible for
contact-based password recovery only after its corresponding verification
timestamp exists. Until then, forgot-password returns the existing generic
decoy acknowledgement and sends no code; reset-password must recheck eligibility
before accepting any previously issued handle. Keep timing/error-shape defenses.
Pending registrations retain their existing OTP-based recovery/activation path;
they cannot yet store authenticated health data. Verified active accounts retain
the existing reset flow, password hashing and atomic session revocation.

This means an active unverified user who loses their password cannot use
self-service contact recovery until a separate recovery policy is approved.
Account should explain: “Xác minh email/số điện thoại để có thể khôi phục mật khẩu.”
There is no recovery bypass or automatic ownership transfer in this proposal.

## Android behavior and provider availability

- Required registration keeps the existing OTP screen. Optional registration
  goes to Sign In and must not send verify/resend requests automatically.
- Account shows “Chưa xác minh” and “Xác minh email” or “Xác minh số điện thoại”
  for the original contact. This action is voluntary and never blocks normal
  navigation. Show the recovery explanation above while unverified.
- On request success, show code input, server-derived expiry/cooldown and resend
  allowance. Handle incorrect/expired codes, exhausted limits, offline state,
  unavailable provider and session expiry. Cancel leaves the account usable;
  revisiting requests/retrieves the persisted challenge without bypassing limits.
- After exhausted resends, offer a new request after the 15-minute quiet period
  calculated from the last-send instant; the server remains authoritative.
- After confirmation or an already-verified response, refetch Me and display
  “Đã xác minh”. Clear code state on completion/logout; never persist/log OTPs.
- Current environment validation permits only `OTP_PROVIDER=mock`, which accepts
  delivery without sending email/SMS. Account status and voluntary verification
  actions are implemented. Mock tests
  can verify the flow; real user receipt is NOT VERIFIED and depends on OQ-002.
  Do not expose a fixed/debug OTP to make the mock appear to deliver messages.

## Implementation, rollout and acceptance

Backend changes belong in Auth services/controllers/DTOs, the Users Accounts
interface and adapter, and environment validation/example configuration. Split
account activation from contact verification without altering Prisma defaults,
unique constraints, existing rows, dependencies or session ownership rules.
Android changes belong in Auth API/repository/ViewModel and Account UI/state,
following existing module ownership and architecture.

The implementation updates the integration contract, changelog, generated OpenAPI,
synthetic auth fixtures, mocks, handoff and tests together. Old Android expects a top-level Challenge
and will fail decoding the new registration response even in required mode;
coordinate the server/client cutover. Rollback means switching policy on the new
compatible implementation, not redeploying old code that assumes all active
contacts are verified.

Required acceptance checks:

1. Email and phone optional registration creates ACTIVE/unverified accounts,
   performs zero OTP deliveries, and supports login, refresh and owned routes.
   Name/password/identity validation, uniqueness and lockout remain enforced.
2. Required mode, existing pending accounts and both configuration transitions
   preserve their documented behavior; invalid config fails startup.
3. Only the authenticated owner can request/resend/confirm the original contact.
   Public endpoints, recovery handles and cross-account challenges cannot bypass
   route ownership or purpose checks; no locked/deleted account is activated.
4. TTL, cooldown, failures, resend exhaustion, fresh-request waiting, provider
   failure, replay and concurrent verification are covered with controlled clocks
   and PostgreSQL transaction tests. OTPs/tokens/contacts stay out of logs.
5. Unverified active recovery sends no OTP and accepts no reset handle; verified
   active and pending recovery retain their specified behavior. Verification
   enables subsequent recovery without changing existing health-data ownership.
6. Android handles both registration results, voluntary Account verification,
   cancellation, retry/errors and refreshed verification status. Check synthetic
   serialization fixtures against generated OpenAPI and perform a device flow.

After implementation run Backend lint, typecheck, tests, build, auth PostgreSQL
integration and OpenAPI drift checks; run Android assembleDebug,
testDebugUnitTest and lintDebug. Real email/SMS verification requires a separately
approved delivery provider and receipt evidence.

Implementation and command results are recorded in the
[CCR-007 handoff](../../development/optional-registration-verification.md).
Android device interaction and real email/SMS OTP receipt remain **NOT VERIFIED**;
no production deployment or hosted CI result is claimed.
