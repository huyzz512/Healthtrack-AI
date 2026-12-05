# Đề xuất Phase 6 — Health Connect / UC-14

Ngày: 05/12/2026 (Asia/Saigon). Baseline mã nguồn: `32aaf57`.
Trạng thái: **APPROVED — BACKEND ĐÃ TRIỂN KHAI; CHỜ ANDROID/NGHIỆM THU CHUNG**.
Backend approval: APPROVED. Android approval: APPROVED.
Schema/security/privacy approval: APPROVED. Migration local: APPROVED.

Người dùng xác nhận cả hai bên đã duyệt CCR-008 / DB-P6-001 / ADR-009:
“Cả hai đã duyệt, gồm migration local”. Backend triển khai theo gói đã duyệt,
kiểm thử migration trong schema giả trước khi áp dụng local. Phần Android do
cộng sự triển khai và nghiệm thu riêng; chưa xác nhận toàn Phase 6 hoàn tất.
Phê duyệt này không bao gồm thay dependency hoặc triển khai production.

Bằng chứng hiện tại và việc Android cần làm nằm trong
[bàn giao Backend Phase 6](backend-phase-6-handoff.md). Backend cung cấp đủ sáu
loại/chín thao tác; không dùng kết quả này để gọi toàn Phase 6 hoàn thành.

## 1. Căn cứ và hiện trạng

Đã đọc trực tiếp UC-14 trong bản BA được duyệt:

```text
HealthTrack_AI_Hoan_thien_phan_tich_v0.2.docx
C:/Users/nhath/Downloads/HealthTrack_AI_Hoan_thien_phan_tich_v0.2.docx
SHA256: 6167C1C9C82B300ED130390AFB275631114F45AFC68DFE4E2F830DEECEC84380
```

Checksum khớp hồ sơ nguồn Phase 1. UC-14 mô tả bước chân, nhịp tim, giấc ngủ,
vận động; kết nối, cấp quyền một phần, đồng bộ lại, ngắt kết nối; giữ nguồn,
đơn vị/thời gian, không tạo trùng. BA không chốt DTO, phạm vi lịch sử, chạy nền,
thuật toán xóa nguồn, giới hạn batch hoặc schema cụ thể. Những phần này cần duyệt.

| Nguồn UC-14 | Thiết kế/ca nghiệm thu đối ứng |
|---|---|
| PRE-1, PRE-2, PRE-3 | Phiên đăng nhập hợp lệ; availability; SDK spike — HC-01/02/09 |
| Normal 14.0, POST-1/2 | Kết nối → chọn/cấp quyền → ghi nhận consent → đọc → lưu → kết quả thật — HC-02/03 |
| 14.1 | Chỉ đọc/gửi loại được cấp; tách stream theo loại — HC-02 |
| 14.2 | Đồng bộ ngay, receipt/chống trùng, cập nhật nguồn — HC-04/05 |
| 14.3, BR6 | Ngắt kết nối, hướng dẫn thu hồi quyền, dừng executor — HC-10 |
| E1/E2/E3/E4 | Unsupported, denied, no data, failure/retry — HC-01/02/03/07/09 |
| BR1/BR2/BR3 | Quyền Android và đồng ý upload riêng; kiểm tra từng loại — HC-02/10 |
| BR4 | Đơn vị chuẩn hóa rõ, instant/nguồn được giữ — HC-03/08 |
| BR5 | Identity/receipt ngăn retry trùng; không giả vờ đã giải quyết chồng nguồn — HC-04/11 |

| Đã có | Còn thiếu |
|---|---|
| Android SDK Health Connect `1.1.0` trong catalog/Gradle | Xin quyền, đọc bản ghi, quản lý Changes token, queue, màn hình đồng bộ thực tế |
| Gateway kiểm tra availability, ADR-004, `DataSource.HEALTH_CONNECT` | Contract ingest/read, đồng ý gửi lên Backend, chống trùng/sửa/xóa nguồn |
| Model Foundation `HealthSyncRecord` | Lưu payload đã kiểm tra, connection/stream/batch/checkpoint và reconciliation |
| Auth, PostgreSQL, các bộ kiểm thử trước | Kiểm thử Health Connect qua thiết bị và contract mới |

Galaxy S21 FE hiện tại được ADB xác nhận API 34; chưa xác minh SDK Extension
đếm bước, dữ liệu Health Connect thực tế hoặc tính tương thích mọi API SDK 1.1.0.
Không cần mua đồng hồ để bắt đầu. Toolbox tạo dữ liệu test cho sáu loại bên dưới;
bằng chứng đồng hồ/nhà cung cấp cụ thể vẫn là NOT VERIFIED khi chưa có thiết bị.

## 2. Các lựa chọn khuyến nghị để duyệt

| Mã | Lựa chọn đề xuất | Lý do / giới hạn |
|---|---|---|
| P6-01 | Sáu loại: bước chân, nhịp tim, phiên ngủ, phiên vận động, cân nặng, chiều cao | Bốn nhóm đầu bám UC-14; cân nặng/chiều cao là mở rộng được đề xuất rõ ràng, không gán thành yêu cầu BA |
| P6-02 | Một chiều Health Connect → HealthTrack | Đọc theo quyền; không xin quyền ghi và không sửa dữ liệu nguồn |
| P6-03 | Người dùng bấm Đồng bộ ngay khi app ở foreground | Bản đầu không xin background/history permission; không hứa đồng bộ khi app bị đóng |
| P6-04 | Lần đầu tối đa 30 ngày, trong phạm vi hệ thống cho đọc | Không coi 30 ngày là quyền đọc vô điều kiện; thiếu quyền hoặc bị chặn phải báo thật |
| P6-05 | Một connection thiết bị ACTIVE cho mỗi tài khoản | Chưa hợp nhất nhiều điện thoại; cài lại/đổi máy tạo connection mới sau xác nhận, không tự ghép lịch sử cũ |
| P6-06 | Lưu dữ liệu nhập trong module Health Sync; UI đọc riêng theo nguồn | Chưa ghi đồng thời vào BodyMetric/VitalSign/WorkoutSession; tránh hai bản dữ liệu và ép mất mẫu nhịp tim |
| P6-07 | Dữ liệu đã nhập là chỉ đọc; chỉnh sửa tại ứng dụng nguồn | Giữ provenance; đồng bộ lại cập nhật/xóa theo nguồn |
| P6-08 | Không cộng tổng bước/ngủ/vận động từ các nguồn chồng lấn | Hiển thị bản ghi và nguồn; dashboard/tổng hợp hợp nhất thuộc contract Phase 7/8 sau này |
| P6-09 | Ngắt kết nối dừng đọc/upload mới; dữ liệu tài khoản đã nhập được giữ với nhãn lịch sử | Nêu rõ trước khi đồng ý. Không tự purge; chính sách xóa tài khoản/lưu giữ vẫn theo OQ-005 |
| P6-10 | Queue/cache nhạy cảm mã hóa bằng Android Keystore + AES-GCM; token Changes chỉ ở Android | Dùng khả năng nền tảng đang có, không thêm thư viện; tách account/connection/type, không backup |
| P6-11 | Batch tối đa 100 thay đổi, 1 MiB; từng record tối đa 512 KiB | Giới hạn đề xuất phải kiểm thử trước nghiệm thu; bản ghi quá lớn báo lỗi, không cắt mẫu hoặc giả PASS |
| P6-12 | Duyệt CCR-008 + DB-P6-001 + ADR-009 trước code | Shared contract, schema, privacy và kiến trúc đều thuộc approval boundary |

Đề xuất cân nặng/chiều cao ở cuộc trao đổi trước chỉ phù hợp một mốc nhỏ.
**Không gọi Phase 6 hoàn thành nếu mới làm hai loại đó.** Bốn nhóm UC-14 cũng
phải qua tiêu chí nghiệm thu tương ứng, hoặc phạm vi phải được duyệt lại rõ ràng.

## 3. Sản phẩm người dùng nhận được

Màn hình Health Connect từ Hồ sơ có: giới thiệu dữ liệu sẽ đọc/gửi lên tài khoản,
chọn loại dữ liệu, Kết nối/Cấp quyền, Đồng bộ ngay, kết quả theo từng loại, danh
sách dữ liệu đã nhập chỉ đọc, trạng thái lần đồng bộ và Ngắt kết nối.

| Loại | Record Health Connect | Nội dung được nhập/hiển thị |
|---|---|---|
| STEPS | StepsRecord | Số bước, bắt đầu/kết thúc, ứng dụng nguồn |
| HEART_RATE | HeartRateRecord | Khoảng đo, các mẫu thời điểm/bpm; không thay cả chuỗi bằng trung bình |
| SLEEP | SleepSessionRecord | Khoảng phiên ngủ, các stage nếu có; không suy ra toàn bộ khoảng nằm giường là thời gian ngủ |
| EXERCISE | ExerciseSessionRecord | Mã loại bài tập, bắt đầu/kết thúc; bỏ route GPS, tiêu đề/ghi chú tự do |
| WEIGHT | WeightRecord | Giá trị kg và thời điểm riêng |
| HEIGHT | HeightRecord | Giá trị cm và thời điểm riêng; đổi m → cm có quy tắc rõ |

Mọi bản ghi có nguồn HEALTH_CONNECT, app nguồn và thông tin loại thiết bị nếu
nguồn có cung cấp. Không thu hardware ID/serial/UDI, không suy đoán thiết bị khi
metadata trống, không tự ghép hai thời điểm để tạo BMI. Không tạo số 0 khi thiếu
dữ liệu. Không diễn giải thành chẩn đoán, cảnh báo hoặc kết luận y khoa.

Trạng thái UI phải phân biệt: chưa khả dụng/cần cập nhật; chưa kết nối; từ chối
quyền; cấp một phần; không dữ liệu; đang đọc; chờ upload; thành công; thành công
một phần; thất bại; cần đồng bộ lại; lịch sử chưa xác minh do giới hạn quyền.
Không dùng một toast “thành công” để che record bị từ chối hay token hết hạn.

## 4. Ranh giới kỹ thuật đề xuất

```mermaid
flowchart LR
  HC[Health Connect trên điện thoại] --> A[Android: quyền, đọc, token, queue]
  A -->|Bearer + connection + batch| B[Backend Health Sync: xác thực, consent, kiểm tra]
  B --> R[Repository Health Sync]
  R --> DB[(PostgreSQL)]
  B -->|Kết quả từng thay đổi và checkpoint| A
  B --> Q[Interface đọc xuất cho module khác]
```

Android không gửi userId làm chủ sở hữu; Backend lấy principal từ phiên hiện tại.
Health Sync chỉ truy vấn bảng của chính nó và gọi interface Auth được xuất.
Các module tương lai lấy bản ghi nhập qua interface Health Sync, không đọc bảng
chéo. API nhập tay và các DTO Phases 1–5 không đổi theo đề xuất này.

Chi tiết để duyệt:

- [CCR-008: contract, payload, retry và giao thức đồng bộ](../governance/contract-changes/CCR-008-health-connect-sync.md).
- [DB-P6-001: schema và kế hoạch migration](../database/proposals/DB-P6-001-health-connect-sync.md).
- [ADR-009: lưu dữ liệu nhập và phạm vi đồng bộ](../architecture/decisions/ADR-009-health-connect-import-store.md).

## 5. Các hành vi dễ sai phải xử lý

- Lấy token Changes theo từng loại trước snapshot ban đầu; ACK server xong mới
  dịch checkpoint Android. Một loại bị thu hồi quyền không được chặn tất cả loại.
- Mất ACK: gửi lại đúng batch key/payload; không tạo thêm dòng, không đổi giờ đo.
- Nguồn sửa: thay phiên bản của cùng identity, không tạo phép đo thứ hai. Nguồn
  xóa: xử lý DeletionChange qua identity đã lưu, không suy ra từ danh sách rỗng.
- Token hết hạn: đọc lại phạm vi được phép, upsert chống trùng; chỉ đánh dấu thiếu
  trong snapshot được hoàn tất và phạm vi so sánh tương đương. Lịch sử ngoài
  phạm vi không được tự xóa hay khẳng định đã cập nhật đầy đủ.
- Hủy/thu hồi quyền/logout: dừng executor, không đẩy queue A bằng token B. Nếu
  mất mạng khi thu hồi, Backend chỉ biết sau khi nhận thông báo; dữ liệu đã commit
  trước đó không thể bị “thu hồi việc gửi” bằng lời hứa UI.
- Trùng cùng identity do retry khác với hai app cùng đo một hoạt động. Phase 6
  giải quyết trường hợp đầu; trường hợp sau giữ riêng nguồn và không tự cộng.

## 6. Công việc và phân công sau khi duyệt

| Mốc | Backend Owner | Android Owner | Điều kiện qua mốc |
|---|---|---|---|
| G0 — sẵn sàng | Duyệt contract/schema/privacy; xử lý blocker dependency audit qua review riêng | Duyệt scope/API/quyền; kiểm tra SDK 1.1.0 và availability trên máy | Hai approval + schema/migration approval; không tự nâng dependency |
| 6A — kết nối | Connection, consent version, private errors, ownership | UI giải thích/chọn dữ liệu, permission flow, account isolation | Cấp/từ chối/một phần/thu hồi quyền có bằng chứng |
| 6B — ingest cơ bản | Batch/receipt/stream, typed store và read API; trước hết WEIGHT/HEIGHT | Queue mã hóa, mapping, đọc và upload hai loại đầu | Không trùng/lost ACK; UI đọc lại dữ liệu server; chưa gọi Phase 6 hoàn thành |
| 6C — đủ sáu loại | STEPS/HEART_RATE/SLEEP/EXERCISE; sửa/xóa; reconciliation | Các reader còn lại, paging, Changes và xử lý hết hạn | Không cắt mẫu, không mất nguồn/thời gian; các giới hạn được hiển thị |
| 6D — tích hợp/nghiệm thu | Migration preservation, PostgreSQL/HTTP/OpenAPI/privacy và CI | Device E2E trên Galaxy API 34; Android thấp hơn qua emulator phù hợp | Các ca bên dưới PASS, giới hạn và phần NOT VERIFIED được ghi rõ |

Trước triển khai sẽ làm spike nhỏ trên SDK đã khóa để kiểm tra tên API, quyền,
định dạng metadata, paging/empty pageToken, token hết hạn và kích thước record.
Spike không phải quyền thay dependency hoặc sửa contract đã phát hành. Nếu một
quyết định đề xuất không khả thi trên SDK 1.1.0, báo lại để điều chỉnh/duyệt trước.

Chưa đưa ước lượng ngày chắc chắn: hai chủ sở hữu cần ước lượng sau G0/spike,
đặc biệt nhịp tim nhiều mẫu, reconciliation và thiết bị không hỗ trợ. Mỗi mốc
phải có source SHA và bằng chứng của chính nó, không lấy test Phases 1–5 thay thế.

## 7. Ma trận nghiệm thu Phase 6

| ID | Ca bắt buộc | Bằng chứng PASS cần có |
|---|---|---|
| HC-01 | Unsupported/provider cần cập nhật | Không crash, không xin quyền vô ích, các chức năng khác vẫn dùng được |
| HC-02 | Denied, một phần, đủ sáu quyền | Chỉ đọc/gửi đúng loại đã đồng ý; không tự bật lại quyền đã bỏ |
| HC-03 | Sáu loại có dữ liệu / không có dữ liệu | GET lại đúng giá trị, mẫu, nguồn, thời gian; empty không giả số 0 |
| HC-04 | Retry, lost ACK, song song, sequence cũ | Một identity/phiên bản hiện hành; receipt ổn định; không nhân đôi dữ liệu |
| HC-05 | Nguồn sửa/xóa, kể cả record chưa từng nhập | Cập nhật đúng record; xóa đúng connection/type; không chạm dữ liệu nhập tay |
| HC-06 | Token hết hạn, snapshot lỗi/thiếu trang/thu hồi quyền giữa chừng | Không xóa từ snapshot thiếu; phạm vi ngoài quyền ghi chưa xác minh |
| HC-07 | Offline, kill/reopen, logout A/login B, đổi máy | Queue bền và mã hóa; không gửi/hiển thị dữ liệu A cho B; không tự hợp nhất thiết bị |
| HC-08 | Precision, múi giờ/DST, đồng hồ tương lai, interval | Giữ instant/đơn vị; không tạo BMI giả, không cắt mẫu hoặc dịch giờ khi retry |
| HC-09 | Payload lỗi/quá lớn, request trái chủ sở hữu, revoked session | Error contract đúng, rollback/lưu receipt nhất quán, log không có payload nhạy cảm |
| HC-10 | Ngắt kết nối online/offline và kết nối lại | Dừng đồng bộ đúng policy; giải thích dữ liệu đã nhập được giữ; checkpoint không nhảy mất |
| HC-11 | Hai app có bản ghi chồng lấn | Hiển thị rõ nguồn; không cộng thành tổng dashboard sai |
| HC-12 | Migration + CI + OpenAPI + Phases 1–5 | Bảo toàn dữ liệu cũ; các gate chạy thật và PASS; hosted skipped không được gọi PASS |

Test dữ liệu giả dùng Health Connect Toolbox trên máy test; dùng profile/account
riêng và xác nhận trước khi ghi dữ liệu giả vào Health Connect cá nhân. Không tự
chèn hoặc xóa dữ liệu Health Connect của người dùng trong bước lập đề xuất này.
Thiết bị đồng hồ thật, chạy nền, dữ liệu lịch sử vượt quyền, GPS, tổng hợp hợp nhất,
AI và cảnh báo không thuộc nghiệm thu Phase 6 đề xuất.

## 8. Approval checklist

- [x] Project Owner chấp thuận P6-01–P6-12 và các giới hạn lớn/đổi máy/lịch sử.
- [x] Backend Owner duyệt CCR-008, DB-P6-001, ADR-009 và privacy/error semantics.
- [x] Android Owner duyệt cùng package, SDK mapping, local encryption và UI states.
- [x] Duyệt cụ thể việc tạo migration và áp dụng local sau test; không bao gồm production.
- [ ] Chốt owner và lịch G0–6D; dependency remediation có review riêng và CI xanh
  trước nghiệm thu (có thể soạn tài liệu Phase 6 khi audit còn đỏ).

Approval được ghi từ xác nhận riêng của người dùng cho cả ba hồ sơ, không suy ra
từ yêu cầu soạn đề xuất. Contract/changelog/OpenAPI/fixtures đã cập nhật cùng
Backend; giữ nguyên quy tắc nghiệm thu và nguồn BA.

Kiểm tra ban đầu đã đối chiếu checksum/UC-14, schema/code, governance và JSON
minh họa. Sau approval, Backend đã chạy lint/typecheck/build, Jest, PostgreSQL,
OpenAPI và migration local; kết quả/giới hạn ở bản bàn giao. Device/Android và
nghiệm thu chung vẫn **NOT VERIFIED**. Báo cáo `32aaf57` giữ vai trò baseline cũ.

## Tài liệu kỹ thuật tham khảo

- [ADR-004](../architecture/decisions/ADR-004-health-connect-integration-boundary.md),
  [provenance](../domain/data-provenance.md),
  [contract hiện tại](../api/integration-contract.md#health-connect-boundary).
- [Android: thiết lập Health Connect](https://developer.android.com/health-and-fitness/health-connect/get-started).
- [Android: Changes và đồng bộ](https://developer.android.com/health-and-fitness/health-connect/sync-data).
- [Android: đọc và giới hạn lịch sử](https://developer.android.com/health-and-fitness/health-connect/read-data).
- [Android: aggregate và ưu tiên nguồn](https://developer.android.com/health-and-fitness/health-connect/aggregate-data).
- [Android: Health Connect Toolbox](https://developer.android.com/health-and-fitness/health-connect/test/health-connect-toolbox).

Các thuật toán/giới hạn/API trong package này là thiết kế đề xuất của dự án;
tài liệu Android không thay thế BA hoặc phê duyệt contract HealthTrack.
