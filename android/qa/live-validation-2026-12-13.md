# Kiểm tra ứng dụng với backend đang chạy — 13/12/2026

## Kết luận và phạm vi

Đã chạy app trên LDPlayer, gọi backend/DB/storage thực, ghi dữ liệu qua API và repository Android, kiểm tra đổi tài khoản và lỗi mạng. Các tính năng phụ thuộc OpenAI/OTP/PDF thật hoặc Health Connect chưa đủ điều kiện nghiệm thu; xem [bàn giao Thành viên 2](member-2-handoff-2026-12-13.md). Không kết luận toàn bộ chức năng đã hoàn tất chỉ từ kết quả API.

Chỉ sửa trong `android/`; không sửa backend, env, shared contract/enum hoặc thêm thư viện. Cây làm việc đã có thay đổi từ các lần làm UI trước; danh sách dưới đây chỉ nêu những thay đổi của đợt kiểm tra thực tế này.

## Các lỗi Android đã sửa

| Lỗi được tái hiện | Sửa và xác minh |
| --- | --- |
| Biểu đồ lưu dữ liệu của tài khoản A khi đăng nhập tài khoản B rỗng | `DashboardFeature.kt`: state có accountId đã được server xác nhận; key vùng navigation/tab theo accountId để bỏ NavController, saved tab state và ViewModel cũ. Unit test chuyển A → null → B. Trên LDPlayer: A có biểu đồ; B không có biểu đồ/dữ liệu A và hiển thị trạng thái rỗng; đăng nhập lại A thành công. |
| Header vẫn báo ngoại tuyến sau khi backend phục hồi | `DashboardFeature.kt`: làm mới backend health khi đăng nhập và kéo làm mới Overview. Unit test UNAVAILABLE → CONNECTED. |
| AI nhận nhầm tên provider và mức sẵn sàng | `AiAssistantFeature.kt`: đọc định danh/mức sẵn sàng từ capabilities; đọc model fallback từ policy. Hai unit test xác nhận provider `openai`/tên hiển thị `OpenAI` và provider chưa biết. |
| Badge Overview nói đã kết nối AI dù provider chưa bật | `strings.xml`: chuyển sang mô tả chức năng trung tính “Hỏi đáp sức khỏe”. |
| Form gợi ý vận động cho chọn HIGH dù hợp đồng chỉ nhận LOW/MODERATE | `ActivityFeature.kt`: chỉ đưa ra hai lựa chọn được API hỗ trợ; không sửa enum/hợp đồng dùng chung. |

Các file test bổ sung/thay đổi: `DashboardViewModelTest.kt`, `AiProviderStateTest.kt`, `LiveRepositorySmokeTest.kt`, `LiveOfflineQueueTest.kt`. Các công cụ thực thi dùng Node có sẵn trong `android/qa/live-*.mjs`; không thêm package.

## Môi trường và dữ liệu đã giữ lại

- LDPlayer `127.0.0.1:5555`, API 28; múi giờ `Asia/Ho_Chi_Minh`. `emulator-5554` là transport còn lại của emulator, không coi là thiết bị thứ hai đã kiểm thử.
- Backend native port 3000, PostgreSQL và MinIO hiện có. Android dùng URL debug local và `adb reverse tcp:3001 tcp:3000`.
- Backend đã được build bằng `npm run build`. Trong kiểm tra offline, chỉ dừng tiến trình backend do phiên này tự khởi chạy; sau đó chạy lại và xác nhận health 200/database connected. Không reset DB, chạy migration hoặc xóa dữ liệu sẵn có.
- App để đăng nhập **Hồ sơ minh họa**. Dữ liệu hư cấu được nhận diện ở cấp hồ sơ; tên từng bữa ăn/buổi tập là tên tự nhiên. Không gắn vào hồ sơ người dùng thật. Không tự đặt bệnh nền, dị ứng, thuốc hoặc chẩn đoán; hai PDF là tài liệu sinh hoạt loại OTHER, không giả kết quả khám.
- Đã ghi dữ liệu ở 10 ngày trong khoảng 29 ngày, có ngày thiếu để quan sát đường biểu đồ ngắt đoạn. Không có bản ghi nhập giấc ngủ/Health Connect giả.

Số lượng tại thời điểm kiểm kê:

| Nhóm | Bản ghi |
| --- | ---: |
| Chỉ số cơ thể | 10 |
| Dấu hiệu sinh tồn | 11 |
| Bữa ăn | 30 |
| Tâm trạng | 10 |
| Nước uống | 11 |
| Buổi tập | 10 |
| Mục tiêu vận động | 5 |
| Lịch nhắc | 4 |
| Tài liệu riêng tư | 2 |
| Lịch sử yêu cầu báo cáo | 4, đang FAILED do PDF provider |
| Quy tắc cảnh báo cá nhân | 6 |
| Sự kiện cảnh báo | 3 |

## Kết quả và giới hạn

| Nhóm kiểm tra | Kết quả và bằng chứng |
| --- | --- |
| API thực | **296 tình huống duy nhất PASS** sau đối chiếu hợp đồng và chạy lại các tình huống có kỳ vọng ban đầu sai. Đây gồm cả kiểm tra từ chối đúng; không phải 293 chức năng/UI hoàn chỉnh. |
| Auth/quyền sở hữu | Đăng ký tùy chọn xác minh, login, refresh rotation, logout/revoked session, anonymous 401, đọc/sửa/tải tài liệu của tài khoản khác bị từ chối; tài khoản rỗng không thấy danh sách của chủ sở hữu khác. |
| CRUD sức khỏe | Cơ thể, sinh tồn, dinh dưỡng, tâm trạng, nước uống, buổi tập; kiểm tra validation, idempotency, expectedVersion và chỉ xóa các bản ghi tạm do chính ca kiểm tra tạo. Hồ sơ sức khỏe/ghi chú minh họa được lưu thật. |
| Analytics/mục tiêu | Options, nguồn USER_INPUT, truy vấn theo khoảng ngày, nguồn bắt buộc, ngày đảo ngược, mục tiêu ACTIVE và lưu gợi ý vận động. Các ngày thiếu không được điền số 0. |
| Nhắc lịch | CRUD và complete với lịch đang hiệu lực, replay cùng idempotency key trả cùng completion; hoàn thành nhắc uống nước không tự cộng nước uống. |
| Cảnh báo | Tạo quy tắc cá nhân và phát sinh sự kiện từ số đo mới sau effectiveAt; acknowledge/dismiss; các cảnh báo chỉ tham khảo, không dùng để chẩn đoán. Repository Android đọc được cả quy tắc lẫn sự kiện. |
| Tài liệu | Upload/download file PDF riêng tư thật, hash nội dung khớp, sai loại bị chặn, ownership được áp dụng; repository Android tải được vào cache nội bộ. |
| Sáu kiểm thử repository trên LDPlayer | **6/6 PASS**: serializers/CRUD/idempotency/null, PhaseApi activity/analytics/goals, đọc các module và private PDF cache. |
| Offline qua hai phiên app | **2/2 PASS**: backend thật bị ngắt → ghi nhận OPERATION_PENDING và lưu hàng đợi mã hóa; tiến trình app mới đọc lại, retry hai lần → đúng một bản ghi server, không gửi trùng, pending về 0. Backend đã được phục hồi. |
| UI thủ công/ADB | Overview/Today hiển thị dữ liệu đã lưu; thêm nước +250 ml thành công, chuyển ngày giữ tổng riêng; Analytics có biểu đồ và badge; Profile và quản lý tài khoản; đổi hai tài khoản không lộ biểu đồ; điều hướng Activity/MedicalRecords/SmartAlerts/Reports với dữ liệu thật, AI/Health Connect giải thích đúng trạng thái provider. Kiểm tra biểu đồ có dữ liệu ở 320dp/fontScale 200%/Dark mode: badge xuống dòng, biểu đồ cuộn tới được; đã trả mật độ/cỡ chữ/theme hệ thống/animation về cài đặt ban đầu. |
| AI/OTP/PDF thật | **BLOCKED / NOT VERIFIED** cho luồng thành công upstream vì cấu hình/provider; đã xác nhận capability/lỗi đúng. Chi tiết trong bàn giao. |
| Health Connect/thiết bị đeo | **NOT VERIFIED** cho đồng bộ thật và giấc ngủ do provider/thiết bị không phù hợp. |
| Notification thực | **PASS** trên API 28: tạo lịch hẹn gần thời điểm hiện tại, đồng bộ trên Android, đưa app ra nền và xác nhận NotificationManager có đúng notification của lịch đó. Đã xóa lịch tạm và đồng bộ lại. **NOT VERIFIED** cho độ trễ trong Doze, reboot, quyền API 31/33+ và hành động từ notification. |

Các kỳ vọng của công cụ đã được sửa theo nguồn hợp đồng: thiếu trường source trả 400; tạo report trả 202; completion lịch nhắc phải thuộc phiên bản lịch đã có hiệu lực ở thời điểm scheduledAt. Các tình huống đã chạy lại thành công; không sửa backend hoặc hạ assertion để bỏ qua lỗi. Kiểm tra số nhịp tim dùng đúng kiểu Double `74.0` với sai số `0.0`.

## Kiểm tra build

- `git diff --check`: PASS.
- `gradlew.bat assembleDebug testDebugUnitTest lintDebug --offline --max-workers=2`: PASS; **164 unit tests**, không fail/error/skip; lint **0 errors, 12 warnings** đã có trước đợt kiểm tra này.
- `gradlew.bat :app:validateReleaseApi -PhealthtrackApiBaseUrl=https://example.com/api/v1/ --offline --max-workers=2`: PASS. URL ví dụ chỉ dành cho kiểm tra validator release; APK dùng trên LDPlayer dùng URL debug local.
- Không thêm suppression/baseline, không vô hiệu hóa test hoặc thay đổi dependency.

Các cảnh báo lint còn lại: OldTargetApi (1), GradleDependency (1), ModifierParameter (7), DataExtractionRules (1), ObsoleteSdkInt (2). Không nâng SDK/dependency hoặc đổi chính sách backup trong tác vụ này.

## Chạy lại và bằng chứng

Chạy Gradle từ `android/` với JDK 21 đã cấu hình. Các script Node chạy từ gốc repo và yêu cầu `HEALTHTRACK_QA_CREDENTIALS` được nạp vào bộ nhớ từ credential DPAPI của hồ sơ minh họa; không lưu bản rõ hoặc truyền password/token qua đối số lệnh. `live-support.mjs` từ chối hồ sơ không thuộc fixture và đối chiếu tên server qua `users/me` trước khi ghi.

- `live-notification.mjs`: tạo lịch hẹn tạm cho kiểm tra thông báo ở nền; cần host đồng bộ app và xác nhận đúng notification bằng NotificationManager. `--cleanup` chỉ xóa lịch vừa tạo; đồng bộ lại app sau đó. Không đánh giá notification PASS chỉ từ API tạo lịch.
- `live-summary.mjs`: tổng hợp các ca đã chạy và kiểm kê số lượng hiện tại; không chạy thay cho các suite kiểm thử.
- `live-populate.mjs --verify-only`: kiểm kê/đọc lại dữ liệu, không tạo lại toàn bộ fixture. Không chạy chế độ populate lặp lại trên bộ dữ liệu đã có.
- `live-checks.mjs`, `live-security-alerts.mjs`, `live-retest.mjs`: kiểm tra CRUD, quyền, alerts và các trường hợp đối chiếu. Một số ca có mutation trong hồ sơ minh họa.
- Instrumentation cần `-e liveQa true` và app đang đăng nhập đúng hồ sơ. Smoke class: `com.healthtrackai.app.feature.android.LiveRepositorySmokeTest`.
- Hai method của `LiveOfflineQueueTest` phải chạy riêng, stage tạo offline trước stage replay; host ngắt rồi khôi phục **tiến trình backend do host sở hữu**, sau khi marker ready xuất hiện. Gỡ riêng adb reverse không đủ bảo đảm ngắt kết nối keep-alive. Không dừng backend dùng chung để chạy lại nếu chưa được phép.

Bằng chứng được sinh trong thư mục build bị gitignore, không chứa credential bản rõ: `android/build/live-qa/api-final-summary.json`, các `*-results.json`, `current-counts.json`, `android-live-smoke-final.txt`, `offline-server-stage-one.txt`, `offline-server-stage-two.txt`, `notification-device-results.json`. Ảnh UI ở `android/build/ui-ux-qa/live-*.png`, gồm ảnh đổi tài khoản trước/sau sửa. Credentials DPAPI và log backend không nằm trong tài liệu bàn giao; không chia sẻ nguyên thư mục build như artifact công khai.
