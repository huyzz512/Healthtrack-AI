# Chạy giao diện HealthTrack mới

## Khởi chạy

Giữ nguyên project Android, không cài dependency mới. Dùng JDK 21:

```powershell
cd android
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug --offline --max-workers=2 --no-daemon
adb connect 127.0.0.1:5555
adb -s 127.0.0.1:5555 install --no-streaming -r app/build/outputs/apk/debug/app-debug.apk
adb -s 127.0.0.1:5555 shell am start -n com.healthtrackai.app/.MainActivity
```

Không cần backend để dùng giao diện mới. Qua ba bước giới thiệu và chọn đồng ý
hoặc để sau. Sau đó dùng bốn tab và nút thêm bản ghi.

## Cờ dữ liệu

`ui/product/ProductMock.kt`: `ENABLED = true` bật trải nghiệm độc lập, có nhãn
Minh họa. Đổi thành `false` để khởi động giao diện kết nối hiện có.
Trong Hồ sơ cũng có nút Chuyển sang dữ liệu kết nối. Hai nguồn không trộn dữ liệu.
Nút Back ở gốc giao diện kết nối trở lại bản minh họa khi cờ được bật.

Đồng ý AI trong bản minh họa chỉ áp dụng cho phản hồi mẫu tại chỗ, không cấp quyền
AI trên máy chủ. Bản ghi, tin nhắn, lựa chọn giới thiệu lưu trong ViewModel của phiên;
khởi động lại tiến trình sẽ trở về fixtures. Chế độ màu dùng cài đặt giao diện có sẵn.
Điểm 82 là fixture minh họa, không có thuật toán tính điểm hay kết luận y khoa.

## Các file tạo/sửa

Đường dẫn Kotlin dưới `app/src/main/java/com/healthtrackai/app/`:

- `MainActivity.kt`: chọn giao diện theo cờ, bảo toàn tuyến kết nối/deep link, đồng bộ chế độ màu.
- `ui/product/ProductDesign.kt`: tokens Light/Dark, Inter typography, bộ vector outline và component chung.
- `ui/product/ProductMock.kt`: fixtures và các model của bản minh họa.
- `ui/product/ProductViewModel.kt`: UiState/UDF, thêm bản ghi, checklist, refresh, đồng ý và chat mẫu.
- `ui/product/ProductScreens.kt`: Tổng quan, Hôm nay, Phân tích, Hồ sơ, chat, onboarding, consent và sheet form.
- `ui/product/ProductExperience.kt`: khung điều hướng, banner, skeleton, refresh, FAB và toast.
- `app/src/main/res/values/strings.xml`: copy tiếng Việt mới.
- `app/src/main/res/font/inter.ttf`: font Inter cục bộ; giấy phép ở `qa/Inter-OFL.txt` và `app/src/main/assets/licenses/Inter-OFL.txt` (đã đóng gói trong APK).
- `app/src/test/java/com/healthtrackai/app/ui/product/ProductViewModelTest.kt`: kiểm tra ngoại tuyến, consent, form.
- `app/src/test/java/com/healthtrackai/app/ui/product/ProductContrastTest.kt`: tương phản chữ/token theo WCAG AA.
- `qa/healthtrack-product-design.md`: design system và quyết định thiết kế trước triển khai.
- `qa/product-device-qa.ps1`: QA bằng ADB cho bản minh họa, không gọi AI trả phí.
- Báo cáo này và giấy phép font.

## Tự kiểm tra

- Màu đỏ dành cho validation form; lỗi kết nối nằm trong banner riêng.
- Khi ngoại tuyến: giữ observations và thời gian cập nhật; retry không xóa dữ liệu.
- Loading dùng skeleton, empty có hành động, tất cả form có kiểm tra đơn vị/giá trị.
- 48dp cho điều khiển chính; font lớn chuyển lưới chỉ số thành một cột và bỏ nhãn tab bằng chữ nhưng giữ accessibility label.
- Không thêm emoji; icon outline cùng grid/stroke; số dùng tabular figures.
- Không gọi Retrofit, Room hoặc Health Connect từ UI mới.
- Không đổi ViewModel AI/Dashboard hay timeout network đã nghiệm thu.

## Kết quả xác minh

- `assembleDebug testDebugUnitTest lintDebug --offline --max-workers=2 --no-daemon`: PASS.
- **180 unit test PASS**, 0 failure/error/skipped; không sửa giảm assertion hay thêm suppression/baseline.
- Lint: **0 errors, 12 warnings** có sẵn. Các nhóm: OldTargetApi (1), GradleDependency (1), ModifierParameter (7), DataExtractionRules (1), ObsoleteSdkInt (2).
- `validateReleaseApi` với URL HTTPS mẫu theo quy định repo: PASS.
- `git diff --check`: PASS.
- Giấy phép Inter xác nhận có trong `assets/licenses/Inter-OFL.txt` của APK.
- Test tương phản kiểm tra foreground/background của token chữ ở cả Light/Dark đạt ít nhất 4,5:1; đây không phải chứng nhận toàn bộ khả năng tiếp cận của ứng dụng.

| QA trên LDPlayer API 28 | Kết quả |
| --- | --- |
| Light, 360dp, fontScale 1.0 | PASS |
| Dark, 360dp, fontScale 1.0 | PASS |
| Light, 320dp, fontScale 2.0 | PASS |
| Dark, 320dp, fontScale 2.0 | PASS |

Mỗi cấu hình đi qua ba bước giới thiệu, consent, Home/hero/metrics, Today,
Analytics tháng/năm, Profile, sheet thêm nước, chat mẫu, offline/retry và empty.
Đã sửa hai điểm phát hiện qua ảnh: tên HealthTrack bị ngắt dòng khi chữ lớn và
FAB có thể che thao tác ở thẻ AI. FAB hiện nằm trong thanh điều hướng.

Sau khi cài APK cuối, kiểm tra thêm nhập cân nặng 62,5kg và thấy cập nhật ở Profile,
chọn tâm trạng và thấy cập nhật ở Home, gõ/gửi tin nhắn trong chat. Không gọi AI
trả phí hoặc thay đổi dữ liệu người dùng trên Backend.

Ảnh/JSON trong `android/build/ui-polish-qa/` (Git ignore), theo mẫu
`product-{light|dark}-{standard|large}-{screen}.png`; bốn JSON cùng tên cấu hình
đều có `Passed=true`. `product-final-check.json` ghi các kiểm tra form bổ sung.

Ảnh đối chiếu: [Home](../build/ui-polish-qa/product-final-home.png),
[Dark](../build/ui-polish-qa/product-dark-standard-home.png),
[chữ 200%](../build/ui-polish-qa/product-light-large-metrics.png),
[cân nặng đã lưu](../build/ui-polish-qa/product-final-profile-weight.png),
[chat](../build/ui-polish-qa/product-final-chat.png).

Đã khôi phục density 480, fontScale 1.0, night mode no và animator scale mặc định;
APK mới giữ cài trên LDPlayer. Kiểm thử cảm nhận haptic/TalkBack/bàn phím mềm
trên điện thoại thật vẫn cần thiết bị phù hợp; LDPlayer hiện dùng nhập bàn phím phần cứng.

## Phạm vi dữ liệu kết nối

Bản mới là lớp giao diện độc lập với fixtures, không thêm integration mới với API.
Nút chuyển dữ liệu kết nối mở luồng Android hiện có. Khi cần nối giao diện mới vào
dữ liệu thật, dùng adapter vào các UiState theo hợp đồng hiện hành. Điểm sức khỏe
thật cần định nghĩa/nguồn được hai bên duyệt; không tự tính điểm từ dữ liệu thật.
Các quy tắc AI, phiên tài khoản, version conversation và timeout của luồng kết nối
được giữ nguyên.
