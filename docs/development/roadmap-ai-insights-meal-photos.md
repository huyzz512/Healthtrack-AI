# Roadmap bản tin sức khỏe giải thích chỉ số và ảnh bữa ăn

Ngày 08/12/2026. Người dùng chọn ba tính năng trong danh sách đề xuất gần nhất:
**1 — bản tin sức khỏe**, **2 — giải thích biểu đồ/chỉ số**, **5 — ghi bữa ăn bằng
ảnh**. Triển khai hai tính năng đọc hiểu dữ liệu trước, sau đó hoàn thiện ảnh bữa
ăn. Hai tính năng đầu dùng chung nền số liệu và bong bóng trợ lý hiện có.

Trạng thái cập nhật: người dùng phê duyệt triển khai toàn bộ ba tính năng cho cả
Backend và Android theo D-047 / CCR-016. Đã triển khai local và kiểm tra các luồng
chính; xem [bàn giao](ai-insights-meal-photos-handoff.md) cho kết quả và các phần
nghiệm thu mở rộng còn lại. Các giai đoạn bên dưới giữ vai trò kế hoạch tham chiếu,
không có nghĩa toàn bộ benchmark, staging hoặc mọi thiết bị đã được nghiệm thu.

## Phạm vi và nền hiện có

| Tính năng | Giá trị cho người dùng | Vị trí trong app |
|---|---|---|
| Bản tin sức khỏe | Biết điều đáng chú ý, thay đổi theo kỳ và một hành động nhỏ có thể cân nhắc | Một thẻ gọn trên Tổng quan, mở chi tiết khi bấm |
| Giải thích chỉ số | Hiểu biểu đồ đang xem, ý nghĩa của con số và giới hạn dữ liệu | Nút “Giải thích” trong Phân tích, trả lời bằng bong bóng chat |
| Ảnh bữa ăn | Giảm nhập món và khẩu phần thủ công | “Thêm bằng ảnh” trong nhật ký ăn uống, có màn hình duyệt trước khi lưu |

App đã có Analytics, chọn nguồn/khoảng ngày dùng chung, nhật ký ăn uống và trợ lý
có consent/preview, quota, ngân sách và lịch sử tùy chọn. Adapter AI hiện xử lý
text; luồng ảnh là phần mở rộng cần đánh giá riêng. Nhật ký hiện lưu tên món,
khẩu phần, đơn vị, kcal, loại bữa và thời điểm ăn; chưa có trường đạm/béo/carbohydrate.

Roadmap này ưu tiên ba tính năng trên so với
[roadmap AI và thiết bị trước đó](roadmap-ai-wearables-v2.md). Huấn luyện thói quen,
phiếu xét nghiệm, thêm loại dữ liệu thiết bị và cảnh báo y tế nằm ngoài đợt này.
Không cần mua đồng hồ để bắt đầu. Dữ liệu và chức năng hiện có được giữ nguyên.

## Lộ trình và các mốc bàn giao

Ước lượng **6–10 tuần làm việc** cho một người thực hiện lần lượt Backend và
Android, có điện thoại kiểm thử và quyền truy cập dịch vụ cần thiết. Đây là khoảng
lập kế hoạch, chưa tính thời gian chờ duyệt, nguồn dinh dưỡng hoặc hạ tầng hosted.
Chốt lại sau giai đoạn 0 và bước thử ảnh ở giai đoạn 3; không gắn ngày phát hành
cố định trước hai mốc này.

| Giai đoạn | Kết quả bàn giao | Điều kiện qua mốc | Ước lượng |
|---|---|---|---|
| 0. Chốt trải nghiệm và dữ liệu | Luồng UI, BA bổ sung, ma trận dữ liệu/consent, bộ tình huống mẫu, đề xuất contract và chi phí | Hai owner duyệt các thay đổi cần thiết; phạm vi bản đầu và tiêu chí được chốt | 0,5–1 tuần |
| 1. Giải thích chỉ số | Nền số liệu có nguồn và nút “Giải thích” mở trợ lý đúng ngữ cảnh | Số, đơn vị, kỳ và nguồn khớp Phân tích; xử lý thiếu/cũ/lỗi và đổi ngữ cảnh đúng | 1–1,5 tuần |
| 2. Bản tin ngày và tuần | Thẻ Tổng quan gọn, bản tin chi tiết và nút hỏi tiếp | Nhận xét có bằng chứng, chỉ so sánh kỳ đủ điều kiện; không phát sinh cuộc gọi AI khi chỉ mở màn hình | 1–1,5 tuần |
| 3. Thử ảnh và nguồn dinh dưỡng | Luồng mẫu nhận diện → sửa món → khẩu phần → tra kcal; báo cáo chất lượng/chi phí | Chọn nguồn dữ liệu, chính sách ảnh và cấu hình xử lý ảnh được duyệt; kiểm chứng trên bộ ảnh độc lập | 0,5–1 tuần |
| 4. Ghi bữa ăn bằng ảnh | Chụp/chọn ảnh, nhận diện nhiều món, chỉnh sửa và xác nhận lưu nhật ký | Không tự lưu; lưu đúng ngày/bữa, không trùng khi thử lại; kcal có cơ sở và nhãn ước tính | 2–3 tuần |
| 5. Nghiệm thu và dùng thử | Kiểm thử kết hợp ba tính năng, tối ưu chi phí/UX và bản cài bàn giao | Đạt kiểm thử chức năng, consent, tài khoản, dữ liệu và điện thoại; có báo cáo giới hạn còn lại | 1–1,5 tuần |

**Mốc A**, sau giai đoạn 2, có hai tính năng đọc hiểu dữ liệu dùng được trên điện
thoại, dự kiến 2,5–4 tuần làm việc từ lúc bắt đầu gói đã duyệt. **Mốc B**, sau giai
đoạn 5, bổ sung ghi bữa ăn bằng ảnh. Nếu nguồn dinh dưỡng chưa đạt, vẫn bàn giao
Mốc A và giữ bước ảnh ở thử nghiệm, không đưa kcal thiếu cơ sở vào nhật ký.

## Giai đoạn 0 chốt phạm vi triển khai

Android Owner chuẩn bị luồng và trạng thái của thẻ bản tin, nút giải thích, bảng
duyệt món và lỗi ảnh. Backend Owner chuẩn bị phạm vi dữ liệu, hợp đồng đầu ra,
ownership, ngân sách, idempotency và các giao diện giữa module. Hai owner cùng
review BA/CCR; ADR, đề xuất database/dependency được bổ sung khi có thay đổi thuộc
ranh giới quản trị. Chưa ấn định API path, enum hoặc schema mới trong roadmap.

Các quyết định cần chốt trong gói cụ thể:

* Bản tin ngày dùng dữ liệu hôm nay tới thời điểm hiện tại; bản tin tuần dùng 7
  ngày gần nhất kết thúc hôm nay. Chọn “kỳ trước” có cùng độ dài; không so ngày
  đang dở với cả ngày đã hoàn tất nếu không thể đối chiếu hợp lý.
* Giải thích bám đúng nhóm/chỉ số, nguồn và khoảng ngày đang xem. Chỉ dùng các
  nhóm người dùng đã đồng ý; không ngầm mở rộng consent khi bấm nút.
* Chốt consent cho ảnh thực phẩm và mô tả bên xử lý/retention; consent sức khỏe
  dạng text hiện tại không tự cấp quyền gửi ảnh. Không dùng consent tài liệu y tế
  cho mục đích bữa ăn.
* Chốt nguồn dinh dưỡng, giấy phép, cách gắn món Việt, khẩu phần quy đổi và phương
  án khi không tìm được món. Đây là điểm mở OQ-008 hiện có.
* Chốt tuổi thọ bản nháp, ảnh, kết quả AI và bản tin; tách việc không lưu lịch sử
  chat với chính sách giữ ảnh. Việc dọn ảnh tạm tương lai phải theo chính sách đã
  duyệt, không tự xóa dữ liệu đã có.

## Giai đoạn 1 giải thích biểu đồ và chỉ số

Luồng người dùng: mở một nhóm trong Phân tích → bấm **Giải thích** → xem trước
phạm vi dữ liệu khi cần → nhận câu trả lời trong bong bóng trợ lý → hỏi tiếp hoặc
mở toàn màn hình. Không thêm một hệ thống chat độc lập.

Backend xây tập số liệu tối thiểu, có ý nghĩa rõ: metric, đơn vị, phép tổng hợp,
ngày, nguồn, trạng thái thiếu dữ liệu, thời điểm đo/cập nhật và tham chiếu bằng
chứng. Các phép tổng, trung bình và chênh lệch tính bằng code. AI diễn giải số
liệu đã được xác thực thay vì tự tính hoặc suy đoán số thiếu. Cấu trúc câu trả
lời đề xuất gồm ý nghĩa chỉ số, điều quan sát được trong kỳ và giới hạn dữ liệu;
mỗi nhận xét về dữ liệu có thể mở bằng chứng trong app.

Giữ quy tắc CCR-015: số đo hiện tại dùng cùng bản nhập tay mới nhất trên ba tab,
trung bình theo kỳ có nhãn riêng. Nếu đưa số đo hiện tại vào ngữ cảnh AI, Backend
cần giao diện được duyệt để lấy bản manual hiện tại và ràng buộc phiên bản đó;
không lấy trung bình Analytics rồi gọi là cân nặng hiện tại. Không để Android
tự gửi số liệu tùy ý và coi đó là dữ liệu đã được server kiểm chứng.

Khi đổi nguồn, ngày, tài khoản, quyền hoặc dữ liệu gốc, câu trả lời cũ không được
hiển thị như kết luận cho ngữ cảnh mới. Lưu riêng ngữ cảnh câu trả lời và làm mới
theo phiên bản. Dữ liệu cũ từ CCR-014 chỉ được diễn giải như quan sát lịch sử, có
thời điểm tương ứng; không dùng như số hiện tại để suy ra xu hướng hay hoàn thành
mục tiêu. Nếu thiếu dữ liệu, câu trả lời nói rõ thiếu phần nào.

## Giai đoạn 2 bản tin sức khỏe cá nhân

Thẻ Tổng quan hiển thị tối đa ba ý ngắn, khoảng ngày và thời điểm dữ liệu. Các
nút chính là **Xem bản tin**, **Tạo/Cập nhật** và **Hỏi thêm**. Phần chi tiết gồm
điều đáng chú ý, so sánh kỳ trước nếu đủ điều kiện, một gợi ý thói quen phù hợp
phạm vi dữ liệu và các dữ liệu còn thiếu. Không biến dữ liệu thiếu thành đánh giá
“không hoạt động” hoặc điểm sức khỏe tổng hợp.

Bản đầu tạo theo yêu cầu. Chỉ mở Tổng quan, chuyển tab hoặc kéo làm mới dữ liệu
không tự gọi dịch vụ AI tính phí. Tái sử dụng kết quả chỉ khi cùng tài khoản,
consent, nguồn, khoảng ngày và phiên bản dữ liệu; thay đổi quyền/ngữ cảnh phải
kiểm tra lại trước khi hiển thị. Nếu cho phép giữ bản tin cũ khi offline, phải
giữ nhãn thời điểm và phạm vi cũ, theo chính sách lưu đã duyệt. Không tự xóa lịch
sử nguồn để làm mới bản tin. Lịch tự động và thông báo chủ động là phần mở rộng
sau, cần lựa chọn rõ của người dùng.

## Giai đoạn 3 thử nghiệm ảnh và dinh dưỡng

Bắt đầu với một ảnh cho một bữa ăn, ưu tiên khoảng 20 món Việt phổ biến và các
ảnh có nhiều món, ánh sáng kém hoặc món bị che. Bộ đánh giá tối thiểu đề xuất
60 ảnh được phép sử dụng, tách khỏi ảnh dùng chỉnh prompt. Ghi nhận độ đúng tên
món trong lựa chọn đầu/ba lựa chọn đầu, số lần phải sửa, thời gian và chi phí mỗi
lượt. Chốt ngưỡng chất lượng trong giai đoạn này trước khi qua triển khai đầy đủ.

Khảo sát nguồn món Việt có quyền sử dụng và khả năng ánh xạ nguyên liệu. Một
ứng viên bổ sung là [USDA FoodData Central](https://fdc.nal.usda.gov/api-guide/),
có API tra cứu và dữ liệu công bố CC0; độ phủ món Việt và khẩu phần phải được
đánh giá riêng. Không chọn provider hoặc đăng ký dịch vụ chỉ bằng roadmap.

AI gợi ý tên món/nguyên liệu. Người dùng xác nhận khẩu phần theo gram, ml hoặc
suất có quy đổi rõ; Backend tính kcal từ nguồn dinh dưỡng đã duyệt. Không coi
khẩu phần suy từ ảnh là phép đo. Không có nguồn hoặc không rõ khẩu phần thì hỏi
thêm/cho nhập tay, không điền 0 kcal để vượt qua validation. Không hiển thị phần
trăm tin cậy chưa được hiệu chuẩn như xác suất đúng.

Thử khả năng xử lý ảnh của cấu hình provider dự kiến, giới hạn ảnh và dự toán
chi phí trước khi mở cho dữ liệu thật. Mở rộng adapter, mục đích xử lý ảnh và
cách tính reservation cần review; không mặc định adapter text hiện tại đã hỗ trợ.

## Giai đoạn 4 ghi bữa ăn bằng ảnh

Luồng: chọn ngày/bữa → chụp hoặc chọn ảnh → đồng ý gửi ảnh theo chính sách → AI
gợi ý danh sách món → sửa tên/xóa gợi ý không đúng/thêm món bị bỏ sót → xác nhận
khẩu phần và kcal → **Lưu bữa ăn**. Một màn hình duyệt hiển thị ảnh và các món;
không tự lưu khi nhận được kết quả AI. Nhãn “Ước tính từ ảnh” và nguồn dinh dưỡng
được giữ trong trải nghiệm và metadata theo contract sẽ duyệt.

Android ưu tiên [Photo Picker](https://developer.android.com/training/data-storage/shared/photo-picker)
để chỉ truy cập ảnh người dùng chọn. Chụp ảnh cần luồng camera phù hợp với cấu
hình dự án. Backend xác thực ownership, kiểm tra loại/kích thước/pixel ảnh, chuẩn
hóa ảnh và bỏ metadata không cần thiết trước khi gửi dịch vụ ngoài. Lưu trữ
riêng tư, truy cập có hạn và chính sách ảnh tạm được thiết kế riêng; không gửi
URL ảnh công khai, khóa dịch vụ hay ảnh trong log.

Backend tách nhận diện với ghi nhật ký. Chốt cơ chế lưu nhiều món sau một lần
xác nhận, xử lý thành công một phần nếu có và chống trùng khi retry/mất phản hồi.
Giữ đúng ngày người dùng đã chọn và thời điểm ăn qua mọi bước. Bấm Lưu chỉ ghi
món đã duyệt; hủy nhận diện không ghi nhật ký. Khi thiếu mạng, lỗi AI hoặc hết
ngân sách, vẫn có lối nhập món thủ công. Retry không tự phát sinh lượt AI trả phí.

MVP tập trung vào kcal theo schema nhật ký hiện có. Đạm, béo, carbohydrate,
barcode, video, nhiều ảnh cho một món và gợi ý chế độ ăn điều trị để giai đoạn
sau. Metadata nguồn AI/dinh dưỡng nếu cần sẽ đi qua đề xuất schema và CCR,
không thay đổi đơn vị hoặc ý nghĩa dữ liệu cũ.

## Ngân sách và điều kiện vận hành

Giữ trần đã duyệt **2 USD/ngày và 10 USD/tháng cho dự án**, theo D-042 và
[AI recovery](ai-night-recovery-2026-12-08.md). Không suy ra đã có ngân sách riêng
cho từng tính năng. Reservation bảo thủ hiện tại cũng hạn chế số lượt thử;
không quy đổi trần thành số câu trả lời được cam kết và không giải phóng lượt
đã gửi nhưng chưa đối soát chỉ để chạy thêm.

Ở giai đoạn 0/3, lập bảng chi phí text/ảnh, giới hạn kích thước, số lượt thử và
dự toán số người dùng; đề xuất cấu hình reservation có căn cứ. Mọi lượt live
được giới hạn theo gói kiểm thử đã duyệt; CI dùng mock. Không tự tăng ngân sách,
đổi vendor/model, thêm dependency hoặc gọi AI lặp khi timeout. Hết ngân sách có
thông báo rõ và tiếp tục cho xem dữ liệu gốc/nhập tay.

Mốc local dùng điện thoại kết nối máy phát triển. Nếu cần dùng thử độc lập ngoài
USB, chuẩn bị môi trường hosted có HTTPS, storage và cấu hình riêng bằng gói
hạ tầng được duyệt; hosting không nằm trong ước lượng triển khai local ở trên.

## Kiểm thử và nghiệm thu

| Nhóm | Bằng chứng cần có |
|---|---|
| Số liệu và nguồn | Fixture thiếu dữ liệu, số 0 thật, dữ liệu cũ, nhập tay khác đồng bộ, hiện tại khác trung bình, hai kỳ khác độ phủ; số/đơn vị/thời gian khớp nguồn |
| AI text | Bộ câu hỏi tiếng Việt độc lập; mỗi nhận xét số liệu truy được bằng chứng; kết quả có số không được hỗ trợ hoặc nhầm hiện tại/trung bình phải chặn bàn giao để sửa |
| Ảnh và kcal | Bộ ảnh độc lập, ảnh không phải thức ăn/lỗi định dạng/quá lớn, nhiều món, món lạ, khẩu phần thiếu; kcal tính lại đúng từ nguồn và lượng đã xác nhận |
| Consent và tài khoản | Thu hồi/đổi phạm vi trước và trong yêu cầu, đăng xuất/chuyển tài khoản, kết quả trả chậm, ảnh/tin nhắn không truy cập chéo; ảnh chứa chỉ dẫn không cấp thêm quyền cho AI |
| Ghi nhật ký | Chỉ ghi sau xác nhận; lưu nhiều món đúng ngày/bữa, retry không trùng, hủy không ghi, lỗi giữa chừng có trạng thái và cách khôi phục rõ |
| UX điện thoại | Thẻ Tổng quan gọn, bong bóng/fullscreen giữ ngữ cảnh, font lớn/ngang, mất mạng/process restart, lỗi AI/hết ngân sách, đường nhập tay luôn dùng được |
| Chi phí | Chỉ phát sinh gọi AI ở hành động đã chọn, quota/giới hạn text và ảnh có kiểm thử; log chỉ metadata đã làm sạch, không prompt/ảnh/payload sức khỏe |

Mỗi mốc triển khai chạy Backend lint/typecheck/test/build, kiểm tra OpenAPI và
Android assembleDebug/testDebugUnitTest/lintDebug theo phạm vi thay đổi; có
PostgreSQL/HTTP integration và kiểm thử điện thoại cho các luồng mới. Báo cáo
riêng kết quả mock, live tổng hợp và dữ liệu người dùng đã đồng ý; không lấy test
mock làm bằng chứng chất lượng nhận diện ảnh. Kết quả triển khai local hiện được
ghi trong [bàn giao](ai-insights-meal-photos-handoff.md); benchmark ảnh và ma trận
thiết bị mở rộng được theo dõi riêng với các luồng đã kiểm tra.

## Công việc tiếp theo

Sau bàn giao local, ưu tiên đánh giá bộ ảnh món Việt độc lập, mở rộng kiểm tra
thiết bị/font lớn/ngang và theo dõi hạn mức nguồn dinh dưỡng. Chốt ngân sách đánh
giá trước lượt AI thật tiếp theo; giữ nguyên trần dự án hiện có. Các nhánh hosted,
lịch bản tin tự động và macro cần gói triển khai riêng khi được yêu cầu.
