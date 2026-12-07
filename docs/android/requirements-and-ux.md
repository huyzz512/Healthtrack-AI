# Phân tích yêu cầu và đề xuất UI/UX Android

**Trạng thái:** Phạm vi Android theo Prompt 1–9 đang được hoàn thiện và xác minh
**Phạm vi:** Phân tích yêu cầu, UI/UX và triển khai/đánh giá phía Android theo phân công Thành viên 1
**Cập nhật:** 04-12-2026

Tài liệu này ghi yêu cầu Android và trạng thái tích hợp theo các Prompt 1–9 do người dùng giao. Phạm vi đó cho phép triển khai các màn Android và tích hợp theo CCR-002–006 đã có; không đồng nghĩa toàn bộ UC-01 đến UC-20 đã hoàn tất. Android không chỉnh sửa Backend, database, Swagger/OpenAPI hoặc contract chung.

## 1. Bối cảnh và căn cứ

### 1.1. Phạm vi Foundation

Foundation v0.1 đã được nghiệm thu VERIFIED/COMPLETE theo [trạng thái dự án](../governance/project-status.md). Theo phân công hiện hành, Thành viên 1 phụ trách Android UI/UX, cấu trúc Android, MVVM/điều hướng, tích hợp JWT phía ứng dụng, giao diện CRUD và Dashboard/biểu đồ; Thành viên 2 phụ trách REST API, xác thực phía máy chủ, persistence và các API CRUD/thống kê. Công việc Android chỉ tích hợp theo contract đã công bố, không thay đổi API dùng chung hoặc tự hoàn thiện toàn bộ UC-01 đến UC-20.

### 1.2. Tài liệu đã đối chiếu trong repository

- `AGENTS.md`, `android/AGENTS.md`: phân quyền sở hữu, kiến trúc và quy tắc Android.
- `docs/architecture/android-architecture.md`: Presentation → Domain → Data, MVVM/UDF và trạng thái UI.
- `docs/architecture/system-overview.md`: ranh giới Android/Backend và các hệ thống ngoài.
- `docs/api/integration-contract.md`, `docs/api/openapi.json`: contract Foundation hiện có.
- `docs/domain/use-case-map.md`, `docs/domain/data-provenance.md`: danh sách nhóm use case và nguồn gốc dữ liệu.
- `docs/security/security-baseline.md`: quyền sở hữu dữ liệu, consent và bảo vệ thông tin nhạy cảm.
- `docs/governance/project-status.md`, `docs/governance/open-questions.md`, `docs/governance/foundation-v0.1-acceptance.md`: trạng thái, câu hỏi mở và nghiệm thu được ghi trong repository.

### 1.3. Điểm cần đối chiếu về trạng thái dự án

Trạng thái hiện hành trong governance ghi Foundation v0.1 đã hoàn tất, OQ-012 đã được giải quyết và CI nền tảng đã chạy. Backend Phase 1 đã có implementation candidate; Android review và nghiệm thu chung theo CCR-002 vẫn đang chờ. Tài liệu Android này không tự đánh dấu phê duyệt thay cho hai bên.

Tài liệu phân tích nghiệp vụ đã duyệt v0.2 nằm ngoài repository; checksum và traceability được ghi trong kế hoạch Backend Phase 1. Không dùng bản đề xuất v0.1 làm căn cứ thay thế. Trước khi triển khai thêm use case, cần đối chiếu tài liệu đã duyệt và contract API hiện hành.

### 1.4. Phần Android đã bắt đầu triển khai

Dashboard Compose có bốn tab Tổng quan, Hôm nay, Phân tích và Hồ sơ, dùng Material 3 và màu theo `HealthPalette`/`MaterialTheme.colorScheme` cho giao diện sáng/tối. Màn hình không tự tạo số liệu bước chân, calo, giấc ngủ hay phân tích AI. Các chức năng chưa có API được ghi rõ là chưa khả dụng; cẩm nang là thông tin tham khảo chung. Body Metrics, Vitals, Health Profile, Medical Records, Reminders/water intake, Nutrition và Mood có repository/API phía Android theo các contract CCR tương ứng; CRUD máy chủ không được mô tả như CRUD chỉ lưu cục bộ. Các thao tác offline chỉ được xếp hàng ở những tính năng có hỗ trợ và trạng thái đang chờ đồng bộ được thể hiện riêng.

Màn Tổng quan sử dụng `androidx.compose.material:material-icons-extended` theo yêu cầu dùng Material Icons Rounded/Outlined. Phương án thay thế là tự vẽ vector/Canvas hoặc ký tự Unicode; thư viện Compose chính thức được chọn để có bộ icon nhất quán và hỗ trợ accessibility. Thư viện không thêm quyền, dịch vụ mạng hoặc SDK bên thứ ba; đánh đổi là có thêm dependency/artifact ở build, nên chỉ import các icon được màn này sử dụng. Đây là dependency được thêm cho thiết kế Dashboard.

Room có migration v1→v2 cho bảng bản ghi cục bộ dùng chung và cần được giữ nguyên. `FoundationFeaturePresentation` cùng các màn hình/VM `LocalHealthEntry` là scaffolding cục bộ chưa được nối vào điều hướng Dashboard hiện hành; không xem nội dung lưu cục bộ từ scaffolding này là dữ liệu sức khỏe đã đồng bộ, và không xóa schema, migration hay dữ liệu hiện có trong phạm vi sửa UI.

Android đã tích hợp các endpoint Auth/Users trong CCR-002 candidate: đăng nhập, đăng ký/xác minh OTP, khôi phục/đặt lại mật khẩu, refresh/logout, tải hồ sơ và cập nhật họ tên. Access/refresh token được mã hóa AES-GCM bằng Android Keystore và lưu qua DataStore; refresh được tuần tự hóa phía client. Đây mới là tích hợp ứng viên, chưa phải nghiệm thu chung. OTP provider hiện là mock, không gửi hoặc tiết lộ mã thật nên không thể xác minh thủ công trọn luồng đăng ký/khôi phục.

Chiến lược xác thực Android: `AuthRepository.authorizedRequest` là điểm điều phối duy nhất cho phiên, refresh có `Mutex`, và mỗi yêu cầu được thử lại tối đa một lần sau HTTP 401. Retrofit đánh dấu endpoint cần đăng nhập bằng `@RequiresAuthentication`; interceptor chỉ đọc phiên mã hóa và gắn Bearer header, không tự refresh hay retry. Không dùng `Authenticator` hoặc `@Header("Authorization")` tại từng API. Nếu lần thử lại vẫn trả 401, Android xóa phiên cục bộ và phát sự kiện cần đăng nhập; Dashboard hiển thị một thẻ đăng nhập dùng chung thay vì lặp lỗi trên từng thẻ dữ liệu. Quy tắc này là triển khai phía client theo Prompt 2, chưa thay đổi contract/backend và vẫn chờ rà soát/nghiệm thu CCR-002.

Lỗi API được phân tích qua một `ApiFailure` dùng chung, giữ `code`, HTTP status, `traceId`, `details` và thời gian chờ thử lại; thông báo hiển thị được gom về tiếng Việt phía Android. Client nhận diện các mã được mô tả trong CCR-002–006, gồm `UPLOAD_IN_PROGRESS` và `FILE_TRANSFER_LIMITED` trong luồng hồ sơ y tế. Việc tích hợp ứng dụng không tự thay thế nghiệm thu chung CCR; trạng thái phối hợp được theo dõi tại [governance](../governance/project-status.md).

Android gọi các API Health/Auth/Users, Body Metrics, Vitals, Health Profile/Medical Records, Reminders/water intake và Nutrition/Mood theo các contract CCR-002 đến CCR-006. Các phần Android mới cho CCR-008 đến CCR-012 hiện nối Health Connect foreground sync, Activity & Goals, Analytics/Reports, AI Assistant và Smart Alerts vào API đã phát hành. Đây là trạng thái mã nguồn/build hiện tại, chưa phải nghiệm thu chung: Health Connect cần provider thiết bị; live AI bị backend handoff chặn do hết credit nhà cung cấp; các luồng Android mới chưa có bằng chứng E2E ở thiết bị trong lượt tích hợp này. Không tự tạo endpoint hoặc khẳng định dữ liệu đã lưu/đồng bộ nếu chưa có xác nhận server.

Debug Android mặc định dùng `http://127.0.0.1:3001/api/v1/`; có thể thay bằng `-PhealthtrackApiBaseUrl=...` hoặc `HEALTHTRACK_API_BASE_URL`. Với LDPlayer, cần cấu hình `adb reverse` theo hướng dẫn khởi chạy. HTTP cleartext chỉ được cho phép ở build debug. Build release vẫn cần URL HTTPS thật được bàn giao; fallback hiện là địa chỉ không định tuyến `api.invalid`.

### 1.5. Trạng thái theo phân công Thành viên 1

| Hạng mục | Trạng thái Android | Việc còn lại / phụ thuộc |
|---|---|---|
| UI/UX, Android project, MVVM và điều hướng | Có màn Compose, ViewModel/UDF, Dashboard/Auth/Account, theme sáng/tối theo hệ thống và lựa chọn lưu bền; CRUD theo API được ghi rõ tại từng nhóm. | Tiếp tục theo use case được duyệt; không suy rộng tích hợp hiện có thành hoàn tất toàn bộ UC. |
| Đăng nhập Android và JWT | Auth/Users API candidate được nối; token lưu mã hóa; refresh được tuần tự hóa; luồng khôi phục được kiểm thử trên thiết bị với danh tính tổng hợp. | Android review và nghiệm thu chung CCR-002 còn mở; chưa xác minh đăng nhập bằng tài khoản test hợp lệ hoặc nhận OTP thật. |
| CRUD giao diện | Body Metrics, Vitals, Health Profile, Medical Records, Reminders/water, Nutrition và Mood có tích hợp Android theo CCR-003–006; phân trang/phiên bản/idempotency và trạng thái offline áp dụng theo từng contract. | Joint acceptance từng CCR vẫn theo governance; bản local không được trình bày như dữ liệu server. |
| Dashboard và biểu đồ | Thẻ Overview/Today/Insights báo trạng thái khả dụng; không sinh số bước, calo, giấc ngủ, chart hay nhận xét AI giả. | API tổng hợp/thống kê chưa có; chỉ hiển thị khi có dữ liệu Backend và hợp đồng được phê duyệt. |
| Kiểm thử tích hợp và tài liệu Android | Có unit tests cho repository/ViewModel, Compose UI tests và `BackendEndToEndTest` dùng app/repository production. Một lượt device test với phiên tổng hợp đã lưu chỉ số, nước, cập nhật hồ sơ sức khỏe và tạo nhắc qua NestJS; PostgreSQL xác nhận marker hồ sơ và nhắc của lượt chạy. Một lượt đăng ký/đăng nhập thật trước đó đã lưu số đo và nước. | Đăng ký/đăng nhập và toàn bộ CRUD chưa được chạy liên tục trong cùng một E2E session; các luồng upload/xem tệp và retry offline vẫn cần xác minh riêng. |

## 2. Phạm vi công việc của Thành viên 1

### Bao gồm

- Phân tích yêu cầu sử dụng ứng dụng Android, luồng màn hình và trạng thái giao diện.
- Thiết kế UI/UX, Compose UI, điều hướng, ViewModel và trạng thái Android.
- Android gọi API qua lớp Data/repository theo endpoint và DTO đã được hai bên thống nhất.
- Tích hợp JWT ở phía ứng dụng, lưu phiên an toàn và xử lý trạng thái phiên theo contract đã duyệt.
- Health Connect phía Android: khả dụng, xin quyền, đọc, ánh xạ, cache và lập lịch đồng bộ theo contract.
- Nhắc lịch cục bộ, quyền thông báo và phản hồi trạng thái lịch trên thiết bị.
- Tài liệu kiến trúc, giao diện và hướng dẫn sử dụng phần Android.

### Không bao gồm

- NestJS, REST API, application service, Prisma, PostgreSQL, ERD/migration, logic xác thực/phân quyền phía máy chủ.
- API thống kê, tạo báo cáo, provider AI/OTP/PDF/S3 và Swagger/OpenAPI.
- Tự đổi endpoint, DTO, enum, error code, đơn vị đo, quy ước ngày giờ, JWT policy hoặc giao thức đồng bộ.
- Tự đặt ngưỡng cảnh báo y tế, chẩn đoán, kê đơn hoặc hành vi cấp cứu.
- Hoàn thiện toàn bộ UC-01 đến UC-20 trong phạm vi Foundation.

## 3. Phân tích yêu cầu Android

| Hạng mục | Yêu cầu Android | Căn cứ / phụ thuộc | Tiêu chí phía Android |
|---|---|---|---|
| Nền tảng ứng dụng | Dùng Kotlin, Compose và cấu trúc package theo feature hiện có; không dựng lại nền tảng do Thành viên 2 đang hoàn thiện. | `android/AGENTS.md`, `android-architecture.md`, mã nguồn `android/`. | Phần UI mới đặt đúng feature; không làm thay đổi kiến trúc nền khi chưa thống nhất. |
| Kiến trúc màn hình | Presentation → Domain → Data; ViewModel giữ trạng thái và phát sự kiện; UI không gọi trực tiếp Retrofit, Room hoặc Health Connect. | Android architecture và quy tắc Android. | Mọi thao tác UI đi qua event/ViewModel/use case/repository phù hợp. |
| Điều hướng | Xác định điểm vào, đường đi, quay lại và trạng thái đăng nhập cho mỗi màn hình. | Navigation Foundation hiện có; yêu cầu nghiệp vụ cần đối chiếu. | Không có màn hình mồ côi; đích đến không hợp lệ được xử lý an toàn. |
| Trạng thái dùng chung | Thiết kế trạng thái đang tải, có dữ liệu, rỗng, lỗi, offline, không khả dụng và cần quyền khi phù hợp. | `LoadableState.kt`, `android/AGENTS.md`. | Mỗi màn hình có nội dung giải thích và hành động khôi phục phù hợp. |
| Đăng nhập/đăng ký | Form, validation, OTP, quên/đặt lại mật khẩu và trạng thái phiên; tích hợp Android theo API candidate đã công bố. | CCR-002/OpenAPI có Auth/Users Phase 1; nghiệm thu chung còn chờ, OTP provider vẫn là mock. | Không tự thêm trường; không ghi log password, OTP hoặc token; xử lý theo status/error code; xác minh luồng hồi phục theo đúng endpoint. |
| CRUD giao diện | Danh sách, chi tiết, tạo mới và chỉnh sửa theo từng nghiệp vụ được ưu tiên. | Use-case map; API/DTO nghiệp vụ cần được Backend cung cấp. | Trường và validation có căn cứ; lỗi server hiển thị rõ; phân biệt bản ghi nhập tay với bản ghi nhập từ thiết bị. |
| Dashboard/biểu đồ | Hiển thị dữ liệu tổng hợp do Backend cung cấp, đúng đơn vị và khoảng thời gian. | Contract quy định Backend tổng hợp, Android hiển thị. | Không tạo dữ liệu sức khỏe giả; dữ liệu thiếu thể hiện là thiếu, không thay bằng 0. |
| Health Connect | Trình bày trạng thái khả dụng/quyền; đọc, ánh xạ và cache trên Android; bảo toàn provenance. | ADR-004, contract và `data-provenance.md`; DTO đồng bộ cần duyệt chung. | Từ chối quyền không làm hỏng chức năng khác; không sửa bản ghi Health Connect thành dữ liệu nhập tay. |
| Nhắc lịch | Cho phép thao tác cấu hình theo yêu cầu; xử lý permission và lịch thông báo trên thiết bị. | Contract phân chia Backend lưu cấu hình, Android lập lịch cục bộ. | Phân biệt trạng thái đã lưu trên server với trạng thái thông báo trên thiết bị. |
| Hồ sơ y tế/tệp | Thiết kế chọn tệp, tiến trình, danh sách và lỗi khi API sẵn sàng. | Contract quy định PDF/JPG/JPEG/PNG, tối đa 10 MB, lưu trữ private. | Không lộ URL public hoặc thông tin S3; lỗi định dạng/dung lượng có hướng xử lý. |
| AI và consent | Thiết kế chế độ thông tin chung, xin consent trước khi gửi ngữ cảnh sức khỏe và nhãn nội dung AI. | Contract AI; Backend duy nhất gọi nhà cung cấp AI. | Ứng dụng không gọi provider; không gửi dữ liệu sức khỏe khi chưa có consent tương ứng. |
| Accessibility | Nhãn thao tác rõ, lỗi form gắn với trường, biểu đồ có mô tả văn bản và không truyền đạt ý nghĩa chỉ bằng màu. | Yêu cầu chất lượng UI Android; thương hiệu/ngôn ngữ còn cần chốt. | Luồng chính dùng được với công nghệ hỗ trợ; trạng thái quan trọng có biểu đạt ngoài màu sắc. |

## 4. Kiến trúc thông tin và luồng người dùng đề xuất

Đây là cấu trúc để thảo luận, chưa quyết định thứ tự ưu tiên sản phẩm.

```text
Mở ứng dụng
├── Chưa có phiên → Đăng nhập
│   ├── Tạo tài khoản → Nhập thông tin → Đăng nhập (optional) / OTP (required)
│   └── Quên mật khẩu → Đặt lại mật khẩu → Đăng nhập
└── Đã có phiên → Dashboard
    ├── Hồ sơ sức khỏe
    ├── Chỉ số cơ thể
    ├── Dấu hiệu sinh tồn
    ├── Hồ sơ y tế
    ├── Nhắc lịch
    ├── Dinh dưỡng
    ├── Tâm trạng
    ├── Hoạt động
    ├── Health Connect
    ├── Phân tích
    ├── Báo cáo
    └── Trợ lý AI / Consent
```

Ứng dụng hiện là Foundation shell và đang mở Dashboard. Việc đổi điểm vào theo trạng thái phiên chỉ thực hiện sau khi thống nhất với trạng thái Foundation và session lifecycle của contract. Không mặc định toàn bộ nhánh trên phải triển khai cùng lúc.

## 5. Phác thảo UI/UX

Phác thảo dạng chữ để xác định thành phần và hành vi chính. Màu sắc, thương hiệu, nội dung chính thức và trường nghiệp vụ cần được xác nhận trước khi làm giao diện hoàn chỉnh.

### 5.1. Đăng nhập

```text
┌────────────────────────────────┐
│           HealthTrack AI        │
│             Đăng nhập           │
│ [Email hoặc số điện thoại     ] │
│ [Mật khẩu                    ◉] │
│ [          Đăng nhập           ] │
│       Quên mật khẩu?             │
│ Chưa có tài khoản? Đăng ký       │
│                                  │
│ Lỗi xác thực / trạng thái tải    │
└────────────────────────────────┘
```

Email hay số điện thoại và quy tắc chuẩn hóa phải đối chiếu với phân tích nghiệp vụ. Nút gửi hiển thị tiến trình và chống gửi lặp. Lỗi ánh xạ bằng HTTP status/error code; không phân tích chuỗi message để quyết định logic.

### 5.2. Đăng ký và OTP

CCR-007 đã được Backend và Android duyệt ngày 2026-12-02. Android xử lý hai
nhánh theo `verificationRequired` trong phản hồi đăng ký:

```text
Đăng ký → Thông tin tài khoản → Mật khẩu → Gửi đăng ký
        → optional: Thành công → Đăng nhập → Sử dụng ứng dụng
        → required: Nhập OTP 6 số → Xác nhận → Đăng nhập
Tài khoản → Chưa xác minh → Xác minh email/số điện thoại (tự chọn)
          → Nhập OTP → Cập nhật trạng thái Đã xác minh
```

Đăng ký optional không tự gửi OTP, không đánh dấu liên hệ đã xác minh và không
tự cấp phiên đăng nhập. Android giữ email/số điện thoại và xóa mật khẩu sau khi
đăng ký thành công. Xác minh trong mục Tài khoản là tự nguyện, có thể đóng lại
để tiếp tục sử dụng. Khôi phục mật khẩu của tài khoản ACTIVE chỉ hoạt động sau
khi đã xác minh liên hệ; mục Tài khoản giải thích điều kiện này.

OTP vẫn gồm 6 chữ số, hạn 5 phút, tối đa 5 lần nhập sai; gửi lại sau 60 giây,
tối đa 3 lần. Sau khi dùng hết lượt gửi lại, yêu cầu mới cần chờ 15 phút từ lần
gửi gần nhất. UI hiển thị thời gian chờ do server trả về, xử lý lỗi và tải lại
Me sau khi xác minh; không lưu hay ghi log mã. Provider hiện vẫn là mock nên
nhận email/SMS thật chưa được kiểm chứng. Xem [hướng dẫn CCR-007](../development/optional-registration-verification.md).

### 5.3. Dashboard

```text
┌────────────────────────────────┐
│ Xin chào / ngày đang xem         │
│ Tóm tắt chỉ số (dữ liệu API)    │
│ Biểu đồ xu hướng                 │
│ Bản ghi gần đây                  │
│ Thao tác nhanh                   │
│ Điều hướng đến các chức năng     │
└────────────────────────────────┘
```

Khi chưa có API tổng hợp, dùng trạng thái chưa có dữ liệu/chức năng chưa khả dụng. Không điền số liệu mẫu giống dữ liệu sức khỏe thật.

### 5.4. Mẫu màn hình CRUD

```text
Tên chức năng                 [+ Thêm]
Lọc / khoảng ngày (nếu được duyệt)
┌────────────────────────────────┐
│ Giá trị + đơn vị                │
│ Thời điểm · nguồn dữ liệu       │
│ Mở chi tiết                     │
└────────────────────────────────┘
Đang tải / Chưa có dữ liệu / Offline / Lỗi

Thêm hoặc chỉnh sửa:
  Trường và đơn vị đã được duyệt
  Lỗi nhập liệu tại từng trường
  [Hủy]                       [Lưu]
```

Mỗi feature cần danh sách trường riêng theo tài liệu nghiệp vụ và DTO đã công bố. Hiển thị nguồn `USER_INPUT`, `HEALTH_CONNECT`, `IMPORTED` hoặc `SYSTEM_GENERATED` khi phù hợp. Bản ghi nhập từ thiết bị không được trình bày như dữ liệu nhập tay có thể sửa.

### 5.5. Health Connect và nhắc lịch

- Health Connect: kiểm tra provider/quyền, xin quyền theo loại dữ liệu, consent upload riêng, tạo/ngắt/kết nối lại nguồn và đồng bộ foreground theo snapshot; hiển thị lỗi/quyền thiếu/record nhập chỉ đọc. Thiết bị không có provider không được trình bày là đã đồng bộ.
- Nhắc lịch: biểu mẫu cấu hình → đã lưu → trạng thái quyền thông báo/lập lịch trên thiết bị. Thông báo rõ khi cấu hình đã lưu nhưng thiết bị chưa thể gửi nhắc.

### 5.6. Phân tích, báo cáo và AI

- **Phân tích:** bộ chọn khoảng thời gian, đơn vị, chú giải biểu đồ và trạng thái không có dữ liệu; biểu đồ có mô tả bằng văn bản.
- **Báo cáo:** chỉ thiết kế luồng yêu cầu/trạng thái/tải xuống theo endpoint và cơ chế truy cập đã được phát hành; không tự giả định thời gian hoàn tất.
- **Trợ lý AI:** tách chế độ hỏi thông tin chung khỏi chế độ dùng ngữ cảnh sức khỏe; xin consent trước; gắn nhãn AI và dùng nội dung an toàn đã được duyệt.

### 5.7. Smart Alerts / UC-11 — CCR-012

- Chỉ dùng sáu chỉ số sinh hiệu nhập tay mà `/smart-alerts/options` công bố; đơn vị và phiên bản policy lấy từ API. Không điền sẵn ngưỡng y tế.
- Quy tắc mới phải lưu ở trạng thái tắt. Người dùng tự nhập ít nhất một cận; khi bật hoặc sửa cận, gửi policy version hiện hành và expected version. Xung đột version yêu cầu tải lại trước khi thao tác tiếp.
- Mỗi alert được trình bày là `INFO`, kèm thời điểm, nguồn và evidence hiện còn được phép xem. `INVALIDATED` tách biệt với trạng thái đã xem/đã ẩn; evidence null hiển thị là nguồn đã bị xóa/che, không dùng bản cache cũ.
- Android lưu mutation offline bằng hàng đợi mã hóa hiện có, theo account và idempotency key. Khi người dùng tải lại lúc online, app thử lại đúng payload/key; conflict được đưa ra để tải lại/reconcile, không ghi đè.
- Quyền POST_NOTIFICATIONS của thiết bị và tùy chọn notification trên rule là hai trạng thái riêng. Lock screen chỉ hiện nội dung chung; app chỉ phát notification khi alert còn VALID/ACTIVE, evidence còn mới và server cung cấp `notificationEligibleAt`. Không hứa push hoặc phát thông báo nền liên tục.
- Nội dung cảnh báo là tham khảo, không xác nhận sức khỏe bình thường/bất thường và không thay lời khuyên y tế.

### 5.8. Backend Phase 11 compatibility review (2026-12-07)

- Reviewed Backend handoff commit `b353f41`. Phase 11 changes dependency versions, backend logging behavior, worker recovery, verification scripts and operational guidance; it adds no API path, DTO, enum, error-code, unit, authentication or database contract change.
- `docs/api/openapi.json` and `docs/api/integration-contract.md` are unchanged by the Phase 11 commit. No Android Retrofit or serialization change is required for this handoff.
- Android verification on the current working tree with Gradle 9.9.1 and `--no-daemon`: `assembleDebug`, `testDebugUnitTest` (117 tests), and `lintDebug` pass. Lint reports 21 warnings; the two unused Smart Alerts string warnings were removed. Remaining findings are recorded in `android/app/build/reports/lint-results-debug.html` and have not been baseline-compared.
- Installed the debug APK on `emulator-5554` and opened Smart Alerts against the live local NestJS/PostgreSQL service through `adb reverse tcp:3001 tcp:3000`. The screen loaded device notification permission, server options, empty rules and alert history without a crash. Screenshot: `artifacts/android-ui-qa/phase11-smart-alerts.png`. This was a read-only smoke check; no alert rule or health data was created.
- Phase 11 device acceptance remains separate: session expiry/account switching, offline retries, private PDF download, AI consent and Smart Alert evidence invalidation after deleting its source need explicit device/backend evidence. This review did not run `connectedDebugAndroidTest`; live AI/provider acceptance also remains unverified as stated by the Backend handoff.

### 5.9. CCR-008–CCR-012 Android integration status (2026-12-07)

- `PhaseApi` mirrors the published OpenAPI operations; Android has no API/schema/backend edits in this integration work.
- Activity & Goals calls workouts, source-scoped history, goals/progress and MOCK recommendations. Workout and goal create flows retain server-assigned provenance and versioned updates.
- Analytics requires a user-selected source and explicit goal IDs for source-bound sections. Reports request content with AI summary disabled, refresh server status, retry failed requests and download only through the authenticated content endpoint.
- AI defaults to GENERAL and temporary turns. Health context requires current consent and preview; saved history is opt-in. A pending turn reuses its idempotency key when polling must be resumed. Live provider success remains blocked by provider credit per backend handoff.
- Health Connect reads only granted record types and uploads in foreground through bounded reconciliation snapshots with account-scoped encrypted queued batches. This first Android path does not implement provider change-token incremental sync; device/provider, crash/retry and account-switch acceptance remain pending.
- Smart Alerts and local notification delivery were already integrated against CCR-012; device permission state remains distinct from server rules.
- Current working-tree `assembleDebug` and `lintDebug` pass; lint findings are in `android/app/build/reports/lint-results-debug.html`. Unit tests, report download, Health Connect provider tests, and cross-feature device E2E must be marked NOT VERIFIED unless separately run for this tree.

## 6. Quy tắc trải nghiệm dùng chung

- Duy trì nhất quán tiêu đề, nút hành động chính, khoảng cách, cách hiển thị lỗi và hành vi quay lại.
- Trạng thái nghiệp vụ nằm trong ViewModel/repository; trạng thái tạm thời thuần giao diện có thể nằm ở presentation.
- Thời điểm UTC hiển thị theo múi giờ thiết bị; ngày lịch giữ đúng ngữ nghĩa ngày, không tự dịch ngày do đổi múi giờ.
- Đơn vị đo hiển thị rõ; enum mới/không nhận biết phải có giá trị dự phòng, không làm ứng dụng crash.
- Phân biệt rõ danh sách rỗng, mất mạng, dữ liệu cache, dịch vụ không khả dụng và thiếu quyền.
- Không đưa token, OTP, mật khẩu hoặc payload y tế nhạy cảm vào log hay thông báo không cần thiết.

## 7. Trình tự làm Phần 1 và 2

1. Nhận và đọc tài liệu phân tích nghiệp vụ đã duyệt; đối chiếu trường dữ liệu, validation, luồng và nội dung thông báo.
2. Cùng hai thành viên xác nhận trạng thái Foundation đang ở Phase L hay đã đạt điều kiện nghiệm thu; ghi nhận một trạng thái thống nhất trong governance bởi Integration Owner.
3. Chọn use case cho đợt triển khai đầu tiên; không mặc định làm toàn bộ UC-01–UC-20.
4. Với từng use case được chọn, xác nhận endpoint/DTO đã sẵn sàng; ghi contract gap để xử lý chung, không tự dựng API.
5. Dựng wireframe/Compose preview cho đăng nhập, Dashboard và một luồng CRUD được ưu tiên; rà soát các trạng thái lỗi, rỗng, offline, quyền và accessibility.
6. Chốt checklist màn hình và tiêu chí nghiệm thu Android trước khi triển khai nghiệp vụ.

## 8. Câu hỏi còn mở

| Câu hỏi | Người cần phối hợp | Tác động |
|---|---|---|
| Tài liệu `HealthTrack_AI_Hoan_thien_phan_tich_v0.2.docx` đang ở đâu và có thể đưa vào kho tài liệu dự án không? | Chủ dự án | Chưa thể xác nhận đầy đủ trường, validation và luồng nghiệp vụ. |
| Trạng thái Foundation chính thức là đang ở Phase L hay đã VERIFIED/COMPLETE như một số tài liệu repo ghi? | Integration Owner + hai thành viên | Tránh nghiệm thu dựa trên trạng thái không thống nhất. |
| Đợt đầu ưu tiên những UC nào? | Chủ dự án + hai thành viên | Quyết định phạm vi wireframe và thứ tự triển khai. |
| API/DTO nghiệp vụ nào đã hoàn tất cho các UC được chọn? | Thành viên 2 cung cấp, Thành viên 1 rà soát | Quyết định khả năng tích hợp Android. |
| Quy tắc session khi mở app, refresh thất bại, đăng xuất hoặc khóa tài khoản là gì? | Hai thành viên; Backend sở hữu chính sách | Chốt điều hướng và thông báo xác thực phía Android. |
| Health Connect hỗ trợ loại dữ liệu và thiết bị nào trong đợt đầu? | Thành viên 1 + Thành viên 2 | Chốt quyền cần xin, nội dung đồng ý và trạng thái đồng bộ. |
| Bộ nhận diện, ngôn ngữ, nội dung tiếng Việt/Anh và yêu cầu accessibility nào bắt buộc? | Chủ dự án + Thành viên 1 | Hoàn thiện màu sắc, copy, semantics và localization. |

## 9. Điều kiện bàn giao sang triển khai Android

- [ ] Có tài liệu nghiệp vụ đã duyệt và yêu cầu màn hình truy vết được về tài liệu đó.
- [ ] Phạm vi use case của đợt đầu được thống nhất.
- [ ] Mỗi luồng đã chọn có API/DTO và owner rõ ràng; contract gap được ghi nhận.
- [ ] Màn hình xác định trạng thái loading, empty, error, offline/unavailable và permission khi phù hợp.
- [ ] Đơn vị, múi giờ, provenance, enum không nhận biết và consent được mô tả.
- [ ] Accessibility, nội dung tiếng Việt/Anh và trạng thái biểu đồ được rà soát.
- [ ] Không có thay đổi Backend hoặc shared contract đơn phương trong hạng mục Android.
