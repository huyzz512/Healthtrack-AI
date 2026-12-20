# Hoàn thiện Android theo bản đánh giá — 12/12/2026

Phân công: thành viên 1 phụ trách Android; dùng Backend hiện hành, gắn AI/OTP thật sau. Phạm vi task hiện tại cho phép hoàn thiện Android, không thay đổi API hoặc triển khai các ý tưởng Backend chưa duyệt.

## Thay đổi

| Khu vực | Kết quả |
|---|---|
| `feature/analytics/` | Bộ chọn thời gian/nhóm/nguồn/mục tiêu; biểu đồ đường/cột, chạm chọn ngày và nút hỗ trợ; thiếu dữ liệu giữ trống, tâm trạng theo tần suất, HALF_UP từ phân số |
| `feature/reports/ReportsFeature.kt` | Cấu hình báo cáo theo lựa chọn, metadata từ `query`, phân trang, cập nhật trạng thái có giới hạn khi hiển thị, retry/version/idempotency, mở/lưu PDF với cache và FileProvider đã có |
| `feature/activity/ActivityFeature.kt` | Lựa chọn tiếng Việt thay nhập mã enum; validation mục tiêu; lọc payload nguồn theo CCR-009; lỗi trong dialog và giữ dữ liệu nhập khi lỗi; tải thêm danh sách và xem tiến độ theo múi giờ đã lưu của mục tiêu |
| `feature/dashboard/DashboardFeature.kt` | Route Giấc ngủ qua Analytics SLEEP, liên kết Health Connect; route Cẩm nang từ Phân tích |
| `ui/screens/insights/InsightsScreen.kt` | Cẩm nang có đường vào/quay lại và tiêu đề đúng mục đích |
| `core/presentation/` | Giấc ngủ không còn placeholder UNAVAILABLE; bỏ UI Foundation không còn được tham chiếu, giữ schema và dữ liệu Room |
| `res/values/strings.xml`, `EnumChipGroup.kt` | Nhãn tiếng Việt cho biểu đồ/nguồn/trạng thái/nhóm/hoạt động; lựa chọn có thể khóa khi đang lưu |
| `app/build.gradle.kts` | Chặn build release thiếu base URL HTTPS hợp lệ; không tăng version hoặc thêm dependency |
| Unit tests | Thêm 18 test cho payload đúng hợp đồng, biên ngày/nguồn/mục tiêu, số 0 so với ngày thiếu/xung đột, HALF_UP, input/phân trang hoạt động, idempotency báo cáo và từ chối MIME không phải PDF; cập nhật kỳ vọng availability theo các route đã tích hợp |

API dựa trên CCR-009/CCR-010 đã duyệt. Không thêm API/DTO/enum/đơn vị/cơ chế xác thực, không thay đổi server. Các thay đổi có sẵn khi bắt đầu ở Manifest, AiAssistant, network security và các ảnh bị xóa không được hoàn nguyên hoặc nhận là kết quả của lần sửa này. Với `ApiFailure.kt`, giữ nguyên phần sửa có sẵn và chỉ bổ sung thông báo tiếng Việt cho các lỗi CCR-009/CCR-010 đã phát hành.

## Kiểm tra

- `git diff --check`: **PASS**.
- `gradlew.bat assembleDebug testDebugUnitTest lintDebug --offline --max-workers=2`: **PASS**, exit 0, `BUILD SUCCESSFUL` trong 4 phút 11 giây.
- `assembleDebug`: **PASS**, APK: `android/app/build/outputs/apk/debug/app-debug.apk`.
- `testDebugUnitTest`: **PASS — 137 test, 0 failures, 0 errors, 0 skipped**.
- `lintDebug`: **PASS — 0 errors, 12 warnings**. Các cảnh báo còn lại ở cấu hình SDK, thứ tự/default của Modifier trong các màn sẵn có, backup rules và ObsoleteSdkInt; không thêm baseline, suppression hoặc tắt kiểm tra.
- `:app:validateReleaseApi -PhealthtrackApiBaseUrl=https://example.com/api/v1/ --offline --max-workers=2`: **PASS**. Chỉ kiểm tra cú pháp/cấu hình, không gọi hoặc xác nhận server ví dụ này.
- `:app:validateReleaseApi -PhealthtrackApiBaseUrl=http://127.0.0.1:3001/api/v1/ --offline --max-workers=2`: **FAIL có chủ đích, đúng kỳ vọng**, từ chối URL HTTP với thông báo yêu cầu HTTPS.
- `assembleRelease -PhealthtrackApiBaseUrl=https://example.com/api/v1/ --dry-run --offline --max-workers=2`: **PASS**, đồ thị tác vụ có `validateReleaseApi` trước `preReleaseBuild`. Build/signing release thực: **NOT VERIFIED**.
- Kiểm thử thiết bị/connected E2E: **NOT VERIFIED**. `adb devices -l` không có thiết bị và `emulator -list-avds` không có AVD trong môi trường hiện tại.
- Live AI/OTP, staging HTTPS và PDF tải thật: **NOT VERIFIED**; xem bàn giao Backend.

Môi trường kiểm tra: Windows, JDK 21.0.12.1, Gradle wrapper của repo và cache tại `C:/Users/Dai/.gradle`. Lượt offline đầu bị thiếu cache dependency. Sau lượt tải cache, build/test được chạy lại trên mã cuối cùng; lỗi biên dịch test phân trang ở lượt trước do main classes được tạo trước khi bổ sung phân trang không còn xuất hiện ở lượt cuối. Lint từng phát hiện `LocalContextGetResourceValueCall`; đã sửa bằng `stringResource`, đồng thời dùng `plurals` cho số ngày để bỏ cảnh báo mới. Không đổi dependency hoặc tắt test/lint để xử lý.

## Giới hạn và bước tiếp

- Giấc ngủ nhập tay cần contract change hai bên trước khi thực hiện; màn hiện tại dùng nguồn Health Connect được chọn rõ ràng.
- AI summary trong report vẫn `false` theo hợp đồng, không bật một tùy chọn mà server từ chối.
- Health Connect vẫn foreground snapshot; nền/change-token cần duyệt và triển khai riêng. Không tự thêm WorkManager/quyền mới.
- Các chuỗi mới và nhãn enum trong các màn được sửa đã Việt hóa; không tuyên bố mọi chuỗi cũ toàn bộ ứng dụng đã được chuyển sang resources hoặc đã kiểm thử đa ngôn ngữ.
- LocalHealthEntry giữ lại schema và data layer; không tạo migration/xóa dữ liệu người dùng chỉ để dọn scaffolding.
- Vận động có nút tải thêm riêng cho mục tiêu, buổi tập, lịch sử và gợi ý; không dừng im lặng ở trang đầu.

File bàn giao: [member-2-backend-handoff-2026-12-12.md](member-2-backend-handoff-2026-12-12.md).
