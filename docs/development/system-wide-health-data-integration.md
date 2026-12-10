# Implementation authorization — 2026-12-08

The user answered “triển khai” to the explicit request to approve CCR-013 / ADR-014 / DB-INT-001 for both Backend and Android, including architecture/security/privacy decisions and additive local migration after rehearsal. Implementation is authorized. Verification and device acceptance remain in progress; this is not a production rollout approval.

# Tích hợp dữ liệu sức khỏe trên toàn hệ thống

Ngày: 08/12/2026. Baseline: `415b336` cùng working tree sửa Health Connect và
bộ demo D-043/D-044. **ĐÃ DUYỆT GÓI KỸ THUẬT — ĐANG TRIỂN KHAI VÀ KIỂM THỬ**.
Người dùng xác nhận sau lời đề nghị duyệt đích danh CCR-013 / ADR-014 / DB-INT-001.

Người dùng yêu cầu: “tôi muốn dữ liệu được đồng bộ trên toàn bộ hệ thống chứ
không chỉ chức năng nói ở trên”. D-045 ghi nhận mục tiêu sản phẩm và lần duyệt
gói kỹ thuật sau đó; trạng thái nghiệm thu được ghi riêng khi kiểm thử hoàn tất.

Gói review: [CCR-013](../governance/contract-changes/CCR-013-system-wide-health-data.md),
[ADR-014](../architecture/decisions/ADR-014-system-wide-health-data.md),
[DB-INT-001](../database/proposals/DB-INT-001-health-connect-alert-evidence.md).

## Nguồn và khoảng trống đã xác minh

BA v0.2: `HealthTrack_AI_Hoan_thien_phan_tich_v0.2.docx` trong Downloads;
SHA-256 `6167C1C9C82B300ED130390AFB275631114F45AFC68DFE4E2F830DEECEC84380`.
Đã đọc nội dung UC-14; BA cho phép sức khỏe nhập tay hoặc từ Health Connect,
có quyền truy cập và ứng dụng nguồn. Khả năng phần cứng vẫn cần xác minh riêng.
Các quyết định đã duyệt CCR-004/008/009/010/011/012 vẫn là baseline kỹ thuật.

- Có 36 fixture mới trong kho import, không trùng sau đồng bộ lặp. Trạng thái
  này chứng minh ingest; không đồng nghĩa mọi tính năng đã dùng dữ liệu đó.
- BodyMetrics/VitalSigns hiện đọc bảng đo riêng; bộ lọc nguồn không liên kết
  được đến chuỗi mẫu ở kho Health Sync.
- Activity history đã đọc EXERCISE qua Health Sync. Trên điện thoại đã thấy
  các thẻ `HEALTH_CONNECT`, 30 phút, tên chung “Hoạt động”; chưa dịch mã loại,
  chưa có thẻ tổng bước từ STEPS. Mục nhập tay và mục tiêu đều đang trống.
- Tiến độ mục tiêu Android truy vấn hôm nay; dữ liệu bước/đi bộ demo thuộc
  01–07/12, không có cho 08/12. Không tạo tiến độ giả để che việc lệch ngày.
- Backend Analytics/Reports/AI đã nhận lựa chọn nguồn rõ ràng. Android Reports
  và preview AI đang cố định NUTRITION/MOOD; chưa có giao diện chọn đủ phạm vi.
- Today đang lấy số đo cơ thể từ repository cũ. API `/dashboard` cũng cố định
  nguồn nhập tay. Không được chỉ sửa màn Health Connect rồi tuyên bố hoàn tất.
- Smart Alerts chỉ chấp nhận USER_INPUT; thêm nguồn HC cần contract và migration.

CCR-008 cấm sao chép import vào bảng nhập tay; CCR-009/010 cấm cộng nhiều nguồn
để tạo tổng giả. Mục tiêu mới được đáp ứng bằng đọc liên kết có nguồn rõ ràng,
không thay ý nghĩa các API cũ hoặc ghi thêm bản đo/buổi tập trùng lặp.

## Phạm vi sử dụng dữ liệu

| Nơi sử dụng | Hành vi cần có |
|---|---|
| Health Connect | Giữ ingest, quyền, đồng ý tải lên, trạng thái và nguồn; ACK phát tín hiệu làm mới dữ liệu liên quan |
| Hồ sơ sức khỏe | Thẻ số đo gần nhất có nguồn và thời điểm, tách khỏi chiều cao/cân nặng người dùng tự khai; không ghi đè bệnh sử/hồ sơ |
| Chỉ số cơ thể | Lịch sử cân nặng và chiều cao HC, bộ lọc nguồn/ngày, chi tiết chỉ đọc; số đo nhập tay vẫn sửa qua API cũ |
| Dấu hiệu sinh tồn | Hiển thị chuỗi nhịp tim HC và từng mẫu có thời điểm; các chỉ số nhập tay còn lại giữ nguyên |
| Hoạt động | Lịch sử phiên theo nguồn, tên Đi bộ cho mã 79, tổng bước/phút/số phiên theo nguồn và khoảng ngày đã chọn |
| Mục tiêu | Nguồn mặc định từ lựa chọn chung cho mục tiêu mới; hiển thị nguồn ràng buộc của mục tiêu cũ và ngày/kỳ đang xem |
| Tổng quan/Today | Đọc số đo và tổng hợp theo nguồn đã chọn; hiện thời điểm đo, trạng thái thiếu/một phần, tránh lấy dữ liệu cũ làm dữ liệu hôm nay |
| Phân tích/biểu đồ | Bộ chọn ngày/nguồn dùng chung, gọi Analytics hiện hành, không tự cộng các app/connection |
| Báo cáo PDF | Cho chọn các phần BODY_METRICS/VITAL_SIGNS/ACTIVITY/SLEEP/GOALS cùng nguồn, thời gian; giữ nguyên bảo mật và snapshot của báo cáo |
| Trợ lý AI | Cho chọn các phần được Backend hỗ trợ và nguồn, đồng ý đúng phạm vi, preview dữ liệu tổng hợp rồi mới gửi |
| Cảnh báo | Thêm theo dõi nhịp tim HC theo ngưỡng cá nhân INFO, có bằng chứng mẫu/nguồn/phiên bản; giữ quy tắc nhập tay cũ |
| Dinh dưỡng, nước, tâm trạng, nhắc lịch, hồ sơ y tế | Vẫn sử dụng dữ liệu riêng, hiện cùng trong tổng quan/phân tích/báo cáo khi có; không suy ra bữa ăn, lượng nước, bệnh sử hay thuốc từ sáu kiểu HC |

Gói này chỉ sử dụng sáu kiểu HC hiện có. Chưa mở rộng huyết áp/thân nhiệt,
nhiệt độ da, dữ liệu calo/khoảng cách hoặc giai đoạn ngủ không được nguồn cung cấp.
BMI HC tiếp tục là không khả dụng theo CCR-010; không ghép hai bản đo khác
thời điểm thành BMI mới khi chưa có quy tắc ghép được duyệt. BMI nhập tay giữ nguyên.

## Cách dữ liệu đi xuyên các tính năng

1. Health Connect → Android foreground → Health Sync Backend, theo CCR-008.
2. Các module sở hữu dữ liệu xuất giao diện đọc có xác thực. Health Data phối
   hợp các giao diện để trả lịch sử thống nhất; repository không đọc bảng khác.
3. Lựa chọn nguồn theo BODY_METRICS/VITAL_SIGNS/ACTIVITY/SLEEP được dùng chung
   trong Android, lưu bằng DataStore có sẵn theo tài khoản. Tổng hợp vẫn gửi
   nguồn cụ thể lên server. Không đổi DataSource hoặc tự cấp đồng ý AI.
4. Sau sync ACK, sửa/xóa nhập tay, đổi nguồn/ngày hoặc resume: hủy truy vấn cũ,
   đánh dấu dữ liệu liên quan cần tải lại, rồi tải từ Backend. Giữ account fence
   để phản hồi tài khoản cũ không hiện trên tài khoản mới. Không thêm socket.
5. Mỗi màn hiện nguồn, ngày đo và trạng thái đồng bộ. Offline giữ snapshot đã
   tải với nhãn thời điểm; không biến dữ liệu thiếu thành 0 hoặc báo hoàn tất giả.
6. Báo cáo đã tạo là snapshot lịch sử, không bị sửa âm thầm khi nguồn thay đổi.
   Báo cáo mới phản ánh dữ liệu mới. Preview AI hết hiệu lực khi facts/nguồn/
   ngày thay đổi; không gửi lại lịch sử hoặc mở rộng consent tự động.

Không đồng bộ hai chiều vào Health Connect. Không chuyển fixture sang USER_INPUT,
không làm đầy bảng thủ công bằng bản sao, không thêm dependency hoặc SDK thiết bị.

## Thứ tự triển khai và trách nhiệm

| Mốc | Backend | Android | Điều kiện hoàn thành |
|---|---|---|---|
| 1 | API Health Data chỉ đọc, các interface được sở hữu/xác thực, fixtures/OpenAPI | Repository và lựa chọn nguồn/ngày theo tài khoản | Lịch sử sáu loại và nguồn nhập tay đọc được qua hợp đồng mới |
| 2 | Giữ validation/aggregate hiện có; bổ sung test truy xuất liên module | Hồ sơ, Body Metrics, Vitals, Activity, Goals, Today cùng nguồn/ngày và cơ chế làm mới | Thấy cùng dữ liệu nguồn ở mọi màn liên quan, chỉ nhập tay được sửa |
| 3 | Kiểm tra Analytics/PDF/context theo lựa chọn; không thay consent/provider | Dùng chung bộ chọn ở Analytics, Reports, AI; preview và consent chính xác | Biểu đồ/PDF/preview cùng nguồn, kỳ, đơn vị và trạng thái |
| 4 | Migration cảnh báo, hook/outbox, evaluator nhịp tim HC, API đọc/ghi v2 | UI quy tắc/bằng chứng nhiều nguồn, thông báo đúng điều kiện | Chỉ dữ liệu mới hợp lệ sau kích hoạt quy tắc được đánh giá; không spam khi lặp |
| 5 | Hồi quy hợp đồng, database, nguồn sửa/xóa, race, bảo mật | Build/unit/lint, cài điện thoại, kiểm tra tất cả điểm sử dụng | Ma trận nghiệm thu và giới hạn được ghi theo bằng chứng thật |

Backend Owner sở hữu server/Prisma; Android Owner sở hữu UI/quyền/cache/lifecycle;
Integration Owner giữ hợp đồng, OpenAPI, fixture và checklist nhất quán.

## Ma trận nghiệm thu bắt buộc

| ID | Kiểm tra |
|---|---|
| INT-01 | Bộ 36 fixture: API lịch sử có đủ 7 WEIGHT, 1 HEIGHT, 7 STEPS, 7 HEART_RATE/70 mẫu, 7 SLEEP, 7 EXERCISE; không ghi bản sao vào bảng nhập tay |
| INT-02 | Hồ sơ/Body/Vitals/Activity/Today hiển thị đúng loại, giá trị, đơn vị và thời điểm; phân biệt số đo gần nhất với dữ liệu trong ngày |
| INT-03 | Từng màn đổi nguồn/ngày cho kết quả nhất quán; trường không được nguồn hỗ trợ hiện thiếu, không tạo 0/kcal/km/BMI giả |
| INT-04 | Mục tiêu cũ giữ nguồn/ngày hiệu lực; dữ liệu trước kỳ hoặc trước điều kiện hiệu lực không được biến thành thành tích hôm nay |
| INT-05 | Cùng query ở Analytics, PDF mới và preview AI cho cùng facts/nguồn/kỳ; không gửi raw samples/IDs/notes cho AI; GENERAL không đọc sức khỏe |
| INT-06 | Đồng bộ lặp: giữ identity/version; source edit/delete và snapshot COMPLETE cập nhật các màn, tổng hợp, preview và bằng chứng cảnh báo đúng chính sách |
| INT-07 | Hai nguồn chồng lấn, partial/aborted snapshot, disconnect, thu hẹp quyền/consent: lịch sử và tổng hợp thể hiện đúng trạng thái, không cộng trùng/khẳng định đầy đủ |
| INT-08 | Logout/account switch trong lúc tải, foreign IDs, quá hạn phiên, queue replay: không lộ hoặc ghi nhầm dữ liệu |
| INT-09 | Quy tắc HC mới dùng fixture được tạo SAU kích hoạt; fixture cũ không phát cảnh báo. Bằng chứng giữ timestamp/sample identity, update/delete làm mất hiệu lực ngay |
| INT-10 | Replay, worker crash/restart, coverage chưa hoàn tất, rule update và cooldown: không tạo cảnh báo/thông báo trùng, không tái xuất bản bằng chứng cũ |
| INT-11 | Migration diễn tập giữ nguyên toàn bộ projection cũ, receipt, rule, queue và alert; PostgreSQL/schema drift kiểm tra sau áp dụng local |
| INT-12 | Backend lint/typecheck/unit/build/OpenAPI và các integration suite liên quan; Android assembleDebug/testDebugUnitTest/lintDebug; kiểm tra điện thoại theo từng màn |

Demo hiện tại có số đo từ 30/11–08/12; riêng bước/đi bộ là 01–07/12. Kiểm thử
lịch sử chọn đúng ngày. Kiểm thử mục tiêu/cảnh báo mới dùng thời gian được kiểm
soát hoặc fixture mới được xác nhận trong tài khoản/profile test; không sửa ngày
nguồn, rule effectiveAt hay clock để tạo kết quả đạt giả trên tài khoản hiện tại.

Kiểm thử AI không tự gọi nhà cung cấp trả phí: dùng adapter kiểm thử và xác
minh preview trước. Nghiệm thu câu trả lời AI với phạm vi mới cần người dùng
đồng ý trong ứng dụng và chủ động gửi; không suy ra từ consent NUTRITION/MOOD.

## Trạng thái và điều kiện bắt đầu

Đã hoàn tất rà soát mã, hợp đồng, BA, ma trận và gói kỹ thuật để review.
Implementation/build/test/migration cho CCR-013: **NOT VERIFIED / NOT STARTED**.
Các PASS của ingest D-044 không được dùng thay cho INT-01–12.

Cần xác nhận Backend và Android duyệt CCR-013/ADR-014/DB-INT-001, bao gồm
architecture/security/privacy và migration local sau diễn tập. Quy định nằm
trong [collaboration rules](../governance/collaboration-rules.md): “Do not
implement until both approvals are present.” Không bao gồm deploy production,
mua thiết bị, thêm dependency, tự cấp consent AI hoặc tự đặt ngưỡng y tế.
