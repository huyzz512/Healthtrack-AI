# Roadmap V2 — AI thực dụng và theo dõi sinh hiệu từ thiết bị

Ngày 08/12/2026. Baseline code: `415b336`.
Trạng thái: ĐỀ XUẤT ROADMAP, chưa phê duyệt triển khai các phase mới.

Cập nhật ưu tiên 08/12/2026: người dùng chọn bản tin sức khỏe, giải thích
biểu đồ/chỉ số và ghi bữa ăn bằng ảnh trong danh sách đề xuất mới nhất. Xem
[roadmap ba tính năng AI](roadmap-ai-insights-meal-photos.md) cho thứ tự thực hiện,
MVP và điều kiện nghiệm thu hiện tại. Các nhánh thiết bị, coach và phiếu xét
nghiệm bên dưới được giữ làm phương án mở rộng, chưa thuộc đợt ưu tiên này.

Người dùng chọn: (1) bản tin sức khỏe cá nhân; (3) huấn luyện thói quen;
(4) ảnh bữa ăn; (5) đọc/sắp xếp phiếu xét nghiệm. Bổ sung yêu cầu thu nhịp tim,
nhiệt độ, huyết áp từ thiết bị ngoài và phân tích/cảnh báo khi có dấu hiệu cần
chú ý. Người dùng xác nhận chưa chọn thiết bị; cần bước khảo sát trước.
Cập nhật cùng ngày: chưa có ngân sách mua đồng hồ; ưu tiên đề xuất mô phỏng để
phát triển và demo, xác minh phần cứng thật ở mốc riêng khi có điều kiện.
Cập nhật ưu tiên: người dùng yêu cầu Health Connect hiện có hoạt động tốt trước.
Hoàn tất [sửa lỗi và nghiệm thu luồng hiện tại](health-connect-stabilization-2026-12-08.md)
với [dữ liệu thử](../android/health-connect-local-test.md) trước khi triển khai
các phần mở rộng Phase 12–19 dưới đây.

Tên phase 12–19 dưới đây là cách đánh số tiếp theo cho roadmap mới, không đổi
tên hoặc suy ra nghiệm thu các hồ sơ cũ. Đây là đầu vào để soạn BA bổ sung,
CCR/ADR/đề xuất schema/dependency theo từng gói; không tự cấp quyền mua thiết bị,
thêm SDK, migration, dùng dữ liệu y tế thật hoặc triển khai máy chủ.

## Hiện trạng làm nền

- Health Connect đã có kho nhập riêng cho 6 loại: bước, nhịp tim, ngủ, vận động,
  cân nặng, chiều cao; Android đã có reader/snapshot foreground. Kết nối đồng hồ
  và dữ liệu thật từ từng model chưa được nghiệm thu.
- Chưa có import huyết áp, thân nhiệt hoặc nhiệt độ da trong hợp đồng hiện tại.
- Smart Alerts hiện đánh giá 6 trường sinh hiệu nhập tay theo ngưỡng cá nhân,
  mức INFO; chưa đánh giá dữ liệu Health Connect. OQ-007 còn mở cho quy tắc y tế.
- Có Analytics, mục tiêu, nhật ký, nhắc lịch, PDF riêng tư và AI thật. Bản tin/
  personal summary có nền backend; Android mới cho chọn phạm vi hẹp. Không cần
  tạo một hệ thống chat mới cho mỗi chức năng.
- Trợ lý GENERAL đã được người dùng xác nhận trả lời trên điện thoại. Lưu lịch
  sử/context và mọi tích hợp thiết bị vẫn cần nghiệm thu theo phạm vi riêng.
- Chưa có staging host. Trải nghiệm độc lập máy phát triển cần môi trường hosted;
  USB reverse chỉ phục vụ chạy thử local.

## Những điều phải chứng minh trước khi chốt phần cứng

| Chỉ số | Đường triển khai dự kiến | Điều kiện xác minh |
|---|---|---|
| Nhịp tim | Đồng hồ → app hãng → Health Connect → Android → Backend | Có mẫu thật, thời điểm/nguồn rõ, biết cách đo và độ trễ; hỗ trợ không đồng nghĩa mọi model đều ghi dữ liệu |
| Thân nhiệt | Nhiệt kế có kết nối/app xuất dữ liệu; thiết bị khác chỉ khi hỗ trợ được chứng minh | Giá trị tuyệt đối, đơn vị, vị trí/phương pháp đo và quyền đọc đúng; không lấy nhiệt độ da thay thế |
| Nhiệt độ da | Đồng hồ có cảm biến và nguồn cho phép đọc | Lưu loại đo riêng; phân biệt độ lệch so với baseline với nhiệt độ tuyệt đối; không tự cộng độ lệch nếu thiếu baseline |
| Huyết áp | Máy đo bắp tay có app hỗ trợ xuất dữ liệu; đồng hồ tương thích là nguồn bổ sung sau spike | Giữ cặp tâm thu/tâm trương, thời điểm, tư thế/vị trí nếu nguồn có; kiểm tra xuất dữ liệu/hiệu chuẩn/khả dụng theo khu vực |

Health Connect là kho dữ liệu có quyền truy cập, không tự đo cảm biến. SDK hãng
được khảo sát khi Health Connect không cung cấp dữ liệu cần thiết. Khả năng app
hãng hiển thị chỉ số không chứng minh HealthTrack đọc được chỉ số đó. Tách Samsung
Health Data SDK trên điện thoại với Sensor SDK trong ứng dụng Wear OS.

Khi có điều kiện, thử hoặc mượn một đồng hồ cho nhịp tim, một máy đo huyết áp bắp
tay và một nguồn nhiệt độ thích hợp. Chưa chọn hãng/model; mua thiết bị không là
điều kiện để bắt đầu nhánh mô phỏng. Nghiệm thu phần cứng vẫn cần mẫu thật.

## Nhánh không cần mua thiết bị: mô phỏng trước

Đây là phương án phát triển đề xuất, chưa cài công cụ hoặc ghi dữ liệu thử vào
điện thoại. Dùng máy/profile Health Connect test và tài khoản HealthTrack test
riêng; không trộn dữ liệu giả vào hồ sơ sức khỏe cá nhân. Việc ghi vào Health
Connect cá nhân phải được xác nhận trước theo đề xuất Phase 6.

| Cách thử | Phạm vi chứng minh | Giới hạn |
|---|---|---|
| **Health Connect Toolbox trên điện thoại test — ưu tiên** | Tạo/đọc bản ghi thử; HealthTrack đọc qua quyền Health Connect rồi đồng bộ Backend theo luồng hiện có | Không mô phỏng cảm biến, app hãng hay đường đồng hồ → điện thoại; Toolbox hỗ trợ kiểu dữ liệu không có nghĩa HealthTrack đã import được kiểu đó |
| **Bộ phát kịch bản trên máy tính — bổ sung** | Chạy lại chuỗi mẫu có seed/thời gian cố định, gửi theo lô hoặc nhịp cấu hình; thử validation, retry, dữ liệu đến muộn và engine cảnh báo | Gửi trực tiếp Backend chỉ kiểm tra từ cổng ingest trở đi; không được coi là đã kiểm thử Health Connect/Android |
| **Wear OS emulator — tùy chọn về sau** | Thử ứng dụng Wear OS với dữ liệu Health Services tổng hợp, gồm nhịp tim | Cần ứng dụng Wear OS và luồng chuyển dữ liệu riêng; không mặc định mô phỏng được huyết áp, thân nhiệt hoặc SDK hãng |

Luồng demo đích: nguồn mô phỏng → Health Connect → Android → Backend → biểu đồ/
quy tắc → cảnh báo tham khảo → AI giải thích khi có đồng ý. Toolbox có thể tạo
bản ghi thủ công trước; nếu cần phát tự động vào Health Connect, đánh giá một
app phát dữ liệu test riêng trong Phase 12. Script trên máy tính không tự ghi
trực tiếp vào kho Health Connect trên điện thoại.

Bộ kịch bản tối thiểu: trong dải demo; vượt ngưỡng demo kéo dài; một mẫu nhiễu;
thiếu mẫu/mất kết nối; gửi lại cùng bản ghi; mẫu cũ đến muộn; nguồn sửa/xóa; hai
tài khoản không đọc chéo. Giữ huyết áp thành cặp, phân biệt thân nhiệt/nhiệt độ
da và lưu nguồn/thời điểm theo contract. Ngưỡng demo chỉ dùng để kiểm tra code,
không được mô tả là ngưỡng y tế đã được kiểm chứng.

Nhịp tim có thể thử đường import hiện có trước. Huyết áp/thân nhiệt/nhiệt độ da
phải chờ mở rộng contract Phase 13; engine Phase 10 hiện chưa đánh giá bản ghi
Health Connect nên cảnh báo từ nguồn này cần Phase 14. Bộ phát Backend dùng
API xác thực đã được duyệt và tài khoản test; không mở endpoint công khai bỏ
qua xác thực hoặc giả danh thiết bị thật. Thay đổi API/source enum/schema,
cách nhận diện dữ liệu test và tách dữ liệu khỏi báo cáo thật phải qua CCR/ADR
phù hợp; không tự thêm enum hoặc gán nguồn nhập tay để lách contract. Với
Toolbox, giữ đúng nguồn app ghi bản ghi; nhận diện kịch bản bằng hồ sơ test
riêng. Demo và nội dung AI phải cho biết đang dùng dữ liệu mô phỏng.

Nghiệm thu tách hai mốc: **phần mềm với dữ liệu mô phỏng** và **tích hợp thiết
bị thật — NOT VERIFIED cho tới khi thử**. Mô phỏng không chứng minh độ chính
xác cảm biến, pin, độ trễ từ thiết bị thật hoặc hiệu năng cảnh báo y tế.

## Roadmap và điều kiện hoàn thành

Ước lượng sơ bộ cho một Backend Owner và một Android Owner có thể làm song song,
có điện thoại Android kiểm thử. Bắt đầu bằng nhánh mô phỏng; phần cứng thật là
mốc xác minh bổ sung. Đơn vị là tuần làm việc, chưa bao gồm chờ phần cứng, giấy
phép SDK, chuyên gia hoặc xét duyệt phát hành. Chốt lại sau Phase 12, gồm effort
bộ phát kịch bản; chưa cộng thêm ứng dụng Wear OS hay app phát dữ liệu riêng.

| Phase | Phạm vi | Backend | Android / thiết bị | Điều kiện hoàn thành | Ước lượng |
|---|---|---|---|---|---|
| **12 — Khảo sát và chốt phạm vi mô phỏng** | Ma trận chỉ số–nguồn–quyền; Toolbox, kịch bản và cách tách dữ liệu test; khảo sát model bằng tài liệu, chưa mua | Rà schema/contract/source, thiết kế bộ phát kịch bản, chiến lược cảnh báo và gói thay đổi | Thử nhịp tim Toolbox → Health Connect → Android; kiểm tra quyền và phạm vi foreground hiện có | Chốt luồng demo, bộ kịch bản và tiêu chí phần mềm; phần chưa thử trên phần cứng ghi NOT VERIFIED | 0,5–1 |
| **13 — Thu thập sinh hiệu đáng tin cậy** | Mở rộng import BP/thân nhiệt/da theo contract được duyệt; nhịp tim giữ chuỗi mẫu; đồng bộ nền nếu nền tảng/quyền cho phép | Ingest theo nguồn, idempotency, cập nhật/xóa, chất lượng, thời gian đo/nhận, retention đề xuất, chặn số thiếu/nhầm đơn vị; bộ phát kịch bản | Reader, quyền từng loại, hàng đợi mã hóa, lịch nền, màn hình nguồn/độ tươi và nhãn mô phỏng, mất kết nối/thu hồi quyền | Dữ liệu test lên đúng tài khoản, không trùng khi retry, giữ nguồn; offline/restart/revoke và đến muộn được kiểm thử; chưa nghiệm thu thiết bị thật | 2–3 |
| **14 — Phân tích và cảnh báo sinh hiệu** | Mở rộng engine Phase 10 cho nguồn import được duyệt; phân biệt ngưỡng demo/cá nhân, lệch baseline và quy tắc y tế | Cổng chất lượng/ngữ cảnh, rule version, freshness, duy trì ngoài ngưỡng nếu quy tắc yêu cầu, cooldown/hysteresis, invalidation; baseline thiếu thì không kết luận | Danh sách/chi tiết bằng chứng, thời điểm đo–đồng bộ–cảnh báo, notification permissions, ack/dismiss, nguồn ngắt kết nối | Dữ liệu mô phỏng đúng kết quả mong đợi, không cảnh báo trùng; mẫu cũ không giả tức thời, sửa/xóa hủy bằng chứng; hiệu năng y tế chưa được xác minh | 2–3 |
| **15 — Bản tin sức khỏe AI** | Bản tin ngày/tuần, so sánh kỳ trước, dữ liệu thiếu, nút hỏi tiếp; mở rộng lựa chọn nhóm dữ liệu | Facts tính bằng code, giữ nguồn, trỏ số liệu, cache theo phiên bản dữ liệu/consent; AI chỉ diễn giải | Card trang chủ, chọn phạm vi/đồng ý, xem nguồn, tóm tắt thủ công trước khi hẹn lịch tự động | Số/đơn vị khớp nguồn; không đủ dữ liệu phải nói rõ; đổi/xóa nguồn hoặc thu hồi consent không lộ bản tin cũ | 1–2 |
| **16 — Huấn luyện thói quen 7 ngày** | Mục tiêu nhỏ, lịch phù hợp, check-in, đánh giá/điều chỉnh; dựa hoạt động/ngủ và lựa chọn người dùng | Kế hoạch nháp có cấu trúc, mục tiêu phiên bản, giới hạn/phạm vi, progress từ dữ liệu thật; nhắc lịch chỉ sau xác nhận | Hỏi mục tiêu/ràng buộc, chọn kế hoạch, xác nhận lịch, bỏ qua/tạm dừng, phản hồi cuối tuần | Không tự sửa mục tiêu/lịch; phân biệt tự báo cáo với đo được; thiếu dữ liệu không kết luận không hoàn thành | 2–3 |
| **17 — Ghi bữa ăn bằng ảnh** | Chụp/chọn ảnh → gợi ý món → hỏi khẩu phần → xác nhận nhật ký | Upload ảnh riêng tư, nhận diện, tra nguồn dinh dưỡng được duyệt (OQ-008), provenance/ước lượng, xử lý lỗi và chi phí ảnh | Camera/gallery, sửa món/khẩu phần/nguyên liệu, xác nhận và lưu | Bộ ảnh món Việt độc lập; tên món/khẩu phần sửa được; thiếu cơ sở không đưa kcal như phép đo chính xác; không tự ghi nhận kết quả AI | 2–3 |
| **18 — Phiếu xét nghiệm có cấu trúc** | Upload ảnh/PDF → trích xuất → kiểm tra → lưu/xem xu hướng và giải thích thuật ngữ có nguồn | Consent AI_MEDICAL_DOCUMENT riêng; giới hạn file, xử lý riêng tư, OCR/extraction có version, đơn vị/khoảng tham chiếu trên phiếu, nguồn trang/vị trí; kho tài liệu không đưa thẳng vào vitals | Xem ảnh và kết quả cạnh nhau; sửa/xác nhận từng giá trị; giữ gốc và lịch sử sửa | Bộ phiếu có nhãn; dấu thập phân/đơn vị/dấu < > và dòng thiếu được kiểm tra; độ tin cậy thấp bắt buộc review; không chẩn đoán bệnh | 3–4 |
| **19 — Pilot và nghiệm thu V2** | Staging chạy độc lập máy phát triển; dùng thử 2–4 tuần với nhóm đồng ý; vận hành và chi phí | TLS/secrets, migration/backup/restore, metrics độ trễ/queue/chi phí và xử lý sự cố | Ma trận điện thoại, pin/Doze/reboot/offline/quyền; E2E trên cùng SHA; thêm thiết bị thật khi có | Tách nghiệm thu mô phỏng với thiết bị thật; nếu chưa có phần cứng chỉ nghiệm thu bản demo, không công bố tích hợp đồng hồ đã hoàn thành; cả hai owner nghiệm thu | 1–2 chuẩn bị + theo dõi pilot |

Phase 15 có thể được chuẩn bị song song Phase 13 sau khi nguồn/facts và consent
được chốt. Phase 17/18 có thể độc lập với thiết bị; không cần chặn chúng vì chờ
duyệt y khoa. Chuẩn bị staging từ Phase 13; kích hoạt hosted chỉ khi có đích triển
khai và quyết định hạ tầng. Phase 19 xác minh vận hành, không đợi tới đây mới chọn
môi trường cần thiết để người dùng dùng thử ngoài USB.

Mốc 1: hoàn thành Phase 12–15 sẽ có bản demo sinh hiệu mô phỏng + cảnh báo theo
dữ liệu đã đồng bộ + bản tin AI. Xác minh thiết bị thật là mốc riêng khi có điều
kiện; không chặn phát triển các tính năng AI độc lập. Mốc 2: thêm coach.
Mốc 3: ảnh bữa ăn + phiếu xét nghiệm.
Tổng effort sơ bộ nếu tuần tự khoảng 14–21 tuần; có thể rút lịch nhờ song song.
Theo dõi pilot và mọi thời gian chờ được tính riêng, không cam kết ngày phát hành.

## Quy tắc và vai trò AI trong cảnh báo

Luồng logic: thiết bị/app nguồn → Health Connect hoặc adapter được duyệt → Android
→ Backend → kiểm tra chất lượng/nguồn/thời gian → engine quy tắc → alert + bằng
chứng → notification. AI tùy chọn giải thích alert sau khi consent phù hợp.

1. Kiểm tra đầu vào: đúng loại đo, đơn vị, nguồn, độ tươi, thiếu mẫu, cờ chất lượng
   nếu nguồn cung cấp; không suy đoán chất lượng nếu nguồn không cung cấp cờ.
2. Kết quả tham khảo: ngoài ngưỡng do người dùng cấu hình hoặc lệch baseline cá
   nhân đủ dữ liệu. Baseline cần đề xuất thuật toán và số ngày/mẫu, đánh giá riêng;
   không tự chọn con số rồi coi là ngưỡng y tế.
3. Quy tắc y tế: người có chuyên môn chịu trách nhiệm, tài liệu nguồn, nhóm áp
   dụng/loại trừ, version và kiểm thử được ghi trước khi bật. OQ-007 vẫn là gate.
4. LLM chỉ giải thích evidence/minimum facts được chọn. Không để LLM tự phát sinh
   cảnh báo, sửa threshold, quyết định thuốc hoặc làm điều kiện bắt buộc để alert
   được gửi. Lỗi/budget AI không làm mất cảnh báo quy tắc.

Cảnh báo đầu tiên là tham khảo theo dữ liệu đã nhận. Không có alert không chứng
minh sức khỏe an toàn; lỗi đồng bộ/thiếu dữ liệu phải hiện “chưa đủ dữ liệu”.
Không lấy nhiệt độ da để kết luận sốt, không coi nhịp cao khi vận động là nhịp cao
khi nghỉ nếu không có ngữ cảnh, không trộn BP hai nguồn thành một cặp.

## Độ trễ và hướng gần thời gian thực

Phải lưu/đo ba khoảng: đo → nguồn xuất/Android đọc; Android nhận → Backend nhận;
Backend nhận hợp lệ → tạo/thông báo alert. Nghiệm thu cả độ trễ đầu-cuối với các
tình trạng app bị đóng, điện thoại offline, đồng hồ xa máy, tiết kiệm pin và dữ
liệu đến muộn. Không đồng nhất thời điểm upload với thời điểm đo.

Health Connect định kỳ không cam kết có mẫu ngay khi đo. Worker Android cũng chịu
giới hạn hệ điều hành. Nếu mục tiêu sản phẩm yêu cầu độ trễ thấp hơn đường này,
mở **nhánh Wear OS/SDK hoặc BLE riêng** sau spike: thu thập, local rule/hiển thị,
chuyển tiếp an toàn, reconcile với cloud, pin và phép đo đồng thời được kiểm thử.
Thay đổi nơi thực thi quy tắc cần ADR, contract và approval riêng. Không chuyển
business rule server sang đồng hồ chỉ bằng một sửa UI; không dùng LLM mỗi mẫu.

Đây là nhánh bổ sung, không nằm trong estimate Phase 12–19. Huyết áp vẫn phụ
thuộc cách đo của thiết bị, không được quảng bá liên tục chỉ vì có app Wear OS.
Thông báo trong app và thông báo OS/push phải có kiểm thử riêng; hosted push
provider, quyền Android và phân quyền dữ liệu khóa màn hình cần quyết định cụ thể.

## Chất lượng và ngân sách

- Theo dõi thiết bị: tỉ lệ có dữ liệu, độ trễ p50/p95 đo-thông báo, pin, mất mẫu,
  trùng; tiêu chí giá trị mục tiêu được chốt Phase 12 theo chế độ thực tế.
- Cảnh báo: precision/recall khi có bộ nhãn đúng phạm vi, cảnh báo sai/người/ngày,
  lặp thông báo, lỗi nguồn cũ. Mô phỏng kiểm tra code và đường dữ liệu bắt đầu từ
  nơi chèn mẫu; thiết bị thật kiểm tra thêm đoạn cảm biến/app hãng. Kết quả trên
  dữ liệu giả không phải bằng chứng hiệu năng y tế; cả hai không thay thế phê
  duyệt lâm sàng.
- AI: số liệu bịa, sai nguồn/đơn vị, phản hồi vượt phạm vi, trạng thái thiếu dữ
  liệu, chi phí/tính hữu ích. OCR/ảnh có bộ test độc lập và thao tác sửa rõ ràng.
- Giữ cap USD 2/ngày và USD 10/tháng hiện hành. Dự toán token/ảnh/OCR theo workload
  trước mỗi feature; không tự tăng cap. Cache/invalidate có owner/consent/version,
  gọi AI theo yêu cầu hoặc lịch đã chọn; không gọi theo từng nhịp đo.
- Snapshot/summary hoặc báo cáo sau khi sửa/xóa nguồn phải được đánh dấu không
  còn hiện hành; lịch sử và chính sách lưu giữ được thiết kế, không hứa tự purge.

## Căn cứ kỹ thuật đã tra cứu ngày 08/12/2026

- [Health Connect Toolbox](https://developer.android.com/health-and-fitness/health-connect/test/health-connect-toolbox):
  công cụ Android chính thức đọc/ghi các kiểu dữ liệu Health Connect để kiểm thử.
- [Wear OS Health Services simulated data](https://developer.android.com/health-and-fitness/health-services/simulated-data):
  emulator cung cấp dữ liệu tổng hợp, gồm nhịp tim; không thay cho SDK hãng hoặc
  xác minh đường dữ liệu thiết bị thật.
- [Android Health Connect data types](https://developer.android.com/health-and-fitness/health-connect/data-types):
  có kiểu nhịp tim, huyết áp, thân nhiệt và nhiệt độ da; vẫn cần nguồn ghi dữ liệu.
- [Android skin temperature](https://developer.android.com/health-and-fitness/health-connect/features/skin-temperature):
  nhiệt độ da không đại diện nhiệt độ lõi; cần capability check và kiểu dữ liệu phù hợp.
- [Health Connect integration](https://developer.android.com/codelabs/health-connect):
  đọc nền cần quyền/feature availability, khác foreground hiện hành.
- [Wear OS PassiveMonitoringClient](https://developer.android.com/reference/androidx/health/services/client/PassiveMonitoringClient):
  listener service có thể nhận dữ liệu theo batch; cần kiểm tra capability.
- [Samsung Health Sensor SDK](https://developer.samsung.com/health/sensor/overview.html):
  có heart rate/skin temperature, không suy ra có API đo BP trực tiếp.
- [Samsung Health Data SDK](https://developer.samsung.com/health/data/overview.html):
  có data types BP/body/skin temperature; quyền/đối tác/nguồn thật cần kiểm chứng.
- [Samsung BP instructions](https://www.samsung.com/us/support/answer/ANS10010530/):
  chức năng đồng hồ tương thích yêu cầu hiệu chuẩn bằng máy bắp tay; phải kiểm tra
  đúng khu vực/model. Đây là ví dụ giới hạn, không phải khuyến nghị mua model.

Roadmap chỉ là tài liệu kế hoạch; chưa thay mã, API, schema, SDK hay hạ tầng.
Không có kiểm thử runtime mới trong bước lập roadmap này.
