# DR-004 — Phase 11 dependency security patches

Date: 2026-12-07. Owner: Backend/Integration.
Status: APPROVED within the Project Owner's explicit instruction to implement
Phase 11 items 1–6, beginning with dependency audit remediation. This records
the concrete same-major remediation before changing the dependency tree; it
does not authorize major upgrades, new providers or an audit waiver.

## Evidence and decision

Hosted CI for `333baf9`, run
[47770873411](https://github.com/huyzz512/Healthtrack-AI/actions/runs/47770873411),
passed install, Prisma, lint/typecheck, unit/build and storage, then failed at
production audit; subsequent backend integration steps were skipped. Android
build/test/lint passed. Local full audit confirms 18 moderate, 2 high, 1 critical.

- Pin the existing transitive `cross-spawn` through an exact override to `7.1.1`
  (from `7.0.6`). npm registry identifies this as outside the affected ranges
  for GHSA-ghv9-86vm-4v8m, GHSA-m6qr-m48x-3xhh and GHSA-w3gc-668g-rf8f.
  It is reachable through argon2/cross-env as well as development tooling.
- Override only `minimatch@11.0.5` to `11.0.10`, leaving the Jest dependency on
  minimatch 3 unchanged. This addresses GHSA-cf2h-pxjq-68xw,
  GHSA-c859-jr93-m5j4 and GHSA-hqmv-qgp3-jx75 in current CLI/lint tooling.
  Candidate 11.0.9 introduced low GHSA-3924-r96c-gp9w (including its dependents);
  registry metadata confirms 11.0.10 exists and is beyond that affected range.
  The final patch is revised before validation to avoid introducing that advisory.
- Keep all direct dependencies and the approved Effect override unchanged.
  No new library, public API, schema or Android dependency is introduced.

Registry metadata was inspected before implementation. Node 24 meets the
patched packages' engine requirements. The residual Glob/Jest moderate advisory
is recorded, not suppressed or declared fixed.

## Alternatives and impact

`npm audit fix --force` proposes a breaking Jest downgrade; reject it.
Updating only Nest CLI leaves other minimatch consumers and cross-spawn in the
tree. A global minimatch override would force Jest across majors; reject it.
Keeping vulnerable versions would retain the CI blocker. Exact scoped overrides
provide the smallest reviewable patch and must be revisited when parent packages
ship patched requirements. Changes affect Windows process argument handling and
glob matching, so locked install and complete regression are required.

Acceptance: inspect lockfile changes; reproducible locked install; production
audit and full audit at high severity; Prisma generation/validation/status/drift;
lint/typecheck/build/unit, all PostgreSQL/storage suites and OpenAPI check.
No audit severity threshold may be weakened. Hosted CI requires publishing the
verified change and checking the resulting run; local success alone is insufficient.

Verified: final locked install, required local checks and
[hosted CI on 04320b8](https://github.com/huyzz512/Healthtrack-AI/actions/runs/47815413923)
PASS. Production audit: 0 advisories; full tree: 18 moderate (Jest/Glob), no
high/critical. Both existing production and added full-tree high-severity gates pass.
