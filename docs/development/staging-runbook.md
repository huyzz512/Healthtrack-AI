# Backend staging runbook — Phase 11

Scope: one Node 24 backend instance, PostgreSQL 18.7 and private S3-compatible
storage using the existing adapters. Synthetic accounts/data only. Android is
owned by the collaborator. No server/domain, proxy, cloud account or production
storage has been selected or deployed by this task.

## Configuration and deployment preparation

1. Select the staging host/domain and restrict access using the hosting team's
   approved VPN or access-controlled TLS gateway. Keep backend loopback-only;
   do not expose PostgreSQL, object-store console or administrative credentials.
   Do not change `trust proxy` or enable multiple backend replicas without a
   reviewed shared rate-limit/proxy policy: current Auth/report throttles include
   per-process counters. Health Connect remains foreground by CCR-008.
2. Copy [backend.env.example](../../infra/staging/backend.env.example) into an
   ignored `.env.staging` file or deployment secret store. Use independent random
   JWT/HMAC secrets and a canonical base64 32-byte AI history key. Preserve the
   history key ID/key with backups; a new random key cannot decrypt old history.
   Supply a distinct staging database and bucket. The adapter's historical
   `MINIO_ROOT_*` names can carry scoped application access keys; they do not
   require root access. Verify required ListBuckets/GetObject/PutObject/DeleteObject
   permissions and private access against the selected provider.
3. Keep `AI_PROVIDER=mock`, `AI_REAL_ENABLED=false`, empty API key and zero budgets.
   OTP/notifications remain mocks. Optional registration is for the isolated
   synthetic environment; it is not proof of email/phone ownership. Enable local
   `pdfkit` and bundle `backend/assets/fonts`, manifest and OFL license.
4. Use a clean checkout of the exact reviewed commit. Run `npm ci`,
   `npm run prisma:generate`, `npm run build` and both audit gates in `backend/`.
   The Prisma CLI is a development dependency: run migrations from this reviewed
   tooling environment; do not assume a runtime-only install contains the CLI.
5. From `backend/`, run:

   ```text
   npm run staging:check -- ../.env.staging
   ```

   This is offline validation of an explicit file. It rejects placeholders,
   reused secrets, insecure remote connections and live paid AI configuration.
   It does not test entropy, TLS certificates, bucket ACLs, database connectivity,
   provider delivery or host isolation. Keep the effective deployment environment
   identical to the validated file; environment variables can override env files.
6. Before migrations, perform and verify the backup procedure below. Inject the
   validated environment securely into the process and run:

   ```text
   npm exec prisma -- migrate status
   npm exec prisma -- migrate deploy
   npm exec prisma -- migrate diff --from-config-datasource --to-schema prisma/schema.prisma --exit-code
   ```

   Phase 11 introduces no migration; 11 migrations are expected at this baseline.
   Do not reset, use `db push`, delete migrations or resolve failures as applied
   without investigation. Retain the previous artifact and migration evidence.
7. Start the backend under the host's approved service manager using the validated
   environment (`node dist/main.js`, working directory `backend/`). Restart on
   process failure with bounded delay. Send SIGTERM for shutdown and allow enough
   time for outstanding work to stop (initial operational allowance: 90 seconds).
   Confirm shutdown behavior on the actual host; local tests do not establish it.
8. Check `/api/v1/health` (database connectivity), `/api/docs-json` and the exact
   version. Run synthetic owner/foreign-owner flows including PDF content and
   logout denial through the TLS gateway. Confirm anonymous object access is
   denied. Do not point the destructive/mutating integration suite at production;
   all supplied integration suites create retained synthetic schemas and objects.

## Monitoring and recovery behavior

Collect HTTP status/error code/request correlation and process CPU/memory/restart
counts. Do not log Authorization, cookies, query strings, request/response bodies,
health observations, file content, provider output or database URLs. Unknown URLs
are redacted; reverse-proxy access logs need the same policy. Restrict Swagger to
the staging access boundary; public API/auth contracts are unchanged.

Use a read-only operational connection to count queue states and oldest work;
never export evidence, encrypted chat payloads or raw health data to monitoring.
Investigate growth in FAILED jobs, lease age beyond the documented worker limits,
5xx responses, storage errors or DB pool timeouts. Pick sustained thresholds
after measuring the staging host, not from this laptop benchmark.

| Worker | Existing recovery semantics |
|---|---|
| Alerts | 30-second claim lease; expired work can be reclaimed; stale token cannot publish; up to 5 attempts, 5-second retry delay; failed jobs are retained |
| Reports | Generation lease up to 60 seconds and bounded by original access expiry; expired attempts become FAILED; retry is explicit and authorized; old worker cannot publish |
| AI maintenance | Expires orphan turns and retains conservative spend reservations; never regenerates a provider request automatically |

After an outage, restore database/storage connectivity, start one backend, check
queue summaries and use supported user APIs for explicit report retry. Do not
manually turn FAILED rows back into PENDING or alter reservations/lease tokens.
For rollback of this Phase 11 code, restore the previous artifact/config only;
no database downgrade is needed. Earlier vulnerable dependency versions still
block release; rollback is a recovery action, not security acceptance.

## Backup and restore

For a controlled staging recovery point, stop application writes/workers, record
commit, migration list and UTC cutoff, and back up the database plus every
referenced private object and required encryption keys. Keep an encrypted copy
outside the host/failure domain with restricted access. Store a manifest of
checksums, object keys/versions and backup tool versions in protected storage.
Never put a real backup or manifest containing user identifiers into Git.

Use PostgreSQL 18 `pg_dump --format=custom --file=<protected-archive>` with
credentials supplied through the approved connection mechanism, then restore
into a **new, empty, verified database** using
`pg_restore --exit-on-error --no-owner --no-privileges --dbname=<restore-target>`.
Do not use `--clean`. Roles/privileges are recreated separately under least access.
Logical dumps are not a complete production backup/PITR strategy; see the
[PostgreSQL pg_dump](https://www.postgresql.org/docs/18/app-pgdump.html) and
[pg_restore documentation](https://www.postgresql.org/docs/18/app-pgrestore.html).

Restore object bytes into a separate private recovery bucket preserving keys,
content types and checksums, then point the recovery environment at that bucket.
Verify row counts/fingerprints, migration state, FKs, key availability, a private
PDF/file download, foreign-owner denial and expired/revoked sessions. Cutover
requires a separately reviewed target and evidence. Retention, RPO/RTO and
automated schedules need owner decisions; no purge or production schedule is set.

The local rehearsal is reproducible after Phase 11 integration:

```text
node scripts/verify-phase11-recovery.mjs phase11_test_<32-hex-id>
```

It accepts only synthetic schema names, uses the known local PostgreSQL container,
creates a new restore database, compares all table fingerprints and copies a
synthetic PDF through disk to a new private key. It retains every artifact.
This verifies the primitives, not independent storage failure recovery, encrypted
offsite backup, production-scale RTO or a new provider's ACL configuration.
