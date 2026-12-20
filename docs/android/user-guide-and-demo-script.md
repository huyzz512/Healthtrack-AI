# Hướng dẫn sử dụng & Kịch bản Demo Bảo vệ Đồ án (Android — HealthTrack AI)

> **Tác giả**: Đại (Thành viên 1 — Android & UI/UX)  
> **Cập nhật**: 20/12/2026

---

## Phần 1: Trả lời câu hỏi trọng tâm của Hội đồng

### *"App HealthTrack AI của em có gì hơn / khác biệt gì so với Samsung Health, Google Fit, MyFitnessPal hay các app theo dõi sức khoẻ trên thị trường?"*

1. **Hợp nhất đa miền trên một nền tảng thay vì phân mảnh 5–6 app riêng**:
   - Thay vì phải cài riêng app đếm calo, app uống nước, app nhắc uống thuốc, app ghi huyết áp và thư mục lưu đơn thuốc, HealthTrack AI gom trọn **Sinh tồn · Cơ thể · Dinh dưỡng · Tâm trạng · Vận động · Mục tiêu · Nhắc lịch · Hồ sơ y tế · Cảnh báo · Báo cáo PDF · AI** vào một dòng dữ liệu thống nhất.
2. **Trợ lý AI cá nhân hoá NHƯNG kiểm soát quyền riêng tư minh bạch (Privacy-First AI Copilot)**:
   - Dùng ChatGPT bên ngoài phải tự copy số liệu và không kiểm soát được dữ liệu gửi đi; các app sức khoẻ phổ thông lại chưa có AI hiểu ngữ cảnh cá nhân.
   - HealthTrack AI yêu cầu **đồng ý rõ ràng (Consent)**, cho người dùng **tự tick chọn nhóm dữ liệu & khoảng ngày (7/14/30 ngày)**, **xem trước gói dữ liệu tóm tắt (Data Preview)** trước khi gửi AI, và **không bao giờ tự đọc hồ sơ bệnh án gốc**.
3. **Sẵn sàng mang đi khám bác sĩ (Doctor-Visit Ready)**:
   - Hiển thị **Thẻ Y tế Khẩn cấp (Medical ID)** gồm Nhóm máu, Dị ứng, Thuốc đang dùng, Tiền sử bệnh ngay ở màn Hồ sơ.
   - Xuất **Báo cáo PDF tiếng Việt 1 chạm** theo gói khám (Khám tổng quát 30 ngày, Theo dõi sinh tồn 14 ngày, Dinh dưỡng & Vận động 30 ngày), lưu trữ trên private storage, mở/lưu an toàn qua `FileProvider`.
4. **Trung thực dữ liệu & Bảo toàn nguồn gốc (Strict Provenance)**:
   - Không trộn lẫn số liệu nhập tay (`USER_INPUT`) với đồng hồ/Health Connect (`HEALTH_CONNECT`), không tự biến ngày thiếu dữ liệu thành `0` làm méo biểu đồ, và **tự động vô hiệu hoá cảnh báo** nếu người dùng sửa/xoá chỉ số nhập nhầm.
5. **Chủ động nhắc hành động thay vì chỉ "lưu sổ"**:
   - **Bản tin Hành động Hôm nay** ngay trên màn Tổng quan biến số liệu thành hành động 1 chạm (`+250 ml` nước, ghi buổi tập, cập nhật Medical ID), kết hợp **cảnh báo ngưỡng cá nhân tức thì** ngay khi vừa nhập chỉ số sinh tồn.

---

## Phần 2: Hướng dẫn sử dụng nhanh cho người dùng

1. **Đăng nhập / Đăng ký**: Mở app → vào thẳng màn hình thật (không qua màn demo giả) → đăng nhập bằng Email hoặc SĐT; có thể đăng xuất thiết bị hiện tại hoặc **Đăng xuất tất cả thiết bị** trong mục Tài khoản.
2. **Tab Tổng quan (Home)**:
   - Xem **Bản tin "Hôm nay cần chú ý gì?"** và bấm thực hiện nhanh (`+250 ml` nước, mở mục tiêu, cập nhật hồ sơ).
   - Bấm nút **+** ở góc trên để mở **Quick-Add** (thêm nước, cân nặng/BMI, bữa ăn, tâm trạng, sinh tồn, vận động, cảnh báo).
3. **Tab Hôm nay (Today)**:
   - Chọn ngày trên thanh lịch tuần, xem tiến độ nước + tổng kcal bữa ăn và dòng thời gian chi tiết trong ngày.
4. **Tab Phân tích (Analytics)**:
   - Chọn khoảng ngày (7/30 ngày hoặc tuỳ chọn tối đa 366 ngày), chọn nhóm dữ liệu và nguồn rõ ràng.
   - **Chạm hoặc vuốt ngang trực tiếp trên biểu đồ** để xem giá trị từng ngày; đọc thẻ **Góc nhìn mô tả** (tỷ lệ ngày có dữ liệu, khoảng dao động, so sánh nửa sau so với nửa đầu).
5. **Tab Hồ sơ (Profile)**:
   - Xem **Thẻ Y tế Khẩn cấp (Medical ID)**; truy cập nhanh Hồ sơ sức khoẻ, Hồ sơ y tế (upload/xem PDF, ảnh), Nhắc lịch sức khoẻ (4 loại: Uống nước, Giấc ngủ, Thuốc, Lịch hẹn), Cảnh báo thông minh, Báo cáo PDF và chuyển giao diện **Sáng / Tối / Theo hệ thống**.
6. **Trợ lý AI (AI Health Copilot)**:
   - Chọn chế độ **Hỏi đáp chung**, **Dựa trên dữ liệu sức khoẻ**, hoặc **Tóm tắt cá nhân**.
   - Với chế độ cá nhân: chọn nhóm dữ liệu + số ngày → cấp quyền đồng ý → bấm **Xem trước dữ liệu** → chọn câu hỏi gợi ý hoặc nhập câu hỏi → theo dõi toàn bộ **luồng chat đa lượt** và quản lý danh sách **Hội thoại đã lưu**.

---

## Phần 3: Kịch bản Demo 5 phút ăn điểm trước Hội đồng

| Thời lượng | Màn hình & Thao tác | Điểm nhấn kỹ thuật & giá trị cần nói với Hội đồng |
|---|---|---|
| **0:00 – 0:45** | **Đăng nhập → Tab Tổng quan** | Nhấn mạnh JWT lưu mã hoá AES-256-GCM (Keystore), tự refresh khi 401. Chỉ ngay **Bản tin Hành động Hôm nay**: bấm `+250 ml` nước thấy tiến độ cập nhật & chúc mừng khi đạt mục tiêu. |
| **0:45 – 1:45** | **Vòng khép kín Sinh tồn → Cảnh báo thông minh** | Vào *Cảnh báo thông minh* đặt ngưỡng nhịp tim cá nhân (vd: trên `110 bpm`) → sang *Dấu hiệu sinh tồn* nhập `125 bpm` → **banner cảnh báo hiện tức thì** ngay trên màn Sinh tồn → bấm *Xem cảnh báo* để xem bằng chứng và xác nhận. |
| **1:45 – 2:45** | **Phân tích & Biểu đồ tương tác + Vận động** | Mở *Phân tích*, **vuốt ngang trên biểu đồ** để Hội đồng thấy tương tác mượt & thẻ so sánh nửa sau/nửa đầu, đồng thời chỉ rõ ngày thiếu dữ liệu bị ngắt đoạn (không bịa `0`). Vào *Vận động* minh hoạ tổng kết 7 ngày, sửa/xoá buổi tập và lịch sử mục tiêu. |
| **2:45 – 3:45** | **Trợ lý AI Health Copilot (Privacy-First)** | Chuyển sang chế độ *Dựa trên dữ liệu sức khoẻ* → tick chọn `Sinh tồn` + `Dinh dưỡng` (14 ngày) → cấp quyền → bấm **Xem trước dữ liệu** để chứng minh minh bạch quyền riêng tư → hỏi 1 câu gợi ý → mở lại danh sách *Hội thoại đã lưu*. |
| **3:45 – 5:00** | **Thẻ Y tế Khẩn cấp & Gói PDF Đi khám + Dark Mode** | Mở tab *Hồ sơ*: giới thiệu **Thẻ Y tế Khẩn cấp (Nhóm máu, Dị ứng, Thuốc đang dùng)** → bấm **Xuất PDF đi khám** → chọn preset 1 chạm *Khám tổng quát (30 ngày)* → tạo & mở file PDF tiếng Việt qua `FileProvider` riêng tư → bật nhanh **Dark Mode** ngay ở Hồ sơ để chứng minh UI/UX đồng nhất. |
