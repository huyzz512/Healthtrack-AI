# Kiểm tra với OpenAI/PDF thật — 13/12/2026

## Kết luận

Đã khởi động lại đúng tiến trình backend do phiên làm việc trước tạo để nạp env
mới. Health trả 200/database connected; capability xác nhận OpenAI/PDF đã bật.
OpenAI GENERAL và HEALTH_CONTEXT có phản hồi thật, lưu/đọc lịch sử được; PDF
tạo mới, thử lại từ lỗi provider cũ, tải riêng tư và lưu từ Android đều hoạt động.

**169 unit tests PASS, 9 instrumentation tests PASS.** Một bài kiểm tra AI có ba
bước trả phí hoàn thành hai bước, rồi bị **429 AI_BUDGET_EXCEEDED** chặn ở bước
PERSONAL_SUMMARY. Bài ba bước này **chưa PASS toàn bộ**, giữ nguyên assertion
thành công và có log thất bại riêng. Không tính bước bị chặn thành thành công.
OTP gửi mã thật được bỏ qua theo yêu cầu.

API trong lượt cấu hình thật: **202/202 lượt kiểm tra PASS**, gồm **193 tình huống
duy nhất** (các suite có gọi lại login và một số ca kiểm tra). Các con số này
không bao gồm bước AI bị chặn và không phải số lượng màn hình được kiểm thử.

## Các lỗi Android đã sửa trong lượt này

| Vấn đề | Sửa và xác minh |
| --- | --- |
| Lượt gửi tiếp trong cuộc trò chuyện đã lưu trả RESOURCE_VERSION_CONFLICT | App tự cộng version một lần, trong khi server cập nhật lúc nhận và lúc hoàn tất. Đổi sang đọc version từ GET conversation. Trên Android thật: lượt đầu version 3/2 tin nhắn, lượt sau version 5/4 tin nhắn, nội dung trợ lý khớp nội dung đã lưu, provider openai/isMock=false. |
| Đổi chế độ giữ conversation của chế độ trước | Xóa liên kết conversation/version/preview và bỏ chia sẻ lượt trước khi đổi mode; vẫn giữ lựa chọn lưu lịch sử. Unit test xác nhận conversation mới được tạo. Trên thiết bị đã tạo được PERSONAL_SUMMARY riêng, bước gửi tiếp bị ngân sách chặn trước dispatch. |
| Chạm lại mode đang chọn làm mất câu trả lời | Bỏ thao tác reset khi mode không đổi. Unit test và bước Android thật xác nhận câu trả lời/conversation được giữ. |
| Lỗi đọc lại version sau khi đã có câu trả lời | Giữ câu trả lời, báo chưa cập nhật lịch sử; trước lần gửi tiếp đọc lại version còn thiếu. Unit test gây IOException rồi phục hồi xác nhận không mất câu trả lời và dùng đúng version server. |
| Các lỗi giới hạn AI hiển thị thành lỗi kết nối chung | Thêm thông báo tiếng Việt riêng trong strings.xml cho budget/rate/capacity. Unit test cả ba mã; một instrumentation test nhận budget rejection thật và xác nhận giữ câu hỏi, không có câu trả lời giả, trạng thái đang gửi kết thúc. |
| Timeout client kết thúc trước deadline AI trong hợp đồng | Read timeout 35 giây, call timeout 45 giây, giữ connect timeout 10 giây để bao phủ deadline server 30 giây. Đã build/lint và chạy lại các repository thật; không ép OpenAI phát sinh phản hồi chậm để tiêu thụ thêm ngân sách. |

File sản phẩm đã sửa:

- `app/src/main/java/com/healthtrackai/app/feature/aiassistant/AiAssistantFeature.kt`
- `app/src/main/java/com/healthtrackai/app/core/network/NetworkModule.kt`
- `app/src/main/res/values/strings.xml`

Test mới: `AiConversationScopeTest.kt` (5 unit tests),
`LiveEnabledProvidersTest.kt` (2 instrumentation tests),
`LiveAiConversationFlowTest.kt` (ba bước trả phí, cần opt-in),
`LiveAiBudgetBoundaryTest.kt` (boundary thật sau khi đã xác nhận cạn hạn mức).

## Phạm vi kiểm tra thực tế

| Nhóm | Kết quả |
| --- | --- |
| Auth và quyền sở hữu | Đăng ký local optional, login, refresh, logout/revoked token; tài khoản rỗng không đọc được bản ghi hoặc file của tài khoản chính. Không gọi luồng gửi OTP thật. |
| Sức khỏe/nhật ký | CRUD cơ thể, sinh tồn, dinh dưỡng, tâm trạng, nước, buổi tập; replay, version conflict, invalid input; repository Android giữ các chỉ số tùy chọn là null. Chỉ xóa các bản ghi tạm do chính ca kiểm tra tạo. |
| Dashboard/analytics/mục tiêu | Đọc dashboard, summary, mood trends, truy vấn 7/30 ngày và khoảng chọn nguồn, mục tiêu/progress; ngày thiếu vẫn thiếu, không điền số liệu hoặc số 0 thay dữ liệu. |
| Hoạt động/gợi ý | Lưu/đọc/dismiss gợi ý, pause/resume mục tiêu, workouts và analytics qua Retrofit thật. |
| Lịch nhắc | CRUD/đọc lịch, ghi completion sau khi phiên bản có hiệu lực, replay cùng idempotency key trả cùng kết quả; completion không tự cộng nước uống. |
| Notification API 28 | PASS: lịch hẹn được đồng bộ vào Android, app đưa ra nền, NotificationManager có đúng notification của lịch đó. Đã xóa lịch tạm và đồng bộ lại. Không suy ra hành vi Doze/reboot/API mới hơn từ ca này. |
| Hồ sơ/tài liệu | Upload PDF loại OTHER, read/edit, idempotency, private download/hash/no-store, từ chối loại tệp không hỗ trợ, ownership 404. Android tải được PDF vào cache nội bộ. |
| Cảnh báo | Đọc sáu quy tắc và sự kiện đã phát sinh; sửa preference với version đúng, từ chối version cũ; sự kiện giữ INFO/referenceOnly. Repository Android đọc được cả quy tắc và sự kiện. |
| AI GENERAL | Một yêu cầu tạm qua API trả SUCCEEDED, provider openai, isMock=false, answer và usage có dữ liệu. |
| AI HEALTH_CONTEXT | UI cấp consent/xem trước/gửi/lưu thành công. APK đã sửa gửi hai lượt trong cùng conversation, lượt sau có includeHistory; server lưu 4 tin nhắn và version khớp. |
| AI PERSONAL_SUMMARY | Đổi chế độ tạo conversation riêng và yêu cầu xem trước lại đúng. **Chưa xác nhận câu trả lời upstream thành công:** lượt gửi bị trần ngân sách chặn. |
| Consent | Grant/preview/revoke, preview loại bỏ tên/ghi chú/contact không cần thiết; preview sau revoke bị từ chối. Consent dữ liệu sức khỏe được thu hồi sau chuỗi kiểm tra. |
| PDF reports | POST nhận 202 → READY; file có header %PDF-, không rỗng, no-store; UI tạo và lưu qua DocumentsUI xuống Downloads. Thử lại report từng FAILED khi provider còn mock cũng READY, replay giữ resource id. Reports AI summary vẫn không được hỗ trợ và bị từ chối đúng. |
| Health Connect | API đọc connections rỗng, Android có hướng dẫn provider; không tạo kết nối/bước chân/giấc ngủ giả. **NOT VERIFIED** cho sync thật trên API 28/provider hiện tại. |

Các suite Node được chạy riêng dưới nhãn `HEALTHTRACK_QA_RUN=live-enabled`:
checks (92), populate-verify (36), regression (48), retest (12), report-retry (10),
notification (2) và notification-cleanup (2).
Kết quả tổng hợp cuối ở `android/build/live-qa/live-enabled-final-summary.json`;
không lấy kết quả cũ của đợt provider mock để cộng thành kết quả mới.

## Giới hạn AI đã gặp

[Hợp đồng API](../../docs/api/integration-contract.md) quy định mỗi dispatch giữ
0,25 USD dự trù, trần dự án 1 USD/ngày UTC và 10 USD/tháng. Dự trù chưa được
giải phóng sau dispatch dù có usage, cho tới khi billing reconciliation được
xác minh; tối đa bốn lượt thật/ngày, bốn mươi lượt/tháng. Đây là hạn mức nội bộ,
không phải hóa đơn OpenAI thực tế.

Bốn lượt thật đã thành công trong lần này: GENERAL qua API, HEALTH_CONTEXT
qua UI để tái hiện, hai HEALTH_CONTEXT trong chuỗi trên APK đã sửa. Bước tiếp
theo PERSONAL_SUMMARY trả 429 đúng giới hạn. Không tự retry trả phí, đổi ngày,
reset usage, tăng trần hoặc chuyển sang mock để lấy kết quả thành công.

Giữ bước PERSONAL_SUMMARY là **BLOCKED**, cần kiểm tra tiếp khi ngân sách được
làm mới. Bàn giao và các hạng mục cần thiết bị khác ở
[file Thành viên 2](member-2-handoff-2026-12-13.md).

## Kiểm tra build và môi trường

- `gradlew.bat assembleDebug assembleDebugAndroidTest testDebugUnitTest lintDebug --offline --max-workers=2 --no-daemon`: PASS.
- Unit: **169 PASS, 0 failure/error/skip**. Hai unit test đầu đã tái hiện lỗi trước khi sửa; không hạ assertion.
- Lint: **0 errors, 12 warnings có sẵn**; không thêm suppression/baseline/dependency.
- Validator release với `-PhealthtrackApiBaseUrl=https://example.com/api/v1/`: PASS. APK dùng trên LDPlayer vẫn có URL debug local.
- `git diff --check`: PASS.
- LDPlayer `127.0.0.1:5555`, Android API 28; `adb reverse tcp:3001 tcp:3000`.
- Backend và DB/storage thực. Không sửa env/backend/shared contract trong lượt này.
- App đăng nhập **Hồ sơ minh họa**; dữ liệu hư cấu được nhận diện ở cấp hồ sơ, không gắn vào bệnh nhân. Các bản ghi đã có được giữ lại.
- Kiểm kê cuối: 10 chỉ số cơ thể, 11 sinh tồn, 30 bữa ăn, 10 tâm trạng, 11 lượt uống nước, 10 buổi tập, 5 mục tiêu, 4 lịch nhắc, 3 tài liệu, 7 báo cáo, 6 quy tắc/3 sự kiện cảnh báo, 3 cuộc trò chuyện AI. Trong ba cuộc trò chuyện có một PERSONAL_SUMMARY rỗng vì yêu cầu đã bị budget chặn.
- Đã trả app về Tổng quan, giữ backend đang chạy; emulator ở mật độ 480/fontScale 1.0, animation về giá trị ban đầu (null).
- Notification/permission trên API 31/33+, Doze/reboot và thiết bị đeo thật: **NOT VERIFIED** trong lượt này.

## Bằng chứng và chạy lại

Artifact được sinh trong thư mục build bị gitignore:

- `live-enabled-*-results.json`: các ca API mới, chỉ metadata/mã lỗi đã lọc.
- `android-live-enabled-smoke.txt`: 8 kiểm thử repository/cache/history PASS.
- `android-live-enabled-budget.txt`: 1 kiểm thử budget rejection thật PASS.
- `android-live-enabled-ai-flow.txt`: bài ba bước chưa PASS vì budget.
- `android-live-enabled-ai-receipt.json`: hai bước thật hoàn tất, version 3/5, 2/4 tin nhắn; không chứa nội dung trò chuyện.
- `android/build/ui-ux-qa/live-enabled-*.png`: ảnh UI AI, lỗi trước sửa, reports READY và trình lưu PDF.

Node scripts đọc credential DPAPI vào bộ nhớ, kiểm tra đúng hồ sơ minh họa;
không in password/token/API key. Chạy `live-populate.mjs --verify-only` để đọc
lại, không populate lặp lại. `live-enabled-regression.mjs` dùng bộ dữ liệu đã có
và luôn bỏ OTP. `live-enabled-summary.mjs` chỉ tổng hợp kết quả đã chạy.

Các class instrumentation cần `-e liveQa true`. Class ba lượt AI còn cần
`-e realAi true`, tối đa ba dispatch, không tự retry; chỉ chạy lại khi còn ngân
sách. `LiveAiBudgetBoundaryTest` cần `-e budgetExhausted true` và chỉ dùng sau
khi đã xác nhận server đang chặn ngân sách trong cửa sổ hiện tại. Không trộn
các suite trả phí vào CI hoặc tự đổi assertion để tránh một lượt bị chặn.
