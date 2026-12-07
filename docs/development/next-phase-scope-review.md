# Đối chiếu phạm vi sau Backend Health Connect

Ngày: 05/12/2026 (Asia/Saigon). Trạng thái: **ACTIVITY & GOALS ĐÃ DUYỆT VÀ TRIỂN KHAI BACKEND**.
Phần rà soát dưới đây giữ lý do chọn phạm vi; approval và kết quả thực hiện được
ghi trong gói riêng, không suy ra từ roadmap.

Người dùng đã chốt “triển khai Activity & Goals”. Xem
[gói UC-16–18](activity-goals-proposal.md): CCR-009 / DB-ACT-001 / ADR-010.
Sau đó người dùng xác nhận cả hai owner đã duyệt, gồm migration local. Backend
đã triển khai 18 API; 431 test PASS, local migration hiện hành, zero drift. Xem
[bàn giao Android](backend-activity-goals-handoff.md) cho bằng chứng và gate còn lại.
Không có thay đổi Android Health Connect nào được ghi trước khi chuyển phạm vi.

Cập nhật tiếp theo ngày 05/12: người dùng chọn “triển khai phase 8” sau khi code
Health Connect/Activity được push qua `2cd3eb0`. Xem
[gói Phase 8 / UC-19–20](phase-8-proposal.md): CCR-010 / DB-P8-001 / ADR-011 /
DR-002 đã được người dùng xác nhận cả hai owner duyệt toàn bộ, gồm dependency/PDF
và migration local. Backend đã triển khai, 485 test PASS, chín migration local và
zero drift; xem [bàn giao Phase 8](backend-phase-8-handoff.md). Android/device và
nghiệm thu chung vẫn là gate riêng; không suy ra Phase 9 đã được triển khai.

Sau khi push Phase 8 qua `b921ed0`, người dùng giao chuẩn bị Phase 9 và chọn
hướng tích hợp AI thật. [Gói Phase 9 / UC-15](phase-9-proposal.md) đã được soạn
với CCR-011 / DB-P9-001 / ADR-012 / DR-003; ba mode, consent và history/temporary,
provider/budget và migration local đã được cả hai owner duyệt (D-038). Backend triển khai theo gói; xem
[bàn giao Phase 9](backend-phase-9-handoff.md). Backend đã triển khai, 549 test PASS;
live output bị chặn bởi OpenAI hết credit. Các ghi chú rà soát trước đây là lịch sử.
Production và Android/device/joint acceptance chưa được nghiệm thu.

## Nguồn và chênh lệch tên phase

Đã đọc trực tiếp hai tài liệu, không sửa bản DOCX nguồn:

| Nguồn | SHA-256 |
|---|---|
| BA được duyệt: `C:/Users/nhath/Downloads/HealthTrack_AI_Hoan_thien_phan_tich_v0.2.docx` | `6167C1C9C82B300ED130390AFB275631114F45AFC68DFE4E2F830DEECEC84380` |
| Roadmap đề xuất: `Tai_lieu_trien_khai_Backend_Android_phu_hop_du_an.docx` ở root | `E4AE8864673E1212BF49AE838CF198BCDC8E1F1FDAE284903743482CDDAFB0FB` |

Roadmap ghi Phase 6 = Activity & Goals (UC-16–18), Phase 7 = Health Connect Sync
(UC-14), Phase 8 = Analytics & Reports (UC-19–20), Phase 9 = AI Assistant (UC-15),
Phase 10 = Smart Alerts (UC-11), Phase 11 = Integration & Release Hardening.

Trong phiên làm việc vừa qua, gói CCR-008 / DB-P6-001 / ADR-009 đã được duyệt và
triển khai Backend dưới tên **Phase 6 Health Connect**. Giữ nguyên approval và
định danh các hồ sơ đó; không tự đổi chúng thành một feature khác hoặc suy ra
Activity đã được triển khai. Số phase đang không đồng nhất với roadmap đề xuất.
UC và tên feature là căn cứ để chốt bước tiếp theo.

Roadmap còn mô tả đồng bộ qua WorkManager và trạng thái Foundation RECEIVED/
PROCESSED/DUPLICATE/REJECTED. Hợp đồng đã duyệt CCR-008 giới hạn foreground sync,
receipt/outcome và kho import riêng. Thực hiện theo CCR-008; không phục hồi thiết
kế cũ chỉ để khớp số phase trong roadmap.

## Hiện trạng sau triển khai Backend

| Feature | Backend | Android / nghiệm thu |
|---|---|---|
| Health Connect / UC-14 | Chín API và kho import đã triển khai, migration local đã áp dụng; xem [bàn giao](backend-phase-6-handoff.md) | Có availability UI/gateway; chưa có reader/queue/consent/sync UI theo CCR-008 trong mã nguồn hiện tại; device acceptance chưa đạt |
| Activity & Goals / UC-16–18 | Đủ 18 API workout/goal/progress/history/MOCK, migration local đã áp dụng; [bàn giao](backend-activity-goals-handoff.md) | `ActivityFeature.kt` còn dùng màn hình Foundation; tích hợp/phone E2E chưa nghiệm thu |
| Analytics & Reports / UC-19–20 | Người dùng đã chọn Phase 8; gói CCR-010/DB-P8-001/ADR-011/DR-002 đã soạn, PENDING review; runtime modules vẫn rỗng | Chưa có bằng chứng runtime cho feature hoàn chỉnh |

Health Connect không tự chiếu sang WorkoutSession, không tạo BMI hoặc cộng dữ
liệu chồng nguồn vào dashboard. Không được xem kho import đã có là bằng chứng
Activity hoặc Analytics đã hoàn tất.

## Khoảng trống ghi nhận trước triển khai Activity & Goals

Phần này mô tả baseline trước CCR-009, không phải trạng thái implementation hiện
tại. Các khoảng trống Backend được xử lý trong gói đã duyệt; Android vẫn cần
triển khai và nghiệm thu theo ACT-01–12.

BA UC-16 yêu cầu mục tiêu ngày/tuần, tiến độ theo dữ liệu thật, không có dữ liệu
phải hiển thị “Chưa có dữ liệu”, chỉnh sửa/tạm dừng/kết thúc nhưng giữ lịch sử.
BA nêu cả số buổi tập/tuần. Schema hiện chỉ có ActivityGoalType STEPS,
ACTIVE_MINUTES, CALORIES_BURNED, DISTANCE; chưa có loại đếm buổi. `active: Boolean`
không phân biệt rõ tạm dừng và kết thúc. Chưa có timezone, phiên bản thay đổi mục
tiêu hoặc retry metadata. Không tự thêm enum hoặc diễn giải active thành trạng
thái mới trước khi được duyệt.

BA UC-17 cho thêm/sửa/xóa phiên USER_INPUT, thời lượng dương, phiên hoàn thành
không ở tương lai, Health Connect chỉ đọc. WorkoutSession có provenance/identity
nhưng thiếu ghi chú, version/idempotency/soft-delete. Cần chốt đơn vị, precision,
thời gian, quyền sửa, dữ liệu legacy và cách bảo toàn thời gian gốc trước migration.

BA UC-16 BR3/4 và UC-17 BR5 yêu cầu tính tiến độ đúng nguồn và không đếm trùng.
Cần chính sách chọn nguồn cho dữ liệu bước/phiên chồng lấn, phân ngày/tuần theo
IANA timezone và thời điểm sửa mục tiêu. Không thể chỉ cộng toàn bộ bản ghi hoặc
nhân đôi dữ liệu import vào WorkoutSession. Đọc Health Sync phải qua exported
application interface, không query bảng của module khác.

BA UC-18 yêu cầu gợi ý có lý do, tùy chọn/lưu/bỏ qua, không biến gợi ý thành bản
ghi đã tập. Hiện mới có model ExerciseRecommendation, chưa có tập ứng viên/rules
được duyệt. Roadmap cho rule/mock ở giai đoạn này; mock phải gắn nhãn, không gọi
AI ngoài hoặc suy luận bài tập điều trị. Cần chốt catalog/rules và hành vi không
có ứng viên phù hợp, không tự tạo nội dung giả như dữ liệu thật.

Những điểm trên là căn cứ soạn CCR-009/DB-ACT-001/ADR-010. Quyết định cụ thể theo
gói đã duyệt và contract, không theo suy diễn từ mô tả khoảng trống ban đầu.

## Gate trước khi triển khai feature mới

1. Người dùng chốt feature/UC và cách gọi phase; giữ nguyên hồ sơ Health Connect
   đã duyệt và bằng chứng làm việc trước đó.
2. Soạn CCR theo [collaboration rules](../governance/collaboration-rules.md), kèm
   schema-gap, kiến trúc/privacy, đơn vị/thời gian, DTO/lỗi, mock và ma trận nghiệm thu.
3. Backend và Android duyệt gói cụ thể. Approval CCR-008/DB-P6-001/ADR-009 không
   tự áp dụng cho Activity, Analytics, PDF hoặc dependency mới.
4. Chỉ tạo/apply migration khi phạm vi đó được duyệt riêng. Không reset/purge,
   đổi enum cũ, sửa Android của cộng sự hoặc ghi đè working tree Health Connect.
5. Chạy kiểm tra đúng thay đổi, cập nhật OpenAPI/fixtures/changelog và bàn giao
   Android; giữ device acceptance riêng. Dependency audit `cross-spawn` vẫn là
   blocker đã ghi trong bàn giao, chưa được khắc phục trong bước rà soát này.

Bước rà soát ban đầu chỉ đọc BA/roadmap, đối chiếu checksum/schema/module; không
tự cấp quyền thay API/database. Triển khai tiếp theo đã có approval riêng và
bằng chứng Backend trong bàn giao. Android/device và hosted CI cho working tree
này còn **NOT VERIFIED**; không có thay đổi dependency hoặc code Android.
