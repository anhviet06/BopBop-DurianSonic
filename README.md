# Bộp Bộp (DurianSonic)

Ứng dụng Android ước lượng độ chín của sầu riêng qua tiếng gõ vào vỏ. Người dùng gõ khoảng 5 cú, ứng dụng nghe và báo trái **Chưa chín**, **Chín** hay **Già**. Mọi phân tích chạy ngay trên điện thoại, không cần Internet.

- **Bộp Bộp** là tên ứng dụng Android.
- **DurianSonic** là phần lõi: xử lý âm thanh, huấn luyện và chạy mô hình, viết bằng Rust.

![Thiết kế giao diện: ba bước sử dụng](docs/images/giao-dien.png)

## Tình trạng

Đang phát triển, **chưa sẵn sàng cho người dùng thật**.

| Phần | Tình trạng |
|---|---|
| Lõi Rust, giao diện, thu âm, lịch sử, tiếng Việt và tiếng Anh | Chạy được trên máy ảo Android |
| Mô hình thật | Nạp được, khớp với code gốc trên tín hiệu tổng hợp |
| Tiếng gõ thật qua ứng dụng | Chưa kiểm |
| Điện thoại thật (arm64) | Chưa kiểm |
| Ngưỡng lọc ồn và "Chưa chắc" | Tạm, chưa hiệu chỉnh |

Mô hình đạt Macro-F1 99,1% trên 528 bản ghi của tập kiểm tra nội bộ. **Đây không phải độ chính xác ngoài thực tế**; các hạn chế đã biết nằm trong [AGENTS.md](AGENTS.md).

## Cách hoạt động

![Sơ đồ hoạt động](docs/images/so-do.png)

1. Thu âm bằng micro, tự tách từng cú gõ thành đoạn 0,8 giây ở 22,05 kHz.
2. Tính ảnh phổ Log-Mel 128×128 (3 kênh) và 4 đặc trưng vật lý.
3. Mô hình MobileNetV4-Conv-Small kết hợp nhánh vật lý cho ra xác suất 3 lớp. Mô hình có 2.752.835 tham số, nặng khoảng 11 MB.
4. Gộp các cú gõ: cú nào mô hình chắc chắn hơn thì có trọng số cao hơn.

## Cài đặt

### 1. Lấy code

Cần [Git LFS](https://git-lfs.com) vì các file CSV được lưu bằng LFS.

```bash
git lfs install
git clone https://github.com/anhviet06/BopBop-DurianSonic.git
cd BopBop-DurianSonic
```

### 2. Lấy mô hình

Mô hình không nằm trong git mà ở mục Releases. Thiếu hai file này, ứng dụng vẫn build được nhưng báo "Chưa có mô hình".

```bash
gh release download model-v1 --dir android/app/src/main/assets/model
```

Trong thư mục phải có `durian_android.mpk` và `durian_android.meta.json`.
SHA-256 của file `.mpk`: `766e993881a3f67a13a1614e45665112d2f9cf738d7758119a2ffa61731a2809`

### 3. Build ứng dụng

Cần: Rust, JDK 21, Android SDK (platform 37.1), NDK 28.2.13676358 và `cargo-ndk`. Trên Windows, chạy `.sh` bằng Git Bash.

```bash
rustup target add aarch64-linux-android x86_64-linux-android
cargo install cargo-ndk --locked

export ANDROID_NDK_HOME="/duong/dan/toi/ndk/28.2.13676358"
bash android/build-native.sh

cd android
sh gradlew assembleDebug
```

APK nằm ở `android/app/build/outputs/apk/debug/app-debug.apk`. Bản debug có thêm bảng chọn âm thanh thử và nút lưu WAV, không dùng để phát hành.

Trong PowerShell, thay `sh gradlew` bằng `.\gradlew.bat`. Nếu Gradle không tìm thấy SDK, tạo `android/local.properties` với dòng `sdk.dir=...`.

### 4. Chạy test

```bash
cargo test --workspace --lib --bins --tests   # Rust
cd android && sh gradlew connectedDebugAndroidTest   # cần máy ảo đang chạy
```

Test trên máy ảo cần dữ liệu thử sinh tại máy, xem mục "Test trên máy ảo" trong [AGENTS.md](AGENTS.md).

## Cấu trúc

| Đường dẫn | Nội dung |
|---|---|
| `src/` | Code gốc DurianSonic: xử lý âm thanh, dữ liệu, huấn luyện |
| `crates/durian-sonic-core/` | Lõi suy luận dùng cho ứng dụng |
| `crates/durian-sonic-android/` | Cầu nối JNI giữa Rust và Kotlin |
| `android/` | Ứng dụng Bộp Bộp (Kotlin, Jetpack Compose) |
| `specs/001-bop-bop/` | Đặc tả và thiết kế ứng dụng |
| `reports/` | Báo cáo từng giai đoạn |
| `data/` | Danh sách bản ghi (CSV), không kèm file âm thanh |

## Dành cho AI agent và người mới vào dự án

Đọc [AGENTS.md](AGENTS.md) trước khi sửa code.

## Nguồn gốc và giấy phép

Dự án phát triển từ [DurianSonic](https://github.com/NQHxDev/DurianSonic) của Nguyễn Quang Hưng, giấy phép MIT, xem [LICENSE](LICENSE). Font Baloo 2 và Be Vietnam Pro dùng giấy phép OFL, nằm ở `android/app/src/main/assets/licenses/`.
