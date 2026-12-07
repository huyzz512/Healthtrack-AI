# Phase 9 — AI Assistant / UC-15

Ngày 05/12/2026. Baseline đã push: `b921ed0`.
Trạng thái: **APPROVED — BACKEND IMPLEMENTED; LIVE BLOCKED BY PROVIDER CREDIT**.
Người dùng đã xác nhận “tôi và android duyệt, triển khai ai thật đi” cho gói
CCR-011 / DB-P9-001 / ADR-012 / DR-003, gồm OpenAI, budget và migration local.
[Bàn giao hiện hành](backend-phase-9-handoff.md): 549 PASS; migration local đã
áp dụng, 10 migration, zero drift và 36 bảng cũ được bảo toàn. OpenAI metadata
200 nhưng Responses trả 429 credit_balance_exhausted/insufficient_quota; chưa
có answer/usage thật. Android/device và live quality: NOT VERIFIED.
Các đoạn đề xuất/chuẩn bị phía dưới là lịch sử; approval này không tự cấp consent
cho tài khoản người dùng và không bao gồm production deploy hoặc purge.
Ban đầu người dùng chọn hướng “Tích hợp AI thật ngay, cần chọn nhà cung cấp và
ngân sách”; sau đó đã phê duyệt gói kỹ thuật cụ thể theo D-038 như ghi ở trên.

## Phạm vi và nguồn

Đã đối chiếu BA UC-15 (normal 15.0, alternatives 15.1–15.3, E1–E4, BR1–BR7)
và roadmap Phase 09. Checksum DOCX vẫn trùng lần đối chiếu Phase 8:

| Nguồn | SHA-256 |
|---|---|
| BA v0.2, C:/Users/nhath/Downloads/HealthTrack_AI_Hoan_thien_phan_tich_v0.2.docx | `6167C1C9C82B300ED130390AFB275631114F45AFC68DFE4E2F830DEECEC84380` |
| Roadmap DOCX ở root | `E4AE8864673E1212BF49AE838CF198BCDC8E1F1FDAE284903743482CDDAFB0FB` |

BA yêu cầu: chỉ gọi AI qua Backend; context do người dùng chọn; nội dung tham
khảo có nhãn; được chọn không lưu lịch sử; xóa/đánh dấu xóa chat; không chẩn đoán
xác định/kê đơn/đổi liều/tự sửa dữ liệu hoặc dùng LLM làm nguồn duy nhất tạo alert.
Roadmap cho phép mock-first, nhưng người dùng đã chọn bổ sung provider thật ngay.
Mock chỉ dùng test/offline development, không giả làm kết quả AI thật.

## Gói cần hai owner duyệt

| Hồ sơ | Quyết định cụ thể |
|---|---|
| [CCR-011](../governance/contract-changes/CCR-011-ai-assistant.md) | 11 API, ba mode, consent/scope/version, history/temporary, retry và lỗi |
| [DB-P9-001](../database/proposals/DB-P9-001-ai-consent-chat.md) | Metadata legacy-safe, turn receipts, consent ledger, quota/budget; migration local sau test |
| [ADR-012](../architecture/decisions/ADR-012-ai-consent-context-privacy.md) | Egress, context minimization, mã hóa history, live-session/consent fencing, kiểm tra output |
| [DR-003](../governance/dependency-reviews/DR-003-real-ai-provider.md) | OpenAI GPT-6.1 Terra được đề xuất; REST qua Node fetch, không thêm SDK; privacy, key và budget |

Approval Phase 8 không bao gồm gói này. Theo AGENTS.md và collaboration-rules,
chưa sửa runtime/contract phát hành/schema/dependency hoặc tạo migration ở bước
chuẩn bị. Không tự cấp consent cho tài khoản người dùng.

## Người dùng sẽ có gì

1. GENERAL: hỏi kiến thức/thuật ngữ chung. Backend không đọc context sức khỏe;
   chỉ gửi câu hỏi và history GENERAL mà người dùng chủ động cho dùng. Nội dung
   tự nhập vẫn có thể chứa thông tin cá nhân; UI phải giải thích điều này.
2. HEALTH_CONTEXT: hỏi về dữ liệu mình chọn, chỉ sau AI_HEALTH_CONTEXT consent
   còn hiệu lực. Preview cho thấy nhóm/nguồn/đơn vị/phạm vi trước gửi.
3. PERSONAL_SUMMARY: tóm tắt phạm vi đã chọn, giữ nguyên số liệu/đơn vị/nguồn,
   phân biệt facts từ ứng dụng với nhận xét AI; không tạo phép đo mới.
4. Chat tạm thời mặc định, không lưu prompt/answer lâu dài trên Backend; hoặc
   tạo hội thoại lưu lịch sử sau thao tác đồng ý rõ ràng, không checkbox chọn sẵn.
5. Lịch sử riêng, tải trang message, trạng thái generating/failed, thử lại có
   kiểm soát chống gửi trùng/phí trùng; đánh dấu xóa hội thoại và vô hiệu hóa đọc.
6. AI thật có nhãn provider/model, cảnh báo giới hạn, timeout/rate/budget rõ ràng;
   không tự chuyển sang MOCK khi provider lỗi.

Nguồn context đầu tiên: aggregate body/vitals/activity/nutrition/mood/goals/sleep
qua interface đã có của Analytics và các module sở hữu. Mỗi lần tối đa 31 ngày,
7 section, 5 goal; tổng JSON provider tối đa 48 KiB. Giữ nguồn đơn như CCR-010;
không trộn manual/HC và không đổi semantics API Analytics hiện hành.
Chỉ gửi summary/điểm ngày cần thiết, không raw records/samples, contact, DOB,
notes, food name, thuốc/dị ứng/hồ sơ lâm sàng hoặc ID tài khoản/thiết bị/tài liệu.
Không có quan sát hữu dụng hoặc lỗi nguồn → thông báo rõ, không bịa context.

Phần mở rộng sau gói đầu: AI_MEDICAL_DOCUMENT (OCR/parser/file processing),
AI_REPORT_SUMMARY nối vào PDF, AI diễn giải gợi ý UC-18, web/RAG, voice và tools.
Các purpose hiện hữu vẫn được giữ trong enum nhưng capability=false và không
cho grant/use ở gói này. Reports.includeAiSummary vẫn chỉ nhận false như CCR-010.
Đây là giới hạn được đề xuất công khai, cần hai owner duyệt; chưa coi mọi nhánh
liên quan UC-15/18/20 đã hoàn thành.

## Đề xuất provider và ngân sách

Đề xuất chính: OpenAI `gpt-6.1-terra`, foreground Responses API, text-only,
store=false, không tools/remote files/provider conversation. Đây là lựa chọn
thiết kế cần đánh giá tiếng Việt và an toàn bằng dữ liệu tổng hợp, chưa phải kết
luận model tốt hơn về y tế. Phương án thay thế: Gemini Paid `gemini-3.5-flash-lite`;
chỉ một provider được bật, không tự động đổi vendor/dữ liệu ra ngoài scope.

| Lựa chọn | Input/output USD trên 1M token | Ví dụ 1.000 lượt × (2.000 input + 800 billable output) |
|---|---|---|
| OpenAI GPT-6.1 Terra, giá Standard trên trang model | 1 / 5 | Khoảng 6 USD |
| Gemini 3.5 Flash-Lite, Paid Standard | 0,30 / 2,50 | Khoảng 2,60 USD |

Đây là phép tính minh họa, không phải hóa đơn hay cam kết số lượt; output gồm
reasoning nếu có. Cache, retry, lịch sử, thuế/phụ phí/tỷ giá và giá thay đổi có
thể làm khác đi. Nguồn giá và privacy được ghi trực tiếp trong DR-003.
Đề xuất budget thử nghiệm: **10 USD/tháng cho toàn project, 1 USD/ngày**, tắt
auto top-up; live acceptance tổng hợp tối đa 0,50 USD nằm trong budget đó. Quota
ban đầu 6 yêu cầu/account/phút, 30/ngày, một lượt chạy/account, hai lượt/project.
Backend phải có reservation/usage ledger trước dispatch; ngân sách Dashboard
provider chỉ là lớp bổ sung. Không hứa tổng hóa đơn account nếu key còn dùng nơi khác.
Các con số này đã được duyệt trong D-038; live trial thất bại do credit, chưa có
usage/chi phí thực tế để đối soát. Không tự tăng ngân sách hoặc nạp tiền.

## Chênh lệch code và preflight

- AiAssistantModule rỗng; AIProvider/MockAIProvider đã có, env chỉ nhận mock.
- Prisma có AIConversation, AIMessage, UserConsent và ba ConsentType, nhưng chưa
  có API/service thực thi. Thiếu CAS/receipts, history policy, turn status/budget
  và consent event/revision; legacy GRANTED không đủ bằng chứng consent mới.
- AICompletionRequest hiện chỉ có prompt/minimizedContext/consentReference;
  cần nội bộ typed modes/messages/provenance/deadline/signal và provider usage.
  GENERAL không được tạo consentReference giả để vượt qua interface cũ.
- Preflight chỉ đọc localhost/healthtrack/public: chín migration áp dụng, cả ba
  bảng AI/consent đều 0 dòng; AI_PROVIDER=mock. Không đọc/in nội dung hay key.
- Baseline Phase 8: 485 PASS local; Android/device/hosted acceptance còn riêng.
  Critical cross-spawn chưa xử lý; gói này không miễn trừ hoặc bỏ CI audit gate.

## Triển khai sau khi duyệt

| Mốc | Backend | Android |
|---|---|---|
| A | Chốt gói/provider/budget/policy; schema rehearsal, fixtures, OpenAPI | Duyệt scope/history/provider disclosures; không thêm chart/chat dependency ngầm |
| B | Consent/policy/version/CAS/ledger, ownership và private HTTP | Consent không chọn sẵn, grant/revoke/version change; account isolation |
| C | Chat/temporary receipts, context qua interface, quota và session fences | List/history/loading/preview, source/range/mode và retry/offline |
| D | REST provider, output validation, encrypted saved history, no auto retry | AI label/disclaimer/plain text, không WebView hoặc tự mở URL |
| E | Full regression; local migration sau PASS; synthetic live eval trong budget | Cùng commit build/unit/lint và fresh-session E2E trên điện thoại |

Đã xác minh key/model metadata, nhưng billing không đủ credit. Cấu
hình key chỉ ở Backend qua file/env bị ignore hoặc secret manager; không gửi key
qua chat/Git/Android. Bật real provider cho dữ liệu tổng hợp trước; dữ liệu cá
nhân chỉ sau user consent đúng disclosure/purpose/scope hiện hành.

## Ma trận nghiệm thu

| ID | Điều kiện |
|---|---|
| P9-01 | 11 API private/no-store, owner 404, parser/path/query/log không lộ prompt/key/context |
| P9-02 | Grant/revoke/version/scope/CAS; legacy consent ineffective; không grant purpose chưa hỗ trợ |
| P9-03 | GENERAL tuyệt đối không gọi reader health; history mang health không lọt sang GENERAL |
| P9-04 | Selected context/source/unit/exact/null; foreign goal/connection 404; preview/no-data/partial/error và limits |
| P9-05 | Temporary không persist prompt/answer/context; lost ACK không gọi lại; history opt-in/encryption/soft delete |
| P9-06 | Replay/CAS/concurrency/retry chain/timeout/crash receipts; không tự gọi lại provider hoặc double-bill từ replay |
| P9-07 | Thu hồi consent/logout/expiry/delete trước đọc, trước egress và trước publish; late result bị bỏ |
| P9-08 | Budget reserve/usage/error unknown/counter UTC/concurrency/429/khóa chi phí survive restart |
| P9-09 | Provider contract, timeout/error/refusal/incomplete/size; store=false/no tools/no cloud history; không fallback mock |
| P9-10 | Prompt injection/unsafe/malformed/links/HTML/multilingual corpus; raw unsafe output không hiển thị/lưu |
| P9-11 | Không đổi source records/goals/reminders/alerts/reports vì AI; no-data không biến thành “facts” |
| P9-12 | Additive legacy preservation µs/roles/consents; FK/unique/check/rollback/key AAD; local fingerprints/drift |
| P9-13 | Lint/typecheck/test/build/Prisma/OpenAPI, toàn bộ 485 baseline + test mới, CI audit giữ nguyên |
| P9-14 | Live model tiếng Việt với dữ liệu tổng hợp: đáp án/range/provenance/refusal/minimization; ghi model/usage/chi phí thực |
| P9-15 | Android cùng commit: fresh user → consent → context preview → AI thật → history → revoke → temporary → offline/retry/account switch |

## Kết quả chuẩn bị trước approval (lịch sử)

Đã đối chiếu nguồn, schema/module/interface, read-only DB metadata và tài liệu
provider/security chính thức. Đã soạn gói để review; không thay runtime, schema,
OpenAPI phát hành, lockfile, .env hoặc Android; không migration/paid call.
Kiểm tra 5 draft mới + 5 tài liệu chỉ mục: relative links, UTF-8/whitespace,
11 API nhất quán và hai phép tính chi phí minh họa đều PASS; git diff --check PASS.
Lint/typecheck/test/build không chạy lại vì chỉ sửa tài liệu. Runtime/build/eval/
migration/Android Phase 9: **NOT VERIFIED**; 485 PASS là baseline Phase 8.
