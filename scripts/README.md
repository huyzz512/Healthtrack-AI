# Scripts

Only repository-wide helper scripts with documented, non-destructive behavior belong here.

## Cấu hình local với OpenAI và PDF

Chạy từ thư mục gốc repo với Node.js 24:

```powershell
node scripts/setup-local-env.mjs
```

Lệnh tạo/cập nhật `.env` và `backend/.env` theo `.env.example`, sinh bốn khóa
JWT/HMAC/mã hóa độc lập còn thiếu và giữ nguyên khóa đã có. Không chép đè `.env`
đang dùng bằng file mẫu: thay khóa mã hóa sẽ làm lịch sử AI cũ không đọc được.
Nếu hai file chứa khóa hợp lệ nhưng khác nhau, lệnh dừng trước khi ghi và chỉ
báo tên biến để bạn xác định khóa đang dùng. Lệnh chỉ dành cho development.

Sau đó điền `OPENAI_API_KEY` trong **`backend/.env`**, rồi chạy:

```powershell
docker compose up -d postgres minio
cd backend
npm run start:dev
```

Nếu backend đang chạy, dừng đúng tiến trình đó và chạy lại để nạp env mới.
Các thông số kết nối/khóa/API key đã có được giữ lại; helper bật
`AI_PROVIDER=openai`, `AI_REAL_ENABLED=true`, `PDF_PROVIDER=pdfkit` và chế độ
đăng ký local `optional`. `backend/.env` được ưu tiên khi khởi chạy từ `backend/`;
chạy lại helper sau khi chỉnh file này nếu cần đồng bộ `.env` cho Docker.
Biến môi trường đã export trong terminal có ưu tiên cao hơn file; kiểm tra các
override cũ nếu backend vẫn dùng port/provider khác sau khi khởi động lại.
Helper không in khóa, không gọi API, không chạy migration/reset DB hoặc restart
dịch vụ. Không thêm dependency hay thay đổi hợp đồng API. Hai file `.env` được gitignore.

Máy mới vẫn cần `npm ci`, `npm run prisma:generate`, và áp dụng các migration đã
có theo hướng dẫn backend. PostgreSQL mặc định map cổng host **5434**, API là
**3000**, MinIO **9000/9001**. Không thay user/password PostgreSQL của volume đã
khởi tạo bằng cách chỉ sửa env. Khi tự đổi user/password/cổng, sửa cả `DATABASE_URL`.

PDF dùng renderer và font đã có trong `backend/assets/fonts`; chạy backend từ
`backend/`. OpenAI cần key có quota/quyền truy cập model đã pin; thay `OPENAI_MODEL`
không có tác dụng với adapter hiện tại. Giới hạn chi phí mặc định là 1 USD/ngày,
10 USD/tháng. OTP vẫn **mock**, chưa thể nhận mã thật chỉ bằng cách điền SMTP/SMS key.

LDPlayer dùng URL debug sẵn có:

```powershell
adb -s 127.0.0.1:5555 reverse tcp:3001 tcp:3000
```

Kiểm tra helper mà không đụng env đang dùng:

```powershell
node --test scripts/setup-local-env.test.mjs
```

