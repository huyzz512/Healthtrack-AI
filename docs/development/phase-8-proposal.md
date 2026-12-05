# Phase 8 — Dashboard, Analytics & Reports / UC-19–20

Ngày: 05/12/2026 (Asia/Saigon). Baseline: `2cd3eb0`.
Trạng thái: **APPROVED — BACKEND ĐÃ TRIỂN KHAI/KIỂM THỬ LOCAL; ANDROID CHỜ NGHIỆM THU**.
Người dùng xác nhận “Cả hai đã duyệt toàn bộ, gồm dependency/PDF và migration local”
cho CCR-010 / DB-P8-001 / ADR-011 / DR-002, bao gồm tám API, worker phân quyền,
PDFKit/types/font cố định, bật PDF local và migration local sau kiểm thử.

Người dùng giao “triển khai phase 8”. Roadmap gọi Phase 8 là Dashboard,
Analytics & Reports; không đổi tên các hồ sơ Health Connect/Activity đã duyệt.
Backend là workstream hiện tại, Android do cộng sự thực hiện.

## Nguồn và khoảng trống đã xác minh

Đã đối chiếu UC-19/20 từ BA được duyệt:
`C:/Users/nhath/Downloads/HealthTrack_AI_Hoan_thien_phan_tich_v0.2.docx`, SHA-256
`6167C1C9C82B300ED130390AFB275631114F45AFC68DFE4E2F830DEECEC84380`.
Roadmap DOCX ở root có SHA-256
`E4AE8864673E1212BF49AE838CF198BCDC8E1F1FDAE284903743482CDDAFB0FB`.
Checksum trùng lần rà soát trước. Roadmap không tự cấp approval cho API/database.

- AnalyticsModule và ReportsModule còn rỗng; chưa có API thống kê/báo cáo.
- Body Metrics, Vitals, Nutrition, Mood, Activity và Health Sync đã có application
  service nhưng cần interface đọc aggregate theo cùng authorization scope.
- ReportStatus đã có REQUESTED/GENERATING/READY/FAILED. Bảng Report thiếu cấu hình
  query, retry/version, attempt/lease, metadata kiểm tra tệp và authorization deadline.
- PDF_RENDERER đang trỏ MockPdfRenderer; bytes placeholder không phải bằng chứng
  xuất báo cáo thật. PDF_PROVIDER hiện chỉ chấp nhận mock.
- Preflight local chỉ đọc: localhost/healthtrack/public có tám migration đã áp
  dụng; reports có 0 dòng, 0 storageKey, 0 GENERATING. Không in payload/credential.
- Audit baseline còn critical cross-spawn. Không dùng Phase 8 để bỏ audit gate
  hoặc tự sửa dependency ngoài hồ sơ được duyệt.

## Gói đề xuất để duyệt

| Hồ sơ | Nội dung cần duyệt |
|---|---|
| [CCR-010](../governance/contract-changes/CCR-010-analytics-reports.md) | Tám API; DTO, nguồn/đơn vị/thời gian/null, lỗi, retry, tải file và Android |
| [DB-P8-001](../database/proposals/DB-P8-001-report-generation.md) | Metadata Report, bảng attempt/lease cùng owner; tạo và apply migration local sau test |
| [ADR-011](../architecture/decisions/ADR-011-analytics-private-reports.md) | Aggregate qua interface, snapshot trong bộ nhớ, durable jobs, session expiry và private storage |
| [DR-002](../governance/dependency-reviews/DR-002-phase8-pdf-renderer.md) | PDFKit 0.21.0, types 0.17.7, font Noto Sans 2.015/OFL và cấu hình pdfkit |

Approval CCR-008/009 không bao gồm gói này. Quy tắc repository yêu cầu hai owner
duyệt contract, architecture/security/privacy/database/dependency trước implementation.
Trước approval, bước chuẩn bị không tạo migration hoặc thêm dependency. Approval
đã được xác nhận ở đầu tài liệu; implementation hiện có trong bản bàn giao bên dưới.

## Người dùng sẽ có gì sau Backend + Android

1. Dashboard tổng quan trong ngày; mỗi section có loading/empty/unavailable,
   source/unit rõ, deep link tới màn chi tiết. Không bịa điểm sức khỏe.
2. Chọn 7/30 ngày hoặc tùy chỉnh, tối đa 366 ngày lịch, cùng IANA timezone.
   Xem cân nặng/chiều cao/BMI, vitals, hoạt động, dinh dưỡng, mood, mục tiêu;
   dữ liệu sleep từ HC khi có nguồn phù hợp. Backend trả series ngày và summary;
   Android vẽ biểu đồ bằng nền tảng sẵn có hoặc review chart dependency riêng.
3. Chọn một nguồn cho từng nhóm cần nguồn, tách manual/HC/app/connection;
   lỗi một nguồn có nhãn riêng. Không nội suy, gộp chuỗi sai đơn vị hoặc thay null bằng 0.
4. Chọn section, tạo PDF thật bằng renderer local; theo dõi trạng thái, retry
   FAILED, xem/tải/chia sẻ bằng cơ chế Android. File có thời gian, đơn vị, nguồn,
   cách tổng hợp, trạng thái thiếu dữ liệu và giới hạn của báo cáo ứng dụng.

AI summary, medical-file embedding, smart-alert content chưa có implementation
được duyệt tương ứng nên không được đưa vào Phase 8. includeAiSummary chỉ nhận
false; không gọi AI, suy luận bệnh, kê đơn hoặc trộn kcal ăn vào/kcal tập. So sánh
hai kỳ là alternative “nếu được bật” trong BA và được hoãn rõ ở gói đầu này.
Không cần đồng hồ để nghiệm thu nguồn USER_INPUT.

## Thứ tự triển khai sau approval

| Mốc | Backend | Android / nghiệm thu |
|---|---|---|
| A | Duyệt CCR/DB/ADR/DR; fixture; migration rehearsal; dependency/license/lock review | Duyệt DTO/source/null/status/retry/download |
| B | Export các read interface có authorization; exact aggregate, timezone, limits và dashboard | Dashboard, options, query, biểu đồ, empty/error/provenance |
| C | Report repository/worker, grant/lease/fencing, private PDF renderer/storage | Create/poll/list/detail/retry, tải/xem PDF |
| D | Full regression, PDF và real-storage tests; migration local sau PASS; OpenAPI/CI/handoff | Build/unit/lint, phone PDF viewer/FileProvider/offline/account switch |

Không query bảng module khác, không renderer/storage I/O trong transaction.
Không phát hành OpenAPI/fixtures nháp như contract đã duyệt. Không đổi Android
implementation của cộng sự. Migration chỉ additive; không reset/purge/backfill
legacy hoặc tự xóa object người dùng. OQ-005 retention/production vẫn mở.

## Ma trận nghiệm thu bắt buộc

| ID | Bằng chứng cần có |
|---|---|
| P8-01 | Đúng owner và phiên sống trên tám API; nguồn/goal ID khác chủ trả 404; private errors/logs/parser/no-store |
| P8-02 | Date range/IANA/DST/23–25h/whole-day skip/year bounds/UTC nanoseconds; không chọn timezone server ngầm |
| P8-03 | Body/vitals mean/min/max/latest theo từng field và đúng unit; BMI không cộng, BP không tách cặp, HC samples không bị tính hai lần |
| P8-04 | Activity theo một nguồn, duration union/scalar crossing/conflict; thiếu coverage không thành 0; sleep elapsed không bị gọi là chất lượng ngủ |
| P8-05 | Kcal ăn là tổng explicit, không nhân portion; mood tần suất/nhãn không chấm điểm; note/food name không vào context PDF |
| P8-06 | Goal periods/revision/source/timezone bất biến; mẫu số tỷ lệ chỉ gồm kỳ AVAILABLE; no-data không thành thất bại |
| P8-07 | Query lỗi một section giữ trạng thái rõ; DB/session failure không bị đổi thành NO_DATA; vượt budget không cắt số liệu |
| P8-08 | POST/retry idempotency/lost ACK/CAS; state machine; concurrent claim; crash/restart/lease expiry; stale worker không publish |
| P8-09 | Thu hồi/expired session trước đọc, sau render và trước READY/download; rollback không để READY giả |
| P8-10 | PDF thật nhiều trang/tiếng Việt/font, provenance/unit/time/asOf, không AI/tài liệu/PII ngoài lựa chọn; mock không được READY |
| P8-11 | Private Silo round-trip bytes/SHA256/MIME, download owner-only, missing/corrupt object, không public URL/path/storage credentials |
| P8-12 | Report legacy nguyên cột/enum/status/time, child FK/unique/check, count/fingerprint trước/sau; tám migration cũ nguyên vẹn |
| P8-13 | Lint/typecheck/test/build/Prisma/OpenAPI; mọi suite PostgreSQL/storage cũ; npm audit gate giữ nguyên |
| P8-14 | Android UI không biến null thành zero; cùng commit; fresh-session E2E, PDF mở được, FileProvider, cache riêng và đổi tài khoản |

## Kết quả bước chuẩn bị trước approval (lịch sử)

Đã đọc nguồn, xác minh checksum/code/provider/schema, tra cứu dependency chính
thức và kiểm tra metadata database local. Chưa sửa runtime/API đã phát hành,
Prisma/schema, dependency/lockfile, .env hoặc Android. Chưa tạo/apply migration.
Lint/typecheck/build/tests/PDF/Android/device của Phase 8: **NOT VERIFIED**.
431 PASS của Activity là baseline trước Phase 8, không phải evidence feature mới.

- [x] Người dùng chọn Phase 8 / UC-19–20.
- [x] Backend + Android duyệt CCR-010.
- [x] Duyệt DB-P8-001/ADR-011, security/privacy/worker grant/legacy/private files.
- [x] Duyệt DR-002, font/license và bật PDF_PROVIDER=pdfkit ở local.
- [x] Duyệt tạo và áp dụng migration local sau kiểm thử; không production.
- [x] Triển khai Backend và lập bàn giao Android; nghiệm thu chung riêng.

## Kết quả sau triển khai — 05/12/2026

[Bàn giao Backend Phase 8](backend-phase-8-handoff.md) ghi đầy đủ API, test,
migration, dependency và checklist Android. Tám API, aggregate theo nguồn và PDF
thật đã chạy; 290 Jest + 163 PostgreSQL/storage cũ + 32 integration Phase 8 =
**485 PASS**, không skip. Lint/typecheck/build, Prisma format/validate, OpenAPI và
health/Swagger/private provider/storage đều PASS. Migration local đã áp dụng,
chín migration hiện hành, zero drift; toàn bộ 35 bảng cũ giữ count/fingerprint.
Default PDF vẫn mock, local đã bật pdfkit theo approval; không đổi Android.

Ma trận P8-01–13 có bằng chứng Backend trong handoff, với gate audit còn mở.
P8-14 và PDF viewer độc lập/Android/device/hosted Linux: **NOT VERIFIED**.
CI giữ audit gate: production vẫn có critical cross-spawn từ baseline, không
được miễn trừ bởi approval này. Không tuyên bố production readiness hay Phase 9.
