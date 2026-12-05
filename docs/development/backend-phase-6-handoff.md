# Bàn giao Backend Phase 6 — Health Connect / UC-14

Ngày: 05/12/2026 (Asia/Saigon). Baseline trước triển khai: `32aaf57`; kết quả dưới
đây ghi nhận lần kiểm thử Backend Health Connect trước khi thêm Activity & Goals.

Backend đã triển khai chín thao tác theo
[CCR-008](../governance/contract-changes/CCR-008-health-connect-sync.md),
[DB-P6-001](../database/proposals/DB-P6-001-health-connect-sync.md) và
[ADR-009](../architecture/decisions/ADR-009-health-connect-import-store.md).
Người dùng xác nhận cả hai chủ sở hữu đã duyệt, gồm tạo và áp dụng migration local.
Android do cộng sự triển khai; nghiệm thu toàn Phase 6 vẫn **NOT VERIFIED**.

Backend local đã khởi động lại bằng bản mới tại `http://127.0.0.1:3001`.
Swagger: `http://localhost:3001/api/docs`. Kiểm tra read-only sau restart: health
200/database connected, Swagger đủ chín thao tác, anonymous connections trả 401
và no-store. Không tạo tài khoản hoặc dữ liệu sức khỏe thật để kiểm tra bước này.

## Backend đã cung cấp

Mọi đường dẫn có tiền tố `/api/v1/health-sync`, Bearer session hiện hành và
`Cache-Control: no-store`. Ownership lấy từ session; ID của tài khoản khác trả 404.

| Method | Path | Kết quả |
|---|---|---|
| POST | /connections | 201; connection, scope và consent upload |
| GET | /connections | 200; lịch sử connection có phân trang |
| PATCH | /connections/{id} | 200; CAS scope/status, tăng version khi thay đổi |
| GET | /connections/{id}/status | 200; sequence, snapshot, receipt counts và coverage từng loại |
| POST | /connections/{id}/batches | 200; receipt bền, kể cả kết quả một phần |
| POST | /connections/{id}/reconciliations | 201; bắt đầu snapshot có giới hạn |
| POST | /connections/{id}/reconciliations/{snapshotId}/complete | 200; COMPLETE hoặc ABORT |
| GET | /records | 200; tóm tắt theo connection/type và phân trang |
| GET | /records/{id} | 200; chi tiết payload, đầy đủ mẫu/giai đoạn |

Bốn loại POST cần `Idempotency-Key` UUID. Giữ nguyên key/body khi gửi lại cùng
thao tác. Dùng `nextSequence` và connection `version` hiện tại. Mỗi loại có stream
riêng; chỉ một connection ACTIVE/tài khoản. Installation ID là UUID ngẫu nhiên
của app, không phải Android ID hay serial máy.

Sáu loại: STEPS, HEART_RATE, SLEEP, EXERCISE, WEIGHT, HEIGHT. Giữ kg/cm, mã SDK
integer, dữ liệu mẫu đầy đủ và instant UTC đến nanosecond. Các trường nguồn mới
nhận 0–9 chữ số phần lẻ, trả chuẩn 9 chữ số; thời gian audit server vẫn millisecond.
Không thay hợp đồng thời gian của API cũ. Giá trị scalar giữ độ chính xác mà JSON
number biểu diễn được; không ép về hai chữ số thập phân của bảng nhập tay.

Nhận diện bản ghi theo connection/type/sourceRecordId. Cập nhật nguồn giữ resource
ID; sửa cùng source revision nhưng khác payload bị từ chối. DELETE giữ tombstone,
kể cả nguồn chưa từng nhập. Replay receipt cũ không làm sống lại bản ghi đã xóa.
Nguồn bị xóa chỉ được khôi phục qua reconciliation với revision đủ mới.

Import nằm trong kho riêng; không tạo BodyMetric/VitalSign/WorkoutSession, BMI
hoặc tổng dashboard. Dữ liệu nguồn chồng lấn được giữ riêng để tránh cộng sai.
Disconnect giữ lịch sử riêng tư, chặn upload và không có nghĩa đã thu hồi quyền OS.
Backend không chứng thực được quyền OS hay nguồn thiết bị do client khai báo.

## Trình tự Android cần triển khai

1. Kiểm tra availability SDK/provider; giải thích quyền đọc và consent gửi lên
   server riêng biệt. Chỉ xin/đọc loại người dùng chọn; xử lý từ chối/một phần.
2. Lưu connection/account/installation binding. Queue, payload, Changes token và
   checkpoint dùng Keystore/AES-GCM với binding account/connection/type; quota
   pending 25 MiB, không ghi JSON sức khỏe rõ vào Room/log/backup.
3. Với mỗi loại, lấy Changes token trước khi đọc baseline; mở reconciliation trong
   cửa sổ OS đọc được, tối đa 30 ngày elapsed. Đọc mọi trang, lọc nhất quán theo
   instant `time` hoặc interval `startTime` trong `[from,to)`.
4. Gửi snapshot batches tuần tự, tối đa 100 changes/request. Chỉ cập nhật checkpoint
   sau ACK và lưu receipt/checkpoint local bền. Mất ACK gửi lại cùng key/body.
5. COMPLETE sau khi mọi trang/batch thành công, distinct count đúng và không lỗi
   đọc/permission/rejection. Một HTTP 200 receipt không có nghĩa mọi item thành công
   hoặc đã đọc xong SDK. Nếu thiếu/lỗi, ABORT; không gửi empty COMPLETE thay lỗi.
6. Sau finalize, drain Changes từ token đã chụp; xử lý UPSERT/DELETE theo từng loại.
   Token hết hạn hoặc cấp lại loại đã bỏ cần baseline mới. Giữ dữ liệu ngoài cửa sổ
   với trạng thái chưa xác minh độ mới; không hứa phát hiện hết xóa lịch sử.
7. Chỉ sync foreground do người dùng kích hoạt. Dừng đọc/gửi tiếp khi background,
   logout, đổi account, disconnect hoặc thu hồi quyền; request đã commit vẫn có hiệu
   lực. Không gửi queue A bằng token B. Khi đổi máy, giữ lịch sử connection cũ riêng.
8. UI hiển thị nguồn, dữ liệu chỉ đọc và trạng thái never/partial/pending/completed;
   `lastAcknowledgedBatchAt` chỉ là ACK batch. Hiển thị rõ rejected/SKIP và retry.

HTTP 409 yêu cầu tải status và xử lý version/sequence hoặc key conflict; không đổi
body của retry cũ. 403 consent dừng upload. 429 tôn trọng Retry-After, sequence không
đổi. Request tối đa 1 MiB, record 512 KiB; nguồn quá lớn dùng SKIP có lý do, không cắt
mẫu hay lấy trung bình. Snapshot tối đa 100.000 distinct records; chạm quota phải
dừng và báo partial. Không đánh dấu COMPLETE sau REJECTED/STALE trong snapshot.

## SDK 1.1.0 đã đối chiếu

Đọc chữ ký bytecode từ AAR `androidx.health.connect:connect-client:1.1.0` đã khóa
trong Gradle cache bằng `javap`; không thay dependency hoặc mã Android:

| Dữ liệu SDK | Mapping contract |
|---|---|
| Metadata.id / dataOrigin / lastModifiedTime | sourceRecordId / sourceApp / sourceModifiedAt |
| Metadata.device?.type | sourceDeviceType hoặc null; bỏ manufacturer/model |
| WeightRecord.weight.kilograms | payload.weightKg |
| HeightRecord.height.meters | nhân 100 thành payload.heightCm, không làm tròn 2 chữ số |
| StepsRecord.count (Long) | JSON safe integer count; ngoài giới hạn phải SKIP |
| HeartRateRecord.samples | mọi time/bpm theo thứ tự, không cắt mẫu |
| SleepSessionRecord.stages | mọi start/end/stageCode; giữ unknown code hợp lệ |
| ExerciseSessionRecord.exerciseType | exerciseTypeCode; không gửi route/GPS/title/note |
| ReadRecordsResponse.pageToken | paging; kiểm tra null/empty theo runtime đã khóa |
| ChangesResponse.nextChangesToken / hasMore / changesTokenExpired | token và trạng thái tiến độ từng loại |
| DeletionChange.recordId | DELETE chỉ cần source ID; phải biết stream/type local |

Đây là đối chiếu tĩnh, không thay bằng chứng runtime. Spike Android còn cần xác
minh null/empty pageToken, permission/availability, token expiry, đọc dữ liệu lớn,
độ bền và xử lý lỗi khóa mã hóa trên thiết bị. Bất kỳ thay đổi material của mapping
phải quay lại review contract; không tự nâng SDK lên alpha mới.

## Bằng chứng kiểm tra

| Kiểm tra | Kết quả local |
|---|---|
| Prisma format / validate / generated client | PASS |
| Lint / typecheck / build | PASS |
| Jest, gồm input và OpenAPI/fixture Phase 6 | 236 PASS, 16 suites |
| PostgreSQL/HTTP Phase 6 | 29 PASS, không skip |
| Auth + Phases 2–5 PostgreSQL và real storage | 114 PASS, không skip |
| Tổng tự động | **379 PASS** |
| OpenAPI regenerate/check | PASS; 9 operations mới, 8 paths mới |
| So sánh OpenAPI với baseline | Cả 34 paths và 102 schemas cũ giữ nguyên nội dung; chỉ thay thứ tự JSON |
| Real AppModule health/PostgreSQL/Swagger | PASS |
| Migration local deploy/status | PASS; đủ 7 migration |
| Prisma database/schema diff | PASS; không khác biệt |
| Đối chiếu local trước/sau migration | Cả 28 bảng cũ giữ nguyên count + fingerprint; thêm 6 bảng |
| Dependency audit | **FAIL**; 1 critical package `cross-spawn@7.0.6` từ baseline |
| Android Phase 6 build/unit/lint/device, hosted CI mới | **NOT VERIFIED** |

Audit đã đọc registry thực. Hai advisory:
[GHSA-ghv9-86vm-4v8m](https://github.com/advisories/GHSA-ghv9-86vm-4v8m) và
[GHSA-m6qr-m48x-3xhh](https://github.com/advisories/GHSA-m6qr-m48x-3xhh).
Không thay lockfile/dependency hoặc bỏ gate; cần remediation qua review riêng.
CI đã thêm suite Phase 6, nhưng chưa có run hosted cho working tree này; audit
hiện tại vẫn có thể chặn các bước integration phía sau.

Migration `20261205020000_phase6_health_connect` chỉ thêm bảng/index/FK/check,
không rewrite bảng cũ. Preflight local có 0 legacy HealthSyncRecord; synthetic
test vẫn seed legacy metadata/manual metric và so sánh mọi giá trị, gồm microsecond.
Không reset/drop/purge. Schema Phase 6 cuối được giữ để kiểm tra:
`phase6_test_89cebc423a9a4e658587e7c1958520d9`.
Các schema từ thử lỗi ban đầu/hồi quy cũng được giữ, không tính các lần FAIL/skip
vào tổng PASS trên.

Lỗi 404 privacy được tìm và sửa: Express có thể trim `req.path` trong mounted
middleware, nên exception filter dùng original path bỏ query để nhận diện và che
toàn bộ suffix của tài nguyên riêng tư. HTTP test kiểm tra parser/size/404 logs
không chứa source app, source time, payload hoặc đường dẫn/query thử riêng tư,
kể cả URL khác kiểu viết hoa/thường mà Express vẫn chấp nhận.

Tái chạy từ `backend/` với PostgreSQL/storage local đang hoạt động:

```text
npm run lint
npm run typecheck
npm test
npm run build
npm run openapi:check
npm run test:phase6:integration
npm run test:auth:integration
npm run test:phase2:integration
npm run test:phase2:storage
npm run test:phase3:integration
npm run test:phase4:integration
npm run test:phase5:integration
npm run integration:verify
npm exec prisma migrate status
npm exec prisma migrate diff --from-config-datasource --to-schema prisma/schema.prisma --exit-code
npm audit --omit=dev --audit-level=high
```

## Điều kiện nghiệm thu còn lại

Cộng sự Android cần chạy build/unit/lint trên cùng commit tích hợp rồi hoàn thành
HC-01–HC-12 trong [ma trận đã duyệt](phase-6-proposal.md#7-ma-trận-nghiệm-thu-phase-6).
Ưu tiên WEIGHT/HEIGHT và luồng baseline→ACK→GET; sau đó đủ bốn loại còn lại,
Changes/sửa/xóa, offline/kill/reopen/account isolation, reconnect và token expiry.
Galaxy API 34 có thể dùng dữ liệu giả từ Health Connect Toolbox sau khi người dùng
cho phép ghi dữ liệu test vào kho Health Connect cá nhân. Backend tests không tự
ghi dữ liệu Health Connect trên điện thoại.

Đồng hồ thật, background sync, extended history, GPS, hợp nhất tổng nhiều nguồn,
AI và cảnh báo y khoa nằm ngoài Phase 6 này. Chưa có bằng chứng production TLS,
encryption-at-rest/distributed throttling hay nghiệm thu triển khai production.
