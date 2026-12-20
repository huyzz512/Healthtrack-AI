# Bàn giao thành viên 2 — Backend

Ngày: 12/12/2026. Phạm vi được người dùng xác nhận: **giữ Backend hiện có; API AI/OTP thật sẽ gắn sau**.

## Phần Android thành viên 1 đã chỉnh

- Phân tích: biểu đồ đường/cột bằng Compose Canvas, chọn một ngày bằng chạm hoặc nút trước/sau, khoảng 7/30 ngày và ngày tùy chọn; giới hạn 366 ngày theo CCR-010.
- Chọn nhóm, nguồn và tối đa 10 mục tiêu rõ ràng; trường không liên quan bị loại khỏi request. Không gộp nguồn Health Connect với nhập tay.
- Dữ liệu thiếu/xung đột không biến thành 0; tâm trạng hiển thị tần suất từng nhãn, không chấm điểm. Giá trị phân số `exactValue` làm tròn HALF_UP khi hiển thị.
- Báo cáo dùng cùng bộ chọn với Phân tích, gửi `includeAiSummary=false` như hợp đồng; đọc khoảng ngày từ `report.query`; phân trang lịch sử, thử lại có `expectedVersion`, theo dõi trạng thái khi màn đang mở (tối đa hai phút mỗi phiên hiển thị).
- Mở PDF qua FileProvider đã có hoặc lưu bằng trình chọn tệp Android. Tải có giới hạn/MIME/chữ ký qua cơ chế cache riêng hiện có; không dùng URL công khai và không thêm quyền lưu trữ rộng.
- Màn Giấc ngủ mở phân tích SLEEP và liên kết tới Health Connect để kết nối/đồng bộ; người dùng tự chọn nguồn. Chưa triển khai ghi giấc ngủ thủ công vì CCR-010 chỉ chấp nhận Health Connect.
- Vận động: thay ô nhập mã enum bằng lựa chọn tiếng Việt; sửa payload nguồn khi tạo mục tiêu (không gửi `supportedGoalTypes`, `coverage`, `connectionStatus` hoặc các trường mô tả khác); giữ biểu mẫu khi lưu lỗi.
- Cẩm nang được mở từ Phân tích. Bỏ UI Foundation không còn tham chiếu; giữ nguyên schema/bảng LocalHealthEntry và dữ liệu cũ để tránh tự ý migration/xóa dữ liệu.
- Build release phải có URL HTTPS `/api/v1/` được cấu hình rõ, không thể đóng gói URL `api.invalid` mặc định.

Các chỉnh sửa này dùng API hiện hành; không chỉnh Backend, OpenAPI, shared enums, xác thực, AI consent, đơn vị hoặc cách đồng bộ Health Connect. Không thêm dependency.

## Việc cần thành viên 2 thực hiện

| Ưu tiên | Việc | Tiêu chí bàn giao lại |
|---|---|---|
| P0 | Cấu hình AI thật ở provider adapter Backend theo CCR-011/DR-003 | Có quota, request GENERAL và PERSONALIZED thành công, timeout/429 được ánh xạ theo hợp đồng; không đưa key vào Android; vẫn yêu cầu consent và preview dữ liệu cá nhân |
| P0 | OTP qua nhà cung cấp thật | Đăng ký/xác minh nếu được bật, gửi lại, quên mật khẩu, hết hạn và giới hạn lượt hoạt động đúng; không tiết lộ OTP trong HTTP/log; không dùng mã bỏ qua cố định trong app |
| P0 | HTTPS staging + PostgreSQL + storage private | Bàn giao base URL kết thúc `/api/v1/`, health/Swagger, bản migration, tài khoản thử tổng hợp; các khóa chỉ cấu hình ở server, không gửi qua tài liệu này |
| P1 | PDF renderer/worker thật | `realPdfEnabled=true`, font tiếng Việt, REQUESTED→GENERATING→READY; kiểm tra FAILED/retry, `REPORT_NO_DATA`, hết quyền worker và tải lại bằng phiên hiện tại |
| P1 | Kiểm thử tích hợp lại với Android mới | Payload tùy chọn nhóm/nguồn/mục tiêu, 366 ngày, phân trang báo cáo, lỗi API và khóa idempotency sau mất phản hồi; không yêu cầu Android đoán trường mới |
| P1 | Chốt thiết kế ghi giấc ngủ thủ công với thành viên 1 | Mở contract change và có duyệt của cả hai trước khi thêm API/schema/enum hoặc cho SLEEP nhận USER_INPUT |
| P2 | Bộ ngưỡng cảnh báo mặc định/phân cấp | Chốt OQ-007 với căn cứ nghiệp vụ trước; Android hiện chỉ giữ ngưỡng INFO người dùng cấu hình, không tự suy diễn ngưỡng y tế |
| P2 | CSDL thực phẩm/gợi ý vận động thật | Chốt OQ-008, provenance, đơn vị, giới hạn và provider; hiện nhập calo thủ công và gợi ý vận động mẫu được giữ rõ nhãn |
| P2 | Retention, vận hành nhiều replica | Chốt OQ-005, lưu trữ/xóa dữ liệu và rate limit dùng chung theo quy trình; không tự chạy purge/reset |

## Đề xuất contract change cho giấc ngủ — CHƯA DUYỆT

Mẫu theo [collaboration-rules.md](../governance/collaboration-rules.md). Đây là yêu cầu thiết kế, chưa là API đã phát hành.

```text
UC/Feature: Ghi và xem giấc ngủ nhập tay trên Android
Type: NON-BREAKING dự kiến; cần hai bên đánh giá tương thích
Current contract: CCR-008 nhập SLEEP từ Health Connect; CCR-010 chỉ cho sleepSource HEALTH_CONNECT,
                  thời lượng elapsedMinutes; chưa có CRUD giấc ngủ nhập tay/chất lượng ngủ.
Proposed contract: Hai bên chốt endpoint/DTO, khoảng bắt đầu-kết thúc, múi giờ,
                   quality có cần hay không, enum và lỗi; tách provenance nhập tay/Health Connect.
                   Không mặc định coi lịch nhắc đi ngủ là giấc ngủ thực tế.
Reason: Bản đánh giá đề nghị ghi giấc ngủ không phụ thuộc thiết bị/provider.
Backend impact: Module/interface, validation, ownership, idempotency/version,
                schema/migration và phép tổng hợp Analytics/Reports nếu được duyệt.
Android impact: Form có giờ/ngày, validation, lịch sử/sửa/xóa nhập tay,
                nguồn rõ ràng, loading/empty/error/offline và kiểm thử múi giờ.
Migration: Chưa chốt; cần tài liệu và phê duyệt trước.
Backward compatibility: Không sửa/xóa/ghi đè bản nhập Health Connect; giữ client cũ hoạt động.
Tests required: Qua đêm, DST, chồng lấn nguồn, trùng request, quyền sở hữu,
                ngày trống, version conflict, offline retry và báo cáo.
Backend approval: PENDING
Android approval: PENDING
```

Sau khi duyệt, cập nhật integration contract, changelog, OpenAPI, mocks và tests cùng nhau. Chưa được dùng các trường/path chưa chốt để nối UI.

## Việc phối hợp, không thuộc riêng Backend

- Đồng bộ Health Connect nền/change-token: thành viên 1 phụ trách Android; hai bên phải duyệt semantics đồng bộ/idempotency, quyền nền và dependency WorkManager trước khi thay đổi. Chưa thêm dependency hoặc xin quyền nền trong lần sửa này.
- Kiểm thử điện thoại Android API 31/33/34 trở lên: thông báo, exact alarm, Doze, reboot, quyền Health Connect, ngắt/kết nối lại và đổi tài khoản. Thành viên 1 thực hiện phần thiết bị, thành viên 2 quan sát API/server.
- Kiểm tra hồ sơ y tế: upload/mở PDF/ảnh, mất mạng/lặp request; nhật ký dinh dưỡng/tâm trạng: offline queue và đồng bộ lại. Không dùng dữ liệu bệnh nhân thật cho demo.
- OCR đơn thuốc, nhận diện món ăn/mã vạch, QR chia sẻ và widget là đề xuất mở rộng trong bản đánh giá; chưa có hợp đồng/phê duyệt để triển khai trong lần này.

## Cách cấu hình khi có server thật

Từ `android/`, dùng property hoặc biến môi trường hiện có:

```powershell
.\gradlew.bat assembleDebug -PhealthtrackApiBaseUrl=https://your-api-host/api/v1/
.\gradlew.bat assembleRelease -PhealthtrackApiBaseUrl=https://your-api-host/api/v1/
```

`your-api-host` là ví dụ, cần thay hostname thực. Release còn cần signing/quy trình phát hành phù hợp. Debug local mặc định `http://127.0.0.1:3001/api/v1/`; khi cắm thiết bị dùng `adb reverse tcp:3001 tcp:3001` như cấu hình hiện tại. AI/OTP key không cấu hình trong Gradle/Android.

## Xác nhận kiểm thử

Xem [báo cáo Android](android-review-completion-2026-12-12.md). Không dùng số test Backend từ các phase trước làm bằng chứng kiểm thử cho thay đổi Android này.
