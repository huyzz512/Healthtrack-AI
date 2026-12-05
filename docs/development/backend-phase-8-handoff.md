# Backend Phase 8 — Dashboard, Analytics & Reports

Ngày 05/12/2026. Baseline Backend: `2cd3eb0`; tài liệu này mô tả các commit Phase 8.
Nhánh đã cập nhật commit Android `21263fd` của cộng sự trước khi push Phase 8;
thay đổi Android không trùng tệp Backend đã kiểm thử. **Backend đã triển khai và kiểm thử local; Android và nghiệm
thu chung chưa xác minh.** Chưa có bằng chứng hosted CI cho thay đổi này.

Người dùng xác nhận cả hai owner đã duyệt toàn bộ CCR-010 / DB-P8-001 / ADR-011 /
DR-002, bao gồm dependency/font/PDF local và tạo, áp dụng migration local sau test.
Xem [gói đã duyệt](phase-8-proposal.md),
[contract chi tiết](../governance/contract-changes/CCR-010-analytics-reports.md),
[OpenAPI](../api/openapi.json) và
[fixture Android](../../backend/test/fixtures/phase8-contract.json).

## Chức năng bàn giao

Tất cả đường dẫn dưới `/api/v1`, Bearer phiên sống, ownership trên server,
`Cache-Control: no-store`, envelope hiện hành; không trả storage key/public URL.

| API | Kết quả |
|---|---|
| GET `/dashboard?date=YYYY-MM-DD&timezone=IANA` | Một ngày, nguồn USER_INPUT tường minh; tối đa 10 goal ACTIVE mới nhất |
| GET `/analytics/options` | Section, metric/unit, nguồn đã biết, coverage, giới hạn và capability |
| POST `/analytics/query` | Summary và bucket ngày cho section/nguồn được chọn; HTTP 200, không cần key |
| POST `/reports` | HTTP 202; persist REQUESTED và attempt, UUID Idempotency-Key |
| GET `/reports` | Lịch sử riêng, page/pageSize và status tùy chọn |
| GET `/reports/{id}` | Trạng thái, version, dataAsOf, lỗi, metadata file khả dụng |
| POST `/reports/{id}/retry` | HTTP 202; FAILED, expectedVersion và UUID key; grant phiên mới |
| GET `/reports/{id}/content` | PDF riêng tư, attachment; kiểm MIME/length/SHA trước trả byte |

Query gồm `startDate`, `endDate`, `timezone`, `sections`; thêm source tương ứng
chỉ khi chọn BODY_METRICS/VITAL_SIGNS/ACTIVITY/SLEEP, và `goalIds` chỉ khi GOALS.
Source là USER_INPUT hoặc HEALTH_CONNECT với connectionId/sourceApp chính xác.
Sleep chỉ nhận HC; không tự chọn app/connection hoặc trộn nguồn. Report có thêm
`includeAiSummary:false` bắt buộc. Ví dụ tối thiểu:

```json
{
  "startDate": "2026-12-01",
  "endDate": "2026-12-05",
  "timezone": "Asia/Ho_Chi_Minh",
  "sections": ["NUTRITION", "MOOD"],
  "includeAiSummary": false
}
```

Body/vitals dùng mean/min/max/latest theo quan sát; BP giữ cặp, BMI không cộng
và không đoán từ HC weight/height độc lập. HC heart rate giữ sample time ns,
raw bounds CCR-008 và observation mean, không time weighting. Kcal ăn là tổng
explicit của entry, không nhân portion. Mood dùng tần suất nhãn/latest, không
điểm số. Activity dùng đúng union/scalar/conflict CCR-009; sleep là elapsed union,
không đánh giá chất lượng ngủ. Goal giữ timezone/revision/source của chính goal,
khử kỳ WEEKLY trùng; tỷ lệ đạt trong PDF chỉ lấy kỳ AVAILABLE làm mẫu số.

Missing, PARTIAL, CONFLICTED và SOURCE_UNAVAILABLE giữ null; không biến thành 0.
Ngày tương lai OUTSIDE_RANGE. Có exactValue dạng tử/mẫu chuỗi và HALF_UP 2 chữ số.
Mỗi query tối đa 366 ngày, 10 goal, 100.000 bản ghi ứng viên, 100.000 quan sát
chuẩn hóa và 3.660 kỳ goal. Vượt giới hạn trả 422, không cắt trang rồi cộng thiếu.
Lỗi nguồn độc lập dùng savepoint và trạng thái section rõ ràng; mất DB là 503.

## PDF, worker và cấu hình

Worker poll 1 giây, một job đồng thời mỗi process; queue/attempt nằm PostgreSQL.
SKIP LOCKED, version/generation/lease nonce ngăn nhận trùng hoặc worker cũ publish.
Lease tối đa 60 giây, bị chặn bởi hạn access token gốc. Không lưu token. Kiểm
account/session trước đọc, trước upload và trước READY; download kiểm lại sau I/O.
Lỗi/lease hết hạn được đánh FAILED, cần retry tường minh với phiên hiện hành.
Retry có thể chụp dữ liệu mới hơn và cập nhật dataAsOf.

Model aggregate chỉ ở bộ nhớ. Renderer/storage chạy ngoài transaction; database
chỉ lưu lựa chọn, attempt và metadata. Thiếu toàn bộ dữ liệu → REPORT_NO_DATA;
lỗi đọc nguồn → REPORT_SOURCE_UNAVAILABLE, không xuất PDF thiếu phần một cách im lặng.
Mock không được READY. File READY bất biến; key riêng theo owner/report/attempt.
Object đã ghi nhưng publication thất bại được giữ riêng để kiểm tra; không purge.

PDFKit 0.21.0 / types 0.17.7, Noto Sans 2.015 Regular/Bold và OFL/manifest có hash
trong `backend/assets/fonts`. Template cố định, bảng/biểu đồ số thật, tiếng Việt,
nguồn/unit/time/asOf/trạng thái thiếu dữ liệu và nhãn giới hạn. Không đưa contact,
food name, note, file y tế hoặc AI vào model. Giới hạn 100 trang / 10.000.000 byte.
Default vẫn mock; `.env` local đã bật pdfkit theo approval, không commit secrets.
Khi đóng gói, giữ `backend/dist` và `backend/assets/fonts` cùng cấu trúc tương đối;
copy cả manifest, hai TTF và OFL. Không lấy font từ máy chạy hoặc tải font khi render.

Create/retry tối đa 3 lần/account/phút, kể cả replay; 429 có Retry-After. Queue
tối đa 10 REQUESTED/GENERATING/account. Limiter hiện ở bộ nhớ mỗi process, cùng
phạm vi local monolith; restart làm mới cửa sổ. Chưa chứng minh giới hạn toàn cụm
nhiều replica; production cần review shared limiter riêng trước khi scale.

## Bằng chứng Backend local

| Kiểm tra | Kết quả |
|---|---|
| Lint / typecheck / build / npm test | PASS; 290 Jest trong 20 suite |
| Tám suite PostgreSQL/storage cũ | 163 PASS, không skip |
| Phase 8 PostgreSQL + storage thật | 32 PASS, không skip |
| Tổng kiểm thử | **485 PASS** |
| Prisma format/validate, migration rehearsal | PASS; legacy Report bốn status, mọi cột cũ và µs giữ nguyên |
| Migration local | `20261205040000_analytics_reports` applied; 9 migrations; 36 bảng domain |
| Bảo toàn dữ liệu local | Count/fingerprint của toàn bộ 35 bảng cũ giữ nguyên; không reset/drop/purge |
| Migration status / Prisma diff | PASS; hiện hành, zero drift |
| OpenAPI generate/check và compatibility | PASS; 8 operation mới; 0 path/schema cũ thay đổi ngữ nghĩa |
| Real AppModule health/Swagger/private routes/provider/storage | PASS |
| PDF thực tế | PASS nhiều trang, embedded font/ToUnicode/Vietnamese glyph coverage; private Silo bytes/MIME/SHA round trip |
| Dependency | npm ci riêng với lockfile và ignore-scripts + clean-install PDF smoke PASS; 13 package mới, không đổi/xóa package cũ, không install hook mới |

Ca tích hợp gồm savepoint phục hồi sau SQL lỗi, giới hạn record/sample, nguồn app
khác không trộn, sample đúng biên ngày, overlap heart conflict, grant hết hạn/
thu hồi, replay/lost ACK/CAS, hai claimers, lease recovery/stale attempt, worker
poll/shutdown, rollback create/READY, file hỏng, lỗi renderer/storage, legacy read,
parser/log redaction và FK/check constraints. Các suite cũ vẫn giữ expectations.

Lệnh kiểm chứng từ `backend/`:

```text
npm run lint
npm run typecheck
npm test
npm run build
npm exec prisma -- format
npm run prisma:validate
npm exec prisma -- migrate status
npm exec prisma -- migrate diff --from-config-datasource --to-schema prisma/schema.prisma --exit-code
npm run openapi:check
npm run integration:verify
node scripts/verify-phase8.mjs
npm run test:phase8:integration
```

Các suite cũ: `test:auth:integration`, `test:phase2:integration`, `test:phase2:storage`,
`test:phase3:integration`, `test:phase4:integration`, `test:phase5:integration`,
`test:phase6:integration`, `test:activity:integration`. Integration suite tạo schema
và object tổng hợp riêng, giữ lại để kiểm tra, không chạy trên dữ liệu người dùng.
PDF tổng hợp để cộng sự mở thử được tạo ở `tmp/phase8-synthetic-report.pdf` khi
chạy suite Phase 8; artifact/log/fingerprint chứa trong tmp bị Git ignore.

## Điều kiện E2E bàn giao Android

1. Cùng commit với Backend, regenerate DTO theo OpenAPI/fixture, build/unit/lint.
   Không dùng thiết bị ngoại vi cho luồng USER_INPUT; HC test là luồng nguồn riêng.
2. Tài khoản mới, đăng ký/đăng nhập, nhập body/vitals/workout/food/mood/goal. Mở
   dashboard đúng ngày/timezone; đối chiếu từng số/unit/source với entry gốc.
3. Chọn 7/30 ngày/custom; kiểm ngày thiếu dữ liệu, zero có thật, tương lai, lỗi
   nguồn, DST và nguồn manual/HC khác nhau. UI không vẽ đường nối qua null hoặc
   cộng daily mean để thay summary. Goal giữ timezone/kỳ/revision riêng.
4. Tạo báo cáo với key giữ nguyên khi retry mạng; poll REQUESTED/GENERATING tới
   READY/FAILED, không tạo job từ GET. Mất ACK không tạo báo cáo mới. Hiển thị
   REPORT_NO_DATA, nguồn lỗi, provider lỗi, 429/Retry-After và queue full rõ ràng.
5. Retry FAILED dùng key mới cho thao tác mới và expectedVersion hiện hành; khi
   chỉ gửi lại cùng thao tác giữ key/body. READY không retry/chỉnh lựa chọn.
   Tôn trọng dataAsOf thay vì hứa retry tái tạo snapshot lịch sử cũ.
6. Tải qua Bearer API content; mở PDF trên điện thoại, kiểm nhiều trang/tiếng Việt,
   chart/table/source/time và chia sẻ qua FileProvider/quyền tạm. Cache nội bộ
   riêng; không lưu token/storage key trong tên file/log hoặc tạo public URL.
7. Ngắt mạng khi POST/poll/download rồi nối lại; tôn trọng idempotency, hash và
   state. Đăng xuất/hết access token khi queued/generating/download không tiếp tục
   dùng grant cũ. Phiên mới phải retry FAILED tường minh khi thích hợp.
8. Đổi tài khoản; lịch sử, cache, download, deep link, background state và viewer
   không lộ báo cáo tài khoản trước. ID connection/goal/report khác owner trả 404.

## Gate còn mở

Android implementation, build/unit/lint, phone PDF viewer/PdfRenderer/FileProvider,
offline/account-switch và fresh-session E2E: **NOT VERIFIED trong lượt Backend này**.
PDF đã kiểm cấu trúc/font/bytes, chưa được validator độc lập hoặc Android viewer
xác nhận; không tuyên bố PDF/A. Hosted workflow mới/Linux: NOT VERIFIED.

Audit full: 18 moderate + 2 high + 1 critical (21 node báo lỗi); production:
1 critical `cross-spawn@7.0.6`. So sánh lockfile baseline `2cd3eb0` cho cùng tập
package advisory/count; không có advisory mới báo trên 13 package thêm bởi PDF.
Blocker cũ chưa sửa/miễn trừ; CI giữ gate npm audit, chưa được coi green. Chi tiết
dependency/font/license: [DR-002](../governance/dependency-reviews/DR-002-phase8-pdf-renderer.md).
Production deploy, shared limiter, retention/OQ-005 và xóa orphan cần scope/review
riêng. AI summary, so sánh kỳ, đính kèm hồ sơ y tế và Phase 9 chưa triển khai.
