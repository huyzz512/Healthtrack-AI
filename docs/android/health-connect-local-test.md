# Thử Health Connect trên điện thoại khi chưa có đồng hồ

Ngày chuẩn bị: 08/12/2026. Phạm vi: sáu loại dữ liệu CCR-008, đồng bộ một chiều
bằng nút **Đồng bộ ngay** khi HealthTrack đang mở. Chưa có import huyết áp/nhiệt
độ, cảnh báo từ nguồn import hoặc đồng bộ nền.

## Công cụ và môi trường

- HealthTrack debug đã được cài trên điện thoại kết nối USB.
- Backend local: `http://127.0.0.1:3001/api/v1/`; điện thoại dùng `adb reverse
  tcp:3001 tcp:3001`. Máy phát triển và Backend cần tiếp tục chạy.
- Health Connect Toolbox `ToolboxApp-2.3.5` đã được cài, package
  `androidx.health.connect.client.devtool`. Không tự cấp quyền cho công cụ.
- Nguồn tải: [tài liệu Android chính thức](https://developer.android.com/health-and-fitness/health-connect/test/health-connect-toolbox)
  → `https://www.gstatic.com/health-ecosystems/health_connect_toolbox.zip`.
  SHA-256 ZIP đã tải:
  `CB105834D68C78465FFB5215072766E313EC0326135F68032D947F0430A8D93F`.

Ưu tiên máy/profile Android test và tài khoản HealthTrack test. Tài khoản test
trong HealthTrack không tạo kho Health Connect riêng trên cùng profile Android.
Nếu dùng profile cá nhân, chỉ bấm SAVE khi đồng ý lưu bản ghi giả vào kho đó;
không coi dữ liệu này là phép đo thật. Sau bài thử cân nặng, người dùng đã yêu
cầu agent tạo và đồng bộ [bộ demo đủ sáu loại](../development/health-connect-demo-dataset-2026-12-08.md)
trên điện thoại hiện tại (D-044). Quyền này chỉ áp dụng bộ dữ liệu mô phỏng đó.

## Kịch bản đầu tiên: cân nặng

1. Mở **Health Connect Toolbox**, chọn **Insert Health Record**.
2. Chọn **Body measurements → Weight**. Nếu công cụ yêu cầu quyền, chỉ cấp quyền
   cần cho bản ghi cân nặng; không cần bật tất cả loại dữ liệu.
3. Với Toolbox **2.3.5**, ô `weight` dùng **gram** dù không hiển thị nhãn đơn vị:
   nhập **65125** để tạo **65.125 kg**, thời điểm khoảng **5 phút trước**, rồi
   **SAVE**. Nhập `65.125` trong ô này sẽ tạo `0.065125 kg`. Không dùng thời điểm
   tương lai. Nếu giao diện khác nhãn, chọn loại `Weight`/cân nặng.
4. Mở **HealthTrack → Health Connect**. Nếu chưa có kết nối, chọn Cân nặng, xác
   nhận đồng ý tải dữ liệu lên tài khoản, rồi kết nối. Quyền đọc Health Connect
   và đồng ý tải lên Backend là hai lựa chọn riêng.
5. Với kết nối đang hoạt động, xác nhận tải lên và bấm **Đồng bộ ngay**. Giữ màn
   hình đang mở. Nếu kết nối hiện tại không cho phép cân nặng, ngắt rồi kết nối
   lại với phạm vi được chọn; dữ liệu cũ không bị xóa.
6. Trong **Dữ liệu đã nhập**, chọn **Cân nặng**. Mong đợi thấy **65.125 kg** với
   nguồn app Toolbox và thời điểm đã nhập. Đây là kết quả cần xác nhận trên máy,
   không được suy ra từ việc các kiểm thử tự động đã đạt.
7. Bấm đồng bộ lần nữa. Mong đợi bản ghi không nhân đôi, số bản ghi không tăng;
   giá trị không đổi được ghi nhận là “không đổi”.

Đạt bước 6–7 mới xác nhận đường Toolbox → Health Connect → Android → Backend →
màn hình cho loại cân nặng. Điều đó chưa xác minh nhịp tim hoặc đồng hồ thật.

## Mở rộng sau khi cân nặng đã chạy

| Loại | Dữ liệu thử | Kết quả cần kiểm tra |
|---|---|---|
| Chiều cao | Toolbox 2.3.5 nhập Length theo mét: `1.715` để tạo 171.5 cm | Đơn vị hiển thị cm; không nhân đôi khi đồng bộ lại |
| Bước chân | Một khoảng đã kết thúc, 1234 bước | Giữ đủ khoảng đo và số bước; không tự cộng nguồn khác |
| Nhịp tim | Một khoảng đã kết thúc, có mẫu bên trong khoảng | Có bản ghi và số mẫu nhịp tim; không suy ra có phép đo từ đồng hồ |
| Giấc ngủ | Phiên đã kết thúc; có thể không có giai đoạn | Hiện số giai đoạn, giữ nguyên phiên nguồn |
| Vận động | Phiên đã kết thúc, loại vận động được chọn | Hiện mã loại; không tự bịa số bước hoặc kcal |

Các con số chỉ là fixture kỹ thuật, không phải ngưỡng hoặc đánh giá y tế. Cấp
quyền đọc và chọn phạm vi tải lên đúng từng loại trước khi thử.

Đơn vị Toolbox 2.3.5 đã được đối chiếu với bộ chuyển đổi trong APK chính thức:
`InsertRecordViewModel` dùng Mass theo gram và Length theo mét. HealthTrack đọc
`WeightRecord.weight.inKilograms` và `HeightRecord.height.inMeters * 100`; không
nhân cân nặng thêm 1.000 để bù đầu vào sai đơn vị. Không sửa số đo đã lưu bằng
cách đổi nhãn hoặc đổi hệ số hiển thị. Các bản ghi thử nhập sai được giữ nguyên;
nếu cần dọn bài thử, người dùng chỉ xóa đúng bản ghi thử tại nguồn rồi đồng bộ.

Sau đó kiểm tra riêng: tắt mạng rồi chủ động thử lại; thu hồi quyền đọc; rời màn
hình lúc đang đồng bộ; sửa/xóa bản ghi thử từ nguồn rồi đồng bộ lại. Khi một
phần bị từ chối, phải hiện trạng thái một phần, không báo đã hoàn tất toàn bộ.
Không xóa hàng loạt dữ liệu Health Connect để chuẩn bị hoặc dọn bài thử.

## Phân biệt các trạng thái thường gặp

- **Đã cấp quyền nhưng danh sách trống:** Health Connect có thể chưa có bản ghi;
  việc cấp quyền không tự tạo dữ liệu.
- **Đã kết nối nhưng chưa có dữ liệu trên máy chủ:** cần bấm Đồng bộ ngay.
- **Kết nối thuộc lần cài đặt khác:** ngắt kết nối cũ và xác nhận kết nối mới;
  không dùng lại namespace bản ghi của lần cài đặt khác.
- **Đồng bộ một phần:** kiểm tra quyền còn thiếu và kết quả bị từ chối/mẫu cũ;
  dữ liệu đã nhập được giữ, không coi lịch sử là đầy đủ.
- **Không kết nối được máy chủ:** kiểm tra Backend, USB và `adb reverse`; không
  cần tạo thêm bản ghi thử mỗi lần gặp lỗi mạng.

Kết quả 08/12/2026: **Weight PASS** với đầu vào Toolbox `65125` gram, HealthTrack
hiển thị `65.125 kg`; người dùng xác nhận đồng bộ lại không trùng. Backend xác
nhận đúng một identity, version 1 và trạng thái `COMPLETE_WITHIN_WINDOW`.
Hai mẫu nhập sai đơn vị trước đó được giữ nguyên, không tự xóa. Sau đó đã hoàn
tất [bộ demo sáu loại: 36 bản ghi, đồng bộ lặp không trùng](../development/health-connect-demo-dataset-2026-12-08.md),
bao gồm kiểm tra hiển thị trên điện thoại. Toàn bộ ma trận quyền/mạng/vòng đời:
**NOT VERIFIED**.
Xem
[hồ sơ sửa lỗi và kiểm thử](../development/health-connect-stabilization-2026-12-08.md).
