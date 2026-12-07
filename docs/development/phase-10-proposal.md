# Phase 10 — Smart Alerts / UC-11

Ngày 07/12/2026. Baseline code: `2203e38`.
Trạng thái: **HƯỚNG SẢN PHẨM ĐÃ ĐƯỢC NGƯỜI DÙNG CHỌN; GÓI KỸ THUẬT CHỜ REVIEW**.

Người dùng đồng ý đề xuất cảnh báo theo ngưỡng theo dõi cấu hình, có nguồn dữ
liệu và điều kiện đánh giá rõ ràng. Đây không phải xác nhận cả hai owner đã
duyệt API/database/architecture bên dưới, cũng không phải phê duyệt y khoa.
Android do cộng sự của người dùng phụ trách. Chưa triển khai runtime/migration.

## Nguồn và khác biệt cần duyệt

Đã đọc trực tiếp UC-11 trong BA và Phase 10 trong roadmap DOCX ngày 07/12:

| Nguồn | SHA-256 |
|---|---|
| BA v0.2 trong Downloads, `HealthTrack_AI_Hoan_thien_phan_tich_v0.2.docx` | `6167c1c9c82b300ed130390afb275631114f45afc68dfe4e2f830deecec84380` |
| Roadmap root, `Tai_lieu_trien_khai_Backend_Android_phu_hop_du_an.docx` | `e4ae8864673e1212bf49ae838cf198bcdc8e1f1fdae284903743482cddafb0fb` |

BA 11.0/PRE-1–3/E1–4/BR1–6 yêu cầu rule có hiệu lực và được duyệt, evidence,
ownership, cooldown, không suy diễn dữ liệu thiếu/cũ, và đánh giá lại khi nguồn
sửa/xóa. SYS-BR06 và IT-04/05 cấm tạo alert chỉ vì LLM trả lời như vậy.

Roadmap Phase 10 chỉ cho framework/mock khi chưa có chuyên gia duyệt threshold.
Đề xuất bổ sung ngoại lệ phạm vi: **ngưỡng cá nhân tự cấu hình, thông báo mô tả
INFO, không có ngưỡng y tế mặc định hoặc nhãn bệnh/nguy cơ**. Cần Project và cả
hai owner duyệt rõ ngoại lệ này; không coi thay đổi tên là giải quyết OQ-007.
Ngưỡng tham khảo y tế trong BA vẫn chờ chuyên gia duyệt. Không tuyên bố hoàn tất
toàn UC-11 khi mới nghiệm thu phạm vi dưới đây.

## Phạm vi đầu tiên đề xuất

- Sáu trường số đo nhập tay của UC-06: nhịp tim, tâm thu, tâm trương, nhiệt độ,
  nhịp thở, SpO2; giữ đơn vị/precision của CCR-004. Mỗi rule theo một trường,
  không ghép tâm thu/tâm trương thành phân loại huyết áp.
- Người dùng chủ động đặt lower/upper; không điền sẵn số, không tự tạo rule khi
  đăng ký. Ít nhất một cận, nếu có cả hai thì lower < upper. Ngoài khoảng dùng
  so sánh nghiêm ngặt `< lower` hoặc `> upper`; bằng cận không tạo alert.
- Giới hạn nhập UC-06 chỉ là kiểm tra số hợp lệ, không trở thành ngưỡng y tế.
  Mỗi metric có tối đa một rule chưa xóa/tài khoản; mặc định mới tạo disabled.
- Template: “Giá trị bạn ghi nhận nằm ngoài ngưỡng theo dõi đã cấu hình”. Chi
  tiết hiển thị giá trị/đơn vị/ngưỡng, measuredAt, evaluatedAt, nguồn USER_INPUT,
  ruleVersion và nhãn tham khảo. Không kết luận “bình thường/an toàn” khi không
  có cảnh báo, không khuyến nghị thuốc hoặc gán WARNING/CRITICAL tự động.
- Alert có danh sách, chi tiết, đánh dấu đã đọc/ẩn; rule có bật/tắt và sửa
  version. Tùy chọn thông báo tách biệt với bật đánh giá rule.
- Đánh giá sau ghi/sửa/xóa nguồn bằng công việc bền vững; mất quyền notification
  không mất bản ghi alert. Không đưa payload sức khỏe vào log/push.

Đề xuất kỹ thuật để review: freshness tối đa 24 giờ; cooldown 24 giờ tính theo
server UTC; đây là chính sách chống nhiễu/thông báo, **không phải ngưỡng y khoa**.
Chỉ đánh giá dữ liệu phát sinh sau khi rule được bật; không backfill lịch sử.

Ngoài phạm vi bản đầu: Health Connect, dữ liệu cơ thể/BMI, nhắc thuốc/hẹn bỏ lỡ,
mục tiêu vận động, baseline cá nhân, nhận diện AFib, trạng thái nghỉ 10 phút,
theo dõi liên tục/cấp cứu, AI sinh rule, push provider mới, thay Dashboard/PDF.
Không suy ra các phần này đã hoàn tất UC-11. HC cần gói riêng về chất lượng,
nguồn, quyền, granularity và bản ghi đến muộn trước khi bật.

## Gói review

| Hồ sơ | Nội dung |
|---|---|
| [CCR-012](../governance/contract-changes/CCR-012-smart-alerts.md) | API, DTO, trạng thái, lỗi, retry, Android |
| [DB-P10-001](../database/proposals/DB-P10-001-smart-alerts.md) | Rule revisions, evidence, receipts, queue và legacy |
| [ADR-013](../architecture/decisions/ADR-013-configured-smart-alerts.md) | Trigger, interface nguồn, race conditions, privacy |

Không thêm dependency. OpenAPI/contract phát hành/schema/code giữ nguyên đến
khi gói được duyệt. Migration local phải được duyệt rõ và chạy thử trước apply.

## Traceability và nghiệm thu

| Ca | BA | Điều kiện PASS sau triển khai |
|---|---|---|
| P10-01 | PRE/BR1, E1 | Disabled/chưa duyệt/legacy rule không tạo alert; revision có hiệu lực |
| P10-02 | BR2/4 | Null/bằng cận/ngoài cận/precision đúng; không lấy VITAL_LIMITS làm medical threshold |
| P10-03 | E2 | Dữ liệu cũ/future/thiếu/không hỗ trợ bị bỏ qua có lý do; không gán 0 |
| P10-04 | 11.2/BR5, IT-04 | Retry/concurrent workers chỉ một kết quả; cooldown không gửi lặp |
| P10-05 | BR6 | Sửa/xóa nguồn và sửa/tắt rule khi worker chạy không publish kết quả cũ |
| P10-06 | 11.0/11.3/E3 | Ack/dismiss không đổi dữ liệu sức khỏe; tắt notification vẫn lưu alert |
| P10-07 | SYS-BR01 | ID người khác trả owner-404; session bị thu hồi không đọc/ghi |
| P10-08 | BR3, IT-05 | Không gọi AI hoặc tạo alert từ output AI |
| P10-09 | E4 | Alert/evidence/audit/dedup atomic; retry job sau restart không nhân đôi |
| P10-10 | Compatibility | Migration giữ legacy/count/fingerprint; old API/enum không đổi |
| P10-11 | Android | UI nguồn/thời gian/ngưỡng/INFO; offline/version conflict/account isolation đúng |

Trước nghiệm thu Backend: lint, typecheck, test, build, DB integration, migration
rehearsal, OpenAPI drift, health/Swagger và audit. Android/device do cộng sự
thực hiện trên cùng SHA; không dùng Backend PASS thay nghiệm thu Android.

## Verification của gói tài liệu

Đã đọc BA/roadmap và mã/schema hiện hành; kiểm tra link nội bộ và diff whitespace.
Không sửa ứng dụng. Lint/typecheck/test/build cho Phase 10: **NOT VERIFIED —
chưa có implementation**. Audit blocker của Phase 9 vẫn là việc riêng.
