# Bàn giao & Đề nghị phối hợp gửi Thành viên 2 — Backend

> **Ngày lập**: 20/12/2026  
> **Người gửi**: Đại (Thành viên 1 — Phụ trách Android, UI/UX, MVVM/Navigation, tài liệu UI & kiến trúc Android)  
> **Người nhận**: Thành viên 2 — Phụ trách Backend (NestJS, REST API, Database/ERD, Authentication/Phân quyền, hạ tầng Staging, tài liệu API/ERD/kiến trúc Backend)  
> **Tài liệu liên quan trước đó**: [member-2-backend-handoff-2026-12-12.md](member-2-backend-handoff-2026-12-12.md)

Tài liệu này tổng hợp toàn bộ các hạng mục **không thuộc phạm vi Android của Thành viên 1** — bao gồm: (1) Phần việc thuộc trách nhiệm riêng của **Thành viên 2 (Backend)** và (2) Phần việc **Phối hợp 2 thành viên** (hợp đồng CCR, câu hỏi mở OQ, kiểm thử tích hợp & nghiệm thu chung) được rà soát trên toàn bộ mã nguồn tính đến ngày 20/12/2026.

---

## Phần 1: Công việc thuộc trách nhiệm riêng của Thành viên 2 (Backend)

| Ưu tiên | Hạng mục | Thực trạng hiện tại | Yêu cầu bàn giao & Tiêu chí nghiệm thu |
|---|---|---|---|
| **P0** | **Tích hợp nhà cung cấp OTP thật (`OQ-002`)** | Đăng ký, xác minh liên hệ và quên/đặt lại mật khẩu đang chạy mock OTP; chưa có gửi Email/SMS thật. | Chọn & cấu hình provider Email/SMS thật ở Backend adapter; hoạt động đủ các luồng đăng ký (`required`/`optional`), gửi lại OTP, quên/đặt lại mật khẩu, hết hạn, cooldown & giới hạn sai lượt; **không** lộ mã OTP trong HTTP response hoặc log; **không** hardcode mã bypass trong app. |
| **P0** | **Vận hành AI thật & điều chỉnh chính sách hạn mức (`OQ-003`, `OQ-013`)** | Phase 9 đã chạy được OpenAI local cho `GENERAL` và `HEALTH_CONTEXT`, nhưng cơ chế giữ chỗ `$0.25/lượt` không hoàn lại phần dư khiến giới hạn `$1/ngày` bị chặn cứng sau **4 lượt/ngày** (làm luồng `PERSONAL_SUMMARY` bị `429 AI_BUDGET_EXCEEDED`). | Xác nhận tài khoản/quota OpenAI ổn định cho demo & staging; chốt cơ chế đối soát chi phí thực tế (hoặc điều chỉnh trần reservation/daily cap qua CCR-011/DR-003 nếu cần hơn 4 lượt/ngày cho buổi demo); đảm bảo mapping timeout/429 đúng hợp đồng; giữ toàn bộ API key ở server. |
| **P0** | **Triển khai HTTPS Staging + PostgreSQL + Object Storage Private (`OQ-004`, `OQ-010`)** | Android release build đã có cổng `validateReleaseApi` bắt buộc URL `https://<host>/api/v1/` (chặn `api.invalid`), nhưng chưa có môi trường staging thật để kiểm thử bản Release. | Triển khai server staging có HTTPS, PostgreSQL 18.7 (đã apply đủ 11 migrations), S3-compatible private bucket; bật `realPdfEnabled=true` kèm font tiếng Việt (Noto Sans); bàn giao URL `/api/v1/`, trạng thái `/health`, tài khoản thử tổng hợp (không gửi mật khẩu/secret trong file git). |
| **P1** | **Xác minh PDF Renderer/Worker thật trên Staging** | Đã chạy được local PDFKit (`REQUESTED → GENERATING → READY`), nhưng chưa xác minh trên môi trường staging thật, đặc biệt các ca lỗi. | Kiểm tra trên staging: sinh PDF tiếng Việt không lỗi font, trạng thái `FAILED` + retry với `expectedVersion`, mã lỗi `REPORT_NO_DATA`, thu hồi quyền khi hết lease worker, và tải PDF qua phiên xác thực (không dùng public URL). |
| **P1** | **Kiểm thử hồi quy Backend với payload Android mới** | Android đã nâng cấp phần Phân tích/Báo cáo (366 ngày, lọc rõ section/source/tối đa 10 mục tiêu, phân trang lịch sử) và sắp nối thêm CRUD Workout/Goal/AI Conversation đã có sẵn ở Backend. | Chạy lại bộ tích hợp cho các luồng: `PATCH/DELETE /workouts/:id`, `GET /activity-goals/:id/revisions`, `GET /activity/summary`, `GET/DELETE /ai/conversations`, `GET /ai/conversations/:id/messages`, `POST /auth/logout` (`scope=ALL`), lost-ACK idempotency và phân trang báo cáo. |
| **P1** | **Cập nhật tài liệu Governance & Tài liệu Đồ án phần Backend** | `docs/governance/contract-changelog.md` đang **thiếu mục CCR-012** (dừng ở CCR-011); `docs/governance/project-status.md` dừng ở 07/12/2026. | Bổ sung CCR-012 vào `contract-changelog.md`; cập nhật `project-status.md` sau khi merge nhánh; hoàn thiện bộ tài liệu đồ án phần Backend (ERD đầy đủ 46 bảng, danh mục REST API / Swagger, kiến trúc modular monolith & bảo mật server). |
| **P2** | **Chính sách lưu trữ, xoá dữ liệu & dọn rác object (`OQ-005`)** | Hồ sơ y tế & báo cáo mới chỉ soft-delete; chưa có cơ chế retention/purge cho file mồ côi trên S3, lịch sử AI mã hoá, audit log. | Đề xuất & xin duyệt chính sách retention/cleanup an toàn (không tự ý purge/reset DB khi chưa phê duyệt). |
| **P2** | **Hardening đa replica, backup ngoài máy & audit dev-tree** | Rate-limit auth/report hiện lưu in-memory theo process; restore test Phase 11 chạy cùng máy local; full npm audit còn 18 cảnh báo mức moderate (dev tree). | Thiết kế rate-limit dùng chung & `trust proxy` nếu triển khai >1 replica; diễn tập backup/restore ngoài máy; theo dõi vá các cảnh báo dev-tree khi có bản cập nhật tương thích. |

---

## Phần 2: Công việc cần Phối hợp 2 thành viên (Contract, Thiết kế & Nghiệm thu chung)

### 2.1. Các Hợp đồng (CCR) & Câu hỏi mở (OQ) cần hai bên cùng chốt

| Hạng mục | Trạng thái | Việc cần thống nhất giữa Thành viên 1 & Thành viên 2 |
|---|---|---|
| **CCR-002 (Auth & Session)** | `Android approval PENDING` | Hoàn tất review chéo và xác nhận nghiệm thu chung sau khi chạy đủ luồng Auth + OTP thật + đăng xuất đa thiết bị (`scope=ALL`). |
| **CCR-012 (Smart Alerts) & `OQ-007`** | Đã chạy mức `INFO` cá nhân; `OQ-007 OPEN` | Chốt nghiệm thu chung cho phần ngưỡng cá nhân hiện có. Nếu đồ án muốn nâng cấp lên **bộ ngưỡng y tế mặc định / phân cấp `WARNING`–`CRITICAL`**, cần chốt căn cứ nghiệp vụ (`OQ-007`) và mở CCR bổ sung; Android hiện không tự suy diễn ngưỡng y tế. |
| **CCR mới: Ghi giấc ngủ thủ công** *(Đề xuất chưa duyệt)* | **CHƯA DUYỆT** (`Backend PENDING`, `Android PENDING`) | Hiện `SLEEP` chỉ lấy từ Health Connect (CCR-008/CCR-010). Cần hai bên chốt: endpoint/DTO CRUD giấc ngủ nhập tay, khoảng `start–end` qua đêm & DST, trường chất lượng giấc ngủ (nếu có), tách provenance `USER_INPUT` vs `HEALTH_CONNECT`, migration và mở rộng `sleepSource` trong Analytics/Reports. *(Mẫu CCR chi tiết giữ nguyên theo [member-2-backend-handoff-2026-12-12.md](member-2-backend-handoff-2026-12-12.md)).* |
| **Đồng bộ Health Connect nền & Change Token** | Chưa duyệt CCR/DR | Hiện mới là đồng bộ foreground theo snapshot 30 ngày. Nếu nâng cấp sang đồng bộ tăng dần (Changes API) + chạy nền (WorkManager), hai bên cần chốt: semantics change-token/xoá bản ghi, idempotency, quyền nền Android và Dependency Review cho `work-runtime-ktx`. |
| **CSDL thực phẩm & Gợi ý vận động thật (`OQ-008`)** | Đang hoãn (Dinh dưỡng nhập kcal thủ công; Gợi ý vận động là `MOCK`) | Chốt có giữ nguyên phạm vi đồ án (nhập tay + gợi ý `MOCK` gắn nhãn rõ) hay mở CCR/DR tích hợp dữ liệu thực phẩm/quy tắc gợi ý thật. |
| **Tóm tắt AI trong Báo cáo PDF (`includeAiSummary`)** | Đang khoá `false` theo CCR-010 | Backend đã hỗ trợ consent `AI_REPORT_SUMMARY`, nhưng CCR-010 đang yêu cầu `includeAiSummary=false`. Nếu muốn bật khi demo, cần mở cập nhật hợp đồng rõ ràng trước khi mở trên UI Android. |
| **Đề xuất mở rộng ngoài phạm vi hiện tại** | Chưa duyệt | OCR đơn thuốc, nhận diện món ăn/mã vạch, QR chia sẻ hồ sơ, Widget màn hình chính — chỉ triển khai nếu mở CCR/ADR mới. |

### 2.2. Các cổng Kiểm thử Tích hợp & Nghiệm thu chung (Hiện đang `NOT VERIFIED`)

Hai thành viên cần phối hợp chạy (Thành viên 1 thao tác trên thiết bị Android thật/Staging, Thành viên 2 quan sát API/log/DB):

1. **Hợp nhất Git & CI xanh chung**: Sau khi Thành viên 1 commit/push các bản sửa Android mới nhất, hai bên merge về nhánh tích hợp và xác nhận toàn bộ workflow `.github/workflows/foundation-ci.yml` (cả Backend lẫn Android) đều **PASS**.
2. **Luồng E2E-01 một phiên mới hoàn chỉnh**: Tạo tài khoản mới → đăng ký/xác minh → đăng nhập → thêm chỉ số cơ thể → uống nước → cập nhật hồ sơ sức khoẻ → tạo nhắc nhở → khởi động lại app → Thành viên 2 đối chiếu dữ liệu lưu đúng trong PostgreSQL.
3. **Hồ sơ y tế & File riêng tư (FILE-01..03)**: Upload PDF/JPG/PNG thật từ UI Android, thử file quá dung lượng/sai MIME, ngắt mạng giữa chừng rồi thử lại (idempotency), kiểm tra tài khoản khác bị chặn `404` và đăng xuất xoá sạch cache cục bộ.
4. **Mạng chập chờn, Xung đột phiên bản & Cô lập tài khoản (NET-01..03, AUTH-01..03)**:
   - Xếp hàng offline → tắt mở app → đồng bộ lại không trùng bản ghi.
   - Sửa đồng thời cùng 1 bản ghi để kiểm tra xử lý `409 Conflict` (`expectedVersion`).
   - Thu hồi phiên từ xa (`scope=ALL`), kiểm tra refresh 401 đồng thời và đổi giữa 2 tài khoản trên cùng 1 máy.
5. **Kiểm thử Smart Alerts End-to-End**: Tạo quy tắc → nhập chỉ số vượt ngưỡng → nhận cảnh báo → xác nhận/bỏ qua → sửa/xoá chỉ số nguồn → kiểm tra trạng thái `INVALIDATED` và che dữ liệu `evidence=null` trên cả API lẫn UI.
6. **Kiểm thử AI Assistant đầy đủ 3 chế độ trên môi trường có quota**: Chạy trọn `GENERAL`, `HEALTH_CONTEXT`, và `PERSONAL_SUMMARY` (trước đây bước 3 bị chặn `429`), xác nhận chất lượng câu trả lời tiếng Việt, giới hạn từ chối chẩn đoán y khoa và đối soát chi phí thực.
7. **Kiểm thử thiết bị Android thật API 31/33/34+**: Thành viên 1 thực hiện trên máy thật (Exact Alarm API 31+, quyền thông báo API 33+, Doze, Reboot, Health Connect thật 6 loại dữ liệu + Giấc ngủ, ngắt/kết nối lại); Thành viên 2 kiểm tra log sync batch, provenance và kết quả tổng hợp Analytics/Reports phía server.
8. **Nghiệm thu bản Release APK trên Staging HTTPS**: Build APK release ký số trỏ vào `https://<staging-host>/api/v1/` do Thành viên 2 cung cấp và chạy lại bộ smoke test chuẩn bị cho buổi Demo/Thuyết trình.

---

## Phần 3: Tóm tắt phần Thành viên 1 (Android) đang tự xử lý (không cần chờ Backend)

Để Thành viên 2 nắm tiến độ phối hợp, các hạng mục sau thuộc toàn quyền Android và sẽ do Thành viên 1 thực hiện song song:
- Tắt mặc định chế độ Mock Demo (`ProductMock.ENABLED`) khi khởi chạy app.
- Vá lỗi cô lập tài khoản (`ACCOUNT_ID` khi đổi tài khoản, huỷ alarm khi đăng xuất, đưa `RemindersViewModel` vào phạm vi tài khoản, xử lý lỗi mạng khi đăng xuất).
- Vá lỗi offline queue Smart Alerts, lỗi hiển thị câu trả lời ngắn ở AI Assistant, mã lỗi contract ở Health Connect và kênh thông báo im lặng/bộ lọc `APPOINTMENT` ở Reminders.
- Nối giao diện cho các API Backend **đã triển khai sẵn** (sửa/xoá workout, lịch sử/chỉnh sửa mục tiêu, danh sách & luồng hội thoại AI, đăng xuất tất cả thiết bị).
- Nâng cấp UI/UX (sửa lỗi tương phản Dark Mode, gom 185+ chuỗi hardcode vào `strings.xml`, Accessibility, vuốt ngang biểu đồ, Material 3 DatePicker, cập nhật màn Today).
- Tái cấu trúc Clean Architecture (giảm `JsonObject` ở `PhaseApi`, bổ sung unit test cho `smartalerts`/`healthconnect`/`journals`, thêm `data_extraction_rules`, `signingConfigs`, cập nhật tài liệu kiến trúc/UI Android).
