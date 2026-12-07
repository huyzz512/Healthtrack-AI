# Bàn giao Backend Phase 10 — Smart Alerts / UC-11

Ngày 07/12/2026. Baseline Git trước Phase 10: `2203e38`.
**BACKEND IMPLEMENTED AND VERIFIED LOCALLY; ANDROID REVIEW/JOINT ACCEPTANCE PENDING.**

Người dùng chọn hướng sản phẩm (D-039), sau đó giao “triển khai backend phase 10”
và “tiếp tục” sau gói CCR-012 / DB-P10-001 / ADR-013 (D-040). Chỉ ghi nhận ủy
quyền triển khai Backend; không suy ra cộng sự Android đã review hoặc có chuyên
gia phê duyệt ngưỡng y tế. Đây là phạm vi UC-11 ban đầu, không phải toàn UC-11.

## Chức năng đã có

- 8 API riêng tư: options, tạo/list/sửa/xóa mềm rule, list/detail/cập nhật trạng
  thái alert. [CCR-012](../governance/contract-changes/CCR-012-smart-alerts.md),
  [OpenAPI](../api/openapi.json), [fixture Android](../../backend/test/fixtures/phase10-contract.json).
- Sáu trường sinh hiệu nhập tay, giữ đơn vị/precision CCR-004. Người dùng tự đặt
  ít nhất một cận; không có số mặc định y khoa. Rule tạo ở trạng thái disabled.
  So sánh `< lower` / `> upper`; bằng cận và thiếu dữ liệu không tạo alert.
- INFO + nhãn tham khảo, giá trị/đơn vị/ngưỡng, sourceId/sourceVersion,
  measuredAt/evaluatedAt và ruleVersion. Không kết luận bệnh hoặc sức khỏe an toàn.
- Đánh giá source mới/sửa/xóa qua hàng đợi PostgreSQL bền vững. Vitals ghi nguồn
  và enqueue/invalidate trong cùng transaction. Dùng account advisory lock sẵn
  có cho source writes, rule writes và evaluator; không query bảng Vitals trực
  tiếp từ smart-alerts. Hook đi qua AlertSourceSink/AlertsCoreModule.
- Worker mỗi giây, tối đa 20 job/lượt; lease 30 giây, tối đa 5 attempts, retry
  lỗi sau 5 giây. Crash sau claim được recover theo lease; token cũ không publish.
  Queue/audit/log chỉ có metadata cần thiết, không raw payload hoặc token.
- Freshness và cooldown đều 24 giờ theo UTC/server; không backfill trước khi
  bật/sửa cận rule, không giả định 10 phút nghỉ hoặc đo liên tục. Cooldown lưu
  theo rule, kể cả khi notificationsEnabled=false; ack/dismiss không reset nó.
- Source sửa/xóa, rule đổi cận/tắt/xóa hoặc evidence hết freshness vô hiệu hóa
  alert. Xóa source che evidence trong mọi API/replay, kể cả đã invalidated.
  Bản snapshot nội bộ vẫn lưu để audit; không hứa purge/backup erasure (OQ-005).
- Tắt notifications xóa notificationEligibleAt của alert cũ, giữ validity và
  history; bật lại không gửi bù. Thông báo Android/local và quyền thiết bị do
  cộng sự triển khai. Backend chưa thêm push transport/notification delivery.
- CAS + Idempotency-Key cho mọi write mới. Receipt chỉ lưu resource identity và
  digest; replay trả resource hiện hành để không khôi phục trạng thái/evidence
  đã xóa. Delete thành công replay 204; resource đã xóa trả 404 ở operation khác.

Tự động đánh giá phục vụ rule đã bật của tài khoản ACTIVE; không cần phiên app
đang mở. Logout thu hồi khả năng đọc/ghi của phiên, không tự tắt rule theo dõi.
Account disabled/deleted không publish job. Không gọi AI trong Phase 10.

## Kết quả kiểm tra

| Kiểm tra | Kết quả |
|---|---|
| Jest, 23 suites (gồm policy Phase 10) | 340 PASS |
| Contract Phase 10, chạy bổ sung sau tạo fixture | 4 PASS |
| Toàn bộ 11 suite PostgreSQL/storage, gồm 26 ca Phase 10 | 254 PASS |
| Tổng tự động | **598 PASS**, không fail hoặc skip |
| Lint, typecheck, build, Prisma format/generate/validate | PASS |
| So sánh OpenAPI với HEAD | Không đổi path/schema cũ; thêm 8 operation |
| Health/Swagger thật, OpenAPI drift, Prisma schema diff | PASS; zero drift |
| Migration local | Đã apply `20261207090000_smart_alerts`; đủ 11 migration |
| Bảo toàn local | Count/fingerprint của toàn bộ 39 bảng dữ liệu cũ giữ nguyên |
| Legacy rehearsal | Giữ nguyên alert CRITICAL cũ, nội dung và timestamp microsecond; không tự chuyển thành v1 |
| Dependency/lockfile/Android | Không đổi |

Log full regression tại `tmp/phase10/postgres-regression.log` (ignored). Test tạo
schema riêng, giữ lại để kiểm tra; không reset hoặc xóa dữ liệu người dùng.
Migration bổ sung 7 bảng và nullable metadata cho alert cũ; public có 46 bảng dữ
liệu sau migration, không tính `_prisma_migrations`.

Audit lần này **NOT VERIFIED**: npm registry không truy cập được trong sandbox;
yêu cầu chạy có quyền mạng bị hệ thống duyệt tự động từ chối thực thi do workspace
hết credit cho approval review. Không phải kết luận lệnh không an toàn. Không
thay dependency hoặc bỏ audit gate; blocker cross-spawn được ghi trước vẫn mở.
Hosted CI, Android/device/joint acceptance và production: **NOT VERIFIED**.

## Việc cộng sự Android cần làm

1. Dùng options/disclosure và fixture, không mặc định bật rule hoặc điền số như
   khuyến nghị. Editor theo unit/precision và giới hạn kỹ thuật của CCR-004.
2. Tạo disabled rồi PATCH enable với version/policy hiện hành; dùng UUID key
   giữ nguyên cho retry cùng thao tác. 409 yêu cầu reload/reconcile, không ghi đè.
3. UI hiển thị INFO, tham khảo, evidence và timestamps. INVALIDATED khác với
   ACKNOWLEDGED/DISMISSED; không diễn giải thành đã khỏi hoặc sức khỏe bình thường.
4. Source đã xóa trả evidence=null. Xử lý 404 do owner/deleted và stale deep link;
   không dùng snapshot local cũ để hiện lại dữ liệu đã bị server che.
5. Notification chỉ xét alert còn VALID, còn mới, có notificationEligibleAt và
   người dùng cấp quyền. Nội dung lock screen chung, dedup account+alertId;
   đổi tài khoản xóa state/cache/notification của account cũ. Không cam kết
   nhận nền hoặc hủy notification tức thời khi thiết bị đang offline.
6. Chạy full E2E cùng SHA: tạo/bật rule -> ghi số đo -> nhận alert -> ack/dismiss;
   sửa/xóa nguồn -> invalidation/masking; tắt/bật rule và notifications;
   offline/lost ACK/concurrency/đổi account và quyền notification.

Ngoài phạm vi: Health Connect alert, BMI/body, missed reminders/goals, baseline
cá nhân, AFib, medical defaults/WARNING/CRITICAL, emergency monitoring và push.
OQ-007 vẫn chặn các quy tắc y tế; nguồn hãng khác không thay chuyên gia review.

## Lệnh kiểm tra

Từ `backend/`: `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test`,
`npm.cmd run build`, `npm.cmd run test:phase10:integration`,
`npm.cmd run openapi:check`, `npm.cmd run integration:verify`,
`npm.cmd exec prisma -- validate`, `npm.cmd exec prisma -- migrate status`.
Các suite PostgreSQL/storage cũ vẫn giữ nguyên. CI thêm suite Phase 10; không có
API call tính phí, migration reset hoặc cleanup tự động.
