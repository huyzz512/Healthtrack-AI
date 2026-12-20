# Kiểm tra nâng cấp UI/UX Android — 13/12/2026

## Phạm vi và bảo toàn logic

Đã đọc `AGENTS.md`, `android/AGENTS.md` và `member-2-handoff-2026-12-13.md`.
Chỉ sửa trong `android/`, không đổi dependency, cấu hình env, API/DTO/enum dùng chung.
Working tree có thay đổi từ các lượt trước; so sánh checksum với snapshot đầu lượt
xác nhận các file ngoài Android không đổi trong lượt này.

So sánh trực tiếp với snapshot đầu lượt: `AiAssistantViewModel`, phần state/logic
Dashboard và toàn bộ `NetworkModule.kt` giữ nguyên. Cách ly theo `accountId`, version
từ GET conversation, timeout đọc/call 35s/45s và các nhánh lỗi 429/mất mạng được giữ nguyên.
Không gọi API AI trả phí, không gửi OTP thật trong lượt kiểm tra UI này.

## Các file sửa trong lượt này

Các đường dẫn Kotlin dưới đây tính từ `app/src/main/java/com/healthtrackai/app/`:

| File | Thay đổi |
| --- | --- |
| `core/presentation/HealthDisplayFormat.kt` (mới) | Format số vi-VN, ngày và giờ địa phương cho hiển thị; giá trị thiếu vẫn là null. |
| `core/navigation/HealthTrackNavHost.kt` | Truyền callback quay lại cho màn Tài khoản; giữ chuyển cảnh chi tiết hiện có. |
| `feature/account/AccountFeature.kt` | TopAppBar, nút quay lại và tải lại; thẻ danh tính/thông tin liên hệ chuyển thành cột khi chữ lớn, màu avatar theo theme. |
| `feature/activity/ActivityFeature.kt` | Bỏ cụm FAB, dùng hành động theo section và nút ghi buổi tập ở thanh đáy; số và phần trăm tiến độ từ máy chủ. |
| `feature/aiassistant/AiAssistantFeature.kt` | Chỉ đổi hiển thị hạn bản xem trước sang giờ địa phương, có khoảng trắng; không đổi ViewModel. |
| `feature/analytics/AnalyticsChart.kt` | Pill ngày/số, mốc ngày trung gian, nhấn mạnh ngày chọn, nhãn trạng thái gọn; giữ animation, fill theo đoạn và semantics. |
| `feature/analytics/AnalyticsFeature.kt` | Bỏ nhãn AVAILABLE lặp; format ngày và số kết quả. |
| `feature/dashboard/DashboardOverviewRepository.kt` | Đọc tiến độ mục tiêu được chọn từ GET dashboard hiện có, đúng ngày/nguồn/trạng thái; không thêm request. |
| `feature/dashboard/DashboardOverviewPresentation.kt` | Phụ đề hoạt động gọn, số buổi và nguồn nhập tay. |
| `feature/medicalrecords/MedicalRecordsFeature.kt` | Padding đáy danh sách 128dp để card cuối lên trên FAB. |
| `feature/mood/MoodScreen.kt` | Lưới 3+2 cân đối, một cột khi chữ lớn, badge pastel, header gọn và vùng cuộn phía trên nút lưu. |
| `feature/nutrition/NutritionScreen.kt` | Nhãn thứ đầy đủ, thanh ngày cuộn ngang, padding đáy 128dp; nút ghi bữa ăn ở thanh đáy, không đè bộ lọc/card; tổng kết và card bữa ăn chuyển bố cục khi chữ lớn. |
| `ui/screens/overview/OverviewScreen.kt` | Chào theo tên, mô tả AI đầy đủ, hoạt động có tiến độ thật, thêm shortcut bữa ăn/tâm trạng/sinh tồn. |
| `ui/screens/profile/ProfileScreen.kt` | Căn chỉnh tài khoản, icon ManageAccounts, ngày sinh dd/MM/yyyy. |

File khác:

- `app/src/main/res/values/strings.xml`: các chuỗi mới/sửa được đưa vào resource.
- `app/src/test/java/com/healthtrackai/app/ui/HealthDisplayFormatTest.kt` (mới): 4 test.
- `app/src/test/java/com/healthtrackai/app/feature/dashboard/OverviewGoalProgressTest.kt` (mới): 3 test.
- `qa/ui-polish-device-qa.ps1` (mới): điều hướng/đọc dữ liệu UI qua ADB, lưu ảnh/kết quả và khôi phục cấu hình thiết bị.
- Báo cáo này.

Đã kiểm tra và giữ phần đã có: `HealthTypography`/`tnum`, `HealthEmptyState`,
`HealthSkeletonCard`, PullToRefreshBox ở Overview/Today/Analytics/Reports,
AnimatedVisibility ở bộ lọc/báo cáo, AnimatedContent theo khoảng ngày, fade cho tab
và slide+fade cho màn chi tiết. Không thêm lại component trùng lặp.

## Build, unit test và lint

Tại `android/`, JDK 21, chạy:

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug --offline --max-workers=2 --no-daemon
.\gradlew.bat :app:validateReleaseApi -PhealthtrackApiBaseUrl=https://example.com/api/v1/ --offline --max-workers=2
```

- Build: PASS.
- Unit test: **176 PASS, 0 failure, 0 error, 0 skipped** (tăng 7 test so với đầu lượt).
- Các test hiện có về ngày thiếu/xung đột/giá trị 0 được quan sát và ngắt đoạn line vẫn PASS.
- Lint: **0 errors, 12 warnings**, giữ mức đầu lượt: OldTargetApi (1),
  GradleDependency (1), ModifierParameter (7), DataExtractionRules (1), ObsoleteSdkInt (2).
- Không thêm suppression/baseline, không giảm assertion hoặc tắt test.
- `validateReleaseApi`: PASS; lệnh này kiểm tra URL HTTPS mẫu, không thay URL debug.
- `git diff --check`: PASS.

APK debug vẫn dùng `http://127.0.0.1:3001/api/v1/`. Cài bằng `adb install --no-streaming -r`
trên `127.0.0.1:5555`; SHA-256 APK trên thiết bị khớp file build.
Giữ `adb reverse tcp:3001 tcp:3000`.

## LDPlayer QA

Thiết bị `127.0.0.1:5555`, Android API 28, màn hình 1080×1920. Kết quả cuối:

| Giao diện | Chiều rộng | fontScale | Kết quả |
| --- | --- | --- | --- |
| Light | 360dp (density 480) | 1.0 | 12/12 PASS |
| Dark | 360dp (density 480) | 1.0 | 12/12 PASS |
| Light | 320dp (density 540) | 2.0 | 12/12 PASS |
| Dark | 320dp (density 540) | 2.0 | 12/12 PASS |

Tổng **48/48 lượt mở màn và các kiểm tra kèm theo PASS**: Overview, sheet ghi
nhanh, Nutrition, Activity, MedicalRecords, Mood, Account, AI, Profile, Analytics,
Today, Reports. Đã xem ảnh thực tế của các bố cục trọng yếu. Các màn có sửa bổ sung
sau lượt đầu được cài lại APK và chạy lại trường hợp tương ứng ở cả bốn cấu hình.

- Header đã lấy tên tài khoản; mô tả AI đủ nội dung, nút Chi tiết vẫn tới được khi cuộn.
- Hoạt động hiển thị số buổi/nguồn gọn và tiến độ từ GET dashboard; không tự điền 0 vào mục thiếu.
- Sheet có lối tắt bữa ăn, tâm trạng, sinh tồn; không nhấn các nút lưu dữ liệu trong lượt UI này.
- Nutrition/Activity dùng thanh hành động riêng. Xác nhận cuối danh sách bằng cách
  cuộn tiếp và so sánh nội dung/vị trí không thay đổi; card cuối và các nút của card vẫn tới được.
- MedicalRecords: card cuối cuộn lên trên FAB.
- Mood: đo toàn bộ card Lo lắng nằm trên thanh lưu; bố cục 3+2 ở chữ thường và một cột khi chữ lớn.
- Account: nút mũi tên quay về Dashboard; thẻ tên và liên hệ không bị ép vào cột hẹp khi chữ 200%.
- Profile: ngày sinh minh họa hiển thị `12/04/2000`; nút Tài khoản điều hướng đúng.
- Pull-to-refresh đã thực hiện ở Overview/Today/Analytics/Reports trong cả bốn cấu hình.
- Bar chart: chạm đổi ngày, số vi-VN, pill ngày và khoảng thiếu dữ liệu được giữ.
- Kiểm tra bổ sung ở Light/360dp/1.0 và Dark/320dp/2.0: đổi 30 ngày, mở khoảng
  tùy chọn, đóng/mở nguồn và mục tiêu, đóng/mở tùy chỉnh báo cáo đều PASS.
- Line chart: thấy hai đoạn và phần tô nền tách rời qua ngày thiếu; chạm 10/12
  vẫn là `—`, mốc trục giữa `10/12` còn hiển thị, ngày có quan sát có halo/viền trắng.
- Hạn preview AI được kiểm tra bằng unit test với hai múi giờ; không tạo/gửi lượt AI trả phí để kiểm tra định dạng.

JSON kết quả và ảnh nằm trong `android/build/ui-polish-qa/` (được Git ignore):
`light-standard-results.json`, `dark-standard-results.json`,
`light-large-results.json`, `dark-large-results.json`,
`extra-light-standard.json`, `extra-dark-large.json`.
Ảnh theo mẫu `polish-{light|dark}-{standard|large}-{screen}.png`, có thêm
`-bottom`, `-fifth`, `-details`, `-line-gap` và `-line-selected`.

Công cụ ADB tạm đặt animator scale = 0 để UI Automator đọc được cây accessibility
khi app có hiệu ứng lặp. Duration/easing được kiểm tra ở mã nguồn; không coi đây
là phép đo FPS hoặc cảm nhận chuyển động trên thiết bị thật. Các thao tác mới dùng
vùng tối thiểu 48dp hoặc kích thước chạm mặc định của Material 3.

Ảnh đối chiếu: [ngày thiếu dữ liệu trên line chart](../build/ui-polish-qa/polish-diagnostic-date-before.png),
[tâm trạng chữ lớn](../build/ui-polish-qa/polish-dark-large-mood-fifth.png),
[tài khoản chữ lớn](../build/ui-polish-qa/polish-dark-large-account.png),
[tổng kết dinh dưỡng chữ lớn](../build/ui-polish-qa/polish-light-large-nutrition-summary.png).

Sau QA khôi phục density 480, fontScale 1.0, night mode no và xóa override
animator scale để dùng giá trị mặc định ban đầu (settings trả null). APK mới vẫn
được cài, dữ liệu và đăng nhập được giữ, reverse 3001 → 3000 được giữ.

## Các mục cần thiết bị phù hợp

LDPlayer hiện tại chạy Android API 28. Các mục sau **NOT VERIFIED** trong lượt này:

- Android API 31–32: quyền exact alarm và hành vi nhắc nhở qua Doze/reboot.
- Android API 33+: quyền thông báo lúc chạy và Health Connect với provider tương thích.
- Android API 34+: Health Connect tích hợp hệ thống, quyền/đồng bộ và dữ liệu thiết bị đeo thật.
- Giấc ngủ từ Health Connect chưa có nguồn đồng bộ trên LDPlayer; giữ trạng thái chưa đồng bộ, không tạo dữ liệu thay thế.
- Cảm nhận rung haptic cần thiết bị có motor rung; trên LDPlayer kiểm tra được đổi ngày bằng chạm và giữ lời gọi TextHandleMove.

Các phụ thuộc Backend/AI còn lại giữ theo [bàn giao Thành viên 2](member-2-handoff-2026-12-13.md);
lượt UI này không thay hạn mức hay thực hiện lại yêu cầu AI trả phí.
