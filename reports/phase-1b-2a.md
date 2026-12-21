# Báo cáo Phase 1b + 2a: Sửa lõi, rồi Android trên máy ảo

## 1. Tóm tắt
- Trạng thái: **ĐẠT** cho 1b (4/4) và 2a (T2.1, T2.2, so khớp trên máy ảo, đo). Chưa làm gì ngoài phạm vi (không Compose, không thu âm, không trọng số thật).
- Lõi nay nhận meta do `pipeline.rs` ghi (lỗi `architecture` đã sửa, test đầu-cuối lỗi trước và qua sau). Thư viện `.so` build cho `x86_64` và `arm64-v8a`, căn trang 16 KB. Trên máy ảo (Android 17, x86_64, trang nhớ 16 KB), 6/6 test qua: số cú gõ trùng PC, đặc trưng lệch tối đa 8,4e-6 (yêu cầu 1e-4), lỗi và panic Rust thành `CoreException`, không văng app.
- Cần biết nhất: (1) mọi con số tốc độ/RAM là **đo trên máy ảo, chỉ để tham khảo**; phân tích 12 cú có trung vị 863 ms và lớn nhất 1.720 ms; (2) `.so` arm64 mới chỉ **build và kiểm tra căn trang**, chưa chạy; (3) so khớp xác suất có **sức kiểm chứng thấp** vì mô hình ngẫu nhiên cho xác suất gần đều (mục 4.3).

## 2. Task
| Task | Trạng thái | Bằng chứng |
|---|---|---|
| 1b.1 lõi nhận cả hai cách viết `architecture` | Xong | commit `be5d9df`, `meta.rs` (`ACCEPTED_ARCHITECTURES`); `pipeline.rs` không sửa |
| 1b.2 test `Analyzer::load` đầu-cuối | Xong; **lỗi trước, qua sau** | commit `5320027` (test lỗi), `be5d9df` (sửa); `tests/core_load_e2e.rs` |
| 1b.3 từ chối `schema_version` lạ; test sai số tham số, thiếu `.mpk` | Xong | `core_load_e2e.rs` (5 test), `meta.rs` (2 test) |
| 1b.4 sửa số "gia" thành 627 | Xong | commit `b2b5e40`; đã đối chiếu CSV: 195 (2026-11-27) + 432 (2026-12-14) = 627 |
| Ghi quyết định mục 8 | Xong | `tasks.md`, `plan.md`, `phase-1a.md` (528/530 = "chờ máy train"); commit `8aa0e2a` |
| T2.1 dự án Android, `.so` hai ABI, căn 16 KB | Xong | commit `1236acc`, `34645f6`; mục 4.1 |
| T2.2 JNI ngoài luồng UI, bắt panic, lỗi rõ ràng | Xong | `crates/durian-sonic-android`, `CoreEngine.kt`; mục 4.3 |
| So khớp trên máy ảo, mô hình TEST_ONLY | Xong | commit `d73ad61`; mục 4.3 |
| Đo máy ảo | Xong (chỉ tham khảo) | mục 4.4 |

## 3. Điều kiện đạt
| Điều kiện | Kết quả thật | Đạt? |
|---|---|---|
| 1b: test e2e lỗi trước sửa, qua sau sửa | Trước: 5/5 lỗi `MetaInvalid("architecture is not mobilenetv4_conv_small")`. Sau: 5/5 qua | Có |
| Cùng số cú gõ trên máy ảo và PC | 5, 3, 12 cú (và số onset 5, 3, 14) trùng; vị trí cú gõ trùng | Có |
| Đặc trưng lệch tối đa 1e-4 | vật lý 8,9e-8; Log-Mel 8,4e-6 | Có |
| Xác suất lệch tối đa 0,01 so với PC | 0,0 (nhưng kiểm chứng yếu, mục 4.3) | Có (có giới hạn) |
| Mô hình ngẫu nhiên không vào APK chính | `unzip -l app-debug.apk` không có `TEST_ONLY`/`.mpk`; chỉ có trong APK test | Có |
| Căn trang 16 KB | mọi đoạn LOAD `Align 0x4000`; `zipalign -c -P 16` OK cả hai `.so`; chạy được trên image 16 KB | Có |

## 4. Test và số đo

### 4.1 Công cụ cài thêm (đều từ nguồn chính thức, không đổi PATH hệ thống)
| Thứ | Phiên bản | Nguồn |
|---|---|---|
| Target Rust | `aarch64-linux-android`, `x86_64-linux-android` | `rustup target add` (rustup 1.29.4, rustc 1.100.1) |
| cargo-ndk | 4.1.2 | `cargo install cargo-ndk --locked` (crates.io), cài ở `D:\Rust\cargo\bin` |
| Crate `jni` | `=0.21.1` (ghim) | crates.io |
| Gradle | 9.9.4 | services.gradle.org; **sha256 khớp** `b2e9488498a2495d12f499d55c9a16fc48b1961ef051d384e13276e333de9f9b`; giải nén `D:\Tools\gradle-9.9.4` |
| Android Gradle Plugin | 9.5.3 (bản ổn định mới nhất trên Google Maven; Kotlin tích hợp sẵn) | dl.google.com |
| androidx.test | runner 1.7.0, ext:junit 1.3.0 | Google Maven |
| NDK / SDK | NDK 28.2.13676358 (đã có), compileSdk 36, minSdk 26, targetSdk 36 | `D:\Android-SDK` |
Gradle cache ở `D:\DevCache\Gradle` (biến `GRADLE_USER_HOME` sẵn có). Biến `ANDROID_NDK_HOME`, `JAVA_HOME` (JDK 21), `PATH` chỉ đặt trong từng lệnh.

Build `.so` (release, `RUSTFLAGS=-C link-arg=-Wl,-z,max-page-size=16384`):
```
cargo ndk -t x86_64 -t arm64-v8a -o android/app/src/main/jniLibs build --release -p durian-sonic-android
```
Thời gian: x86_64 4 phút 30 giây, arm64-v8a 2 phút 57 giây.
| ABI | `.so` (chưa strip) | `.so` trong APK (đã strip) | LOAD `Align` | `zipalign -P 16` |
|---|---|---|---|---|
| x86_64 | 7.531.064 byte | 5.851.736 byte | 0x4000 | OK |
| arm64-v8a | 6.663.984 byte | 4.573.424 byte | 0x4000 | OK |
APK debug (chứa cả hai ABI): **11.326.641 byte (~10,8 MB)**. Chưa dựng APK release. Phụ thuộc thư viện hệ thống: `libdl`, `libm`, `libc`.
Gradle: `./gradlew assembleDebug assembleDebugAndroidTest` → `BUILD SUCCESSFUL in 6m 21s`.

### 4.2 Test phía PC
`cargo test --offline --workspace --lib --bins --tests`: lib 256, bin 2, `core_load_e2e` 5, `core_parity` 2, `integration_test` 3, lõi: 2 (meta) + 1 (golden) + 7 (strict) đều qua; các generator `#[ignore]`. Không thay đổi kết quả test cũ. (Doctest 3 lỗi dấu `\` của Windows vẫn như Phase 1a, không chạy lại.)

### 4.3 Máy ảo: so khớp (MÁY ẢO)
Máy: AVD **`BopBop_Test`** (mới tạo), Pixel 6, Android 17 (API 37.2, `google_apis_ps16k`), **x86_64**, `getconf PAGE_SIZE` = 16384, RAM cấu hình 2 GB, `-no-window -gpu swiftshader_indirect`. Chạy bằng `adb shell am instrument -w -e class com.bopbop.core.CoreParityTest ...`:
```
com.bopbop.core.CoreParityTest:......   Time: 28.19   OK (6 tests)
dsp_parity  worst_physics_abs=8.940697E-8  worst_mel_abs=8.393079E-6
prob_parity worst_abs=0.0  max_distance_from_uniform=0.01741594
version=durian-sonic-android 0.1.0  abi=x86_64, arm64-v8a
```
6 test: nạp thư viện; DSP khớp PC (3 tín hiệu, gồm 44,1 kHz và 48 kHz cần đổi tần số lấy mẫu, và 14 cú bị cắt còn 12); xác suất khớp PC; lỗi → `CoreException` (`EMPTY_AUDIO`, `TOO_SHORT`, `NO_TAPS`, `INVALID_SAMPLE_RATE`, `INVALID_SAMPLES`, `MODEL_LOAD` x2, `META_INVALID`); **panic Rust** → `CoreException("PANIC|...")` rồi engine vẫn phân tích tiếp được; đo.
**Giới hạn:** mô hình TEST_ONLY là khởi tạo ngẫu nhiên, BatchNorm kéo xác suất về gần 1/3 (độ lệch tối đa khỏi đều 0,017), nên "lệch 0,0 ≤ 0,01" chứng minh được **đường nạp trọng số và tính toán chạy đúng**, nhưng không phân biệt được mô hình đúng với mô hình sai nhẹ. Bằng chứng mạnh là khớp Log-Mel và đặc trưng. Mô hình thật sẽ kiểm lại ở Phase 1 (chuẩn WAV) và Phase 6 (máy thật). Mình đã bỏ kiểm tra "xác suất phải phân tán" vì không khả thi với mô hình ngẫu nhiên.
Chạy luồng: `CoreEngine` dùng một luồng nền riêng (`bopbop-core`), có `check` từ chối chạy trên luồng UI; mọi API trả `Future`.

### 4.4 Máy ảo: đo (CHỈ THAM KHẢO, x86_64 trên máy ảo, không đại diện máy thật)
```
bench={"abi":"x86_64","is_emulator":true,
 "load_ms_each":[76.6, 16.5, 8.5],
 "analyze12_ms_median":862.7,"analyze12_ms_max":1720.0,"analyze12_ms_min":349.2,
 "rust_ms_median":861.7,"rust_ms_max":1701.3,
 "vmrss_kb_after_load":164460,"vmrss_kb_after_analyze":190084,"vmhwm_kb_peak":203308,"native_heap_kb":19322}
```
- Nạp mô hình: lần đầu 76,6 ms (các lần sau 16,5 và 8,5 ms do cache).
- Phân tích 12 cú (tín hiệu 48 kHz, 8 s, gồm đổi tần số lấy mẫu), 20 lần: trung vị **863 ms**, lớn nhất **1.720 ms**, nhỏ nhất 349 ms. Gần như toàn bộ thời gian nằm trong Rust (861,7 ms).
- RAM tiến trình: 160 MB sau nạp, 190 MB sau phân tích, đỉnh **203 MB** (VmHWM).
- Biến động lớn (349 đến 1.720 ms) là do máy ảo dùng chung CPU với PC; không dùng để kết luận SC-01 (≤ 2 giây). Mục đó chỉ kết luận trên máy thật ở Phase 6. Đây cũng là tín hiệu rủi ro: lớn nhất đã sát 2 giây ngay trên PC mạnh.
- **Chưa đo:** arm64 (chưa chạy), APK release, nhiệt độ/điện, CPU thật.

## 5. Thay đổi
- Lõi: `meta.rs` (nhận hai cách viết architecture, kiểm `schema_version` = 2, thêm 2 test).
- Mới: `crates/durian-sonic-android/` (cdylib, `jni =0.21.1`, serde_json); `android/` (Gradle 9.9.4 wrapper, AGP 9.5.3, `MainActivity` tối thiểu, `CoreEngine`, `NativeCore`, `CoreException`, androidTest); `tests/core_load_e2e.rs`, `tests/gen_android_testdata.rs`; `Cargo.toml` (thêm member), `Cargo.lock`.
- Không commit (git-ignore): `android/app/src/main/jniLibs/` (`.so` sinh ra), `android/app/src/androidTest/assets/TEST_ONLY_*` (mô hình ngẫu nhiên 11 MB, tín hiệu, kết quả PC), `local.properties`, `build/`. Tái tạo: `cargo test --offline --test gen_android_testdata -- --ignored`, rồi `cargo ndk ...`, rồi Gradle. **Mỗi lần sinh lại là một mô hình ngẫu nhiên khác**; file kỳ vọng sinh cùng lúc nên luôn khớp nhau.
- Ngoài repo: `D:\Tools\gradle-9.9.4`, AVD mới `BopBop_Test` (`D:\.android\avd`), Gradle cache `D:\DevCache\Gradle`.
- Manifest: **không có quyền nào** (micro sẽ thêm ở Phase 3, Internet không trước Phase 8).

## 6. Khác với kế hoạch hoặc spec
- **AVD `Pixel_6` có sẵn bị khóa bằng PIN:** người dùng 0 ở trạng thái `RUNNING_LOCKED`, ứng dụng không khởi động được (`Package com.bopbop.app is not encryption aware!`). Mình **không xóa dữ liệu** của nó mà tạo AVD mới `BopBop_Test` từ cùng system image. Bạn đã báo PIN là toàn số 0 nhưng chưa cần dùng. Nếu muốn dùng `Pixel_6`, mình sẽ mở khóa bằng PIN đó khi bạn đồng ý rõ.
- **`gradlew connectedDebugAndroidTest` treo** (chờ vô hạn) khi gặp AVD bị khóa; mình dừng tác vụ đó. Kết quả ở mục 4.3 chạy bằng `adb shell am instrument` trên AVD mới, **chưa chạy lại qua Gradle**. Chạy qua Gradle trên `BopBop_Test` là việc nhỏ còn lại.
- `MainActivity` là `Activity` thường, chưa Jetpack Compose (spec/prompt yêu cầu Compose từ Phase 4; không cần cho 2a). Chưa có màn hình chọn WAV (T2.3), chưa làm theo phạm vi 2a.
- Android 17 / API 37.2 là bản duy nhất có sẵn (compileSdk 36, minSdk 26 chưa thử trên máy Android thấp hơn).
- AGP 9.5.3 + Gradle 9.9.4 mới hơn kiến thức của mình lúc viết; build hiện OK nên giữ nguyên.

## 7. Lỗi còn lại và rủi ro
- **CAO (từ Phase 1a, chưa đổi):** ba vấn đề dữ liệu chờ người giữ dữ liệu: tính hợp lệ mã `_T`, file trùng, nhãn "gia" (627 file). Chưa dùng 99,1% ở đâu.
- Cao: chưa có trọng số và WAV thật → chưa so khớp mô hình thật (T1.3–T1.5), mọi kết quả ở đây chỉ chứng minh đường truyền.
- Trung bình: thời gian phân tích 12 cú trên máy ảo đã tới 1,7 s (lớn nhất). Nếu máy thật chậm hơn thì vượt 2 giây. Hướng giảm (cần duyệt, chưa làm): chạy lô theo cú, giảm số cú từ 12 xuống ít hơn, hoặc kiểm tra đa luồng của backend `flex`.
- Trung bình: `.so` arm64 chưa chạy (máy ảo là x86_64). Có thể có lỗi chỉ xuất hiện trên arm64 (ví dụ SIMD). Cần chạy ở Phase 6 hoặc thử image arm64 (chậm).
- Trung bình: RAM đỉnh 203 MB; chưa biết giới hạn trên máy yếu.
- Trung bình (R4, chờ WAV thật): bộ phát hiện cú gõ coi nhiễu là cú gõ; thêm cổng lọc nhiễu vào `Strict` sau khi có WAV.
- Thấp: `Pixel_6` bị khóa; Gradle test treo khi không có thiết bị mở khóa; cảnh báo `to_vec` cũ của Burn; HAL cảm biến/NFC của image 17 lặp lỗi trong log (không ảnh hưởng test).
- Thấp: kích thước `.so` lớn (4,6 đến 5,9 MB sau strip) do Burn; chưa tối ưu (LTO, `opt-level=s`).

## 8. Câu hỏi cần quyết định
1. **Mở khóa `Pixel_6` bằng PIN 0 hay dùng `BopBop_Test`?** Đề xuất: dùng `BopBop_Test` cho test tự động (không bị khóa), giữ nguyên `Pixel_6` của bạn.
2. **Tốc độ:** nếu máy thật cũng gần 2 giây, bạn muốn thử cách nào trước (đa luồng, giảm số cú, tối ưu build)? Đề xuất: đo máy thật trước ở Phase 6, đừng tối ưu sớm; nhưng ghi vào rủi ro.
3. **Image arm64 trên PC:** thử chạy `.so` arm64 qua image `arm64-v8a` (rất chậm) hay chờ máy thật? Đề xuất: chờ máy thật.
4. **Chạy test qua Gradle** (`connectedDebugAndroidTest`) trên `BopBop_Test` và đóng việc này ở đầu phase sau? Đề xuất: có, chỉ mất vài phút.

## 9. Đề xuất phase sau
DỪNG theo yêu cầu. Khi bạn duyệt: (a) T2.3 màn hình thử nghiệm chọn WAV (cần WAV hoặc dùng tín hiệu tổng hợp); (b) T2.5 phần còn lại (APK release, thêm số đo); (c) vẫn chờ `durian_android.mpk` + `.meta.json` + `sound_android/` cho T1.3–T1.5, và trả lời ba vấn đề dữ liệu. Phase 3 (thu âm) có thể bắt đầu song song vì không cần mô hình thật, nhưng bộ đếm cú gõ cần cổng lọc nhiễu nên nên có WAV thật trước.
