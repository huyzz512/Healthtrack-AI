# [CONTRACT] CCR-012 — Configured informational smart alerts

Status: BACKEND IMPLEMENTED under D-040; Android client review complete; joint acceptance PENDING, 2026-12-07.
UC/Feature: UC-11, Phase 10 initial scope; [proposal](../../development/phase-10-proposal.md).
Type: NON-BREAKING additive candidate; old OpenAPI paths/schemas preserved; regression PASS.
Baseline before D-040: empty SmartAlertsModule with existing SmartAlert table.
Existing vital APIs remain unchanged.
Implemented Backend candidate: owner-scoped configuration and informational alerts below.
Reason: implement the selected product direction with explicit evidence/rules.
Backend impact: rules, durable evaluation, source invalidation, history/audit.
Android impact: rule editor, center/detail, ack/dismiss, permission-aware local
notifications; implementation belongs to Android Owner.
Migration: additive DB-P10-001, rehearsed and applied locally under D-040.
Backward compatibility: no old routes/fields/enum values changed; legacy alerts
not silently converted to personal rules; additive APIs return only v1 rows.
Tests required: P10-01–11, existing API regression and unknown-value clients.
Backend approval: explicit user instruction to implement after this package (D-040).
Android review: completed by implementing the Android client against this wire contract on 2026-12-07. Joint acceptance remains pending.

## Implemented operations

All paths below rooted at `/api/v1`; existing JWT/session, envelopes, UTC Z,
UUID validation, owner-404, error sanitization and no-store conventions apply.

| Method/path | Meaning |
|---|---|
| GET `/smart-alerts/options` | Supported fields/units, policy version, limits, freshness/cooldown, disclosure |
| POST `/smart-alert-rules` | Create disabled personal rule; 201 |
| GET `/smart-alert-rules` | List own non-deleted rules; maximum six |
| PATCH `/smart-alert-rules/{id}` | Change bounds/enabled/notificationsEnabled with expectedVersion |
| DELETE `/smart-alert-rules/{id}` | Soft-delete with expectedVersion; 204 |
| GET `/smart-alerts` | Paginated history/status filter |
| GET `/smart-alerts/{id}` | Evidence and current validity |
| PATCH `/smart-alerts/{id}` | Acknowledge or dismiss with expectedVersion |

No endpoint accepts ownerId, calculated severity/evidence, arbitrary rule code,
AI prompt, or source record mutation. No public evaluate-all/backfill endpoint.

## DTO candidate for Android review

- Metric names reuse CCR-004 JSON fields: heartRateBpm, systolicMmHg,
  diastolicMmHg, bodyTemperatureCelsius, respiratoryRatePerMin,
  oxygenSaturationPercent. Source only USER_INPUT. Canonical units and precision
  follow CCR-004; thresholds must fit existing numeric representation/limits.
- Create: `{metric, lower: number|null, upper: number|null,
  policyVersion, notificationsEnabled: boolean}`. Both bounds required keys;
  at least one non-null. enabled=false is server-set. Unknown keys rejected.
- Rule: `{id, metric, sourceType, lower, upper, unit, enabled,
  notificationsEnabled, policyVersion, version, effectiveAt, createdAt, updatedAt}`.
  PATCH requires expectedVersion and at least one changed field; metric immutable;
  changing bounds requires sending both bounds. Enabling/changing bounds requires
  current policyVersion. Disabling remains possible after policy rotation.
- Alert: `{id, ruleId, ruleVersion, severity, status, validity, invalidationReason,
  title, message, referenceOnly, evidence, triggeredAt, evaluatedAt,
  lastObservedAt, notificationEligibleAt, version}`.
  severity=INFO, referenceOnly=true; title/message server templates only.
- Evidence: `{metric, value, unit, lower, upper, measuredAt, sourceType,
  sourceId, sourceVersion}`. No notes/profile/medical files/device identifiers.
  Evidence immutable snapshot; source edits invalidate old conclusions instead
  of rewriting the snapshot. Deleted-source evidence becomes null in API reads
  to avoid exposing a deleted measurement; retention policy remains OQ-005.
- validity is a **new field**, VALID | INVALIDATED, independent of unchanged
  SmartAlertStatus ACTIVE | ACKNOWLEDGED | DISMISSED. invalidationReason is null
  or SOURCE_CHANGED | SOURCE_DELETED | RULE_CHANGED | RULE_DISABLED |
  RULE_DELETED | DATA_EXPIRED. Invalidated does not mean medically resolved.
- Status PATCH: `{status: ACKNOWLEDGED|DISMISSED, expectedVersion}`.
  ACTIVE -> ACKNOWLEDGED/DISMISSED; ACKNOWLEDGED -> DISMISSED;
  no reopen or automatic status reset. Idempotent same operation replays result.
- List: page default 1, pageSize default 20/max 100, optional status/validity;
  order triggeredAt DESC,id DESC, standard pagination envelope. Strict query parsing.

## Writes, errors and time

All writes require Idempotency-Key UUID, bound to owner/operation/resource and
canonical payload. Atomic receipt storage; replay re-reads current resource/status instead of retaining
a stale evidence payload (deleted source remains masked), mismatch 409
IDEMPOTENCY_CONFLICT. Mutations require expectedVersion; stale version returns
409 VERSION_CONFLICT, absent/foreign/deleted resource returns 404 RESOURCE_NOT_FOUND
(a matching successful delete receipt still replays 204). Concurrent duplicate
rule creation returns proposed 409 SMART_ALERT_RULE_EXISTS.

Invalid numeric configuration: 400 VALIDATION_FAILED. New policy mismatch:
409 SMART_ALERT_POLICY_CHANGED; missing source internals never leak details.
Transient backend failure: existing sanitized 503 convention; no half-success.

Freshness <=24h and cooldown 24h use evaluatedAt/server UTC; measuredAt is source
event time. No event before rule activation/revision effectiveAt is eligible.
Enabling/changing a rule does not retrospectively create alerts. Replays are not
new observations and cannot extend cooldown or lastObservedAt.

## State, notification and Android

New source event for same rule within cooldown updates lastObservedAt, but keeps
original evidence/triggeredAt; no new notification. Edits to an alert's evidence
source invalidate it; pending reevaluation cannot notify twice within cooldown.
Changing bounds/enabled invalidates affected alerts; notification preference
changes alone do not invalidate evidence or reset cooldown; disabling notifications
clears existing notificationEligibleAt, and enabling never restores it. Disabled/deleted
rules cannot publish. Ack/dismiss does not reset cooldown or imply health status.

Notification eligibility is assigned only on alert creation when enabled and
preferences allow; no retroactive notification on enabling preferences. App
checks current validity/age before local notification, dedups by account+alertId,
uses generic lock-screen text and opens an authenticated detail screen. Source
invalidation/expiry cancels pending local notifications when client learns it;
offline cancellation is not guaranteed. No push provider/real-time promise.
GET history never marks an alert read. Unknown enum values remain safe for client.
Android testing includes lost ACK, offline retry, 409, process death, account
switch, permission denial and stale deep links. Android implementation is separate.

## Android owner review and implementation — 2026-12-07

- Android uses the eight operations above without changing paths, DTO fields,
  enums, ownership, or error behavior. The UI creates disabled rules, labels all
  alerts `INFO`, shows provenance/time/evidence, and separates validity from
  acknowledged/dismissed state.
- Mutations that lose network connectivity are saved in the existing encrypted,
  account-scoped journal queue with their original Idempotency-Key and payload.
  Refresh replays the same operation; version conflict removes the stale queued
  mutation and reloads server state for user reconciliation.
- Server notification preference and Android 13+ permission are shown separately.
  Eligible local notifications use generic lock-screen content and account+alert
  deduplication; current validity and evidence freshness are checked before
  posting. There is no push or background delivery guarantee.
- Manual device verification on `emulator-5554`: authenticated options/rules/
  alerts loaded; create disabled rule and soft-delete completed through the real
  NestJS/PostgreSQL API. The synthetic rule was removed from the active list.
- Automated Android build, unit tests and lint are recorded in the current
  verification run. Notification delivery with a generated alert, permission
  denial, lost-ACK replay, account-switch isolation, and stale deep-link behavior
  still require dedicated acceptance; this review does not claim joint release.

## Approval scope

D-040 authorizes Backend implementation of the roadmap exception for personal INFO thresholds,
initial six manual metrics, time/cooldown policies and partial UC-11 scope.
Android review and joint acceptance remain pending.
Medical defaults, WARNING/CRITICAL and HC-based alerts remain outside this CCR.
Integration contract candidate/changelog/generated OpenAPI, fixtures and tests
were updated together. The prior joint release status is unchanged.
