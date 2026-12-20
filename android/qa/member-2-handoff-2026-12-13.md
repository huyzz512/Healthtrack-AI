# Bàn giao Thành viên 2 — cập nhật sau khi bật provider thật (13/12/2026)

## Trạng thái mới nhất

Backend đã được khởi động lại để nạp env mới: health 200/database connected,
`realProviderConfigured=true`, `realPdfEnabled=true`. Các mục AI/PDF chưa bật
trong [báo cáo trước](live-validation-2026-12-13.md) đã được xử lý bằng cấu hình;
đó là kết quả lịch sử, không còn là trạng thái hiện tại.

OpenAI đã trả lời thật ở GENERAL và HEALTH_CONTEXT; lịch sử lưu/đọc được,
gửi tiếp cùng cuộc trò chuyện và chia sẻ lượt trước đều thành công. PDF tạo
mới và thử lại từ lỗi provider cũ đều READY; tải riêng tư và lưu từ Android được.

## 1. Tóm tắt cá nhân thật còn bị hạn mức dự án chặn

- Chuỗi kiểm thử Android tạo được cuộc trò chuyện PERSONAL_SUMMARY riêng sau
  khi đổi chế độ, nhưng gửi câu hỏi trả **429 AI_BUDGET_EXCEEDED** trước dispatch.
- Hai bước trước đó trong cùng chuỗi đã PASS: HEALTH_CONTEXT lần đầu tạo 2
  tin nhắn/version 3; lần tiếp theo chia sẻ lịch sử tạo 4 tin nhắn/version 5.
- Đây là giới hạn đã công bố, không phải khóa API sai: [hợp đồng API](../../docs/api/integration-contract.md)
  quy định dự trù **0,25 USD/lượt**, trần **1 USD/ngày UTC**, **10 USD/tháng**.
  Phần dự trù vẫn được giữ sau dispatch dù có usage, tối đa 4 lượt thật/ngày
  và 40 lượt/tháng cho dự án. Số dự trù này không phải hóa đơn OpenAI thực tế.
- Bốn lượt đã dispatch trong lượt kiểm tra này: một GENERAL qua API, một
  HEALTH_CONTEXT qua UI để tái hiện lỗi, hai HEALTH_CONTEXT trên APK đã sửa.
  PERSONAL_SUMMARY là yêu cầu tiếp theo và bị từ chối đúng hạn mức.
- Giữ nguyên các giới hạn đã duyệt. Cần kiểm tra tiếp câu trả lời PERSONAL_SUMMARY
  khi cửa sổ ngân sách được làm mới. Nếu muốn nhiều lượt hơn, Backend/Android cần
  xem xét và phê duyệt lại chính sách budget/billing reconciliation theo quy trình hợp đồng.
- Android đã sửa thông báo để phân biệt ngân sách, tốc độ và công suất AI;
  không hiển thị các mã 429 này thành lỗi kết nối chung.

## 2. Các lỗi Android đã xử lý, không cần Backend đổi hợp đồng

- Lấy version cuộc trò chuyện từ GET conversation sau lượt hoàn tất, thay cho
  tự cộng 1. Server có cập nhật cả lúc nhận và lúc hoàn tất, nên cách cũ khiến
  lượt gửi tiếp theo trả RESOURCE_VERSION_CONFLICT.
- Đổi chế độ xóa liên kết conversation/preview cũ và bỏ chia sẻ các lượt trước;
  chọn lại chế độ đang dùng giữ nguyên câu trả lời.
- Khi đọc version bị lỗi mạng sau khi có câu trả lời, giữ câu trả lời và lấy lại
  version trước lượt gửi tiếp theo.
- Timeout đọc/call Android đã được chỉnh để không kết thúc trước deadline AI
  30 giây trong hợp đồng.

## 3. Ngoài phạm vi hoặc cần thiết bị khác

- **OTP gửi mã thật: bỏ qua theo yêu cầu người dùng.** Không đọc OTP từ DB/log,
  không bỏ qua xác thực. OTP provider hiện vẫn mock.
- Health Connect chưa có provider phù hợp/dữ liệu thiết bị đeo trên LDPlayer
  API 28. Đồng bộ thật và giấc ngủ vẫn **NOT VERIFIED**; giữ nguyên trạng thái
  chưa đồng bộ, không tạo dữ liệu nhập giả thay thế.
- Quyền thông báo Android 13+, exact alarm Android 12+, Doze và reboot cần
  thiết bị phù hợp để nghiệm thu riêng.
- Tóm tắt AI trong báo cáo và AI đọc tài liệu y tế vẫn không được contract hiện
  tại hỗ trợ; Android tôn trọng capability, API từ chối yêu cầu không hỗ trợ.

Không phát hiện lỗi phân quyền hoặc PDF worker trong các tình huống đã chạy.
Không sửa backend, env, DTO/enum dùng chung hoặc dependency trong lượt này.

Chi tiết lượt kiểm tra mới: [báo cáo provider thật](live-enabled-validation-2026-12-13.md).
