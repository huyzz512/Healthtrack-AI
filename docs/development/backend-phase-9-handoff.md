# Bàn giao Backend Phase 9 — AI Assistant / UC-15

Ngày 05/12/2026. Baseline Git trước Phase 9: `b921ed0`.
**BACKEND IMPLEMENTED; LIVE AI BLOCKED BY PROVIDER CREDIT; ANDROID/JOINT ACCEPTANCE PENDING.**

## Kiểm tra lại sau khi bật Docker ngày 07/12/2026

Source kiểm thử: `2203e38`. Kết quả này thay thế trạng thái database không kết
nối được của lần kiểm tra trước commit bên dưới.

- Lint, typecheck, build: PASS.
- Jest: **321/321 PASS**, 22 suites; Phase 9 HTTP/PostgreSQL: **33/33 PASS**.
  Tổng lần chạy này: **354 PASS**, không fail hoặc skip.
- Database health và Swagger, OpenAPI drift, Prisma validate: PASS.
  `prisma migrate status`: đủ 10 migration, database hiện hành.
- Suite Phase 9 chạy migration trong schema tổng hợp riêng
  `phase9_test_e52e4e3b53ef4b04af816a35d7218dd5`, kiểm chứng bảo toàn dữ liệu
  legacy; schema được giữ lại, không reset database hoặc dọn dữ liệu người dùng.
- Không chạy lại 195 PostgreSQL/storage tests cũ trong lượt này; tổng 549 bên
  dưới vẫn là bằng chứng ngày 05/12. Schema drift diff, audit, hosted CI,
  Android/device và AI thật: NOT VERIFIED trong lượt này.
- Provider AI được thay bằng test double; không phát sinh cuộc gọi AI tính phí.
  Có cảnh báo deprecation của pg về query đồng thời trên một client; toàn bộ
  test vẫn PASS. Không thay đổi dependency hoặc mã nguồn ứng dụng.

## Kiểm tra trước commit ngày 07/12/2026

- Lint, typecheck, build, 321 Jest tests / 22 suites, OpenAPI drift và Prisma
  format/validate: PASS.
- Chạy lại Phase 9 PostgreSQL integration không thành công do kết nối local
  `localhost:5432` bị từ chối (`ECONNREFUSED`); health verification trả 503
  `DATABASE_UNAVAILABLE`. Database integration hiện tại: NOT VERIFIED.
- Tổng 549 PASS bên dưới là bằng chứng lịch sử ngày 05/12, không phải kết quả
  chạy lại toàn bộ trong lần commit này. Audit và hosted CI chưa chạy lại;
  không gọi AI thật hoặc thay đổi ngân sách trong lần kiểm tra này.
- Cộng sự Android phụ trách tích hợp và nghiệm thu phía Android theo bàn giao.

Người dùng xác nhận “tôi và android duyệt, triển khai ai thật đi” cho toàn bộ
CCR-011 / DB-P9-001 / ADR-012 / DR-003 (D-038), gồm provider/privacy/budget và
migration local sau kiểm thử. Approval dự án không thay consent của từng tài khoản.

## Chức năng đã triển khai

- 11 API riêng tư theo [CCR-011](../governance/contract-changes/CCR-011-ai-assistant.md)
  và [OpenAPI](../api/openapi.json): options, consent grant/revoke, preview,
  hội thoại/lịch sử/xóa và gửi/đọc trạng thái lượt AI.
- GENERAL không đọc dữ liệu sức khỏe. HEALTH_CONTEXT/PERSONAL_SUMMARY dùng
  aggregate theo nguồn/ngày/nhóm người dùng chọn, tối đa 31 ngày và 5 mục tiêu.
  Cần consent còn hiệu lực, đúng scope/policy/revision và preview HMAC còn hạn.
  Đọc lại nguồn trước gửi; facts thay đổi thì yêu cầu preview mới.
- Context qua interface Analytics được cấp quyền, không truy vấn bảng module
  khác. Không gửi tên/contact/ghi chú/tên món ăn/thuốc/dị ứng/raw samples hoặc
  ID tài khoản, kết nối, mục tiêu, thiết bị, hồ sơ y tế.
- Mặc định UI phải chọn chat tạm thời: Backend chỉ lưu HMAC và metadata, không
  lưu prompt/answer/facts. Lưu lịch sử là lựa chọn riêng, dùng AES-256-GCM với
  nonce mới và AAD theo owner/conversation/message/role/version. Title chung;
  legacy không tự chuyển thành consent/history hợp lệ.
- OpenAI `gpt-6.1-terra`, fixed Responses endpoint, `store=false`, foreground,
  structured JSON, reasoning low, tối đa 2.048 output tokens. Không tools,
  provider conversation, streaming, tự retry hoặc tự fallback mock.
- Kiểm tra phiên gốc/consent trước đọc, trước egress và trước publish; I/O nhà
  cung cấp ngoài transaction. Thu hồi consent/xóa chat hủy best-effort; kết quả
  về trễ sau logout/expiry/delete/revoke không được hiển thị hoặc lưu.
- UUID idempotency, CAS, metadata turn bền vững, chuỗi retry tối đa 3 và một
  nhánh con mỗi lượt. Maintenance chỉ kết thúc lượt mồ côi, không gọi AI lại.
  Lỗi parser/route/query và mọi AI response đều no-store, log che toàn suffix/query.

Medical-document AI, AI trong PDF, AI sửa nguồn dữ liệu, RAG/web/voice và luật
cảnh báo lâm sàng không thuộc bản này. Reports.includeAiSummary vẫn chỉ false.

## Bằng chứng kiểm thử

| Kiểm tra | Kết quả |
|---|---|
| Jest, 22 suite | 321 PASS |
| 9 suite PostgreSQL/storage cũ, gồm PDF thật | 195 PASS |
| Phase 9 HTTP/PostgreSQL | 33 PASS |
| Tổng tự động | **549 PASS**, không skip |
| Lint, typecheck, build, Prisma format/validate/generate | PASS |
| OpenAPI generate/drift, health DB thật và Swagger | PASS |
| Semantic comparison với HEAD | 60 path và 203 schema cũ giữ nguyên; thêm 11 operation |
| Migration local | 10 migration, 39 bảng, zero drift |
| Bảo toàn dữ liệu local | Count/fingerprint toàn bộ 36 bảng cũ giữ nguyên sau migration |
| Legacy rehearsal | Chat/consent cũ, plaintext, enum và timestamp microsecond giữ nguyên |
| Dependency/lockfile/Android | Không đổi; CI thêm suite Phase 9, không gọi AI thật |
| Audit hiện tại | 18 moderate / 2 high / 1 critical; critical cross-spawn cũ vẫn chặn CI |

Kiểm thử mới gồm owner-404, GENERAL không đọc health, scope/legacy/policy consent,
preview/fact/expiry, context minimization, tạm thời không persist, lịch sử mã hóa,
replay, quota UTC, concurrency, budget reserve, trước-dispatch hoàn dự phòng,
thu hồi consent/phiên/hội thoại trong lúc gọi, rollback publication, orphan và
không sửa nguồn sức khỏe/mục tiêu/lịch nhắc/báo cáo. Adapter test lỗi HTTP/timeout,
refusal, JSON sai, oversize, HTML/URL và một corpus nhỏ tiếng Việt/Anh.

Filter chuỗi và system instruction không bảo đảm mọi đầu ra đúng y khoa hoặc
đúng số liệu. Chưa có bằng chứng đánh giá lâm sàng/production readiness.

## AI thật và cấu hình local

`GET /v1/models/gpt-6.1-terra` trả 200, xác nhận model accessible. Hai lượt
Responses API với dữ liệu hoàn toàn tổng hợp đã được thử trong tổng dự phòng
0,50 USD. Không có câu trả lời thành công; lần có transport diagnostics trả
**HTTP 429, code `credit_balance_exhausted`, type `insufficient_quota`**.
Backend trả 503 AI_PROVIDER_UNAVAILABLE, giữ receipt thất bại và dự phòng sau
dispatch; không gọi lại tự động. Không có usage hoặc chi phí thực tế để đối soát.

Live Vietnamese quality, số liệu/provenance và refusal với model thật:
**NOT VERIFIED — cần tài khoản API có credit để chạy tiếp**. Không tự nạp tiền,
tạo tài khoản, đổi key hoặc tăng ngân sách. Receipt/diagnostics nằm trong `tmp/`
bị ignore; schema tổng hợp được giữ lại, không reset/purge. Hai lần chuẩn bị
fixture lỗi trước dispatch không gửi request tới OpenAI.

Local `backend/.env` đã đặt AI_PROVIDER=openai, AI_REAL_ENABLED=true, các policy
và cap được duyệt. Key API có sẵn được giữ nguyên. HMAC/history key độc lập được
tạo nếu thiếu; không in hoặc commit secret, không xoay key hiện hữu. Cần restart
Backend đang chạy để nạp cấu hình. `realProviderConfigured=true` chỉ phản ánh
cấu hình, không chứng minh billing hoặc provider availability.

Template an toàn vẫn mặc định mock/false; xem [.env.example](../../.env.example).
Giữ an toàn và sao lưu history key; thiếu/sai key khiến lịch sử mã hóa không đọc
được. Không đổi key ID/key tùy tiện; key rotation không thuộc bản này.

Quota: 6 yêu cầu/tài khoản/phút, 30/ngày UTC; 1 lượt đang chạy/tài khoản,
2/project. Dự phòng 250.000 micro-USD (0,25 USD)/dispatch, cap 1 USD/ngày và
10 USD/tháng. **Hiện giữ nguyên dự phòng của mọi lượt đã dispatch**, kể cả khi có
usage, cho tới khi đối soát đủ loại phí được kiểm chứng: thực tế tối đa 4 lượt
thật/ngày và 40/tháng, có thể ít hơn sau lỗi. Đây là giới hạn bảo thủ của ứng dụng,
không phải hóa đơn hoặc cap cho key được dùng ở nơi khác. Trước dispatch biết
chắc chưa gửi thì hoàn dự phòng. Không tự tăng cap để vượt lỗi hết credit.

`store=false` không có nghĩa zero retention; disclosure vẫn nêu chính sách nhà
cung cấp. Không lưu lịch sử Backend không thay retention của OpenAI. Production
account/region/retention/billing, thời hạn lưu chat/backup và xử lý audit cũ vẫn
cần nghiệm thu riêng theo OQ-003/005/013.

## Việc cộng sự Android cần làm

1. Dùng OpenAPI và [fixture](../../backend/test/fixtures/phase9-contract.json);
   build/unit/lint trên cùng commit sau bàn giao. Không đưa key/provider SDK vào Android.
2. Options cung cấp policy/version/disclosure. GENERAL giải thích text tự nhập
   vẫn gửi tới AI; không tự đọc health. Consent và lưu lịch sử không chọn sẵn.
3. Hai health mode: chọn nhóm/nguồn/date/timezone/goals, grant đúng scope rồi
   preview; hiển thị facts/null/unit/source/giới hạn trước xác nhận gửi. Nhận
   AI_CONTEXT_CHANGED thì preview lại, không gửi token cũ hoặc đổi nguồn ngầm.
4. Temporary gửi conversationId/expectedConversationVersion=null và
   includeHistory=false. Saved tạo conversation với saveHistory=true, mode và
   policy hiện hành; dùng version mới sau mỗi lượt. Chỉ gửi tối đa 3 cặp history
   phù hợp khi người dùng chọn includeHistory=true. Thay mode tạo hội thoại mới.
5. Hiển thị plain text, nhãn AI/provider/model/isMock, disclaimer và contextAsOf.
   Không WebView, tự mở URL, dùng output làm lệnh sửa dữ liệu hoặc số đo mới.
6. Giữ UUID key cho replay cùng request. Không tự retry paid request khi mất mạng.
   Pending 409 có turnId/Retry-After:1 thì đọc GET turn; saved thành công đọc lại
   answer. Temporary đã thành công nhưng mất ACK trả AI_EPHEMERAL_RESULT_UNAVAILABLE:
   giải thích kết quả không lưu, chỉ gửi câu hỏi mới sau thao tác rõ ràng.
7. Failed/CANCELLED dùng key mới + retryOfTurnId khi người dùng chủ động thử lại,
   prompt/selection giữ nguyên, preview/consent/version làm mới nếu cần. 429 theo
   Retry-After; 503 hiện tại giải thích dịch vụ AI chưa khả dụng, không giả kết quả.
8. List/message phân trang, owned soft-delete với expectedVersion/key; xóa không
   hứa purge/backup/provider erasure. Logout/đổi account xóa state/cache hiển thị
   và chặn kết quả cũ về trễ; revoke health không tự xóa lịch sử cũ.
9. Khi có credit: fresh user → disclosure → grant → selected preview → AI thật →
   lưu/đọc/xóa history → revoke → temporary GENERAL. Kiểm tra offline/lost ACK,
   409/429/503/504, đổi account, expiry và revoke/delete khi đang generating.

Android implementation/device, full E2E, hosted CI cho working tree, live quality
và production: **NOT VERIFIED**. Không coi Phase 9 toàn hệ thống đã nghiệm thu.

## Lệnh kiểm tra

Từ backend/: `npm run lint`, `npm run typecheck`, `npm test`, `npm run build`,
`npm run test:phase9:integration`, `npm run openapi:check`,
`npm run integration:verify`, `npm exec prisma -- validate`.
Các suite PostgreSQL cũ vẫn giữ nguyên trong package scripts/CI.

`scripts/verify-ai-live.mjs --run-approved-synthetic` là **billable**, chỉ dùng
dữ liệu tổng hợp/schema riêng, có receipt chống chạy lại. Lượt local hiện tại
đã tiêu thụ hai lần thử trong dự phòng thử nghiệm; không chạy lại hoặc sửa/xóa
receipt để vượt giới hạn. Sau xử lý credit cần review receipt và chốt lượt
nghiệm thu tiếp theo trong ngân sách, không xem HTTP model metadata là PASS AI.
