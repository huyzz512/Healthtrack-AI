# DR-002 — Phase 8 local PDF rendering and Vietnamese fonts

Status: **APPROVED — 2026-12-05; implemented and verified locally; Android viewer pending**.
Backend approval: **APPROVED**. Android/architecture/security/privacy: **APPROVED**.
User confirmed “Cả hai đã duyệt toàn bộ, gồm dependency/PDF và migration local”
for CCR-010 / DB-P8-001 / ADR-011 / DR-002, including pinned dependencies/fonts,
local PDF activation and local migration after tests.
Linked [CCR-010](../contract-changes/CCR-010-analytics-reports.md),
[ADR-011](../../architecture/decisions/ADR-011-analytics-private-reports.md).

## Purpose and exact proposed artifacts

| Artifact | Pin / scope | Purpose |
|---|---|---|
| pdfkit | **0.21.0**, Backend production dependency, MIT | Local streamed PDF text/tables/vector charts, embedded fonts; no paid/cloud PDF service |
| @types/pdfkit | **0.17.7**, Backend dev dependency, MIT | Typed stable renderer surface, not runtime delivery |
| Noto Sans | **NotoSans-v2.015**, Regular/Bold static TTF + OFL-1.1 notice | Bundled embedded Vietnamese glyphs; no OS-font or remote-font reliance |

Registry metadata was read using npm view, without install or lockfile changes.
PDFKit currently reports no types entry; types are a separate package with an
older version series. Limit usage to the typed text/font/stream/path/page surface
and verify actual 0.21 API/NodeNext compatibility in tests before shipping; do not
paper over type/runtime mismatch with pervasive any or upgrade versions silently.

Integrity from registry on review date:

```text
pdfkit@0.21.0:
sha512-AMqXGfsLVac+x/OwXY7cGcRMbztphIYm1MZ4kIerVUKU9fja6pA2pxOm2bwKisutu7Gg/4YT2thz2OrNNFYmzg==
@types/pdfkit@0.17.7:
sha512-VMOZDWw7HtNtLbjIuHIhVArm9PlV0gxpz32jAl1IuXWlIgbr1lKFoTsrtvEzY8a9BIpQJEE5DwNPKD50otTs6g==
```

After approval, use exact top-level versions, update package.json/lockfile together
and keep the existing @types/node pin. Upstream type metadata declares a wildcard
@types/node; lock/review the resolved graph without changing the existing Node
major. Do not add a dynamic direct version to this project.

Font source is the upstream [Noto Sans 2.015 release](https://github.com/notofonts/latin-greek-cyrillic/releases/tag/NotoSans-v2.015).
Copy only Regular/Bold TTF and the license/attribution, recording exact download
source, upstream revision and SHA256 of committed font bytes in an asset manifest.
No renamed/modified font, full font repository, or OS font copying is authorized.
Font byte download/checksum and renderer embedding are still **NOT VERIFIED**;
failure to obtain the specified assets requires a documented replacement review.

## Alternatives and rationale

| Alternative | Assessment |
|---|---|
| Existing MockPdfRenderer | Placeholder only; cannot fulfill real UC-20 output |
| Hand-written PDF serializer | Font embedding, Unicode layout and validity become custom maintenance; rejected |
| Browser/Chromium/HTML rendering | Extra binary/process/CSS/URL surface unnecessary for fixed reports |
| External PDF SaaS | Adds cost/data sharing/consent/provider decisions; not proposed |
| Other JS PDF library | Possible, but no approval assumed; changing the selected renderer needs review |

PDFKit supports Node streams and font embedding in its official
[getting-started guide](https://pdfkit.org/docs/getting_started.html) and
[text/font documentation](https://pdfkit.org/docs/text.html).
The upstream [0.21 release](https://github.com/foliojs/pdfkit/releases/tag/v0.21.0)
updates fontkit. The Noto font license permits bundling/embedding subject to its
notice and license conditions; retain the [upstream license](https://github.com/notofonts/NotoSans/blob/main/LICENSE)
and the license supplied with the chosen release. These links support artifact
selection, not an independent security or PDF conformance certification.

## Security and maintenance impact

PDFKit introduces transitive fontkit, png-js, linebreak, fflate, @noble/hashes and
@noble/ciphers according to registry metadata. Review the resolved lockfile,
license graph, install hooks and advisory results after installation. Fresh
dependency audit, exact resolved transitive versions, Windows/Node 24 and Linux
compatibility are **NOT VERIFIED** before approval/install. Do not label the new
dependency safe solely from npm view or a release note.

Adapter uses only fixed local templates/fonts and minimized aggregate models.
No incoming PDF parsing, user HTML/images/font paths, remote fetch, JS attachment,
external subprocess or health-data network transmission is introduced. Bound
pages/bytes/render time; destroy failed streams without logging model/bytes.
Make errors sanitized. Bundle fonts/notices in the deployment artifact; test
missing/font-corrupt cases rather than silently substituting non-Vietnamese fonts.

PDF_PROVIDER gains pdfkit as an explicit local option, keeping mock as default;
other provider selections remain unchanged. Update environment typing/validation,
example config and tests together. Approval includes enabling pdfkit locally
after verification, not switching production services or revealing .env values.

## Acceptance and separate blockers

- Exact install/lock review and npm ci reproducibility; no unrelated upgrade.
- Lint/typecheck/build and real generation with Vietnamese/multi-page fixtures,
  page/font resources, byte/hash/MIME caps and non-mock content; missing font,
  failure/timeout/overflow do not publish READY.
- Independent Android PDF viewer/PdfRenderer verifies the exported fixture opens
  and renders Vietnamese glyphs; do not count PDF header checks alone as full
  viewer or PDF/A validation. Device acceptance remains a separate gate.
- Run existing provider tests, all Backend regressions and real private storage;
  mock default remains honest and cannot publish a real report.
- Run full and production npm audit; retain failures. Baseline cross-spawn
  critical is a separate open remediation, not fixed or waived by DR-002.
- No font/dependency/backend provider change until this review is approved.

Approval of DR-002 does not approve an Android chart/PDF dependency, paid service,
production retention, destructive cleanup or claims of PDF/A/HIPAA compliance.

## Post-install evidence — 2026-12-05

Pinned install completed with ignore-scripts; clean `npm ci --ignore-scripts
--no-audit` in an isolated workspace and a PDF from that clean install PASS.
Compared to `2cd3eb0`, no existing locked version/integrity changed or was removed.
Thirteen added packages, all MIT with no new install hook:
pdfkit 0.21.0, @types/pdfkit 0.17.7, fontkit 3.0.0, @noble/ciphers 2.4.0,
@noble/hashes 2.4.0, brotli 2.2.0, dfa 2.0.0, fflate 0.8.3, linebreak 2.1.0,
png-js 3.0.0, restructure 3.0.2, unicode-properties 2.0.2, unicode-trie 3.0.0.
Noto Sans 2.015 unmodified full Regular/Bold TTFs, OFL and hash manifest are bundled.

Windows/Node 24 local lint/types/build, full Backend regression, multi-page PDF,
embedded font/ToUnicode/Vietnamese glyph coverage, abort/overflow/missing-font and
real private-storage MIME/length/SHA round trip PASS. Local `.env` enables pdfkit;
default/example remains mock. Distribution must include backend/assets/fonts
alongside backend/dist. Linux/hosted workflow and independent Android PDF viewer
remain NOT VERIFIED, as does PDF/A conformance.

Full audit: 18 moderate, 2 high, 1 critical; production: one critical cross-spawn
7.0.6. Audit of the baseline lockfile reports the same advisory package set and
counts. No new PDF package advisory reported; this does not waive existing
advisories or certify dependency safety. Keep the CI audit gate. Complete evidence
and Android checks: [handoff](../../development/backend-phase-8-handoff.md).
