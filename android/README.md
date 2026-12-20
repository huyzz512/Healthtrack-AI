# HealthTrack AI — Android Client

Ứng dụng Android gốc (Native Android) cho hệ thống quản lý sức khoẻ cá nhân **HealthTrack AI**, được xây dựng bằng **Kotlin 2.4**, **Jetpack Compose Material 3**, **Hilt**, **Room**, **DataStore**, **Retrofit 3** và **Android Health Connect 1.1**.

- **Phạm vi sở hữu**: Thành viên 1 (Android, UI/UX, MVVM/Navigation, tích hợp JWT, CRUD giao diện, Dashboard & biểu đồ, tài liệu UI & kiến trúc Android).
- **Kiến trúc chi tiết**: Xem [`docs/architecture/android-architecture.md`](../docs/architecture/android-architecture.md).
- **Hướng dẫn sử dụng & kịch bản demo đồ án**: Xem [`docs/android/user-guide-and-demo-script.md`](../docs/android/user-guide-and-demo-script.md).

---

## 1. Yêu cầu môi trường

- **JDK**: JDK 17 (dùng trên CI) hoặc JDK 21 LTS (đã kiểm chứng với Gradle 9.9.1).
- **Android SDK**: `compileSdk = 36`, `targetSdk = 36`, `minSdk = 28` (Android 9+).
- **Gradle Wrapper**: Đã khóa sẵn Gradle `9.9.1` kèm checksum trong `gradle/wrapper/gradle-wrapper.properties`.
- Tạo file ignored `android/local.properties` chứa `sdk.dir=<đường dẫn Android SDK>` nếu máy chưa tự nhận diện.

---

## 2. Chạy Debug & Kết nối LDPlayer / Emulator

Bản `debug` mặc định trỏ tới `http://127.0.0.1:3001/api/v1/` để dùng thuận tiện với `adb reverse`.

### Bước 1: Chuyển tiếp cổng tới Backend local
Giả sử Backend đang chạy ở cổng `3000` (hoặc `3001` nếu trùng cổng):

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb connect 127.0.0.1:5555
& $adb -s 127.0.0.1:5555 reverse tcp:3001 tcp:3000
```

### Bước 2: Build & Cài đặt APK Debug
Từ thư mục `android/`:

```powershell
.\gradlew.bat --no-daemon assembleDebug
& $adb -s 127.0.0.1:5555 install -r app\build\outputs\apk\debug\app-debug.apk
```

Tuỳ chỉnh URL máy chủ khác (không sửa code):

```powershell
.\gradlew.bat --no-daemon assembleDebug -PhealthtrackApiBaseUrl=http://<host>:<port>/api/v1/
```

---

## 3. Kiểm thử & Chất lượng mã nguồn

Chạy đầy đủ bộ kiểm tra bắt buộc từ `android/`:

```powershell
.\gradlew.bat --no-daemon assembleDebug testDebugUnitTest lintDebug
```

Chạy riêng một test class để phản hồi nhanh:

```powershell
.\gradlew.bat --no-daemon :app:testDebugUnitTest --tests "com.healthtrackai.app.feature.auth.AuthRepositorySessionTest"
```

---

## 4. Build Release & Ký số (Signing)

Bản `release` bật **R8 minify + shrink resources**, **tắt cleartext HTTP**, chặn sao lưu dữ liệu nhạy cảm (`data_extraction_rules.xml`), và bắt buộc URL HTTPS kết thúc bằng `/api/v1/` (task `validateReleaseApi` sẽ chặn build nếu để `api.invalid`).

Cấu hình ký số qua file ignored `android/keystore.properties` (không bao giờ commit lên Git) hoặc biến môi trường (`HEALTHTRACK_KEYSTORE_FILE`, `HEALTHTRACK_KEYSTORE_PASSWORD`, `HEALTHTRACK_KEY_ALIAS`, `HEALTHTRACK_KEY_PASSWORD`):

```properties
storeFile=release.jks
storePassword=<password>
keyAlias=<alias>
keyPassword=<key-password>
```

Build bản Release:

```powershell
.\gradlew.bat --no-daemon assembleRelease -PhealthtrackApiBaseUrl=https://your-staging-host/api/v1/
```

---

## 5. Cấu trúc chính

- `core/` — `designsystem` (Light/Dark/System M3 theme, Inter tabular numerals), `navigation`, `network` (Retrofit/OkHttp, Bearer interceptor, contract envelopes), `database` (Room v4), `security` (Android Keystore AES-256-GCM session & encrypted payload codec), `healthconnect`, `presentation`, `di`.
- `feature/` — 17 cụm chức năng: `auth`, `account`, `dashboard`, `bodymetrics`, `vitals`, `healthprofile`, `medicalrecords`, `reminders`, `nutrition`, `mood`, `journals`, `healthconnect`, `activity`, `analytics`, `reports`, `aiassistant`, `smartalerts`.
- `ui/` — `screens/` (`overview` + Daily Action Brief, `today`, `profile`, `insights`), `components/` (`MedicalIdCard`, `HealthFeedback`, `EnumChipGroup`, `HealthUiComponents`), `theme/`.
