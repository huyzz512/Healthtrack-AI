# Kiến trúc Android — HealthTrack AI

> **Cập nhật**: 20/12/2026 — phản ánh hiện trạng tích hợp 17 cụm chức năng (Phases 1–11 + Giai đoạn nâng cấp WOW).

## 1. Phong cách kiến trúc & Phân tầng

Ứng dụng sử dụng một module Gradle `:app` duy nhất với ranh giới theo package (`Presentation → Domain → Data`, mô hình **MVVM / UDF**), giữ tốc độ build gọn nhẹ trong khi vẫn đảm bảo tách biệt trách nhiệm:

```text
Compose Screen (Stateless UI, Material 3, Inter tnum)
        │  UiEvent / callbacks
        ▼
ViewModel (StateFlow<UiState>, Channel<UiEffect>)
        │
        ▼
Repository / Domain Helpers (Validation, Provenance, Mapping)
   ┌────┴──────────────┬────────────────────┐
   ▼                   ▼                    ▼
Retrofit / OkHttp   Room + DataStore     Android OS APIs
(Bearer JWT,        (AES-256-GCM         (Health Connect,
 1x401 refresh)      encrypted queues)    AlarmManager,
                                          FileProvider)
```

- **UI (Compose)** không gọi trực tiếp Retrofit, Room hay truy cập token; mọi trạng thái loading, empty, error, offline, Health Connect không khả dụng và enum lạ từ server đều được xử lý an toàn không crash.
- **Cô lập tài khoản (Account Isolation)**:
  - `DashboardScreen` bọc cây tab và `RemindersViewModel` trong `key(state.accountId)`.
  - `DefaultAuthRepository.signIn()` xoá `ACCOUNT_ID` cũ trước khi lưu phiên mới.
  - `AuthSessionEventBus` phát `SharedFlow` (`SignedIn`, `SignedOut`, `NeedsSignIn`); `HealthTrackApplication` tự động xoá sạch cache PDF riêng tư và huỷ toàn bộ `AlarmManager` ngay khi hết phiên hoặc đăng xuất.

---

## 2. Cấu trúc Package (`com.healthtrackai.app`)

### `core/` — Hạ tầng dùng chung
- `designsystem/` & `ui/theme/`: Hệ màu Slate & Teal Material 3 hoàn chỉnh (`Light`, `Dark`, `System` lưu qua DataStore), chuyển màu mượt 280ms, font `Inter` với `tnum`, tuân thủ tương phản WCAG AA.
- `navigation/`: `HealthTrackNavHost` điều hướng gốc (`Auth`, `Account`, `Dashboard` 4 tab: Tổng quan · Hôm nay · Phân tích · Hồ sơ) và deep link `healthtrack://smart-alerts/{id}`.
- `network/`: `NetworkModule`, `AuthorizationHeaderInterceptor`, `ServerTimeProvider`, `ApiFailure` / `parseApiFailure`, `PhaseApi`.
- `security/`: `EncryptedSessionStore` (Android Keystore AES-256-GCM lưu `accessToken`, `refreshToken`, `accountId` vào DataStore), `EncryptedHealthPayloadCodec`.
- `database/`: `HealthTrackDatabase` (Room v4, migration 1→4) chứa `reminder_cache`, `reminder_pending_operations`, `journal_pending_operations` (toàn bộ payload nhạy cảm được mã hoá AES-GCM và gắn `accountId`).
- `healthconnect/`: `HealthConnectGateway`, `HealthConnectAvailabilityMapper`, `AndroidHealthConnectSnapshotReader` (đọc phân trang 6 loại dữ liệu: `STEPS`, `HEART_RATE`, `SLEEP`, `EXERCISE`, `WEIGHT`, `HEIGHT` với timestamp UTC nanosecond và nguồn gốc đầy đủ).

### `feature/` — 17 cụm chức năng tích hợp
| Nhóm | Package | Tính năng chính |
|---|---|---|
| Xác thực & Tài khoản | `auth`, `account` | Đăng nhập/Đăng ký, OTP xác minh liên hệ tự nguyện, quên/đặt lại mật khẩu, đổi tên, đăng xuất thiết bị hiện tại hoặc tất cả thiết bị (`scope=ALL`), tự động refresh JWT có mutex chống race condition |
| Tổng quan & Hôm nay | `dashboard`, `ui/screens/overview`, `ui/screens/today` | **Bản tin Hành động Hôm nay** (`DailyActionBrief`), thẻ chỉ số tổng quan, Quick-Add Hub, dòng thời gian nước/dinh dưỡng theo ngày |
| Hồ sơ Y tế & Cá nhân | `healthprofile`, `medicalrecords`, `ui/screens/profile` | **Thẻ Y tế Khẩn cấp (Medical ID Card)**, hồ sơ sức khoẻ có CAS versioning, upload/download hồ sơ PDF/ảnh riêng tư qua `FileProvider` cache (không public URL) |
| Chỉ số cơ thể & Sinh tồn | `bodymetrics`, `vitals` | CRUD chỉ số cơ thể + BMI, CRUD dấu hiệu sinh tồn kèm **vòng khép kín tự động kiểm tra Smart Alert tức thì** sau khi lưu |
| Nhắc lịch & Nhật ký | `reminders`, `nutrition`, `mood`, `journals` | Nhắc lịch 4 loại (`WATER`, `SLEEP`, `MEDICATION`, `APPOINTMENT`) với `AlarmManager` + `ReminderScheduleEngine` (DST/timezone), kênh thông báo thường & im lặng, hàng đợi offline mã hoá |
| Vận động & Đồng bộ | `activity`, `healthconnect` | Full CRUD buổi tập (bước, quãng đường, kcal, ghi chú), tổng kết 7 ngày, mục tiêu + tiến độ + lịch sử điều chỉnh (`revisions`), gợi ý mẫu gắn nhãn, đồng bộ Health Connect foreground theo snapshot + hàng đợi batch |
| Phân tích, Báo cáo, AI & Cảnh báo | `analytics`, `reports`, `aiassistant`, `smartalerts` | Biểu đồ Compose Canvas hỗ trợ **chạm & vuốt ngang** + so sánh nửa sau/nửa đầu, **Gói PDF đi khám bác sĩ 1 chạm** + tiến trình 3 bước, **AI Health Copilot đa lượt** (hội thoại đã lưu, bộ chọn ngữ cảnh linh hoạt, cổng consent & preview minh bạch), trung tâm cảnh báo ngưỡng cá nhân kèm offline queue |

---

## 3. Bảo mật & Quyền riêng tư phía Android

1. **Không lưu API key dịch vụ ngoài trên APK**: Mọi khoá OpenAI, MinIO/S3, OTP nằm hoàn toàn ở Backend.
2. **Bảo vệ dữ liệu tại chỗ**: Token phiên, cache nhắc lịch và hàng đợi offline được mã hoá bằng Android Keystore AES-256-GCM; tệp PDF/hồ sơ y tế lưu trong cache riêng và bị xoá ngay khi đăng xuất.
3. **Chặn rò rỉ qua sao lưu hệ điều hành**: `android:allowBackup="false"`, kèm `data_extraction_rules.xml` và `backup_rules.xml` loại trừ toàn bộ DB, SharedPreferences và tệp cục bộ khỏi cloud backup & device transfer.
4. **Bảo mật kết nối Release**: `usesCleartextTraffic="false"`, `network_security_config.xml` khoá HTTPS, và task Gradle `validateReleaseApi` cấm build release với placeholder `api.invalid`.
5. **Trung thực dữ liệu & Provenance**: Không trộn dữ liệu `HEALTH_CONNECT` với `USER_INPUT`, không cho sửa bản ghi nhập từ Health Connect, không biến ngày thiếu dữ liệu thành `0`, luôn hiển thị cảnh báo miễn trừ trách nhiệm y tế cho AI & Smart Alerts.

---

## 4. Tác vụ thiết bị & Giới hạn hiện tại

- **AlarmManager & BroadcastReceivers**: Xử lý nhắc lịch cục bộ (`ReminderAlarmReceiver`, `ReminderNotificationActionReceiver`, `ReminderSystemEventReceiver` khi `BOOT_COMPLETED` / đổi múi giờ / đổi quyền Exact Alarm).
- **Đồng bộ Health Connect**: Hiện dùng đồng bộ chủ động (foreground snapshot 30 ngày theo CCR-008); đồng bộ nền định kỳ bằng WorkManager & Change Token thuộc phạm vi mở rộng sau khi duyệt CCR/DR.
- **Kiểm thử API 31+/33+/34+**: Hiện mới xác minh trên LDPlayer API 28; các kịch bản Exact Alarm API 31+, quyền thông báo runtime API 33+, Doze, Reboot và Health Connect hệ thống API 34+ sẽ được kiểm thử trên thiết bị thật ở bước nghiệm thu cuối.
