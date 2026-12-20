# HealthTrack AI

HealthTrack AI là hệ thống quản lý sức khoẻ cá nhân gồm ứng dụng **Android gốc** (Kotlin + Jetpack Compose Material 3), **Backend NestJS modular monolith**, **PostgreSQL 18**, và lưu trữ tệp riêng tư tương thích **S3 (Silo/MinIO)**.

> **Trạng thái hiện tại (20/12/2026)**: Backend đã triển khai và xác minh CI qua Phase 11 (618 automated tests). Android client đã tích hợp đầy đủ 17 cụm chức năng (Phases 1–11 + bộ nâng cấp UX/WOW: Bản tin Hành động Hôm nay, Thẻ Y tế Khẩn cấp, Gói PDF đi khám 1 chạm, AI Health Copilot đa lượt, biểu đồ vuốt ngang & vòng khép kín Sinh tồn → Cảnh báo tức thì). Hệ thống đang trong giai đoạn hoàn thiện đồ án, **không** tuyên bố đạt chuẩn HIPAA, độ chính xác y khoa hay sẵn sàng vận hành production.

## Tài liệu nhanh

- **Cài đặt môi trường & chạy local**: [`docs/development/getting-started.md`](docs/development/getting-started.md)
- **Hướng dẫn riêng cho Android**: [`android/README.md`](android/README.md)
- **Hướng dẫn sử dụng & Kịch bản Demo**: [`docs/android/user-guide-and-demo-script.md`](docs/android/user-guide-and-demo-script.md)
- **Kiến trúc Android / Backend**: [`docs/architecture/android-architecture.md`](docs/architecture/android-architecture.md), [`docs/architecture/backend-architecture.md`](docs/architecture/backend-architecture.md)
- **Hợp đồng API & OpenAPI**: [`docs/api/integration-contract.md`](docs/api/integration-contract.md), [`docs/api/openapi.json`](docs/api/openapi.json)
- **Bàn giao Thành viên 2 (Backend & Phối hợp)**: [`docs/development/member-2-backend-handoff-2026-12-20.md`](docs/development/member-2-backend-handoff-2026-12-20.md)
- **Cổng kiểm thử & chất lượng**: [`docs/development/verification.md`](docs/development/verification.md)

## Cấu trúc repository

- `android/` — Ứng dụng Android (Kotlin 2.4, Compose Material 3, Hilt, Room, DataStore, Retrofit 3, Health Connect 1.1).
- `backend/` — Backend NestJS 12 + Prisma 7 + PostgreSQL 18 (16 domain modules).
- `infra/` — Cấu hình Docker Compose local & mẫu biến môi trường staging.
- `docs/` — Governance, CCR, ADR, kiến trúc, hợp đồng API, tài liệu đồ án và bàn giao.
- `scripts/` — Script hỗ trợ thiết lập môi trường local.
- `.github/workflows/` — CI tự động cho Backend và Android.
