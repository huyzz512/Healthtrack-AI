# [CONTRACT] CCR-003 — Health Profile & Medical Records

Status: **BACKEND IMPLEMENTATION AUTHORIZED — ANDROID APPROVED — 2026-12-02**.

After the kickoff/gate report and concrete contract/schema proposals, the user
explicitly instructed "triển khai phase 2". This authorizes this Backend
candidate and its additive migration/design. The Android Owner subsequently
confirmed review and approval of CCR-003 against this document and
`docs/api/openapi.json` on 2026-12-02. This records Android contract approval,
not joint runtime acceptance. The implementation retains completed and uncertain upload objects privately; same-key recovery
repeats only identical bytes. No online orphan purge or retention duration is
introduced. This refines the initial cleanup proposal to avoid deleting an
object while a timed-out storage write might still finish.

```text
UC/Feature: UC-03 digital medical documents; UC-04 self-reported health profile
Type: NON-BREAKING proposed additions; compatibility requires both owners' review
Current contract: Foundation v0.1 plus CCR-002 Backend candidate; no UC-03/UC-04 routes
Proposed contract: Owner-scoped endpoints, DTOs and lifecycle described below
Reason: User requested Phase 2; approved analysis requires structured entries and concurrent-edit protection
Backend impact: Profile/documents application services, repositories, private storage orchestration, tests
Android impact: DTOs, repositories, ViewModels, conflict/upload/cache states; collaborator owns implementation
Migration: DB-P2-001 additive migration authorized for Backend candidate; local application after preflight
Backward compatibility: Retain existing routes/envelopes/enums; no change to released auth behavior
Tests required: Ownership, validation, versions, upload limits/content, retry/failure recovery, PostgreSQL, contract/OpenAPI, Android
Backend approval: User explicitly instructed implementation after the proposal/gate report on 2026-11-30
Android approval: APPROVED by Android Owner on 2026-12-02; confirmation referenced this CCR and generated OpenAPI
```

Source traceability and the implementation sequence are in the
[Phase 2 kickoff](../../development/backend-phase-2.md). Every decision below
describes the Backend integration candidate. Generated OpenAPI and fixtures
identify it as a candidate; the Foundation released baseline is unchanged.

## Transport and authorization

All paths below use `/api/v1`, Bearer authentication and the existing error
envelope. Ownership comes only from the authenticated principal; reject owner
IDs, storage keys, verification status and unknown fields in requests. Existing
auth/session semantics remain those of CCR-002, whose Android review is still
pending. Recheck a live session/account for mutations through Auth's exported
application interface; do not query Auth or Users tables from feature modules.

JSON resources use `{ "data": ... }`; paginated responses include existing
`meta`. Downloads are binary; 204 has no body. All health/metadata/binary/error
responses use `Cache-Control: no-store`. Profile UI labels information as
user-provided; no clinician verification field is introduced.

## UC-04 profile

| Method/path | Request | Success |
|---|---|---|
| GET /health-profile | None | 200 Profile; an unsaved empty profile has version 0 and null timestamps |
| PATCH /health-profile | expectedVersion plus at least one editable field | 200 Profile after atomic version check/write |

Profile fields: `birthDate: date|null`, `sex: HealthSex`, `bloodType: string|null`,
`allergies: NamedEntry[]`, `medicalHistory: NamedEntry[]`,
`currentMedications: MedicationEntry[]`, `notes: string|null`, `version: integer`,
`createdAt: instant|null`, `updatedAt: instant|null`. No owner ID is returned.
An empty profile has null nullable fields, empty arrays, and `sex: UNSPECIFIED`.
GET does not create a database row. First PATCH with expectedVersion 0 creates
version 1; concurrent creation has one winner. Each successful update increments
the version atomically. A stale version returns 409 VERSION_CONFLICT without
overwriting data or returning sensitive current values in error details.

- NamedEntry: required `name`, nullable `notes`.
- MedicationEntry: required `name`, nullable `notes`, `startDate`, `endDate`.
- Entry names are trimmed, nonblank, 1–150 Unicode code points; entry/profile
  notes are nullable, at most 1,000 code points. Maximum 50 entries per array.
- PATCH entry notes/dates may be omitted and become null in that submitted
  replacement array. Response entries always include nullable fields.
- Omitted top-level fields retain their value. A supplied array replaces that
  entire group atomically; `[]` clears it. Null arrays, empty PATCHes, and nested
  unknown fields are invalid. Null clears nullable scalar fields; sex is non-null.
- Dates are strict calendar `YYYY-MM-DD`, including leap-year validation.
  Medication start must not exceed end when both are present. Birth date and
  document date cannot exceed the current UTC calendar date; no medical age
  threshold or prohibition of future medication dates is inferred.
- Proposed wire enum HealthSex: FEMALE | MALE | OTHER | UNSPECIFIED, matching
  current persistence. Proposed blood types: A+, A-, B+, B-, AB+, AB-, O+, O-;
  null means unknown. Both need explicit shared review.
- Birth date, sex and blood type are roadmap/schema additions beyond the core
  UC-04 flow: confirm their inclusion at scope review.
- Profile JSON body limit: 256 KiB, including UTF-8 encoding. Other JSON routes
  retain their existing 100 KiB cap. Exceeding
  it returns 413 REQUEST_TOO_LARGE (new candidate code).

Proposed update example (synthetic, not a fixture for a released API):

```json
{
  "expectedVersion": 0,
  "medicalHistory": [{ "name": "Example history", "notes": null }],
  "currentMedications": [{
    "name": "Example medication",
    "notes": null,
    "startDate": "2026-11-01",
    "endDate": null
  }]
}
```

## UC-03 metadata and content

| Method/path | Request | Success |
|---|---|---|
| GET /medical-records | page, pageSize, optional q/type/dateFrom/dateTo | 200 Document[] with meta |
| POST /medical-records | multipart file + metadata; Idempotency-Key UUID header | 201 Document; completed retry returns the same 201 resource |
| GET /medical-records/{id} | UUID | 200 Document |
| PATCH /medical-records/{id} | At least one of title, type, documentDate | 200 Document |
| DELETE /medical-records/{id} | UUID | 204 after owner-scoped soft delete; already-deleted own resource also 204 |
| GET /medical-records/{id}/content | UUID | 200 authorized binary attachment |

Document fields: `id: UUID`, `title: string`, `type: MedicalDocumentType`,
`documentDate: date|null`, `originalName: string`, `contentType: string`,
`sizeBytes: integer`, `createdAt: instant`, `updatedAt: instant`. Do not expose
user IDs, storage keys, provider credentials, public URLs, or deletion metadata.
The existing optional persistence description remains outside this API slice.

Proposed wire enum MedicalDocumentType: PRESCRIPTION | LAB_RESULT |
MEDICAL_VISIT | MEDICAL_IMAGE | OTHER, matching existing persistence and UC-03
categories. Android needs unknown-safe mappings for both proposed enums.

- Upload accepts exactly one `file` part, required `title` and `type`, optional
  `documentDate` text part. Omitted date means null. No JSON-in-text coercion or
  replacement of original content through PATCH. Extra/duplicate parts fail.
- Title is trimmed, 1–150 Unicode code points. PATCH omitted fields retain values;
  explicit null clears documentDate only. Document dates are not future dates.
- Proposed exact maximum is **10,000,000 file bytes** (decimal 10 MB). Confirm
  this choice rather than silently interpreting MB as MiB. Empty files fail.
  Multipart text fields total at most 16 KiB; bound parser fields/parts and
  concurrent buffering independently of the file limit before storage access.
- PDF/JPG/JPEG/PNG only. Validate actual byte count, extension, MIME and content
  signatures; reject mismatches. Canonical MIME: application/pdf, image/jpeg,
  image/png. Signature checks do not establish malware safety or authenticity;
  scanning/provider hardening remains a production design decision.
- Preserve only a sanitized display basename (1–255 code points; reject path
  separators, control characters and header injection). Generate an independent
  random object key; never construct keys from submitted filenames or titles.
- Download returns canonical Content-Type, Content-Length, safe
  Content-Disposition attachment and X-Content-Type-Options: nosniff. No range
  support in this slice. Error responses keep the JSON envelope. Android stores
  temporary bytes in private app storage and owns the cache lifecycle.
- List defaults: page 1, pageSize 20; maximum page 1,000,000 and pageSize 100. q is a literal,
  case-insensitive title substring, trimmed, at most 150 code points. Type is
  exact enum. dateFrom/dateTo are inclusive document-date filters, ordered when
  both supplied; null document dates are excluded when either date filter is
  present. Sort createdAt descending then id descending for deterministic ties.
- Missing, foreign or soft-deleted resources return 404 RESOURCE_NOT_FOUND for
  read/update/content, preventing disclosure of another owner's identifiers.
  Foreign/missing DELETE is also 404. All queries include authenticated ownership.
- UC-03 metadata PATCH uses atomic partial updates with last accepted write
  winning for overlapping fields; profile expectedVersion is not silently applied
  here. Confirm this concurrency choice during review.

## Retry, failure consistency, deletion and privacy

Scope an upload's Idempotency-Key to its authenticated owner. Fingerprint the
canonical metadata and file bytes. A completed replay with identical input
returns the same document without another object. Reusing a key with different
input returns 409 IDEMPOTENCY_CONFLICT; an operation with another live lock holder
returns 409 UPLOAD_IN_PROGRESS. The client retains the key for uncertain retries
and does not automatically create a new key. Deleted completed uploads return
410 RESOURCE_DELETED on replay; they must never resurrect a document.

Persist upload intent and its independent object key before writing bytes. Mark
the operation complete and publish metadata atomically only after a successful
object write. Serialize retries for the same owner/key. On storage or database
failure return no success resource. Preserve an uncertain operation's object and
intent. A fresh lock holder can replay identical bytes to the same private key
and atomically complete metadata; a late original writer cannot write different
content. Completed operations return their existing resource without rewriting
bytes. Never delete a possibly in-flight object as compensation. There is no
online orphan purger; abandoned private objects remain traceable for later
separately approved reconciliation. See DB-P2-001 for failure evidence.

At most two file transfers per Backend process are allowed, including downloads.
Excess requests return 429 FILE_TRANSFER_LIMITED, retryAfterSeconds 5 and a matching
Retry-After header. Storage I/O has a 30-second deadline and aborts local SDK work;
an uncertain remote outcome still requires the same idempotency key. This is a
local capacity bound, not a production shared rate limiter or upload progress API.

DELETE atomically marks metadata deleted; ordinary queries/downloads exclude
it immediately. Original bytes stay private. OQ-005 remains unresolved: no
physical purge schedule or retention duration is chosen here. Orphan upload
cleanup and retention of successfully uploaded/deleted documents are separate
policies. Do not enable a production purge without explicit policy approval.

Do not log file names, titles, notes, medication/history entries, multipart
bodies, tokens or storage keys. Feature errors contain fixed messages and
null details for validation errors. Document path suffixes are redacted in logs,
including malformed IDs. Auth validation error details remain unchanged.

## Error and compatibility review

| HTTP | Code | Use |
|---|---|---|
| 400 | VALIDATION_FAILED | Missing/extra/malformed fields, dates, UUIDs or empty file |
| 401/403 | Existing CCR-002 auth codes | Existing session/account rules; unchanged |
| 404 | RESOURCE_NOT_FOUND | Unavailable or foreign document |
| 409 | VERSION_CONFLICT | Stale profile version |
| 409 | IDEMPOTENCY_CONFLICT (new) | Same owner/key, different upload |
| 409 | UPLOAD_IN_PROGRESS (new) | Running or uncertain upload; controlled same-key retry |
| 410 | RESOURCE_DELETED (new) | Completed upload retry after its document was deleted |
| 413 | FILE_TOO_LARGE | File byte cap exceeded |
| 413 | REQUEST_TOO_LARGE (new) | Non-file body or multipart metadata cap exceeded |
| 429 | FILE_TRANSFER_LIMITED (new) | Two active file transfers per process; retryAfterSeconds 5 |
| 422 | FILE_TYPE_UNSUPPORTED | Unsupported or mismatched extension/MIME/content |
| 503 | FILE_STORAGE_UNAVAILABLE | Storage unavailable or uncertain object operation |
| 503 | DATABASE_UNAVAILABLE | Database operation unavailable; no partial success |
| 500 | INTERNAL_SERVER_ERROR | Sanitized unexpected failure |

Review new codes, explicit MB interpretation, UTC date boundary, body/parser
limits, demographic scope, filename behavior, enum fallbacks, retry semantics,
metadata concurrency, orphan recovery and soft-delete retention with both
owners. No new dependency is proposed. Implementation should use the existing
Nest platform upload interface and FileStorage abstraction; any additional
parser/scanner dependency requires its own documented review.

Backend updates the candidate notice, changelog, generated OpenAPI, synthetic
fixtures and tests together. Android mock/UI changes remain the collaborator's
work; use backend/test/fixtures/phase2-contract.json for their review. Neither
this implementation nor passing Backend checks alone records joint runtime acceptance.
