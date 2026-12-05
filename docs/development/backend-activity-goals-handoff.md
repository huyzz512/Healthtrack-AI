# Bàn giao Backend Activity & Goals — UC-16–18

Ngày: 05/12/2026 (Asia/Saigon). **BACKEND ĐÃ TRIỂN KHAI VÀ KIỂM THỬ;
ANDROID / NGHIỆM THU CHUNG CHƯA HOÀN TẤT**.

Người dùng xác nhận “Cả hai đã duyệt, gồm migration local” cho
[CCR-009](../governance/contract-changes/CCR-009-activity-goals.md),
[DB-ACT-001](../database/proposals/DB-ACT-001-activity-goals.md) và
[ADR-010](../architecture/decisions/ADR-010-activity-goal-progress.md).
Phạm vi gồm 18 API, tiến độ theo một nguồn, gợi ý MOCK và migration local sau test.
Baseline trước triển khai là `32aaf57d08e7e9701039f9cef581401a4b758598`. Health Connect
và Activity được chia thành các commit `feat(health-sync)` và `feat(activity)` trên
nhánh `feature/backend-phase-2-health-records`. Commit Health Connect:
[`78dc352`](https://github.com/huyzz512/Healthtrack-AI/commit/78dc352).
Android không bị sửa trong task này.

## Backend bàn giao

Prefix `/api/v1`; xem [integration contract](../api/integration-contract.md),
[OpenAPI](../api/openapi.json), [CCR-009](../governance/contract-changes/CCR-009-activity-goals.md)
và [fixture Android](../../backend/test/fixtures/activity-contract.json).

| Nhóm | Thao tác | Hành vi |
|---|---|---|
| `/workouts`, `/workouts/{id}` | POST, list/detail GET, PATCH, DELETE — 5 | Phiên tự nhập hoàn thành, ghi chú/chỉ số tùy chọn, retry, version, soft delete |
| `/activity/history`, `/activity/summary`, `/activity/sources` | GET — 3 | Lịch sử liên module chỉ đọc, tổng theo nguồn, lựa chọn nguồn thuộc tài khoản |
| `/activity-goals`, `/activity-goals/{id}`, `/progress`, `/revisions` | POST, list/detail GET, PATCH, progress/revisions GET — 6 | Mục tiêu ngày/tuần, revision, pause/end, tiến độ theo nguồn |
| `/exercise-recommendations`, `/exercise-recommendations/{id}` | POST, list/detail GET, PATCH — 4 | Mẫu MOCK, lưu quan tâm/bỏ qua; không ghi buổi tập |

Năm loại mục tiêu: STEPS/STEPS, ACTIVE_MINUTES/MINUTES,
WORKOUT_SESSIONS/SESSIONS, DISTANCE/METERS, CALORIES_BURNED/KCAL. Bước/số buổi
là số nguyên; distance/kcal/target khác tối đa hai chữ số thập phân. Kcal vận động
do người dùng báo cáo được tách khỏi kcal ăn uống.

Goal lưu IANA timezone và nguồn bất biến: USER_INPUT hoặc đúng một connection/app
HC thuộc tài khoản. Không cộng manual + HC hoặc các app. HC hiện hỗ trợ bước/
phút phiên/số buổi; chưa có distance/kcal trong payload import. ACTIVE_MINUTES
là phút elapsed của phiên, có thể gồm nghỉ, không phải intensity minutes của SDK.
Tiến độ này không hứa khớp tổng ưu tiên nguồn của Health Connect.

Thời lượng lấy hợp interval với độ chính xác nguồn; scalar chỉ cộng interval nằm
trọn kỳ, không chia theo tỷ lệ. Thiếu dữ liệu, coverage chưa đủ hoặc chồng lấn
không an toàn trả trạng thái cùng giá trị null. NO_DATA khác zero được quan sát.
Tuần bắt đầu thứ Hai; ranh ngày theo timezone/DST. Revision target áp dụng kỳ hiện
tại/sắp tới, giữ target kỳ đã qua. Pause không xóa dữ liệu; ENDED là terminal.
Đổi nguồn/type/timezone/period/startDate cần tạo mục tiêu mới.

Gợi ý dùng ba mẫu WALKING/CYCLING/YOGA, thời lượng/cường độ do người dùng chọn.
Luôn có mode=MOCK/isMock=true và nhãn rõ; không gọi AI, đọc hồ sơ y tế hoặc kê
liều tập/calo. needsProfessionalGuidance=true hoặc không có ứng viên trả
ACTIVITY_NO_RECOMMENDATION. ACCEPTED chỉ lưu quan tâm, không tạo workout/đổi goal.
Gợi ý cá nhân hóa thực cần gói duyệt riêng.

Tất cả thao tác yêu cầu phiên sống và ownership; phản hồi private dùng no-store.
POST có UUID Idempotency-Key; PATCH/DELETE có expectedVersion. Giữ khóa cho retry
cùng thao tác; đổi body cùng khóa là conflict. HC chỉ đọc qua interface của Health
Sync, không sao chép thành WorkoutSession. Legacy không bị gán timezone/nguồn;
goal thiếu cấu hình là LEGACY_INCOMPLETE/LEGACY_UNSUPPORTED. Boolean Foundation
`active` được giữ nguyên trong database; GoalDto có status nullable, không thêm
`active` ngoài danh sách DTO đã duyệt.

## Bằng chứng kiểm thử

| Kiểm tra ngày 05/12/2026 | Kết quả |
|---|---|
| ESLint, TypeScript typecheck, build | PASS |
| Toàn bộ Jest, 18 suite | 268 PASS, 0 fail/skip |
| PostgreSQL Activity | 20 PASS |
| PostgreSQL Health Connect | 29 PASS |
| Auth, Phases 2–5 và object storage thật | 114 PASS |
| Tổng tự động | **431 PASS, 0 fail/skip** |
| Prisma format/generate/validate; migration rehearsal và rollback lỗi FK | PASS |
| Local migrate status | 8 migration đã áp dụng |
| Prisma datasource → schema diff | Không có khác biệt |
| Dữ liệu local trước/sau | Count + fingerprint cả 34 bảng cũ giữ nguyên; thêm activity_goal_revisions |
| OpenAPI generate/check và health/Swagger qua AppModule thật | PASS |
| So contract Git HEAD | 34 path + 102 schema cũ không đổi nội dung; hiện 53 path + 180 schema |
| Server local sau restart | Health 200, database connected; Swagger có 18 Activity + 9 Health Sync operation |
| Workouts/goals/suggestions/sources ẩn danh | 401 và Cache-Control: no-store |
| Production dependency audit | **FAIL — 1 critical cross-spawn@7.0.6**, blocker baseline |
| Android build/unit/lint, phone E2E, hosted CI cho working tree này | **NOT VERIFIED** |

Các suite PostgreSQL chạy cùng phiên Node tuần tự qua `--test-concurrency=1`;
không bỏ suite khi thiếu PostgreSQL/storage. Test mới kiểm tra ownership/revocation,
retry/CAS/rollback, legacy/FK, năm loại goal, DST/year bounds, ns/microseconds,
source deletion/disconnect, null/zero/overlap, mock, nhiều trang và vượt 100000
candidate phải trả 422 thay vì total bị cắt.

Lệnh tái kiểm tra từ `backend/` với database/storage local đang chạy:

```text
npm run lint
npm run typecheck
npm test
npm run build
npm run prisma:validate
npm run openapi:check
npm run integration:verify
npm run test:activity:integration
node --test --test-concurrency=1 test/auth.postgres.integration.mjs test/phase2.postgres.integration.mjs test/phase2.storage.integration.mjs test/phase3.postgres.integration.mjs test/phase4.postgres.integration.mjs test/phase5.postgres.integration.mjs test/phase6.postgres.integration.mjs test/activity.postgres.integration.mjs
node node_modules/prisma/build/index.js migrate status
node node_modules/prisma/build/index.js migrate diff --from-config-datasource --to-schema prisma/schema.prisma --exit-code
npm audit --omit=dev --audit-level=high
```

Migration `20261205030000_activity_goals` chỉ thêm metadata, WORKOUT_SESSIONS,
revision, indexes/checks và same-owner FK; không sửa cột cũ hoặc xóa dữ liệu.
Đã áp dụng trên localhost:5432, database healthtrack, schema public sau synthetic
tests. Ba bảng Activity cũ rỗng ở preflight; synthetic test riêng kiểm tra legacy
có giá trị/enum/unit/null/thời gian không chuẩn và FK khác owner. Không suy rộng
local rỗng sang production. Không có migration production.

Artifacts local trong `tmp/` (ignored): activity-all-jest.log, activity-npm-test.log,
activity-all-pg.log,
activity-local-before.json, activity-local-after.json, activity-audit.json,
activity-server.log. Schema tổng hợp cuối giữ lại:
`activity_test_daeeaecac32c420e93132d5f0675b9be` và schema `_bad` cho rollback FK.
Không reset/drop schema test hoặc dữ liệu người dùng.

## Điều kiện bàn giao Android và nghiệm thu E2E

Backend phục vụ ở `http://127.0.0.1:3001`; Swagger `/api/docs`, JSON
`/api/docs-json`. Cộng sự dùng cùng snapshot contract/OpenAPI/fixtures và code
Backend từ commit `feat(activity)` hoặc mới hơn trên nhánh bàn giao; baseline
32aaf57 chưa chứa các thay đổi này.
Với điện thoại USB, cấu hình URL debug và adb reverse phải trỏ tới Backend này.

| Gate | Android cần triển khai/kiểm chứng; Backend đã có automated evidence |
|---|---|
| ACT-01 | Năm loại goal/đơn vị, ngày/tuần/timezone, source picker; legacy thiếu cấu hình hiển thị đúng |
| ACT-02 | Overlap 409 cần xác nhận trước allowOverlap; revision/target kỳ trước; pause/end và version conflict |
| ACT-03 | Nhập/sửa/xóa workout; thời điểm offline giữ nguyên; nullable steps/distance/kcal khác zero |
| ACT-04 | HC source thuộc tài khoản, read-only detail; cập nhật/xóa nguồn phản ánh; không cộng manual/app/connection |
| ACT-05 | Elapsed union, scalar/session overlap và crossing boundary không hiện phần trăm giả |
| ACT-06 | NO_DATA/PARTIAL/CONFLICTED/SOURCE_UNAVAILABLE; nguồn ngắt/chưa sync không hiện 0% |
| ACT-07 | Timezone, tuần thứ Hai, DST, ngày không tồn tại, độ chính xác thời gian/số hiển thị đúng |
| ACT-08 | ID khác chủ, hết phiên/đổi tài khoản; không sửa/xóa import; private errors/log không chứa dữ liệu |
| ACT-09 | Mất mạng/lost ACK gửi lại cùng khóa, không ghi trùng; body đổi/version cũ có xử lý conflict |
| ACT-10 | MOCK luôn có nhãn; lưu/bỏ qua/không có mẫu; ACCEPTED không tăng số buổi/tiến độ |
| ACT-11 | Giữ legacy source/unit/null; DTO/unknown-safe enum và same-owner child binding đúng contract |
| ACT-12 | List nhiều trang/giới hạn query; build/unit/lint; full fresh-session phone E2E trên cùng snapshot |

Luồng tối thiểu: tài khoản mới → đăng nhập → ghi buổi tập → tạo goal đúng nguồn
→ xem tiến độ → sửa buổi tập/target và xem revisions → retry khi mất mạng → xóa
buổi tập → lưu/bỏ qua MOCK → đăng xuất/đổi tài khoản. Chạy riêng nhánh HC sau khi
Android reader/consent/sync CCR-008 có bằng chứng; không cần đồng hồ để nghiệm thu
USER_INPUT. Ghi requestId/status và kết quả đã làm sạch, không ghi token, note
hoặc payload sức khỏe.

CI đã thêm suite Activity sau Health Connect và giữ audit gate. Audit critical
hiện chặn đóng CI; dependency remediation cần review riêng. Không tự đổi
dependency/lockfile trong task này. Production readiness, Android/phone và nghiệm
thu chung toàn UC-16–18 chưa được chứng minh.
