# Báo cáo Đánh giá Toàn diện UI/UX & QA — Ứng dụng Android HealthTrack AI

> **Phạm vi:** Kiểm thử thực tế toàn bộ ứng dụng Android (`com.healthtrackai.app`, bản build debug hiện tại) chạy trực tiếp trên giả lập LDPlayer (`emulator-5554`, `1080×1920`, `480 dpi`, Android 9 / API 28), kết nối backend cục bộ (`localhost:3001`, dữ liệu 14 ngày mô phỏng cho tài khoản `minhquan.nguyen@gmail.com` — Nguyễn Minh Quân, `AI_REAL_ENABLED=false`, không gọi dịch vụ trả phí).
>
> **Nguyên tắc lập báo cáo:** Toàn bộ phát hiện dưới đây đều được kiểm chứng bằng cách thao tác trực tiếp qua `adb` và quan sát bằng mắt thường trên hơn 60 ảnh chụp màn hình thực tế. Không sửa code trong đợt này. Các màn hình hoặc kịch bản chưa thể kiểm chứng trọn vẹn trên giả lập được liệt kê minh bạch ở **Mục 6**.

---

## 1. Tóm tắt điều hành & Danh mục kiểm thử

### 1.1. Ba chân dung người dùng đánh giá
1. **Bác Hùng (60 tuổi, mắt kém):** Thường bật cỡ chữ hệ thống lớn (150%–200%), cần độ tương phản cao, vùng bấm rộng ≥ 48 dp, ít bước ẩn, không hiểu thuật ngữ tiếng Anh hay từ ngữ kỹ thuật (`API`, `Backend`, `JSON`, `provenance`).
2. **Chị Lan (35 tuổi, người mới dùng lần đầu, không rành công nghệ):** Cần biết ngay mỗi màn hình dùng để làm gì, hướng dẫn trực quan khi dữ liệu trống, lý do nút bị mờ, và văn phong gần gũi, tạo cảm giác tin cậy như sản phẩm y tế–sức khỏe thương mại.
3. **Anh Minh (28 tuổi, người dùng hằng ngày muốn nhập thật nhanh):** Cần thao tác 1–2 chạm để ghi nước, bữa ăn, nhịp tim, buổi tập; phản hồi tức thì; số liệu đồng bộ nhất quán giữa các màn hình; không bị che nút hay ép cuộn qua quá nhiều khối phụ.

### 1.2. Danh sách toàn bộ màn hình / luồng từ mã điều hướng (`HealthTrackNavHost.kt`)

| Nhóm | Route / Màn hình | Trạng thái kiểm thử thực tế |
|---|---|---|
| Root Tabs | `Tổng quan` (`overview`) | Đã kiểm tra (Có dữ liệu, Trống/Chưa đăng nhập, Ngoại tuyến, Chế độ tối, Cỡ chữ 200%, Cuộn đầu–giữa–cuối) |
| Root Tabs | `Hôm nay` (`today`) | Đã kiểm tra (Có dữ liệu, Đang tải, Ngày tương lai/Trống, Chế độ tối, Giảm chuyển động, Cuộn đầu–cuối) |
| Root Tabs | `Phân tích` (`insights`) | Đã kiểm tra (Xu hướng, Tương quan thói quen, Biểu đồ, Chế độ sáng) |
| Root Tabs | `Cẩm nang sức khỏe` (`health-guide`) | Đã kiểm tra (Mở từ tab Phân tích) |
| Root Tabs | `Hồ sơ` (`profile`) | Đã kiểm tra (Đầu–giữa–cuối, Chế độ tối, Cỡ chữ 200%) |
| Auth & Account | `Đăng nhập` (`auth` — Login) | Đã kiểm tra (Trống, Lỗi bỏ trống, Đăng nhập thật) |
| Auth & Account | `Quên mật khẩu` (`auth` — Forgot Step 1 & Step 2) | Đã kiểm tra (Bước nhập email + Bước nhập mã 6 số đặt lại mật khẩu) |
| Auth & Account | `Đăng ký` (`auth` — Register) | **CHƯA kiểm tra được** (xem Mục 6) |
| Auth & Account | `Tài khoản` (`account`) | Đã kiểm tra (Đầu–cuối, Đăng xuất, Khối Xuất dữ liệu & Xóa tài khoản; chưa bấm xóa thật) |
| Overlay | `Ghi nhanh sức khỏe` (`QuickAddSheet`) | Đã kiểm tra |
| Overlay | `Trợ lý AI` (`AiAssistantBubble` — Popup, Tùy chọn, Toàn màn hình) | Đã kiểm tra (UI/điều hướng; chưa gửi lượt hỏi trả phí OpenAI) |
| Detail | `Dinh dưỡng` (`detail/nutrition`) + Dialog `Ghi bữa ăn` | Đã kiểm tra (Đầu–giữa–cuối, Màn hình nhỏ 320dp, Xoay ngang, Form trống, Thử bấm Lưu rỗng) |
| Detail | `Bữa ăn từ ảnh` (`MealPhotoRoute`) | Đã kiểm tra giao diện & phần xin đồng ý (chưa gọi OpenAI nhận diện ảnh) |
| Detail | `Dấu hiệu sinh tồn` (`detail/vitals`) + Dialog `Thêm dấu hiệu sinh tồn` + Chi tiết bản ghi | Đã kiểm tra (Đầu–cuối, Xem chi tiết, Mở form nhập, Nhập số vô lý `999`) |
| Detail | `Chỉ số cơ thể` (`detail/body-metrics`) | Đã kiểm tra |
| Detail | `Tâm trạng` (`detail/mood`) | Đã kiểm tra (Đầu–cuối) |
| Detail | `Hoạt động & mục tiêu` (`detail/activity`) | Đã kiểm tra (Đầu–giữa–cuối; chưa mở hộp thoại đếm giờ Guided Workout) |
| Detail | `Hồ sơ sức khỏe` (`detail/health-profile`) | Đã kiểm tra (Đầu–cuối) |
| Detail | `Hồ sơ y tế` (`detail/medical-records`) | Đã kiểm tra (1 tệp PDF đã lưu) |
| Detail | `Nhắc nhở` (`detail/reminders`) | Đã kiểm tra (Đầu–cuối) |
| Detail | `Cảnh báo theo dõi` (`detail/smart-alerts`) | Đã kiểm tra |
| Detail | `Báo cáo sức khỏe` (`detail/reports`) | Đã kiểm tra — **phát hiện treo tải vô hạn** |
| Detail | `Health Connect` (`detail/health-connect`) | Đã kiểm tra (Trạng thái chưa cài đặt trên Android 9) |
| Detail | `Giấc ngủ` (`detail/sleep`) | **CHƯA kiểm tra được** màn chi tiết riêng (chỉ thấy thẻ trống trên Tổng quan) |

> **Thư mục gốc ảnh chụp bằng chứng:** `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\` (và một số ảnh phiên đăng nhập trước đó trong `...\scratch\`). Các đường dẫn ảnh bên dưới ghi đầy đủ đường dẫn tuyệt đối để đối chiếu trực tiếp.

---

## 2. Chi tiết các phát hiện theo mức độ & nhóm màn hình

> **Quy ước nhãn:**
> - `[Lỗi chức năng/UX]`: Sai luồng, mất/sai dữ liệu, lỗi kiểm tra hợp lệ, thuật ngữ khó hiểu hoặc gây nhầm lẫn thao tác (quan sát thực tế).
> - `[Lỗi hiển thị UI]`: Che chữ, đè nút, cắt nội dung, vỡ bố cục, thiếu tương phản, định dạng lệch chuẩn (quan sát thực tế).
> - `[Góp ý thẩm mỹ]`: Nhận xét nâng tầm cảm giác thương mại, hài hòa màu sắc, biểu tượng và cảm nhận thị giác (ý kiến chuyên gia UI/UX).

---

### 2.1. Lỗi toàn ứng dụng (Cross-app / Hệ thống)

#### F-01. `[Lỗi hiển thị UI]` Nút nổi Trợ lý AI (FAB) che trực tiếp nội dung và nút hành động chính trên hầu hết các màn hình
- **Màn hình:** Toàn bộ 4 tab gốc (`Tổng quan`, `Hôm nay`, `Phân tích`, `Hồ sơ`) và hầu hết màn hình chi tiết (`Dinh dưỡng`, `Tâm trạng`, `Hoạt động`, `Hồ sơ sức khỏe`, `Nhắc nhở`, `Cảnh báo theo dõi`, `Báo cáo sức khỏe`, `Health Connect`).
- **Ảnh chụp:**
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\18_nutrition_top.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\24_mood_top.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\93_activity_bottom_real.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\92_health_connect_top.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\15_profile_top.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\59_offline_overview.png`
- **Các bước tái hiện:** Mở bất kỳ màn hình chi tiết nào có nút CTA gắn đáy (như `Dinh dưỡng`, `Tâm trạng`, `Hoạt động`) hoặc cuộn `Hồ sơ` / `Health Connect` / `Cảnh báo theo dõi`.
- **Ảnh hưởng tới:** Cả 3 nhóm người dùng (đặc biệt Bác Hùng dễ bấm nhầm mở AI khi định bấm nút lưu/thêm, như đã xảy ra thực tế trong lúc kiểm thử tự động).
- **Mức độ:** **Nghiêm trọng**
- **Chi tiết quan sát:**
  - Ở các màn hình chi tiết, FAB tròn màu xanh ngọc đặt ở góc dưới-trái **đè chồng trực tiếp lên phần đầu bên trái của thanh nút chính** (`+ Ghi bữa ăn`, `Lưu cảm xúc`, `+ Ghi buổi tập`), đồng thời che mất chữ `Sửa` ở `Cảnh báo theo dõi` (`37_smart_alerts_top.png`), che giờ `22:45` / `08:00` ở `Nhắc nhở` (`35_reminders_top.png`), che `Chưa rõ` ở `Hồ sơ sức khỏe` (`32_health_profile_top.png`), che nguyên câu mô tả ở `Health Connect` (`92_health_connect_top.png`, `92b_health_connect_bottom.png`).
  - Ở các tab gốc, FAB góc dưới-phải đè lên chữ `"Nhóm máu"` (`15_profile_top.png`), nút `"Xem"` (`03_overview_bottom.png`), chữ `"Bạn tự nhập"` khi bật cỡ chữ 200% (`74_overview_font200.png`), và đè lên chính Snackbar báo lỗi ngoại tuyến (`59_offline_overview.png`).
- **Cách sửa cụ thể:**
  - **Không đặt FAB Trợ lý AI nổi cố định trên mọi màn hình chi tiết.** Chỉ giữ lối vào Trợ lý AI ở 1 điểm nhất quán: biểu tượng trên `TopAppBar` của các tab chính hoặc một mục riêng trong thanh điều hướng/thẻ `Bản tin sức khỏe AI`.
  - Nếu vẫn giữ bong bóng AI ở 4 tab chính, phải đặt ở vị trí không trùng với Snackbar (tích hợp vào `Scaffold.floatingActionButton` chuẩn của Material 3) và thêm `contentPadding(bottom = 96.dp)` cho mọi `LazyColumn` để khi cuộn hết trang không bị che nội dung cuối.

#### F-02. `[Lỗi hiển thị UI]` Cỡ chữ hệ thống 200% làm biến mất toàn bộ chữ trên thanh điều hướng dưới và vỡ cột nội dung
- **Màn hình:** `Tổng quan`, `Hồ sơ` (ảnh hưởng toàn bộ 4 tab gốc).
- **Ảnh chụp:**
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\74_overview_font200.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\75_profile_font200.png`
- **Các bước tái hiện:** Vào Cài đặt hệ thống (hoặc `settings put system font_scale 2.0`), mở lại ứng dụng ở tab `Tổng quan` và `Hồ sơ`.
- **Ảnh hưởng tới:** **Bác Hùng (60 tuổi, mắt kém)** — ảnh hưởng trực tiếp khả năng dùng app.
- **Mức độ:** **Nghiêm trọng**
- **Chi tiết quan sát:**
  - Trên `NavigationBar` đáy màn hình, **toàn bộ 4 nhãn tab (`Tổng quan`, `Hôm nay`, `Phân tích`, `Hồ sơ`) biến mất hoàn toàn**, chỉ còn 4 biểu tượng trơ trọi do chiều cao thanh điều hướng cố định không đủ chỗ cho chữ 200%.
  - Trong thẻ `"Hôm nay cần chú ý gì?"` (`74_overview_font200.png`), nút `"Vận động"` chiếm gần nửa chiều ngang bên phải khiến đoạn chữ bên trái bị ép thành cột dọc hẹp 12 dòng, mỗi dòng chỉ chứa 1 từ (`động / đạt / 13,89 / % / Ghi / thêm / buổi tập / ...`).
- **Cách sửa cụ thể:**
  - Dùng bố cục linh hoạt (`FlowRow` hoặc kiểm tra `LocalDensity.current.fontScale >= 1.3f`) để chuyển thẻ dạng ngang `[Chữ | Nút]` thành dạng dọc `[Chữ phía trên / Nút full-width phía dưới]` khi chữ lớn.
  - Trên `NavigationBar`, giới hạn `maxLines = 1` + `overflow = TextOverflow.Ellipsis` và áp dụng `fontSize` có trần hợp lý cho nhãn tab (hoặc tăng chiều cao `NavigationBar` theo `fontScale`) để nhãn không bao giờ biến mất.

#### F-03. `[Lỗi chức năng/UX]` Tràn lan thuật ngữ kỹ thuật lập trình (`API`, `Backend`, `JSON`, `capturedAt`, `connection`, `provenance`, `USER_INPUT`, `Asia/Saigon`)
- **Màn hình:** `Đăng nhập`, `Khôi phục mật khẩu`, `Tổng quan`, `Tài khoản`, `Dấu hiệu sinh tồn`, `Bữa ăn từ ảnh`, `Tâm trạng`, `Hoạt động`, `Dinh dưỡng`, `Nhắc nhở`, `Báo cáo sức khỏe`, `Health Connect`, `Cảnh báo theo dõi`, `Hồ sơ sức khỏe`, `Hồ sơ`.
- **Ảnh chụp:**
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\44_health_connect.png` (`"Các module đã được tích hợp theo hợp đồng API."`)
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\59_offline_overview.png` (`"Hãy kiểm tra mạng và địa chỉ API."`)
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\92b_health_connect_bottom.png` (`"theo connection và provenance. Màn này..."`)
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\82_meal_photo.png` (`"OpenAI"`, `"Backend"`, `"abuse monitoring"`, `"USDA FoodData Central"`)
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\95_vitals_editor_real.png` & `97_vitals_editor_invalid_real.png` (`"theo đơn vị chuẩn của API"`)
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\25_mood_bottom.png` (`"Thời điểm ghi nhận (capturedAt)"`)
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\26_activity_top.png` (`"Tự nhập · USER_INPUT"`, `"Hoạt động: WALKING"`, `"Thời lượng (giây): 1500"`)
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\107_auth_login_empty_error.png` (`"Kết nối trực tiếp với API HealthTrack AI."`)
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\103_account_bottom.png` (`"Xuất dữ liệu cá nhân (JSON)"`)
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\18_nutrition_top.png` & `35_reminders_top.png` (`Asia/Saigon`, `Asia/Ho_Chi_Minh`)
- **Các bước tái hiện:** Đọc trực tiếp tiêu đề phụ, chú thích đáy màn hình và thông báo lỗi trên các màn hình kể trên.
- **Ảnh hưởng tới:** **Bác Hùng (60 tuổi)** và **Chị Lan (người mới)** — gây cảm giác đây là công cụ nội bộ cho lập trình viên, làm giảm niềm tin vào sản phẩm sức khỏe.
- **Mức độ:** **Cao**
- **Cách sửa cụ thể & Câu chữ viết lại đề xuất:**
  - Đáy `Tổng quan`: Xóa hoàn toàn `"Các module đã được tích hợp theo hợp đồng API..."` (không cần chú thích này ở giao diện chính).
  - Snackbar ngoại tuyến: Đổi `"Không thể kết nối máy chủ. Hãy kiểm tra mạng và địa chỉ API."` → **`"Chưa có kết nối mạng. Vui lòng kiểm tra Wi‑Fi hoặc 4G rồi thử lại."`**
  - Đáy `Đăng nhập` / `Khôi phục mật khẩu`: Đổi `"Kết nối trực tiếp với API HealthTrack AI."` → **`"Dữ liệu sức khỏe của bạn được bảo mật theo tài khoản cá nhân."`**
  - Dialog `Thêm dấu hiệu sinh tồn`: Đổi `"Nhập số đo theo đơn vị chuẩn của API. Không nhập chẩn đoán hoặc ngưỡng cảnh báo."` → **`"Chỉ cần nhập những chỉ số bạn vừa đo. Ứng dụng hỗ trợ theo dõi, không thay thế chẩn đoán bác sĩ."`**; đổi lỗi `"Nhập số nguyên từ 20 đến 250 theo đơn vị API."` → **`"Nhịp tim hợp lệ nằm trong khoảng 20–250 nhịp/phút."`**
  - `Health Connect`: Đổi `"Bản ghi Health Connect được giữ riêng theo connection và provenance. Màn này không sửa bản ghi nguồn hoặc trộn chúng vào dữ liệu nhập tay."` → **`"Dữ liệu từ Health Connect được lưu tách biệt với số đo bạn tự nhập và không làm thay đổi dữ liệu gốc trên thiết bị."`**
  - `Tâm trạng`: Đổi `"Thời điểm ghi nhận (capturedAt)..."` → **`"Thời điểm ghi nhận"`**
  - `Tài khoản`: Đổi `"Xuất dữ liệu cá nhân (JSON)"` → **`"Tải xuống bản sao dữ liệu của tôi"`** (ghi chú nhỏ định dạng tệp `.json` nếu cần ở mô tả phụ).
  - `Hồ sơ` / `Hồ sơ sức khỏe` / `Sinh tồn`: Ẩn thông tin kỹ thuật `"Đã đồng bộ, phiên bản 2"`, `"Phiên bản: 1"`, `"dữ liệu lưu trên máy chủ"`, `"Asia/Saigon"`, `"Asia/Ho_Chi_Minh"` khỏi giao diện thường ngày.
  - `Hoạt động`: Ánh xạ enum sang tiếng Việt hoàn toàn (`WALKING` → `Đi bộ`, `USER_INPUT` → `Bạn tự nhập`, `1500 giây` → `25 phút`).

#### F-04. `[Lỗi hiển thị UI]` Không nhất quán định dạng ngày tháng, dấu thập phân và số liệu quá máy móc
- **Màn hình:** `Tổng quan`, `Hôm nay`, `Phân tích`, `Hồ sơ`, `Hồ sơ sức khỏe`, `Hồ sơ y tế`, `Bữa ăn từ ảnh`, `Dấu hiệu sinh tồn`, `Chỉ số cơ thể`.
- **Ảnh chụp:**
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\32_health_profile_top.png` (`1999-05-14`)
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\34_medical_records.png` (`2026-12-11`)
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\82_meal_photo.png` (`Bữa ăn ngày 2026-12-21`)
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\62_vitals_editor.png` & `95_vitals_editor_real.png` (`21 thg 12 2026 · 22:35`)
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\02_overview_mid.png` (`13,89%`, `70,2`, `23,73`)
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\30_body_metrics_top.png` & `60_vitals_top.png` (`70.2`, `23.73`, `36.6`)
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\12b_analytics_charts.png` (`119,93 mmHg`, `+8,19%`)
- **Các bước tái hiện:** So sánh cách hiển thị ngày và số thập phân khi chuyển qua lại giữa `Tổng quan`, `Hồ sơ sức khỏe`, `Hồ sơ y tế`, `Sinh tồn`, `Phân tích`.
- **Ảnh hưởng tới:** Cả 3 nhóm người dùng (đặc biệt Bác Hùng thấy rối khi cùng 1 ứng dụng lúc dùng `21/12/2026`, lúc `2026-12-21`, lúc `21 thg 12 2026`).
- **Mức độ:** **Cao**
- **Cách sửa cụ thể:**
  - Tạo 1 formatter dùng chung toàn app theo chuẩn tiếng Việt (`Locale("vi", "VN")`):
    - **Ngày:** Thống nhất tuyệt đối **`dd/MM/yyyy`** (ví dụ `21/12/2026`) và **`HH:mm · dd/MM/yyyy`** khi có giờ.
    - **Số thập phân:** Thống nhất dấu phẩy `,`; làm tròn phần trăm nguyên (`13,89%` → `14%`, `+8,19%` → `+8%`), huyết áp/nhịp tim làm tròn số nguyên (`119,93 mmHg` → `120 mmHg`), cân nặng/BMI giữ tối đa 1 chữ số thập phân (`23,73` → `23,7`).

#### F-05. `[Lỗi chức năng/UX]` Màn hình trắng trơn hơn 3 giây khi khởi động lạnh (Cold Start)
- **Màn hình:** Khởi động ứng dụng (`MainActivity` → `Overview`).
- **Ảnh chụp:** `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\01_overview_top.png`
- **Các bước tái hiện:** Tắt hẳn ứng dụng (`force-stop`), mở lại và quan sát trong 3 giây đầu.
- **Ảnh hưởng tới:** Cả 3 nhóm người dùng (Chị Lan và Bác Hùng dễ tưởng app bị treo).
- **Mức độ:** **Vừa**
- **Cách sửa cụ thể:** Sử dụng AndroidX `SplashScreen` API với biểu trưng HealthTrack AI và màu nền thương hiệu cho đến khi trạng thái phiên đăng nhập sẵn sàng, rồi chuyển mượt sang khung skeleton nhẹ.

---

### 2.2. Màn hình Báo cáo sức khỏe (`detail/reports`)

#### F-06. `[Lỗi chức năng/UX]` Màn hình `Báo cáo sức khỏe` treo vòng xoay tải vô hạn, không hiển thị danh sách báo cáo PDF đã tạo
- **Màn hình:** `Báo cáo sức khỏe` (`detail/reports`).
- **Ảnh chụp:**
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\39_reports_top.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\40_reports_bottom.png`
- **Các bước tái hiện:** Vào `Hồ sơ` → bấm `Báo cáo sức khỏe`, chờ hơn 2 phút dù backend đang hoạt động bình thường và đã có sẵn 1 báo cáo PDF ở trạng thái `READY`.
- **Ảnh hưởng tới:** Cả 3 nhóm người dùng (tính năng cốt lõi xuất PDF cho bác sĩ bị tê liệt hoàn toàn trên UI).
- **Mức độ:** **Nghiêm trọng**
- **Chi tiết quan sát:** Vòng xoay `PullToRefresh` trên đỉnh và khung skeleton ở mục `Báo cáo đã yêu cầu` chạy mãi không dừng, khiến danh sách báo cáo PDF không bao giờ xuất hiện (và còn khiến hệ thống kiểm thử/trợ năng không bao giờ đạt trạng thái idle). Ngoài ra, nút chọn khoảng ngày `7 ngày` bị FAB AI che một phần, và màn hình lộ múi giờ thô `Asia/Saigon`.
- **Cách sửa cụ thể:** Kiểm tra điều kiện kết thúc cờ `isLoading` / `isRefreshing` trong `ReportsViewModel` (đảm bảo hoàn tất/clear trạng thái loading trong cả nhánh thành công, lỗi và `CancellationException`), đặt timeout rõ ràng và hiển thị trạng thái lỗi kèm nút `"Thử lại"` thay vì treo skeleton vô hạn.

---

### 2.3. Màn hình Tổng quan (`overview`) & Ghi nhanh (`QuickAddSheet`)

#### F-07. `[Lỗi chức năng/UX]` 4 mục truy cập nhanh ở cuối `Tổng quan` không bấm được trên cả hàng, chỉ bấm được ở viên nút nhỏ `"Xem"`
- **Màn hình:** `Tổng quan` (phần cuối trang: `Chỉ số cơ thể`, `Dấu hiệu sinh tồn`, `Hồ sơ y tế`, `Health Connect`).
- **Ảnh chụp:**
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\44_health_connect.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\80_health_connect_top.png`
- **Các bước tái hiện:** Cuộn xuống cuối `Tổng quan`, chạm trực tiếp vào tên hoặc phần thân của hàng `"Dấu hiệu sinh tồn"` hoặc `"Health Connect"`. Không có gì xảy ra; phải chạm đúng vào viên thuốc `"Xem"` nhỏ bên phải mới mở được.
- **Ảnh hưởng tới:** **Bác Hùng (60 tuổi)** và **Anh Minh (nhập nhanh)** — vi phạm thói quen chạm cả dòng trên Android và không nhất quán với `Hồ sơ` (nơi chạm cả dòng lại mở được).
- **Mức độ:** **Cao**
- **Cách sửa cụ thể:** Gắn `.clickable` lên toàn bộ hàng `Row` (chiều cao ≥ 56 dp), thay nút `"Xem"` lặp đi lặp lại 4 lần bằng biểu tượng mũi tên `ChevronRight` (`>`) nhẹ nhàng theo chuẩn Material 3 / Apple Health.

#### F-08. `[Lỗi hiển thị UI]` Lưới 4 thẻ chỉ số trên `Tổng quan` bị lệch kích thước (`Hoạt động`, `Tâm trạng` rộng 100%, `Dinh dưỡng`, `Giấc ngủ` rộng 50%)
- **Màn hình:** `Tổng quan` (phần giữa trang).
- **Ảnh chụp:**
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\02_overview_mid.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\03_overview_bottom.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\72_overview_dark_mid.png`
- **Các bước tái hiện:** Mở `Tổng quan` khi có dữ liệu và cuộn xuống phần thẻ chỉ số.
- **Ảnh hưởng tới:** Cả 3 nhóm người dùng (gây mất cân đối thị giác rõ rệt và tăng độ dài cuộn không cần thiết).
- **Mức độ:** **Cao**
- **Chi tiết quan sát:** Hai thẻ trên (`Hoạt động` và `Tâm trạng`) phình to toàn chiều ngang như 2 banner khổng lồ với nhiều khoảng trống thừa, trong khi ngay bên dưới `Dinh dưỡng` và `Giấc ngủ` lại chia đôi 2 cột song song.
- **Cách sửa cụ thể:** Chuyển cố định sang lưới 2×2 đồng đều (`Row` chứa 2 thẻ `Modifier.weight(1f)` cùng `heightIn(min = 140.dp)`), hoặc cho 1 thẻ chính nổi bật có chủ đích và 3–4 thẻ phụ đồng cỡ.

#### F-09. `[Lỗi chức năng/UX]` `Số đo gần nhất` trên `Tổng quan` hiển thị `Nhịp tim — Chưa có số đo` dù đã có 14 ngày ghi nhận thủ công
- **Màn hình:** `Tổng quan` (khối `Số đo gần nhất`).
- **Ảnh chụp:**
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\71_overview_dark_top.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\60_vitals_top.png` (minh chứng dữ liệu nhịp tim 74–82 bpm đã tồn tại trên máy chủ)
- **Các bước tái hiện:** Ghi nhịp tim thủ công ở `Dấu hiệu sinh tồn` (xác nhận có 14 bản ghi), quay lại `Tổng quan` xem cột `Nhịp tim` trong `Số đo gần nhất`.
- **Ảnh hưởng tới:** Cả 3 nhóm người dùng — làm mất niềm tin vì tưởng dữ liệu vừa nhập bị mất.
- **Mức độ:** **Cao**
- **Cách sửa cụ thể:** Đồng bộ nguồn dữ liệu `Số đo gần nhất` để lấy nhịp tim gần nhất từ cả `Vitals` nhập tay (nếu người dùng đang xem nguồn tự nhập hoặc tổng hợp) thay vì chỉ phụ thuộc bộ lọc nguồn riêng lẻ, đồng thời bỏ lặp mốc ngày giờ `21/12/2026 07:15` ở cả 2 cột Cân nặng và Chiều cao (chỉ hiển thị 1 dòng `"Cập nhật lúc 07:15 · 21/12/2026"` ở chân thẻ).

#### F-10. `[Lỗi hiển thị UI]` & `[Góp ý thẩm mỹ]` Hai nút tròn lớn cùng màu xanh ngọc cạnh tranh điểm nhấn (`+` trên phải và AI FAB dưới phải), đặc biệt chói ở Chế độ tối
- **Màn hình:** `Tổng quan` (Sáng & Tối).
- **Ảnh chụp:**
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\71_overview_dark_top.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\104_guest_after_logout.png`
- **Các bước tái hiện:** Xem `Tổng quan` ở cả Chế độ sáng và Chế độ tối.
- **Ảnh hưởng tới:** **Chị Lan (người mới)** (không rõ nút nào là hành động chính) và thẩm mỹ chung.
- **Mức độ:** **Vừa**
- **Chi tiết quan sát:** Ở Chế độ tối (`71_overview_dark_top.png`), cả nút `+` góc trên-phải lẫn FAB AI góc dưới-phải đều dùng cùng hình tròn lớn màu xanh ngọc neon rất gắt (`#2DD4BF`), tạo hai điểm sáng cạnh tranh nhau mạnh. Ngoài ra, thanh tiến độ của thẻ `Hoạt động` (`72_overview_dark_mid.png`, `76_landscape_overview.png`) có 1 chấm tròn nhỏ thừa ở cuối thanh (mặc định `drawStopIndicator` của Material 3) trông như lỗi hiển thị.
- **Cách sửa cụ thể:** Giảm kích thước nút `+` góc trên-phải thành `FilledTonalIconButton` nhẹ nhàng (hoặc chuyển AI thành biểu tượng `IconButton` trên thanh tiêu đề), chỉ giữ **1 nút hành động chính nổi bật nhất** mỗi màn hình. Tắt `drawStopIndicator = {}` trên `LinearProgressIndicator` dạng tiến độ sức khỏe.

#### F-11. `[Lỗi hiển thị UI]` Trạng thái Ngoại tuyến (tắt mạng / tắt backend) dùng màu xanh tích cực cho nhãn `"Ngoại tuyến"` và mất tên người dùng đã lưu
- **Màn hình:** `Tổng quan` khi mất kết nối mạng / backend tắt.
- **Ảnh chụp:** `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\59_offline_overview.png`
- **Các bước tái hiện:** Tắt kết nối đến backend (gỡ `adb reverse` / tắt mạng), mở lại hoặc làm mới `Tổng quan`.
- **Ảnh hưởng tới:** Cả 3 nhóm người dùng.
- **Mức độ:** **Vừa**
- **Chi tiết quan sát:** Lời chào quay về `"Chào bạn"` thay vì giữ tên đã cache `"Chào Nguyễn Minh Quân"`, trạng thái `"Ngoại tuyến"` vẫn tô chữ xanh ngọc giống `"Máy chủ sẵn sàng"` (lẽ ra phải là màu hổ phách/cảnh báo), và dòng Snackbar báo lỗi bị FAB AI che góc phải.
- **Cách sửa cụ thể:** Lưu tên người dùng cục bộ trong DataStore/Room để hiển thị khi ngoại tuyến; đổi màu trạng thái ngoại tuyến sang hổ phách (`WarningAmber`) kèm icon mất kết nối rõ ràng và ẩn chuỗi kỹ thuật `"Máy chủ sẵn sàng"` khi mạng bình thường (chỉ hiện banner khi mất mạng).

#### F-12. `[Góp ý thẩm mỹ]` Bảng chọn `Ghi nhanh sức khỏe` trộn lẫn 3 kiểu nút không thống nhất
- **Màn hình:** `Ghi nhanh sức khỏe` (`QuickAddSheet`).
- **Ảnh chụp:** `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\04_quick_add_sheet.png`
- **Các bước tái hiện:** Bấm nút `+` ở góc trên-phải màn `Tổng quan`.
- **Ảnh hưởng tới:** **Chị Lan** và **Anh Minh**.
- **Mức độ:** **Thấp**
- **Chi tiết quan sát:** `+250 ml nước` là nút đặc xanh không icon; `Ghi cân nặng` là nút nền xám không icon; 5 nút bên dưới lại là nút viền có icon, trong đó 3 nút có dấu `+` trước chữ (`+ Ghi bữa ăn`, `+ Ghi tâm trạng`, `+ Ghi sinh tồn`) còn 2 nút không có (`Hoạt động`, `Cảnh báo theo dõi`). Ngoài ra tiêu đề phụ `"Các thao tác bên dưới lưu dữ liệu lên máy chủ."` không cần thiết.
- **Cách sửa cụ thể:** Chuyển thành lưới 2 cột gồm các ô thẻ vuông gọn có icon đồng bộ (giống Apple Health / Oura `+` sheet), giữ `+250 ml nước` làm nút thao tác 1 chạm nổi bật ở trên cùng, bỏ dòng chú thích `"lưu dữ liệu lên máy chủ"`.

---

### 2.4. Màn hình Hôm nay (`today`) & Hồ sơ (`profile`)

#### F-13. `[Lỗi chức năng/UX]` Mục tiêu nước uống (`2.200 ml`) bị mất trên cả `Hôm nay` và `Hồ sơ` dù đã cấu hình nhắc uống nước trên máy chủ
- **Màn hình:** `Hôm nay` (`today`) và `Hồ sơ` (`profile`).
- **Ảnh chụp:**
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\08b_today_top.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\17_profile_bottom.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\70_profile_dark.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\35_reminders_top.png` (minh chứng nhắc uống nước mục tiêu 2.200 ml đang bật)
- **Các bước tái hiện:** Đã có nhắc nhở `WATER` đang hoạt động với mục tiêu `2.200 ml` (`35_reminders_top.png`), mở tab `Hôm nay` và cuộn cuối tab `Hồ sơ`.
- **Ảnh hưởng tới:** **Anh Minh (dùng hằng ngày)** và **Chị Lan** — không biết hôm nay đã uống đạt bao nhiêu % mục tiêu.
- **Mức độ:** **Cao**
- **Chi tiết quan sát:** `Hôm nay` chỉ hiển thị `"1.250 ml"` mà không có `/ 2.200 ml` hay thanh tiến độ; `Hồ sơ` báo `"Chưa có mục tiêu nước được lưu trên máy chủ"`.
- **Cách sửa cụ thể:** Rà soát ánh xạ trường mục tiêu nước từ API `/reminders` hoặc `/water-intakes/summary` sang UI state của `Today` và `Profile`, hiển thị rõ `"1.250 / 2.200 ml (57%)"` kèm thanh tiến độ và cung cấp nút `"Đặt mục tiêu nước"` trực tiếp ngay trên thẻ nếu thực sự chưa thiết lập.

#### F-14. `[Lỗi hiển thị UI]` 3 chỉ báo đang tải chồng chéo cùng lúc trên `Hôm nay`, vòng xoay đè ngang tiêu đề phụ
- **Màn hình:** `Hôm nay` (`today`) ở trạng thái đang tải/làm mới.
- **Ảnh chụp:** `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\73_today_dark.png`
- **Các bước tái hiện:** Chuyển sang tab `Hôm nay` hoặc kéo xuống làm mới.
- **Ảnh hưởng tới:** Cả 3 nhóm người dùng.
- **Mức độ:** **Vừa**
- **Chi tiết quan sát:** Vòng xoay `PullToRefresh` đè chính giữa dòng chữ `"Nước uống và bữa ăn của bạn"` làm cắt chữ thành `"Nước uống và bữa ăn [spinner] ạn"`; cùng lúc đó ngay bên dưới có thêm 1 thanh `LinearProgressIndicator` màu xanh đang chạy VÀ chữ `"Đang cập nhật..."` trong thẻ Nước uống — 3 hiệu ứng tải chồng nhau gây rối mắt.
- **Cách sửa cụ thể:** Chỉ dùng **1** tín hiệu tải (thanh `LinearProgressIndicator` mỏng 2dp sát dưới header hoặc `PullToRefresh` kéo từ trên đỉnh với padding đủ để không đè tiêu đề phụ), giữ nguyên số liệu cũ (`1.250 ml`) trong lúc làm mới nền thay vì nháy sang `"Đang cập nhật..."`.

#### F-15. `[Góp ý thẩm mỹ]` Danh sách `Nhật ký trong ngày` trên `Hôm nay` xếp thô thiếu phân nhóm; `Hồ sơ` trùng icon chuông
- **Màn hình:** `Hôm nay` (cuối trang) và `Hồ sơ` (giữa–cuối trang).
- **Ảnh chụp:**
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\09b_today_bottom.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\17_profile_bottom.png`
- **Ảnh hưởng tới:** Trải nghiệm đọc lướt nhanh của **Anh Minh** và thẩm mỹ tổng thể.
- **Mức độ:** **Thấp**
- **Chi tiết quan sát:**
  - Trên `09b_today_bottom.png`, các dòng nhật ký uống nước/bữa ăn nằm rời rạc trực tiếp trên nền xám nhạt mà không bọc trong thẻ nhóm hoặc phân tách theo khung giờ Sáng/Trưa/Tối.
  - Trên `17_profile_bottom.png`, hai mục liền kề `"Nhắc nhở"` và `"Cảnh báo theo dõi"` dùng **cùng 1 icon quả chuông** (dễ lẫn khi quét nhanh).
- **Cách sửa cụ thể:** Bọc danh sách nhật ký trong thẻ nhóm `Surface` có đường kẻ phân cách tinh tế; đổi icon `Cảnh báo theo dõi` sang biểu tượng khiên/nhịp tim cảnh báo (`MonitorHeart` / `HealthAndSafety` hoặc `NotificationImportant`) để phân biệt với `Nhắc nhở` (`Alarm` / `Notifications`).

---

### 2.5. Màn hình Xác thực (`auth`) & Tài khoản (`account`)

#### F-16. `[Lỗi chức năng/UX]` Đăng nhập xong chuyển thẳng vào màn `Tài khoản` thay vì `Tổng quan`
- **Màn hình:** Luồng `Đăng nhập` → màn đích sau khi đăng nhập.
- **Ảnh chụp:** `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\116b_restored_signed_in.png`
- **Các bước tái hiện:** Từ trạng thái chưa đăng nhập, bấm `Đăng nhập`, nhập đúng email và mật khẩu (`minhquan.nguyen@gmail.com`) rồi bấm nút `Đăng nhập`.
- **Ảnh hưởng tới:** **Chị Lan (người mới)** và **Bác Hùng** — bị bất ngờ khi không vào trang chủ mà rơi vào trang chi tiết tài khoản (có nút xác minh, đăng xuất).
- **Mức độ:** **Cao**
- **Cách sửa cụ thể:** Sau khi đăng nhập thành công, điều hướng trực tiếp về `dashboard` (`Tổng quan`) và xóa `auth` khỏi back stack.

#### F-17. `[Lỗi hiển thị UI]` & `[Góp ý thẩm mỹ]` Màn `Tài khoản`: phân cấp nút nguy hiểm bị đảo ngược, địa chỉ email gãy dòng xấu (`.com`)
- **Màn hình:** `Tài khoản` (`account`).
- **Ảnh chụp:**
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\98_after_logout_real.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\103_account_bottom.png`
- **Các bước tái hiện:** Vào `Hồ sơ` → bấm `Tài khoản`, xem phần `Thông tin liên hệ` và cuộn xuống cuối trang.
- **Ảnh hưởng tới:** **Bác Hùng (60 tuổi)** và **Chị Lan**.
- **Mức độ:** **Vừa**
- **Chi tiết quan sát:**
  - Email `minhquan.nguyen@gmail.com` bị tách `.com` xuống dòng thứ 2 (`minhquan.nguyen@gmail` / `.com`), và nhãn `Trạng thái điện thoại` bị rớt lẻ từ `"thoại"` xuống dòng dưới (`98_after_logout_real.png`).
  - Nút **`Đăng xuất`** (thao tác an toàn, đăng nhập lại được) lại được tô **đỏ đặc khổng lồ** gây cảm giác nguy hiểm hơn cả **`Xóa vĩnh viễn tài khoản`** (hành động mất sạch dữ liệu, chỉ là 1 dòng chữ đỏ không viền ở phía trên) (`103_account_bottom.png`).
- **Cách sửa cụ thể:** Chuyển các dòng `Thông tin liên hệ` sang bố cục 2 dòng gọn (nhãn nhỏ ở trên, giá trị 1 dòng đầy đủ ở dưới) để email không bao giờ gãy `.com`; đổi `Đăng xuất` thành nút viền trung tính (`OutlinedButton`) và tách riêng `Xóa vĩnh viễn tài khoản` vào cuối cùng trong khu vực cảnh báo đỏ rõ ràng.

#### F-18. `[Lỗi hiển thị UI]` Thẻ mời đăng nhập ở trạng thái khách bị rớt từ lẻ (`"bộ"`, `"bạn."`) và vẫn hiện nút `+` / AI FAB
- **Màn hình:** `Tổng quan` (khi đã đăng xuất / chưa đăng nhập).
- **Ảnh chụp:** `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\104_guest_after_logout.png`
- **Các bước tái hiện:** Đăng xuất khỏi tài khoản và quan sát `Tổng quan`.
- **Ảnh hưởng tới:** **Chị Lan (người mới)**.
- **Mức độ:** **Vừa**
- **Cách sửa cụ thể:** Đặt nút `"Đăng nhập"` xuống hàng dưới (full-width hoặc căn trái) để tiêu đề `"Đăng nhập để đồng bộ dữ liệu sức khỏe"` không bị rớt chữ `"bộ"`; ẩn nút `+` và bong bóng AI khi chưa đăng nhập (hoặc chuyển trực tiếp sang màn đăng nhập với lời giải thích rõ).

---

### 2.6. Màn hình Dấu hiệu sinh tồn (`detail/vitals`) & Form nhập liệu

#### F-19. `[Lỗi hiển thị UI]` Hộp thoại `Thêm dấu hiệu sinh tồn` bị cắt ngang đôi 2 nút `Hủy` / `Lưu số đo`, đẩy mất nút khi có lỗi
- **Màn hình:** Dialog `Thêm dấu hiệu sinh tồn` (mở từ icon `+` góc trên-phải màn `Dấu hiệu sinh tồn`).
- **Ảnh chụp:**
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\95_vitals_editor_real.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\96_vitals_editor_keyboard_real.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\97_vitals_editor_invalid_real.png`
- **Các bước tái hiện:** Vào `Dấu hiệu sinh tồn` → bấm `+` trên góc phải → quan sát đáy hộp thoại; nhập `999` vào `Nhịp tim` rồi bấm `Lưu số đo`.
- **Ảnh hưởng tới:** **Cả 3 nhóm người dùng** (nghiêm trọng nhất khi mở bàn phím ảo trên máy thật).
- **Mức độ:** **Nghiêm trọng**
- **Chi tiết quan sát:** Ngay cả khi chưa hiện bàn phím mềm, nội dung 6 ô nhập + 2 nút đầu đã vượt chiều cao `Dialog`, khiến `Hủy` và `Lưu số đo` bị cắt ngang giữa thân chữ (`95_vitals_editor_real.png`). Khi bấm Lưu và lỗi hiện ra, cả ô `SpO₂` lẫn 2 nút `Hủy`/`Lưu số đo` bị đẩy hoàn toàn ra khỏi khung hộp thoại (`97_vitals_editor_invalid_real.png`).
- **Cách sửa cụ thể:** Thay `AlertDialog` bằng **`ModalBottomSheet` toàn chiều cao có phần nội dung `verticalScroll` ở giữa và thanh hành động `Hủy` / `Lưu số đo` ghim cố định (sticky footer)** kết hợp `imePadding()`.

#### F-20. `[Lỗi chức năng/UX]` Báo lỗi đỏ hàng loạt tất cả các ô bỏ trống khi người dùng chỉ muốn nhập 1 chỉ số sinh tồn
- **Màn hình:** Dialog `Thêm dấu hiệu sinh tồn`.
- **Ảnh chụp:** `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\97_vitals_editor_invalid_real.png`
- **Các bước tái hiện:** Mở dialog `Thêm dấu hiệu sinh tồn`, nhập `999` vào `Nhịp tim`, để trống các ô còn lại (`Tâm thu`, `Tâm trương`, `Nhiệt độ cơ thể`, `Nhịp thở`, `SpO₂`) và bấm `Lưu số đo`.
- **Ảnh hưởng tới:** **Cả 3 nhóm người dùng** (người dùng chỉ đo nhịp tim hoặc chỉ đo huyết áp bị báo lỗi đỏ khắp 5 ô còn lại).
- **Mức độ:** **Nghiêm trọng**
- **Chi tiết quan sát:** Cả 5 ô để trống đồng loạt tô viền đỏ và lặp lại nguyên văn câu `"Vui lòng kiểm tra các trường được đánh dấu."` tới **5 lần liên tiếp** — làm người dùng nghĩ bắt buộc phải điền đủ cả 6 chỉ số mới lưu được.
- **Cách sửa cụ thể:** Chỉ đánh dấu lỗi đỏ đúng vào ô nhập sai (`Nhịp tim`) hoặc yêu cầu ít nhất 1 chỉ số được nhập (nếu bỏ trống toàn bộ thì hiện đúng 1 dòng nhắc ở đầu form: `"Hãy nhập ít nhất một chỉ số bạn vừa đo."`). Chỉ ràng buộc cặp `Tâm thu` + `Tâm trương` khi 1 trong 2 ô huyết áp có dữ liệu.

#### F-21. `[Lỗi chức năng/UX]` & `[Lỗi hiển thị UI]` Khối `HealthSelectionPanel` tràn ngập 7 thẻ kỹ thuật màu tím-xám ở đầu màn `Hoạt động`, `Dấu hiệu sinh tồn` và `Chỉ số cơ thể`
- **Màn hình:** `Hoạt động & mục tiêu` (`detail/activity`), `Dấu hiệu sinh tồn` (`detail/vitals`), `Chỉ số cơ thể` (`detail/body-metrics`).
- **Ảnh chụp:**
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\26_activity_top.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\27_activity_mid_guided.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\30_body_metrics_top.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\60_vitals_top.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\61_vitals_bottom.png`
- **Các bước tái hiện:** Mở 1 trong 3 màn hình trên và quan sát phần đầu trang.
- **Ảnh hưởng tới:** **Cả 3 nhóm người dùng** (phải cuộn qua 5–7 lần màn hình mới thấy được Mục tiêu, Bài tập hướng dẫn hay Xu hướng nhịp tim).
- **Mức độ:** **Cao**
- **Chi tiết quan sát:**
  - Một danh sách dài các thẻ nền xám-tím khác tông bảng màu chính hiển thị dữ liệu thô (`Tự nhập · USER_INPUT`, `Hoạt động: WALKING`, `Thời lượng (giây): 1500`, `7 ngày gần nhất · Nguồn 0/1`) nằm án ngữ ngay đầu màn hình.
  - Trên `Hoạt động` (`93_activity_bottom_real.png`), khối cuối trang còn ghi thẳng `"Gợi ý vận động · dữ liệu mẫu"` và `"+ Tạo gợi ý mẫu"`, làm lộ cảm giác bản thử nghiệm chưa hoàn thiện.
- **Cách sửa cụ thể:** Thu gọn bộ lọc nguồn/thời gian thành 1 hàng chip gọn 44 dp trên đỉnh màn hình (`7 ngày` | `30 ngày` | `Tất cả nguồn`); đưa thẻ tóm tắt chỉ số mới nhất + biểu đồ xu hướng lên đầu trang, và đổi `"Gợi ý vận động · dữ liệu mẫu"` thành `"Gợi ý bài tập phù hợp"` kèm bài tập có hướng dẫn rõ ràng.

---

### 2.7. Màn hình Dinh dưỡng (`detail/nutrition`), Form `Ghi bữa ăn` & `Bữa ăn từ ảnh`

#### F-22. `[Lỗi chức năng/UX]` Hộp thoại `Ghi bữa ăn` im lặng hoàn toàn khi bấm `Lưu` lúc bỏ trống và bị cắt mất ô `Thời điểm dùng`
- **Màn hình:** Dialog `Ghi bữa ăn` (trong `detail/nutrition`).
- **Ảnh chụp:**
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\83_food_editor_empty.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\85_food_editor_validation.png`
- **Các bước tái hiện:** Vào `Dinh dưỡng` → bấm `+ Ghi bữa ăn` → để trống toàn bộ các ô → bấm `Lưu`.
- **Ảnh hưởng tới:** **Bác Hùng** và **Chị Lan** — bấm `Lưu` không có phản hồi gì (không viền đỏ, không thông báo lỗi), tưởng nút bị hỏng.
- **Mức độ:** **Nghiêm trọng**
- **Chi tiết quan sát:**
  - Sau khi bấm `Lưu` với form trống (`85_food_editor_validation.png`), giao diện **không hiển thị bất kỳ dòng báo lỗi hay viền đỏ nào**.
  - Ô `"Thời điểm dùng"` ở đáy dialog chỉ lộ đúng viền trên, bị cắt mất toàn bộ nội dung giờ ngày (`83_food_editor_empty.png`).
  - Nhóm chọn `Bữa ăn` (`✓ Bữa sáng`, `Bữa trưa`, `Bữa tối`, `Bữa phụ`) không có khung chip/viền rõ ràng; chữ `"g"` đứng trơ trọi bên phải ô `Khẩu phần` không giống nút chọn đơn vị.
- **Cách sửa cụ thể:** Chuyển thành `ModalBottomSheet` có cuộn dọc mượt + chân cố định; hiển thị ngay thông báo lỗi inline dưới `Tên món ăn` (`"Vui lòng nhập tên món ăn"`) và `Tổng năng lượng` (`"Vui lòng nhập số kcal lớn hơn 0"`); bọc 4 bữa ăn bằng `FilterChip` có viền và chuyển `"g"` thành `ExposedDropdownMenu` có mũi tên xuống.

#### F-23. `[Lỗi chức năng/UX]` & `[Lỗi hiển thị UI]` Màn `Bữa ăn từ ảnh` quá dày văn bản pháp lý/kỹ thuật, thiếu khung xem trước ảnh, trùng 3 nút chọn ảnh và nút mờ nặng nề
- **Màn hình:** `Bữa ăn từ ảnh` (`MealPhotoRoute`).
- **Ảnh chụp:** `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\82_meal_photo.png`
- **Các bước tái hiện:** Vào `Dinh dưỡng` → bấm `Thêm bằng ảnh AI`.
- **Ảnh hưởng tới:** **Chị Lan (người mới)** và **Bác Hùng (60 tuổi)** — bị choáng ngợp bởi đoạn chữ 7 dòng dày đặc thuật ngữ.
- **Mức độ:** **Cao**
- **Chi tiết quan sát:**
  - Hiện ngày ISO `Bữa ăn ngày 2026-12-21`.
  - Đoạn đồng ý dài 7 dòng dày chữ lộ `OpenAI`, `Backend`, `abuse monitoring mặc định tối đa 30 ngày`, `USDA FoodData Central`.
  - Có tới **3 nút chọn ảnh** cạnh tranh nhau (`Chụp ảnh`, `Chọn ảnh`, và ngay dưới lại thêm chữ `Chọn tệp ảnh`).
  - Hoàn toàn **thiếu khung xem trước ảnh** (dashed placeholder frame với icon máy ảnh) nên màn hình trống trải, giống biểu mẫu kỹ thuật.
  - Hai nút `Nhận diện món ăn` và `Xác nhận và lưu các món chưa lưu` bị xám đậm nặng nề, không giải thích rõ vì sao chưa bấm được.
- **Cách sửa cụ thể & Câu chữ viết lại đề xuất:**
  - Thêm khung xem trước ảnh tỷ lệ 16:9 nét đứt (`"Chạm để chụp hoặc chọn ảnh bữa ăn"`) và gộp còn đúng **2 nút**: `Chụp ảnh` và `Thư viện ảnh` (bỏ `Chọn tệp ảnh`).
  - Đổi ngày sang `Bữa ăn ngày 21/12/2026`.
  - Rút gọn phần đồng ý thành 2 gạch đầu dòng ngắn gọn + link `"Xem chi tiết quyền riêng tư"` mở bottom sheet nếu người dùng muốn đọc kỹ:
    - **Câu chữ đề xuất:** **`"Ảnh bữa ăn chỉ được gửi tới dịch vụ AI để ước tính tên món và calo, không lưu lại trên hệ thống. Bạn luôn có thể chỉnh sửa lại trước khi lưu."`**
    - Checkbox: **`"Tôi đồng ý gửi ảnh để gợi ý món ăn"`**
  - Dưới nút mờ, ghi rõ 1 dòng nhẹ: **`"Chọn ảnh và đánh dấu đồng ý để bắt đầu nhận diện."`**

#### F-24. `[Lỗi hiển thị UI]` `Dinh dưỡng` bị cắt ngắn tên món ở màn nhỏ (320dp) và hẹp không gian đọc khi xoay ngang; có thẻ lồng trong thẻ và từ rớt lẻ
- **Màn hình:** `Dinh dưỡng` (`detail/nutrition`).
- **Ảnh chụp:**
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\18_nutrition_top.png` (card-in-card & từ rớt lẻ `"đổi."`)
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\19_nutrition_mid.png` (từ rớt lẻ `"khảo"`)
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\90_small_screen_overview.png` (màn hình nhỏ 320dp)
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\91_landscape_overview.png` (xoay ngang)
- **Ảnh hưởng tới:** Người dùng máy màn nhỏ và người dùng xoay ngang.
- **Mức độ:** **Vừa**
- **Chi tiết quan sát:** Khi xoay ngang (`91_landscape_overview.png`), thanh tiêu đề + hàng chip lọc + thanh nút `+ Ghi bữa ăn` chiếm hơn 55% chiều cao màn hình nên chỉ xem được chưa đầy 1 thẻ món ăn. Ở màn 320dp (`90_small_screen_overview.png`), tên món bị cắt còn `"Trà sữa đường ..."` và `"Cơm gạo lứt ức..."`, giờ ngày gãy thành 2 dòng. Ở màn thường (`18`, `19`), khối `Gợi ý dinh dưỡng` có tình trạng thẻ lồng thẻ và rớt 1 từ lẻ (`"đổi."`, `"khảo"`).
- **Cách sửa cụ thể:** Cho phép tiêu đề món ăn hiển thị tối đa 2 dòng (`maxLines = 2`), tách hàng nút `Ghi bữa ăn` thành nút FAB gọn hoặc cho phép thanh lọc cuộn cùng danh sách khi xoay ngang, loại bỏ card lồng card.

---

### 2.8. Màn hình Trợ lý AI (`AiAssistantBubble`), Phân tích (`insights`) & Cẩm nang (`health-guide`)

#### F-25. `[Lỗi chức năng/UX]` Bấm nút Back từ Trợ lý AI toàn màn hình bị kẹt quay lại popup cũ; khung chat trống trơn thiếu câu hỏi gợi ý
- **Màn hình:** `Trợ lý AI` (`AiAssistantBubble` popup & fullscreen).
- **Ảnh chụp:**
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\05_ai_bubble_popup.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\07_ai_fullscreen.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\86_vitals_editor_open.png`
- **Các bước tái hiện:** Mở bong bóng AI → bấm biểu tượng phóng to toàn màn hình → bấm nút Back hệ thống.
- **Ảnh hưởng tới:** Cả 3 nhóm người dùng (tạo cảm giác kẹt thoát 2 lần và không biết nên hỏi AI câu gì).
- **Mức độ:** **Cao**
- **Chi tiết quan sát:** Bấm Back từ chế độ toàn màn hình không đóng hẳn Trợ lý AI mà tụt về lại popup. Bên trong popup (`05`, `86`) là 1 khoảng trắng khổng lồ với đúng 1 dòng chữ khô khan `"Bạn muốn tìm hiểu điều gì?"`, hoàn toàn thiếu các chip câu hỏi gợi ý nhanh (như *"Hôm nay tôi ăn bao nhiêu calo?"*, *"Nhịp tim tuần này của tôi thế nào?"*, *"Gợi ý bữa tối nhẹ dưới 450 kcal"*).
- **Cách sửa cụ thể:** Khi bấm Back ở màn toàn màn hình, đóng hẳn lớp phủ AI (hoặc tách nút thu nhỏ riêng khỏi Back); bổ sung 3–4 chip câu hỏi gợi ý bấm 1 chạm kèm mô tả ngắn phạm vi hỗ trợ an toàn.

#### F-26. `[Lỗi hiển thị UI]` `Cẩm nang sức khỏe` lặp tiêu đề 2 lần và dùng chữ `"Quay lại"` thay vì thanh điều hướng chuẩn
- **Màn hình:** `Cẩm nang sức khỏe` (`health-guide`).
- **Ảnh chụp:** `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\14b_health_guide.png`
- **Các bước tái hiện:** Vào tab `Phân tích` → bấm mở `Cẩm nang sức khỏe`.
- **Ảnh hưởng tới:** **Chị Lan** và tính nhất quán toàn app.
- **Mức độ:** **Vừa**
- **Chi tiết quan sát:** Góc trên-trái chỉ có dòng chữ xanh `"Quay lại"` thay vì mũi tên `TopAppBar` chuẩn như các màn chi tiết khác, đồng thời chữ `"Cẩm nang sức khỏe"` lặp lại liên tiếp 2 lần (trên thanh tiêu đề và ngay dưới đầu trang).
- **Cách sửa cụ thể:** Dùng cùng component `HealthTrackTopAppBar` (nút mũi tên quay lại 48×48 dp + 1 tiêu đề duy nhất `"Cẩm nang sức khỏe"`).

---

### 2.9. Màn hình Nhắc nhở (`reminders`), Cảnh báo theo dõi (`smart-alerts`), Hồ sơ y tế (`medical-records`) & Health Connect

#### F-27. `[Lỗi chức năng/UX]` `Cảnh báo theo dõi` hiển thị mâu thuẫn trạng thái (`"Đã tắt"` nhưng công tắc thông báo ngay dưới đang bật xanh)
- **Màn hình:** `Cảnh báo theo dõi` (`detail/smart-alerts`).
- **Ảnh chụp:** `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\37_smart_alerts_top.png`
- **Các bước tái hiện:** Vào `Hồ sơ` → `Cảnh báo theo dõi`.
- **Ảnh hưởng tới:** **Bác Hùng** và **Chị Lan** — không hiểu cảnh báo đang hoạt động hay đã tắt.
- **Mức độ:** **Cao**
- **Chi tiết quan sát:** Nhãn trên thẻ ghi `"Đã tắt"`, nhưng công tắc xanh lá ở phần thiết lập ngay bên dưới đang bật (`ON`), đồng thời màn hình dùng cụm từ kỹ thuật `"Quyền thông báo Android"` và FAB AI che mất nút `Sửa`.
- **Cách sửa cụ thể:** Làm rõ tách biệt 2 tầng trạng thái: (1) `"Thông báo trên điện thoại: Đang bật"` và (2) công tắc bật/tắt trực tiếp trên từng quy tắc cảnh báo (`Switch` ngay bên phải tên quy tắc), đồng bộ hoàn toàn với nhãn `Đang bật` / `Đã tắt`.

#### F-28. `[Lỗi hiển thị UI]` & `[Lỗi chức năng/UX]` `Nhắc nhở` và `Hồ sơ y tế` có 2 FAB cạnh tranh (FAB `+` đè công tắc bật/tắt); ẩn thao tác xóa bằng nhấn giữ và nhãn nút `"Đã lỡ"` khó hiểu
- **Màn hình:** `Nhắc nhở` (`detail/reminders`) và `Hồ sơ y tế` (`detail/medical-records`).
- **Ảnh chụp:**
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\35_reminders_top.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\36_reminders_bottom.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\34_medical_records.png`
- **Các bước tái hiện:** Mở `Nhắc nhở` và `Hồ sơ y tế`.
- **Ảnh hưởng tới:** **Bác Hùng (60 tuổi)** (không biết thao tác nhấn giữ để xóa) và **Chị Lan**.
- **Mức độ:** **Cao**
- **Chi tiết quan sát:**
  - Trên `Nhắc nhở` (`35_reminders_top.png`), hai nút tròn FAB nằm đối xứng ở cả 2 góc dưới (AI bên trái che giờ `22:45`, nút `+` bên phải đè lên chính công tắc `Switch` của thẻ nhắc nhở).
  - Hướng dẫn `"Chạm để sửa, nhấn giữ để xóa"` giấu hành động xóa khỏi người dùng lớn tuổi; nút hành động ghi nhận `"Đã lỡ"` (`36_reminders_bottom.png`) mang sắc thái trách móc/khó hiểu thay vì `"Bỏ qua"`.
  - Chữ `"tháng"` rớt lẻ 1 dòng ở phần lặp lại (`35_reminders_top.png`).
- **Cách sửa cụ thể:** Gỡ FAB AI khỏi màn chi tiết; chỉ giữ 1 nút `+ Thêm nhắc nhở` ở góc dưới-phải kèm `bottom padding` cho danh sách; thêm menu 3 chấm (`⋮`) hoặc nút `Sửa` / `Xóa` tường minh trên từng thẻ (giống `Dinh dưỡng`); đổi `"Đã lỡ"` → **`"Bỏ qua lần này"`**.

#### F-29. `[Lỗi hiển thị UI]` & `[Lỗi chức năng/UX]` `Health Connect`: nút mờ `Chọn quyền đọc` gần như tàng hình và checkbox tích sẵn gây hiểu nhầm khi chưa cài đặt
- **Màn hình:** `Health Connect` (`detail/health-connect`).
- **Ảnh chụp:**
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\92_health_connect_top.png`
  - `C:\Users\Dai\.gemini\antigravity\brain\ddf290eb-38f2-4101-b6eb-e8c17c95f737\scratch\ux_audit\92b_health_connect_bottom.png`
- **Các bước tái hiện:** Mở `Health Connect` từ `Tổng quan` trên thiết bị chưa cài Health Connect.
- **Ảnh hưởng tới:** **Bác Hùng (60 tuổi, mắt kém)** và **Chị Lan**.
- **Mức độ:** **Vừa**
- **Chi tiết quan sát:**
  - Nút bị vô hiệu hóa `Chọn quyền đọc` có viền trắng mờ gần như hòa tan hoàn toàn vào nền trắng của thẻ, chữ xám nhạt dưới ngưỡng tương phản WCAG AA (`92_health_connect_top.png`).
  - Dù máy chưa cài Health Connect (`Quyền đã cấp: chưa có`), 3 mục `Bước chân`, `Cân nặng`, `Chiều cao` vẫn hiện dấu tích xám, trong khi checkbox `"Tôi đồng ý tải các loại đã chọn..."` lại đang bật màu đậm cho phép người dùng bấm tích rồi... vẫn không bấm được nút `Kết nối tài khoản máy chủ` (`92b_health_connect_bottom.png`).
- **Cách sửa cụ thể:** Khi thiết bị chưa hỗ trợ/chưa cài Health Connect, hiển thị 1 thẻ trạng thái rõ ràng kèm nút `"Cài đặt Health Connect trên CH Play"` (hoặc thông báo thiết bị Android 9 chưa hỗ trợ Health Connect), ẩn hoặc vô hiệu hóa đồng bộ toàn bộ khối bước 2 (`Đồng ý tải dữ liệu`) thay vì để nửa bật nửa tắt.

---

## 3. Đánh giá tổng thể ngôn ngữ thiết kế

### 3.1. Hiện trạng tổng thể
Ứng dụng đã có **nền tảng bảng màu y tế tốt** (tông xanh ngọc đậm `#0F766E` / nền trắng ngả xanh `#F7FAF9` ở Light mode, nền xanh than `#0B121E` và thẻ `#151F2E` có chiều sâu ổn ở Dark mode; màn `Đăng nhập` và `Đặt mật khẩu mới` khá gọn gàng, sạch sẽ). Tuy nhiên, khi trải nghiệm toàn bộ ứng dụng, giao diện vẫn lộ rõ cảm giác **"biểu mẫu kỹ thuật ghép từ nhiều module rời rạc"** thay vì một sản phẩm thương mại đồng nhất (kiểu Apple Health / Oura / Material 3 hiện đại), do 6 điểm mất đồng bộ lớn:

1. **Bảng màu & điểm nhấn:** Tông xanh ngọc chính dễ chịu ở Light mode, nhưng bị **cạnh tranh điểm nhấn** do 2 nút tròn lớn (`+` và AI FAB) dùng cùng màu đậm (và chuyển sang xanh neon quá chói ở Dark mode); đồng thời các thẻ chọn nguồn (`HealthSelectionPanel`) lại dùng tông tím-xám lệch hẳn khỏi bảng màu sức khỏe; màu xanh dương/lá/tím của 4 thẻ Tổng quan chưa có quy luật cấp bậc rõ ràng.
2. **Phân cấp chữ (Typography) & trình bày số liệu:** Chưa chuẩn hóa `fontFeatureSettings = "tnum"` (tabular numbers) và quy tắc làm tròn — con số xuất hiện quá máy móc (`13,89%`, `119,93 mmHg`, `+8,19%`), lẫn lộn dấu `.` và `,`, lẫn lộn 3 định dạng ngày (`dd/MM/yyyy`, `yyyy-MM-dd`, `dd thg MM yyyy`), và nhiều đoạn mô tả rớt 1 từ lẻ ở cuối dòng.
3. **Bố cục thẻ (Card) & khoảng trắng:** Xuất hiện cả hai thái cực đối lập — vừa **card-in-card** (`Tổng quan` thẻ chú ý, `Dinh dưỡng` gợi ý AI, `Phân tích` tương quan, `Hồ sơ sức khỏe`), vừa **danh sách thô không phân nhóm** (`Nhật ký trong ngày` trên `Hôm nay`), vừa **lệch lưới 2×2** trên `Tổng quan`.
4. **Biểu đồ & thanh tiến độ:** Thanh tiến độ dính chấm cuối thừa của Material 3 (`stopIndicator`); biểu đồ ở `Phân tích` ổn về cấu trúc nhưng còn số lẻ dài (`119,93 mmHg`) và nút `Giải thích bằng AI` bị FAB che.
5. **Biểu tượng (Icon) & nút disabled:** Một số icon bị lặp sai ngữ nghĩa (cả `Nhắc nhở` và `Cảnh báo theo dõi` dùng chung quả chuông); nút disabled có 2 kiểu đối lập: quá xám đặc gây cảm giác "chết" (`Bữa ăn từ ảnh`) hoặc quá mờ gần như tàng hình (`Health Connect`).
6. **Chuyển động & phản hồi tương tác:** Một số chỗ có 3 chỉ báo loading cùng lúc (`Hôm nay`), có màn treo loading vô hạn (`Báo cáo sức khỏe`), có biểu tượng nhấp nháy vô hạn (`PulsingIcon`) gây nhiễu trợ năng, và điều hướng Back từ AI toàn màn hình chưa tự nhiên.

### 3.2. Năm (05) Quy tắc Thiết kế Chuẩn (áp dụng khi sửa code ở giai đoạn tiếp theo)

1. **Quy tắc 1 — Một màn hình, một hành động chính, không chồng lấn vùng chạm (Single Primary CTA & Zero Overlap):**
   - Mỗi màn hình chỉ có **tối đa 1 nút hành động nổi bật nhất** (màu `primary`). Gỡ hoàn toàn FAB Trợ lý AI khỏi mọi màn hình chi tiết (`detail/*`), đưa lối vào AI về 1 vị trí cố định không bao giờ đè nội dung/Snackbar. Mọi danh sách cuộn có thanh đáy phải có `bottomPadding ≥ 96.dp`.
2. **Quy tắc 2 — Ngôn ngữ tiếng Việt đời thường, 0% thuật ngữ lập trình (Human-First Copy & Consistent Formatting):**
   - Cấm tuyệt đối các từ kỹ thuật trên UI (`API`, `Backend`, `JSON`, `capturedAt`, `connection`, `provenance`, `USER_INPUT`, `WALKING`, `Asia/Saigon`, `dữ liệu mẫu`, `phiên bản`).
   - Toàn app dùng chung 1 tiện ích định dạng: ngày **`dd/MM/yyyy`**, giờ **`HH:mm`**, dấu thập phân **`,`**, làm tròn phần trăm/huyết áp/nhịp tim về **số nguyên**, cân nặng/BMI tối đa **1 chữ số thập phân**, bật `tnum` cho mọi con số đo.
3. **Quy tắc 3 — Không lồng thẻ, lưới đồng đều, khoảng cách chuẩn 8dp (Flat Surface Hierarchy):**
   - Bỏ toàn bộ bố cục card-in-card: mỗi khối nội dung nằm trong 1 lớp `Surface` bo góc chuẩn **`16.dp`** (nhỏ/chip: `12.dp`, nút pill: `24.dp`), viền mảnh `1.dp` (`outlineVariant`), cách nhau `12.dp`–`16.dp`, lề ngang màn hình cố định `16.dp`. Hàng danh sách chạm được toàn hàng (`heightIn(min = 56.dp)`) kèm mũi tên `>`, bỏ nút `"Xem"` lặp lại.
4. **Quy tắc 4 — Biểu mẫu nhập liệu luôn dùng Bottom Sheet có cuộn & báo lỗi đúng ô (Keyboard & Validation Safe):**
   - Mọi biểu mẫu có từ 3 ô nhập trở lên (`Ghi bữa ăn`, `Thêm dấu hiệu sinh tồn`, `Nhắc nhở`) phải dùng **`ModalBottomSheet` có `verticalScroll` + `imePadding()` + chân nút `Hủy / Lưu` cố định**. Không bao giờ im lặng khi bấm Lưu rỗng, và chỉ tô đỏ đúng ô đang sai.
5. **Quy tắc 5 — Thiết kế an toàn cho người 60 tuổi (Accessible by Default):**
   - Hỗ trợ cỡ chữ hệ thống lên tới **200%**: tự động xếp dọc thẻ `[Chữ / Nút]` khi `fontScale ≥ 1.3f`, giữ nguyên nhãn chữ trên `NavigationBar` không bị cắt mất.
   - Đảm bảo tương phản ≥ 4.5:1 cho cả nút disabled và Dark mode (giảm độ chói của màu nhấn chính ở Dark mode xuống tông teal dịu hơn `#26A69A` thay vì neon gắt), và mọi nút bấm ≥ `48×48 dp`.

---

## 4. Bảng điểm từng màn hình (thang điểm 10)

| STT | Màn hình / Luồng | UX / Rõ ràng | UI / Thẩm mỹ | Dễ tiếp cận | Trung bình | Nhận xét ngắn |
|---|---|---:|---:|---:|---:|---|
| 1 | `Đăng nhập` & `Khôi phục mật khẩu` | 7,5 | 8,0 | 7,5 | **7,7** | Gọn, rõ, có nút Hiện mật khẩu và báo lỗi; trừ điểm lộ chữ `API` và đăng nhập xong không về `Tổng quan`. |
| 2 | `Tổng quan` (`overview`) | 6,0 | 6,0 | 4,5 | **5,5** | Lệch lưới 2×2, hàng truy cập nhanh không bấm được cả dòng, thiếu Nhịp tim, vỡ nặng ở chữ 200%, 2 nút tròn tranh chấp. |
| 3 | `Ghi nhanh sức khỏe` (`QuickAddSheet`) | 7,0 | 6,5 | 7,0 | **6,8** | Tiện thao tác nhanh nhưng trộn 3 kiểu nút và ghi thừa "lưu dữ liệu lên máy chủ". |
| 4 | `Hôm nay` (`today`) | 6,5 | 6,5 | 6,5 | **6,5** | Bố cục ngày dễ hiểu nhưng mất mục tiêu nước `2.200 ml`, 3 loading chồng lên nhau, nhật ký thiếu phân nhóm. |
| 5 | `Phân tích` (`insights`) | 6,5 | 6,5 | 6,0 | **6,3** | Có tương quan thói quen hữu ích nhưng số lẻ máy móc (`119,93 mmHg`, `+8,19%`), card-in-card, FAB che nút AI. |
| 6 | `Cẩm nang sức khỏe` (`health-guide`) | 6,5 | 6,0 | 6,5 | **6,3** | Nội dung rõ nhưng lặp tiêu đề 2 lần và thiếu `TopAppBar` chuẩn. |
| 7 | `Hồ sơ` (`profile`) | 6,5 | 6,5 | 5,0 | **6,0** | Đầy đủ lối vào, chạm được cả dòng; trừ điểm mất mục tiêu nước, trùng icon chuông, FAB che `Nhóm máu`, mất nhãn tab ở 200%. |
| 8 | `Tài khoản` (`account`) | 6,5 | 6,5 | 6,5 | **6,5** | Đủ xuất dữ liệu & xóa tài khoản; trừ điểm lộ `(JSON)`, email gãy `.com`, nút `Đăng xuất` đỏ to hơn `Xóa vĩnh viễn`. |
| 9 | `Trợ lý AI` (`AiAssistantBubble`) | 5,5 | 6,0 | 5,5 | **5,7** | Khung chat trống trơn không gợi ý câu hỏi, Back từ fullscreen bị kẹt popup, FAB đè mọi màn hình. |
| 10 | `Dinh dưỡng` + Form `Ghi bữa ăn` | 5,0 | 5,5 | 5,0 | **5,2** | FAB đè nút chính, form bấm Lưu rỗng im lặng, cắt ô thời điểm dùng, card-in-card, chật khi xoay ngang. |
| 11 | `Bữa ăn từ ảnh` (`MealPhotoRoute`) | 5,0 | 4,5 | 5,5 | **5,0** | Wall-of-text đầy `OpenAI/Backend/USDA`, ngày ISO, thiếu khung xem trước ảnh, 3 nút chọn ảnh thừa, nút mờ nặng nề. |
| 12 | `Dấu hiệu sinh tồn` + Form nhập | 4,0 | 4,5 | 4,0 | **4,2** | Dialog cắt đôi nút `Hủy`/`Lưu`, báo lỗi đỏ hàng loạt 5 ô trống, lộ chữ `API`, 7 thẻ chọn nguồn án ngữ đầu trang. |
| 13 | `Chỉ số cơ thể` (`body-metrics`) | 5,5 | 5,5 | 5,5 | **5,5** | Số thập phân dùng dấu `.` lệch chuẩn, bị 7 thẻ chọn nguồn đẩy nội dung chính xuống dưới. |
| 14 | `Tâm trạng` (`mood`) | 6,5 | 6,0 | 6,0 | **6,2** | Ghi nhanh tốt nhưng lộ `(capturedAt)` và FAB đè nút `Lưu cảm xúc`. |
| 15 | `Hoạt động & mục tiêu` (`activity`) | 4,5 | 5,0 | 5,0 | **4,8** | Lộ `USER_INPUT`, `WALKING`, `Thời lượng (giây): 1500`, `"dữ liệu mẫu"`, chôn Mục tiêu/Bài tập hướng dẫn sâu 5–7 trang cuộn. |
| 16 | `Hồ sơ sức khỏe` (`health-profile`) | 6,0 | 6,0 | 6,0 | **6,0** | Thông tin y tế đầy đủ nhưng ngày sinh ISO (`1999-05-14`), lộ `"Phiên bản hồ sơ 2"`, FAB che chữ. |
| 17 | `Hồ sơ y tế` (`medical-records`) | 6,0 | 6,0 | 6,0 | **6,0** | Hiện tệp PDF gọn nhưng ngày ISO (`2026-12-11`), 2 FAB cạnh tranh nhau. |
| 18 | `Nhắc nhở` (`reminders`) | 5,5 | 5,5 | 5,0 | **5,3** | 2 FAB che công tắc và giờ nhắc, giấu xóa bằng nhấn giữ, nút `"Đã lỡ"`, lộ `Asia/Ho_Chi_Minh`. |
| 19 | `Cảnh báo theo dõi` (`smart-alerts`) | 5,0 | 5,5 | 5,5 | **5,3** | Mâu thuẫn nhãn `Đã tắt` vs công tắc bật xanh, FAB che nút `Sửa`, lộ `"Quyền thông báo Android"`. |
| 20 | `Health Connect` (`health-connect`) | 4,5 | 4,5 | 4,5 | **4,5** | Lộ `connection`, `provenance`, `Màn này`, nút mờ gần như vô hình, FAB đè chữ, checkbox bật/tắt mâu thuẫn. |
| 21 | `Báo cáo sức khỏe` (`reports`) | 2,0 | 3,5 | 3,0 | **2,8** | **Treo vòng xoay tải vô hạn**, không hiện PDF báo cáo đã tạo, FAB đè chip `7 ngày`, lộ `Asia/Saigon`. |
| | **Điểm trung bình toàn ứng dụng** | **5,6** | **5,7** | **5,4** | **5,6 / 10** | Có tính năng thực tế tốt nhưng vướng nhiều lỗi hiển thị/UX cơ bản cần xử lý trước khi demo đồ án. |

---

## 5. Top 10 việc nên sửa trước (Ưu tiên theo tác động thực tế)

1. **Sửa lỗi treo loading vô hạn ở màn `Báo cáo sức khỏe` (F-06):** Để tính năng xuất & xem PDF cho bác sĩ hoạt động tức thì, không kẹt spinner.
2. **Gỡ FAB Trợ lý AI khỏi toàn bộ màn hình chi tiết và dời lối vào AI lên vị trí không đè chữ/nút/Snackbar (F-01, F-10, F-28):** Giải quyết cùng lúc lỗi va chạm hiển thị nặng nhất trên hơn 15 màn hình.
3. **Chuyển `Thêm dấu hiệu sinh tồn` và `Ghi bữa ăn` sang `ModalBottomSheet` có cuộn + chân nút cố định + sửa logic báo lỗi (F-19, F-20, F-22):** Khắc phục cắt đôi nút `Hủy/Lưu`, bỏ báo lỗi đỏ hàng loạt các ô tùy chọn, và bổ sung báo lỗi khi bấm `Lưu` rỗng ở `Ghi bữa ăn`.
4. **Sửa hỗ trợ cỡ chữ 200% (F-02):** Khôi phục nhãn chữ thanh điều hướng đáy và tự động xếp dọc thẻ có nút bên phải khi `fontScale ≥ 1.3f`.
5. **Thay khối 7 thẻ `HealthSelectionPanel` bằng 1 thanh chip lọc gọn ở `Hoạt động`, `Sinh tồn`, `Chỉ số cơ thể` + Việt hóa toàn bộ enum (`WALKING`, `USER_INPUT`, giây → phút, bỏ `"dữ liệu mẫu"`) (F-21):** Đưa biểu đồ, mục tiêu và bài tập hướng dẫn lên ngay đầu màn hình.
6. **Tổng rà soát ngôn ngữ & định dạng toàn app (F-03, F-04):** Xóa 100% từ kỹ thuật (`API`, `Backend`, `JSON`, `capturedAt`, `connection`, `provenance`, `Asia/Saigon`, `OpenAI/USDA` dài dòng) và thống nhất ngày `dd/MM/yyyy` + dấu phẩy thập phân + làm tròn số đo.
7. **Sửa đồng bộ dữ liệu thực tế giữa các màn hình (F-09, F-13, F-16):** Đăng nhập xong vào thẳng `Tổng quan`; hiển thị đúng mục tiêu nước `2.200 ml` ở `Hôm nay` & `Hồ sơ`; hiển thị đúng `Nhịp tim` nhập tay ở `Số đo gần nhất` trên `Tổng quan`.
8. **Chỉnh lại lưới 2×2 đồng đều và cho phép bấm toàn bộ hàng truy cập nhanh trên `Tổng quan` (F-07, F-08):** Thay nút `"Xem"` lặp lại bằng mũi tên `>`, tạo cảm giác cân đối ngay từ màn hình đầu tiên.
9. **Làm mới màn `Bữa ăn từ ảnh` và khung trống `Trợ lý AI` (F-23, F-25):** Thêm khung xem trước ảnh 16:9, gộp còn 2 nút chụp/chọn, rút gọn đoạn xin đồng ý thành 2 dòng dễ đọc; thêm 3–4 chip câu hỏi gợi ý cho Trợ lý AI và sửa nút Back từ chế độ toàn màn hình.
10. **Đồng bộ trạng thái & hoàn thiện chi tiết an toàn (F-14, F-17, F-27, F-29):** Xử lý mâu thuẫn `Đã tắt`/công tắc bật ở `Cảnh báo theo dõi`, giảm từ 3 xuống 1 chỉ báo loading ở `Hôm nay`, sửa phân cấp đỏ nút `Đăng xuất` vs `Xóa tài khoản`, và cải thiện độ tương phản nút mờ ở `Health Connect`.

---

## 6. Danh sách màn hình & luồng CHƯA kiểm tra được (Minh bạch QA)

Các hạng mục sau **chưa được kiểm tra thực tế** trên giả lập trong phiên đánh giá này (không suy đoán kết quả từ mã nguồn):

1. **Màn hình `Đăng ký tài khoản` (`Register`) & luồng `Xóa vĩnh viễn tài khoản` thật:** Đã kiểm tra giao diện khu vực nút ở `Tài khoản` (`103_account_bottom.png`), nhưng chưa đăng ký mới và chưa bấm xác nhận xóa thật để bảo toàn nguyên vẹn dữ liệu 14 ngày của tài khoản mẫu `minhquan.nguyen@gmail.com`.
2. **Gọi AI trả phí thực tế (`Bữa ăn từ ảnh` nhận diện ảnh bằng OpenAI & `Trợ lý AI` sinh câu trả lời từ OpenAI):** Backend cục bộ chạy với `AI_REAL_ENABLED=false` theo yêu cầu không gọi dịch vụ tính phí khi chưa được cho phép, nên chỉ đánh giá giao diện, phần xin đồng ý và điều hướng; chưa kiểm tra chất lượng câu trả lời hay tốc độ phản hồi AI thật.
3. **Chụp ảnh thực từ camera & chọn tệp PDF thực từ bộ nhớ thiết bị:** LDPlayer không có camera vật lý; mới kiểm tra danh sách PDF đã có sẵn trên `Hồ sơ y tế` (`34_medical_records.png`), chưa thử chọn tệp vượt dung lượng/sai định dạng từ trình chọn tệp Android.
4. **Trình đọc màn hình `TalkBack`:** Ảnh hệ thống LDPlayer không cài đặt sẵn gói `TalkBack` / Android Accessibility Suite (`pm list packages` trả về rỗng), nên chưa kiểm tra được thứ tự tiêu điểm (`focus order`) và `contentDescription` bằng giọng đọc thực tế.
5. **Cấp quyền & đồng bộ dữ liệu thật từ `Health Connect`:** LDPlayer chạy Android 9 (API 28), không cài được ứng dụng Health Connect, nên chỉ kiểm tra được trạng thái chưa cài đặt/chưa cấp quyền (`92_health_connect_top.png`), chưa kiểm tra được luồng cấp quyền từng phần và kéo dữ liệu thật từ thiết bị đeo.
6. **Màn hình chi tiết `Giấc ngủ` (`detail/sleep`) & hộp thoại đếm giờ `Bài tập có hướng dẫn` (`GuidedWorkoutSheet`):** Mới thấy thẻ `Giấc ngủ` trạng thái trống trên `Tổng quan` (`03_overview_bottom.png`) và chưa mở được dialog đếm giờ tập do danh sách thẻ nguồn trên `Hoạt động` quá dài.
7. **Bàn phím mềm (Gboard/IME) đè ô nhập trên điện thoại thật:** Trên LDPlayer, chế độ bàn phím cứng không hiển thị vùng phím ảo lên màn hình ngay cả khi đã bật `show_ime_with_hard_keyboard=1` (chỉ hiện biểu tượng bàn phím trên thanh trạng thái ở `96_vitals_editor_keyboard_real.png`). Tuy nhiên, việc hộp thoại đã tự cắt mất nút `Lưu` ngay cả khi chưa có bàn phím mềm là bằng chứng đủ chắc chắn rằng lỗi sẽ còn nặng hơn trên điện thoại thật.
8. **Độ mượt chuyển động theo khung hình (60fps / animation curve):** Ảnh chụp tĩnh không thể đánh giá chắc chắn độ mượt khi chuyển tab, mở bottom sheet hay cập nhật thanh tiến độ; chỉ xác nhận trực tiếp được hành vi khi bật `Reduce Motion` (`animator_duration_scale=0`, `77_reduce_motion_today.png`), hiệu ứng nhấp nháy vô hạn trên `Tổng quan` và vòng xoay kẹt vô hạn trên `Báo cáo sức khỏe`.
9. **Thử phá bấm liên tục (double-tap / rapid tap) lên nút gửi biểu mẫu tạo mới:** Chưa thực hiện kịch bản spam bấm tạo nhiều bản ghi trùng vào cơ sở dữ liệu thật để giữ sạch bộ dữ liệu 14 ngày.
