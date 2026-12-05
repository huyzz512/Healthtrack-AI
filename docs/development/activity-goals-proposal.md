# Activity & Goals — kế hoạch triển khai UC-16–18

Ngày: 05/12/2026 (Asia/Saigon). Baseline code: `32aaf57` cùng working tree Health
Connect đã triển khai. Trạng thái: **APPROVED — BACKEND ĐÃ TRIỂN KHAI; CHỜ ANDROID/NGHIỆM THU CHUNG**.
Người dùng xác nhận “Cả hai đã duyệt, gồm migration local” cho CCR-009 /
DB-ACT-001 / ADR-010, gồm 18 API, source policy, MOCK và migration local sau test.

Backend là workstream hiện tại; Android do cộng sự thực hiện theo contract được
duyệt. Không có thay đổi Android Health Connect nào được ghi trong lượt bị dừng.
Không đổi tên hồ sơ CCR-008/DB-P6-001 đã duyệt. Roadmap gốc gọi Activity là Phase 6,
Health Connect là Phase 7; ở đây dùng tên feature/UC để tránh lặp lệch số phase.

## 1. Nguồn và bằng chứng hiện trạng

Đã đọc trực tiếp UC-16, UC-17, UC-18 trong BA được duyệt:
`C:/Users/nhath/Downloads/HealthTrack_AI_Hoan_thien_phan_tich_v0.2.docx`.
SHA-256 `6167C1C9C82B300ED130390AFB275631114F45AFC68DFE4E2F830DEECEC84380`.
Đã đối chiếu roadmap DOCX tại root, SHA-256
`E4AE8864673E1212BF49AE838CF198BCDC8E1F1FDAE284903743482CDDAFB0FB`.
Roadmap là đề xuất điều phối, không tự phê duyệt mọi API/schema.

Trước triển khai, ActivityModule rỗng, UI Activity còn placeholder. Prisma có ba model
Foundation nhưng thiếu version/retry/soft delete, note, timezone/source policy,
trạng thái mục tiêu và lịch sử sửa. Preflight local chỉ đọc: cả ba bảng Activity
đang có 0 dòng; không có dữ liệu được in hoặc thay đổi. Dữ liệu Health Connect ở
kho riêng; không được coi đó là bằng chứng Activity đã triển khai.

| BA | Phạm vi đề xuất | Nghiệm thu |
|---|---|---|
| UC-16 normal/16.1/16.2, BR1/2/6 | Tạo, sửa target, tạm dừng/kết thúc và revision mục tiêu ngày/tuần | ACT-01/02/07 |
| UC-16 16.3 | Phát hiện mục tiêu trùng phạm vi, chỉ cho giữ cả hai sau xác nhận rõ | ACT-02 |
| UC-16 E3, BR3/4 | Chọn một nguồn, tiến độ thực, null khi thiếu/không chắc chắn | ACT-04/05/06 |
| UC-17 normal/17.1/17.2, BR1/2/4/6 | Lịch sử, thêm/sửa/xóa soft-delete phiên tự nhập; kcal rõ nguồn | ACT-03/08/09 |
| UC-17 17.3, BR3/5 | Xem EXERCISE đã import qua interface, nguồn chỉ đọc, không chiếu trùng | ACT-04/05/08 |
| UC-18 normal/18.1/18.2, BR1/2/4/5 | Mock/rule boundary có nhãn, lý do, lưu/bỏ qua; không tạo phiên đã tập | ACT-10 |
| UC-18 E1/E2/E4 | Không đủ điều kiện/cần thận trọng/không có ứng viên: hiển thị không có gợi ý | ACT-10 |
| Tất cả ownership/error/offline | Phiên sống, dữ liệu riêng tư, retry/CAS và rollback | ACT-08/09/11/12 |

BA không chốt API, giới hạn kỹ thuật, timezone/week anchoring, chính sách chọn
nguồn hay catalog. Các quyết định dưới đây được duyệt qua gói kỹ thuật, không
ghi thành yêu cầu BA gốc.

## 2. Gói đề xuất để duyệt

- [CCR-009](../governance/contract-changes/CCR-009-activity-goals.md): 18 thao tác,
  DTO, validation, đơn vị/thời gian, source policy, errors, retry, legacy và mock.
- [DB-ACT-001](../database/proposals/DB-ACT-001-activity-goals.md): metadata ba bảng,
  enum WORKOUT_SESSIONS, bảng revision mới, FK cùng chủ sở hữu và read index.
- [ADR-010](../architecture/decisions/ADR-010-activity-goal-progress.md): lịch sử
  liên module qua interface, không sao chép import, tiến độ một nguồn và mock.

Chức năng người dùng sẽ có sau triển khai Backend + Android:

1. Ghi buổi tập hoàn thành: loại, thời điểm, thời lượng, ghi chú; bước/quãng đường/
   kcal tùy chọn. Chỉ sửa/xóa bản tự nhập, kcal không trộn với calo ăn uống.
2. Tạo mục tiêu bước, phút phiên tập, số buổi, quãng đường hoặc kcal theo ngày/tuần;
   timezone và nguồn rõ ràng; xem lịch sử, sửa target, tạm dừng/kết thúc.
3. Xem tiến độ đúng khoảng thời gian, giữ dữ liệu thiếu, báo nguồn thiếu/xung đột
   thay vì trả phần trăm giả. Không cộng manual + Health Connect.
4. Xem phiên tập nhập từ Health Connect ở lịch sử chung qua link về bản gốc.
5. Thử luồng gợi ý mẫu, chấp nhận/bỏ qua; mọi mẫu gắn nhãn MOCK, không phải gợi ý
   cá nhân hoặc chỉ định y khoa. Gợi ý thực cần catalog/rules được duyệt riêng.

## 3. Giới hạn cần được xem kỹ khi duyệt

Không dùng raw StepsRecord như tổng Health Connect ưu tiên nguồn. Android hướng
dẫn dùng aggregate() cho cumulative totals; kết quả ưu tiên app do Health Connect
quản lý. Gói này chỉ tính quan sát của **một nguồn đã chọn**, phát hiện overlap và
trả null khi không tính an toàn; không hứa khớp tổng toàn Health Connect.
[Tài liệu chính thức](https://developer.android.com/health-and-fitness/health-connect/aggregate-data).

ACTIVE_MINUTES là phút elapsed của phiên đã ghi, có thể gồm nghỉ, không phải chỉ
số intensity phút vận động của SDK. Health Connect hiện chưa import distance/kcal,
nên hai mục tiêu đó chỉ có nguồn manual. Interval step/distance/kcal cắt qua ranh
ngày không tự phân bổ theo tỷ lệ. Tuần bắt đầu thứ Hai theo timezone đã lưu.
Không có quan sát là “Chưa có dữ liệu”, không phải 0%.

Goal sửa target áp dụng kỳ hiện tại/sắp tới, giữ revision kỳ đã qua. Đổi nguồn,
loại, timezone, chu kỳ hoặc ngày bắt đầu cần tạo mục tiêu mới. Kết thúc là terminal;
tạm dừng không xóa hoặc đóng băng dữ liệu vận động đã quan sát. Chưa có stopwatch,
GPS, tự đếm bước điện thoại, AI, cảnh báo y khoa hay tổng dashboard hợp nhất.

Mock UC-18 lấy loại/thời lượng/cường độ người dùng chọn; không tự kê thời lượng,
calo hay lợi ích sức khỏe. Đây là nghiệm thu mock workflow, không phải nghiệm thu
hệ gợi ý vận động cá nhân hóa. Không thay dependency/provider ở task này.

## 4. Thực hiện sau approval

| Mốc | Backend Owner | Android Owner | Gate |
|---|---|---|---|
| A — contract/schema | Duyệt CCR-009/DB-ACT-001/ADR-010 và test matrix | Duyệt DTO/UI/unknown enum/null/source/offline | Hai approval + migration local cụ thể |
| B — workout | Controller/service/repository, retry/CAS/soft delete, legacy preservation | Form, history, readonly detail, local retry | ACT-03/08/09 |
| C — goal/progress | Goal revisions, timezone windows, source reader, exact calculations | Goal/source picker, overlap warning, partial/empty progress | ACT-01/02/04–07 |
| D — mock suggestion | Catalog demo có nhãn, owner/CAS, không tạo workout | Mẫu có nhãn, save/dismiss, no-candidate state | ACT-10 |
| E — integration | Migration rehearsal/local apply, full regression/OpenAPI/CI | Build/unit/lint, phone E2E cùng commit | ACT-11/12, không gọi toàn feature xong chỉ từ Backend |

Sau khi synthetic migration PASS mới apply local theo approval riêng, so fingerprint
dữ liệu cũ và Prisma drift. Giữ schema test; không reset/purge. Không sửa code
Android của cộng sự chỉ để build xanh. Cập nhật integration contract/changelog/
OpenAPI/fixtures cùng implementation sau approval, không phát hành nháp trước.

## 5. Ma trận kiểm thử bắt buộc

| ID | Ca nghiệm thu |
|---|---|
| ACT-01 | Đủ năm loại mục tiêu/đơn vị, target dương, ngày thật, timezone/period đúng; legacy không bị tự gán nguồn |
| ACT-02 | Revision giữ kỳ đã qua; no-op/CAS/race; pause/end terminal; overlap cần xác nhận; lịch sử còn nguyên |
| ACT-03 | Tạo/sửa/xóa phiên manual, time offline, null khác zero, kcal nguồn rõ, không suy diễn calo/quãng đường |
| ACT-04 | HC nguồn chỉ đọc, hai app/hai connection không cộng chung, tombstone/cập nhật nguồn phản ánh đúng |
| ACT-05 | Duration union không đếm hai lần; session/scalar overlap bị báo xung đột; crossing boundary không chia giả |
| ACT-06 | No data/partial sync/disconnect/thiếu field/nguồn lỗi khác nhau; không biến null thành 0 hoặc lỗi DB thành empty |
| ACT-07 | DST ngày 23/25 giờ, fold/gap/midnight/whole-day skip, tuần thứ Hai, year0001/9999 và sub-ms/ns nguồn |
| ACT-08 | ID trái chủ, child FK khác owner, session bị thu hồi sau guard, sửa/xóa HC bị từ chối, log không payload/source |
| ACT-09 | Retry đồng thời/lost ACK/body đổi/khóa theo collection, version conflict, rollback toàn bộ phiên/goal/revision |
| ACT-10 | Mock label đầy đủ, lý do/trạng thái lịch sử hợp lý; no candidate/caution có empty handling; ACCEPTED không tạo workout/đổi goal |
| ACT-11 | Migration giữ mọi cột cũ với enum/unit/null/note/time/source legacy; check/FK/unique mới và preflight owner mismatch |
| ACT-12 | Scan nhiều hơn một trang, vượt 100000 không trả total cắt cụt; OpenAPI/fixtures, Phases1–6 regression; Android/phone và hosted CI |

## 6. Kết quả và nghiệm thu còn lại

Backend đã triển khai đủ 18 API và cập nhật integration contract/OpenAPI/fixtures/CI
sau approval. Lint/typecheck/build, 268 Jest + 163 PostgreSQL/storage = **431 PASS**,
không bỏ test; OpenAPI/real health và Prisma validate/drift PASS. Migration
`20261205030000_activity_goals` đã áp dụng local sau synthetic tests; tám migration
hiện hành, 34 bảng cũ giữ nguyên count/fingerprint. Xem
[bàn giao Backend và checklist Android](backend-activity-goals-handoff.md).
Android implementation/build/unit/lint, phone E2E và hosted CI trên working tree
này còn **NOT VERIFIED**. Không thay dependency hoặc code Android.

Dependency audit baseline vẫn lỗi critical cross-spawn, theo
[bàn giao Health Connect](backend-phase-6-handoff.md). Không bỏ gate hoặc coi test
của module trước là evidence cho Activity. Khắc phục dependency phải review riêng.

- [x] Người dùng chọn task Activity & Goals / UC-16–18.
- [x] Backend + Android duyệt CCR-009.
- [x] Duyệt DB-ACT-001, ADR-010, source/progress/mock/legacy/security/privacy.
- [x] Duyệt tạo và áp dụng migration local sau test; không bao gồm production.
- [x] Triển khai Backend, chạy kiểm tra và bàn giao checklist nghiệm thu Android.
- [ ] Android tích hợp và nghiệm thu E2E chung trên cùng snapshot.
