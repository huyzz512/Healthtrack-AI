# Checklist E2E bàn giao Android — 32aaf57

Ngày bàn giao: 05/12/2026, Asia/Saigon. Backend kiểm tra trên commit
`32aaf57d08e7e9701039f9cef581401a4b758598`.
[Bằng chứng Backend và CI](integration-verification-32aaf57.md): 317 test PASS
cục bộ; Android build/unit test/lint PASS trên CI cùng commit. Audit dependency
Backend FAIL, cần xử lý riêng trước khi chốt nghiệm thu. Checklist này chưa phải
biên bản PASS thiết bị và không thay đổi contract.

## Điều kiện bắt đầu

- [ ] Android và Backend cùng SHA trên; ghi SHA thực tế nếu có bản sửa tiếp theo
  và chạy lại các kiểm tra chịu ảnh hưởng trước khi nghiệm thu.
- [ ] Backend/PostgreSQL/storage đang chạy; `/api/v1/health` trả 200, database
  connected; `/api/docs-json` truy cập được. Cấu hình JWT hợp lệ, không chia sẻ
  secret, connection string, mật khẩu, OTP hoặc token trong bằng chứng.
- [ ] Dùng môi trường và dữ liệu giả riêng. Ghi model thiết bị, API, phiên bản
  app, múi giờ, quyền notification/exact alarm, trạng thái pin và network.
- [ ] Dùng emulator/profile test mới, ứng dụng chưa đăng nhập và tài khoản chưa
  tồn tại; không xóa dữ liệu ứng dụng đang sử dụng để chuẩn bị test.
- [ ] Server dùng `REGISTRATION_VERIFICATION_MODE=optional`, đã restart nếu đổi
  cấu hình. OTP hiện là mock: luồng này không cần OTP. Không dùng mã cố định hay
  debug endpoint. Recovery cho tài khoản ACTIVE chưa xác minh không gửi OTP.
- [ ] Android API base URL có hậu tố `/api/v1/`; trỏ đúng server test. Debug
  mặc định là `http://127.0.0.1:3001/api/v1/`, vì vậy phải cấu hình đường mạng
  tương ứng, không mặc định hiểu loopback thiết bị là máy chạy Backend.
- [ ] Đồng hồ không chạy trước server; chọn ngày/múi giờ rõ ràng. Không sửa
  contract/time tolerance để hợp thức hóa lỗi đồng hồ thiết bị.

Ví dụ khi server test nghe cổng 3001 và dùng thiết bị Android qua adb reverse
(chọn đúng serial; có thể đổi cả hai cổng cho môi trường thực tế):

```powershell
adb -s DEVICE_SERIAL reverse tcp:3001 tcp:3001
```

Nếu build lại Android, từ `android/`:

```powershell
.\gradlew.bat --no-daemon "-PhealthtrackApiBaseUrl=http://127.0.0.1:3001/api/v1/" assembleDebug testDebugUnitTest lintDebug
```

## E2E-01 — Tài khoản mới, chạy đủ chuỗi trong một phiên

Trạng thái bàn giao: **NOT VERIFIED**. Chủ trì: Android; Backend đối soát API/DB.

| Bước | Thao tác | Điều kiện PASS |
|---|---|---|
| 1 | Đăng ký email giả duy nhất theo runId mới | POST `/auth/register` 201; `verificationRequired=false`, `challenge=null`; UI về đăng nhập, không có token từ đăng ký |
| 2 | Đăng nhập chính tài khoản vừa tạo | POST `/auth/login` 200; GET `/users/me` 200, đúng tài khoản; hiển thị liên hệ chưa xác minh |
| 3 | Ghi chiều cao 172 cm, cân nặng 68.5 kg | POST `/body-metrics` 201; GET lại đúng id/giá trị; không hiển thị thành công nếu server từ chối |
| 4 | Ghi nước 250 ml cho ngày đang kiểm thử | POST `/water-intakes` 201; GET `/water-intakes/summary?date=YYYY-MM-DD&timezone=Asia%2FHo_Chi_Minh` tăng đúng 250 ml, entryCount tăng 1 |
| 5 | Sửa ghi chú hồ sơ bằng marker runId | PATCH `/health-profile` 200 với expectedVersion hiện tại; GET lại đúng marker và version mới |
| 6 | Tạo nhắc nước tên riêng theo runId, mục tiêu 2100 ml | POST `/reminders` 201; GET lại đúng id, loại WATER, lịch, timezone, mục tiêu và trạng thái |
| 7 | Đóng/mở lại ứng dụng hoặc tải lại dữ liệu | Dữ liệu được GET từ server vẫn đúng; chỉ một bản ghi cho mỗi thao tác tạo; session và ownership đúng |

Các đường dẫn trong bảng tính từ `/api/v1`. Backend đối soát bằng API có xác thực
hoặc truy vấn chỉ đọc, giới hạn theo tài khoản/id giả của lượt chạy. Không chỉ dựa
vào toast thành công hay sự tồn tại của bản ghi từ lượt chạy trước.

Instrumentation hiện có:
`BackendEndToEndTest.registerOrResumeAndPersistBodyWaterReminderAndHealthProfileThroughNestApi`.
Test có nhánh tiếp tục session cũ và tham số `e2eSkipBodyWater`; vì vậy một kết
quả test xanh **chỉ đủ đóng E2E-01 khi có bằng chứng đã đăng ký/đăng nhập mới và
không bỏ qua chỉ số/nước**. Kiểm tra UI hiện chưa tự đối soát mọi giá trị/id với DB.

Ví dụ chạy test từ `android/` trên thiết bị test đã chuẩn bị ở trạng thái signed out:

```powershell
$e2eRunId = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds().ToString()
.\gradlew.bat --no-daemon "-PhealthtrackApiBaseUrl=http://127.0.0.1:3001/api/v1/" "-Pandroid.testInstrumentationRunnerArguments.class=com.healthtrackai.app.feature.android.BackendEndToEndTest#registerOrResumeAndPersistBodyWaterReminderAndHealthProfileThroughNestApi" "-Pandroid.testInstrumentationRunnerArguments.e2eRunId=$e2eRunId" "-Pandroid.testInstrumentationRunnerArguments.e2eSkipBodyWater=false" connectedDebugAndroidTest
```

Nếu có nhiều thiết bị, chọn đúng thiết bị test bằng môi trường adb/Gradle của
Android Owner. Lưu kết quả instrumentation trong
`android/app/build/outputs/androidTest-results/connected/` và báo cáo liên quan;
che dữ liệu nhạy cảm trước khi đính kèm.

## Các ca bắt buộc bổ sung

Mọi ca dưới đây đang **NOT VERIFIED trên thiết bị trong đợt bàn giao này**.
Backend đã có test tương ứng cho nhiều hành vi server; vẫn cần bằng chứng client.

| ID | Ca kiểm thử | Điều kiện PASS / bằng chứng cần lưu |
|---|---|---|
| FILE-01 | Tải PDF/PNG/JPEG giả hợp lệ, mở/xem, tải lại sau mở lại app | Metadata và nội dung đúng, file đọc được; đối soát byte/hash phía Backend khi cần; không dùng tài liệu y tế thật |
| FILE-02 | Sai loại/MIME, file rỗng, quá 10,000,000 byte; mất mạng khi upload và thử lại | Lỗi rõ ràng, không metadata nửa chừng; retry cùng ý định/file/key không sinh file trùng; không giả định có upload queue nếu client chưa hỗ trợ |
| FILE-03 | Tài khoản B mở id của A; đăng xuất rồi thử mở; xóa tài liệu rồi mở lại | Server từ chối đúng contract; cache/viewer không để B thấy nội dung của A; không có URL S3 công khai |
| NET-01 | Tắt mạng, tạo dữ liệu thuộc nhóm client có hỗ trợ queue, đóng/mở app, bật mạng | Hiển thị pending; giữ nguyên thời điểm sự kiện/payload/key; cuối cùng server có đúng một bản ghi; không mất thao tác |
| NET-02 | Server đã commit nhưng client mất phản hồi, retry cùng thao tác | Dùng cùng Idempotency-Key và payload, trả cùng resource; tổng nước/kcal không tăng hai lần |
| NET-03 | Sửa cùng bản ghi từ hai client; gửi lại thao tác cũ sau xóa | 409 VERSION_CONFLICT yêu cầu tải lại/hòa giải; không âm thầm ghi đè; replay bản ghi đã xóa không khôi phục dữ liệu (410 theo contract) |
| AUTH-01 | Access token hết hạn, nhiều request đồng thời | Refresh được điều phối, request retry có giới hạn; không vòng lặp 401 và không tạo dữ liệu trùng; không ghi token vào log |
| AUTH-02 | Thu hồi session hoặc logout ALL từ một phiên test khác | Client xử lý thất bại refresh và về signed out; server từ chối ghi bằng phiên đã thu hồi |
| AUTH-03 | A có cache/queue/nhắc lịch; logout A rồi login B | B không thấy dữ liệu/file của A; queue A không gửi bằng session B; nhắc của A được hủy hoặc xử lý đúng chính sách account isolation |
| WATER-01 | Ghi nước hôm nay rồi chọn ngày trước đó, đổi tab và tải lại | Mỗi ngày có tổng server riêng; không lấy nước hôm nay ghi đè ngày đang xem, không cộng lặp optimistic/server total |
| TIME-01 | Mốc ngày theo Asia/Ho_Chi_Minh, thay múi giờ thiết bị | Request giữ đúng ngày/zone; event instant giữ nguyên khi retry; không sửa dữ liệu cũ chỉ vì đổi múi giờ |
| NOTIF-01 | API 31+: cấp/từ chối/thu hồi quyền exact alarm | App không crash; giải thích trạng thái/fallback thật; không tuyên bố bảo đảm giao thông báo |
| NOTIF-02 | API 33+: cấp/từ chối quyền notification; bật lại sau từ chối | UI phản ánh quyền; không báo đã giao khi bị chặn; nội dung thông báo riêng tư |
| NOTIF-03 | Reboot, Doze, đổi timezone, sửa/pause/xóa lịch, đổi tài khoản | Reconcile đúng lịch/version/owner; không nhắc trùng hoặc nhắc lịch đã xóa; outcome offline không bị gửi cho tài khoản khác |

Với NOTIF-03, ghi thời điểm dự kiến/thực tế, chế độ pin/quyền và độ trễ quan sát
được. Backend hiện không gửi notification thật; provider server mock không phải
bằng chứng giao thông báo Android. API 28 không đủ chứng minh hành vi API 31+/33+.

## Mẫu biên bản và điều kiện đóng

| Ca | Kết quả | Source SHA / build | Thiết bị / API | runId / thời gian / timezone | Bằng chứng và lỗi còn lại |
|---|---|---|---|---|---|
| E2E-01 | NOT VERIFIED | 32aaf57 | Chưa chạy trong đợt này | — | Cần một lượt mới chạy đủ chuỗi |
| FILE-01–03 | NOT VERIFIED | 32aaf57 | — | — | Cần upload/view/cache ownership trên thiết bị |
| NET-01–03 / AUTH-01–03 | NOT VERIFIED | 32aaf57 | — | — | Cần thiết bị + mạng thật/được kiểm soát |
| WATER-01 / TIME-01 | NOT VERIFIED | 32aaf57 | — | — | Cần đối soát ngày/tổng trên UI và server |
| NOTIF-01–03 | NOT VERIFIED | 32aaf57 | — | — | Cần API 31+/33+, reboot và Doze |

Đính kèm test XML/báo cáo, ảnh/video dùng dữ liệu giả, mã lỗi/traceId đã làm sạch
và kết quả đối soát chỉ đọc. Không đính kèm raw request/response chứa session,
mật khẩu, OTP, file y tế hay payload nhạy cảm. Bất kỳ ca chưa chạy phải giữ
`NOT VERIFIED`, không suy ra PASS từ unit test hoặc lượt chạy resumed.

Android Owner ghi kết quả thiết bị; Backend Owner ghi kết quả server/DB. Hai bên
xác nhận kết quả và các CCR còn mở trước khi đóng nghiệm thu chung. Backend CI
phải chạy xanh sau khi dependency remediation được duyệt và triển khai; không
bỏ audit hoặc gọi bước CI bị skipped là PASS. Checklist được bàn giao bằng file,
chưa gửi tin nhắn cho cộng sự thay người dùng.
