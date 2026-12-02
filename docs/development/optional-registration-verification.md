# CCR-007: registration without OTP and voluntary contact verification

Backend and Android approval was confirmed by the user on 2026-12-02.
[CCR-007](../governance/contract-changes/CCR-007-optional-registration-verification.md)
defines the approved behavior; no migration or dependency was added.

## Run and switch policy

The ignored local `backend/.env` and root `.env.example` set:

```dotenv
REGISTRATION_VERIFICATION_MODE=optional
```

Restart Backend after changing this value. Configuration is read at startup.
An explicit process/container environment setting takes precedence over `.env`;
use the same value there if one is supplied. If omitted, the default is
`required`; misspelled/empty values fail startup validation.

Optional registration creates an ACTIVE account with null verification dates,
creates no OTP and does not depend on OTP delivery. Android returns to Sign In
after successful registration, keeps the identity and clears both passwords.
The user can log in and use the application immediately.

Set the value back to `required` and restart to require OTP for **new** accounts.
This does not lock existing active unverified users or promote old pending
accounts. Public verify/resend continue to support pending registrations only.
Existing pending identities must complete their existing verification/recovery
flow; duplicate signup cannot replace their credentials.

## Client contract and Account flow

Registration still uses the same request and HTTP 201; both response fields are
required. Required mode returns `{ verificationRequired: true, challenge: {...} }`;
optional mode returns `{ verificationRequired: false, challenge: null }` inside
the usual `data` envelope. Registration never returns tokens. Android explicitly
validates the two cases and the presence of both fields, including explicit null.
The previous Android registration decoder is incompatible even in required mode;
release the updated client/server together.

Account displays contact status independently of login eligibility. An unverified
user can select “Xác minh email” / “Xác minh số điện thoại” at any time, or cancel
without losing use of their account. The three Bearer-authenticated routes are:

| Operation | Body | Result |
|---|---|---|
| POST /api/v1/auth/contact-verification/request | `{}` | Existing/new Challenge |
| POST /api/v1/auth/contact-verification/resend | `{ challengeId }` | Updated Challenge |
| POST /api/v1/auth/contact-verification/confirm | `{ challengeId, code }` | `{ verified: true }` |

Request is repeatable without another send while a challenge exists in the
15-minute quiet period. Resend keeps its ID, replaces the old code, restarts the
five-minute TTL and consumes one of three resends, no faster than once a minute.
Five wrong attempts exhaust each code. A fresh request is possible after 15
minutes since the last send attempt, including failed sends; it invalidates the
old challenge. The server is authoritative; Android displays the returned timing
and derives the next fresh-request time as `expiresAt + 10 minutes`.

Confirmation sets only the matching contact timestamp. Existing sessions and
credentials stay valid; Android reloads Me, clears the OTP and displays the
verified status. `AUTH_CONTACT_ALREADY_VERIFIED` also triggers a reload to recover
from a lost success response. Foreign/incorrect-purpose challenges return
`AUTH_OTP_INVALID`; owner, account and live session are rechecked transactionally.
Errors and logs contain no submitted codes, tokens or contact values.

Unverified active users cannot reset passwords through contact-based recovery.
Account explains that contact verification enables recovery. Forgot-password
keeps the same generic response and sends no code for an ineligible account;
reset-password also rechecks eligibility. Verified active and pending accounts
retain their prior recovery behavior. There is no recovery bypass.

## OTP delivery limitation

The current provider is `mock`. It neither sends a real email/SMS nor displays a
code. Optional signup/login works with this provider, but real later verification
requires the separately approved OQ-002 delivery integration. Automated tests use
isolated capturing providers; no fixed code or debug endpoint is exposed.

## Verification record

Local verification on 2026-12-02:

| Check | Result |
|---|---|
| Backend `npm.cmd run lint`, `npm.cmd run typecheck` | PASS |
| Backend `npm.cmd test` (includes the TypeScript build) | PASS, 197 tests across 13 suites |
| PostgreSQL Auth, Phases 2–5 and real Silo storage suites | PASS, 114 tests; fresh synthetic schemas retained, no application-data reset |
| `npm.cmd run openapi:generate` and `npm.cmd run openapi:check` | PASS; generated contract matches source |
| Android `assembleDebug` | PASS; APK at `android/app/build/outputs/apk/debug/app-debug.apk` |
| Android `testDebugUnitTest` | PASS, 24 tests including both registration results and Account verification |
| Android `lintDebug` | PASS, 0 errors, 20 warnings and 6 hints; combined Gradle build successful |
| Documentation links/fences, `git diff --check`, local optional setting | PASS |
| Android device interaction, real email/SMS receipt, hosted CI/deployment | NOT VERIFIED |

Android commands run together with `gradlew.bat --no-daemon assembleDebug testDebugUnitTest lintDebug`. Sandbox access initially blocked JDK/Gradle files;
rerunning with approved access allowed the build and tests. `adb devices -l`
reported no connected device/emulator. The PostgreSQL/storage verification used
the existing build and this command from `backend/`:

```text
node --test --test-concurrency=1 test/auth.postgres.integration.mjs test/phase2.postgres.integration.mjs test/phase2.storage.integration.mjs test/phase3.postgres.integration.mjs test/phase4.postgres.integration.mjs test/phase5.postgres.integration.mjs
```

Changed areas: Backend Auth/Users and environment validation; Android Auth
API/repository/navigation and Account verification state/UI; generated OpenAPI,
shared fixtures, auth/integration mocks and tests; contract/security/database/UX
documentation. Pre-existing Swagger example work remains present. No new
migration or dependency was introduced. Git publication is recorded separately
below; no deployment was performed.

For manual use, restart Backend to load the optional setting and install the
updated Android build. Existing clients need the updated registration decoder.
Verify a new email/phone registration goes to Sign In, then Account displays
“Chưa xác minh” with an optional verification action. Actual OTP receipt requires
the separately approved provider integration.

## Integration and Git publication

Feature commit `cc05ca1` records CCR-007 with a detailed implementation and
verification message. Before publication to
`origin/feature/backend-phase-2-health-records`, upstream commit `c03481c` was
merged without rewriting either history. Its reminder, pagination, water-recording
and account-session changes are retained alongside optional registration and
Account contact verification.

Post-merge Android verification on 2026-12-02:
`gradlew.bat --no-daemon assembleDebug testDebugUnitTest lintDebug` passed,
with 27 tests, zero failures/errors, and lint reporting zero errors,
24 warnings and 5 hints. Backend files were unchanged by the merge; the 311
passing Backend tests above remain the applicable verification. Device testing,
real OTP delivery and deployment remain NOT VERIFIED.
