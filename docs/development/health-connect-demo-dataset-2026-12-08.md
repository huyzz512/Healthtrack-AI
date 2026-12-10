# Bộ dữ liệu Health Connect mô phỏng — 08/12/2026

Người dùng yêu cầu bỏ qua Việt hóa Toolbox và chuẩn bị một bộ dữ liệu đồng bộ
đầy đủ vào HealthTrack AI. Phạm vi thao tác: tạo dữ liệu mô phỏng bằng Toolbox
trên điện thoại đang kết nối, chọn đủ sáu loại đã được duyệt trong CCR-008 và
đồng bộ vào tài khoản HealthTrack hiện tại. Không thêm API, schema, thư viện
hoặc dữ liệu huyết áp/nhiệt độ. Đây không phải dữ liệu đo từ thiết bị thật.

[Manifest có thể đối chiếu](fixtures/health-connect-demo-2026-12-08.json) mô tả
36 bản ghi. Công thức nhập chọn 01–07/12/2026 theo Asia/Ho_Chi_Minh;
thời điểm thực do Toolbox ghi được lưu riêng trong `observedPayload`:

| Loại | Số bản ghi | Nội dung |
|---|---:|---|
| Cân nặng | 7 | 65.4 → 65.125 kg; nhập gram trong Toolbox |
| Chiều cao | 1 | 171.5 cm; nhập 1.715 mét trong Toolbox |
| Bước chân | 7 | 4500–8400 bước trong các khoảng đã kết thúc |
| Nhịp tim | 7 | Mỗi khoảng 15 phút có 10 mẫu do Toolbox sinh, giữ nguyên thời điểm/giá trị |
| Giấc ngủ | 7 | Phiên 00:15–07:15; không bịa giai đoạn ngủ khi fixture không có |
| Vận động | 7 | Phiên đi bộ 18:00–18:30, không tự thêm kcal/khoảng cách |

Các con số chỉ là dữ liệu kỹ thuật, không gán nhãn sức khỏe hoặc ngưỡng y tế.
Toolbox 2.3.5 sinh 10 mẫu nhịp tim cách nhau 99 giây trong mỗi khoảng 15 phút,
với hệ số ngẫu nhiên từ 0.8 đến dưới 1.2 quanh BPM nhập. Manifest ghi công thức
và điều kiện đối chiếu, không giả định các mẫu bằng đúng BPM gốc. Khoảng cách
được APK tính bằng `floor(floor((durationMs - 1) / 1000) / 9)` rồi thêm mẫu
khi thời điểm vẫn trước cuối phiên; vì vậy 15 phút không cho đúng 9 mẫu.

Toolbox kết hợp epoch ngày theo UTC với múi giờ máy và giữ lại giây/mili giây.
Đã quan sát các mẫu cân nặng/chiều cao sớm hơn một ngày so với ô nhập; một
phiên nhịp tim mang thời điểm hiện tại của Toolbox. Không sửa ngày trong
HealthTrack để che khác biệt này. `expectedPayload` giữ công thức dự kiến,
`observedPayload` ghi rõ kết quả thực nhận, không chứa ID tài khoản/bản ghi.
Đối chiếu công thức kiểm tra giá trị, đơn vị, khoảng đo và cách sinh mẫu;
đối chiếu quan sát kiểm tra nguyên vẹn payload cùng thời điểm nguồn ở lần sau.
Mọi thời điểm đã qua, dưới giới hạn đọc 30 ngày. Dữ liệu qua đường Toolbox →
Health Connect → reader Android → API xác thực → kho import Backend.
Không chèn trực tiếp PostgreSQL hoặc gán giả nguồn nhập tay.

Kiểm tra bắt buộc: đủ 36 payload theo manifest quan sát, đúng sáu loại/nguồn/đơn vị;
snapshot hoàn tất; đồng bộ lần hai giữ nguyên identity, số bản ghi và version.
Các mẫu thử cũ của người dùng được giữ nguyên.

## Kết quả thực tế: PASS

Đã nạp bằng giao diện Toolbox trên Samsung SM-G990E và đồng bộ qua HealthTrack
đang đăng nhập. Backend xác nhận đúng **36 bản ghi mới** theo bảng trên;
**70 mẫu nhịp tim**, tổng **46.200 bước**, **49 giờ ngủ** và **210 phút đi bộ**.
Cả sáu stream có trạng thái `COMPLETE_WITHIN_WINDOW`; không có bản ghi bị từ
chối hoặc mẫu cũ. Đã chọn từng bộ lọc trên điện thoại và kiểm tra thẻ bản ghi
hiển thị đúng nguồn cùng giá trị/đơn vị.

Thời điểm thực nằm trong **30/11–08/12/2026**, do hành vi ngày giờ của Toolbox
đã mô tả ở trên; không khẳng định dữ liệu nguồn nằm đúng ngày công thức nhập.
Các thời điểm và mẫu thực được giữ trong manifest. Hàm kiểm tra observation
hiện hành của Backend chấp nhận cả 36 payload quan sát.

Sau lượt đồng bộ lặp, `--compare` **PASS**: giữ nguyên 36 identity, payload,
source-modified timestamp và version **1**; không nhân đôi. Ba mẫu cân nặng
trước bộ demo vẫn được giữ, nên tổng import Toolbox hiện có **39 bản ghi**.
Thông báo UI của lượt lặp: mới/cập nhật 0, bị từ chối 0, mẫu cũ 0. Số “không
đổi” là kết quả xử lý các batch, không dùng làm tổng số bản ghi duy nhất.

Đây là nghiệm thu bộ fixture sáu loại trên một điện thoại. Đồng hồ thật,
incremental Changes, đồng bộ nền và toàn bộ ma trận mạng/quyền/vòng đời vẫn
**NOT VERIFIED**. Tác vụ này không đổi mã ứng dụng, API, schema hoặc dependency;
chỉ thêm manifest, công cụ đối chiếu và tài liệu. Kiểm tra cú pháp script,
contract payload, liên kết tài liệu và `git diff --check` đạt.

Kiểm tra chỉ đọc từ `backend/`:

```text
node scripts/verify-health-connect-demo.mjs --check
node scripts/verify-health-connect-demo.mjs --capture
# Bấm Đồng bộ ngay lần nữa trên điện thoại, giữ HealthTrack mở.
node scripts/verify-health-connect-demo.mjs --compare
```

`--capture` chỉ lưu dấu băm và version vào `tmp/`, không ghi dữ liệu Backend.
Script không sửa kho Health Connect, không gọi AI và không tốn phí nhà cung cấp.
