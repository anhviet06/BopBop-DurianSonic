# AGENTS.md: đọc file này trước khi làm việc

Tài liệu cho AI agent và người mới clone dự án. Cập nhật: 2026-12-21. Nếu file này khác với code thì code là chuẩn; hãy sửa lại file này.

## 1. Dự án là gì

**Bộp Bộp** là app Android đoán độ chín sầu riêng từ tiếng gõ vào vỏ. **DurianSonic** là phần lõi Rust bên dưới.

- Người dùng chính: người mua ăn, đứng ở chợ hoặc siêu thị.
- Luồng chính: mở app, bấm "Gõ thử", gõ 5 cú, app tự dừng, hiện kết quả và lời khuyên.
- Chạy offline hoàn toàn. Quyền duy nhất người dùng phải cấp là micro. **Không thêm quyền Internet** nếu chủ dự án chưa duyệt.
- Phát hành bản đầu bằng file APK.
- Giọng văn: thân mật, miền Tây, nhân vật dẫn chuyện là chú Tư (áo bà ba, nón lá, khăn rằn).

### Ba lớp kết quả

| Chỉ số | Tên trong mô hình | Chữ trong app | Ý nghĩa do chủ dự án xác nhận |
|---|---|---|---|
| 0 | `Unripe` | Chưa chín | Chưa ăn được |
| 1 | `Ripe` | Chín | Vừa ăn, nôm na khoảng 90 ngày |
| 2 | `Overripe` | **Già** | Khoảng 100 ngày, bổ ra ăn ngay được. Không có nghĩa là hỏng hay nhão |

Không đổi tên lớp trong mô hình. Tên file hình `chu_tu_chin_qua` là tên cũ của trạng thái "Già". Ngoài 3 lớp, app có trạng thái "Chưa chắc" khi mô hình không đủ chắc chắn.

## 2. Bản đồ code

```
micro -> audio/MicInput -> audio/RealMeasureSource -> CoreEngine (Kotlin)
      -> JNI (crates/durian-sonic-android) -> Analyzer (crates/durian-sonic-core)
      -> decide() theo thresholds.json -> AppViewModel -> Compose UI
```

| Việc cần làm | Xem ở đâu |
|---|---|
| Phát hiện cú gõ, phổ, đặc trưng vật lý | `crates/durian-sonic-core/src/dsp.rs`, `taps.rs` |
| Kiến trúc mô hình | `crates/durian-sonic-core/src/model.rs` |
| Nạp mô hình, dự đoán, gộp cú gõ | `analyzer.rs`, `aggregate.rs`, `meta.rs` (cùng thư mục) |
| Cầu nối Rust và Kotlin | `crates/durian-sonic-android/src/lib.rs`, `android/.../core/CoreEngine.kt` |
| Thu âm, đếm cú, tự dừng | `android/app/src/main/kotlin/com/bopbop/app/audio/` |
| Mọi ngưỡng | `android/app/src/main/assets/thresholds.json` |
| Màn hình | `android/app/src/main/kotlin/com/bopbop/app/ui/` |
| Chữ trong app | `res/values/strings.xml` (Việt), `res/values-en/strings.xml` (Anh) |
| Lịch sử, cài đặt lưu trên máy | `android/app/src/main/kotlin/com/bopbop/app/data/` |
| Công cụ chỉ có ở bản debug | `android/app/src/debug/` |
| Huấn luyện, chia dữ liệu (code gốc) | `src/training/`, `src/dataset.rs` |

Tài liệu nên đọc theo thứ tự: `specs/001-bop-bop/spec.md`, `specs/001-bop-bop/design/THIET-KE.md`, `reports/phase-1c-3-5.md` (báo cáo mới nhất). Các báo cáo cũ hơn là lịch sử. `docs/` mô tả code gốc, có chỗ đã cũ.

## 3. Quy tắc không được phá

1. **Xử lý âm thanh chỉ có một bản dùng cho app: lõi Rust.** Không viết lại bằng Kotlin. Lệch nhỏ sẽ làm kết quả sai mà không báo lỗi.
2. **Lõi phải khớp code gốc.** `dsp.rs` và `model.rs` trong lõi là bản sao có chủ ý từ `src/`. Sửa một bên thì phải chạy test so khớp (`golden_parity`, `core_parity`).
3. **Kết quả cuối lấy từ lõi trên toàn bộ bản ghi.** Bộ đếm trực tiếp chỉ để hiện số và tự dừng.
4. **Dùng `DetectionMode::Strict` trong app.** `OriginalCompat` chỉ để đối chiếu.
5. **mean/std chuẩn hóa phải đi cùng mô hình** trong `.meta.json`. Lõi từ chối meta có mean = 0 và std = 1. `num_parameters = 0` trong meta thật nghĩa là "không ghi", đã được xử lý.
6. **Không loại cú gõ vì âm đanh.** Đó có thể là trái chưa chín.
7. **Kết quả luôn có chữ**, không chỉ màu hay hình. Vùng chạm tối thiểu 48 dp, chữ phóng 200% không bị cắt.
8. **Dữ liệu giả không lẫn dữ liệu thật** và luôn có nhãn "DỮ LIỆU GIẢ". Bản release không chứa nguồn giả.
9. **Không ghi con số 99,1% trong app** hoặc gọi đó là độ chính xác thực tế.
10. **Không commit** mô hình (`*.mpk`), file âm thanh, khóa ký, `android/handoff/`.
11. **Không train lại, đổi nhãn, đổi cách chia dữ liệu** khi chủ dự án chưa duyệt.

## 4. Chuẩn bị máy

Xem README cho các bước cài. Những điểm hay vướng:

- **Git LFS:** CSV trong `data/` dùng LFS. Nếu mở CSV thấy dòng `version https://git-lfs...` thì chạy `git lfs pull`.
- **Mô hình không có trong git.** Tải từ Releases (`model-v1`) vào `android/app/src/main/assets/model/`. Thiếu thì app báo "Chưa có mô hình", test mô hình thật trên PC tự bỏ qua.
- **File `.so` không có trong git.** Phải chạy `android/build-native.sh` trước Gradle, và chạy lại mỗi khi sửa code Rust. Script có đường dẫn NDK mặc định của máy cũ, nên hãy đặt `ANDROID_NDK_HOME`.
- **Windows với toolchain `x86_64-pc-windows-gnu`** cần MinGW-w64 trong PATH, nếu không sẽ lỗi `dlltool.exe not found`. Toolchain MSVC thì cần Visual Studio C++ Build Tools.
- **3 doctest cũ lỗi trên Windows** do dấu `\` trong đường dẫn, có từ trước. Dùng lệnh test bên dưới để bỏ qua doctest.

### Lệnh hay dùng

```bash
cargo test --workspace --lib --bins --tests
cargo test -p durian-sonic-core
cargo test --test real_model_pc -- --nocapture     # cần mô hình
bash android/build-native.sh
cd android && sh gradlew assembleDebug
```

### Test trên máy ảo

Dữ liệu `TEST_ONLY_*` trong `android/app/src/androidTest/assets/` không có trong git, phải sinh trước:

```bash
cargo test --test gen_android_testdata -- --ignored
cargo test --test real_model_pc -- --nocapture
cd android && sh gradlew connectedDebugAndroidTest
```

Máy ảo phải được mở khóa (không đặt PIN), nếu không Gradle có thể treo. Máy đã dùng: Pixel 6, API 37.2, x86_64, trang nhớ 16 KB.

## 5. Tình trạng

`specs/001-bop-bop/tasks.md` chưa được cập nhật dấu hoàn thành. Bảng này là tình trạng đúng:

| Phase | Nội dung | Tình trạng |
|---|---|---|
| 0–2 | Khảo sát, tách lõi, chạy trên máy ảo | Xong |
| 3 | Thu âm, đếm cú, lọc ồn | Xong trên máy ảo, ngưỡng còn tạm |
| 4 | Giao diện, chú Tư | Xong |
| 5 | Lịch sử, phản hồi, tiếng Anh | Xong |
| 1 (phần còn lại) | T1.3–T1.5: đối chiếu WAV thật, hiệu chỉnh ngưỡng | **Chưa, cần WAV** |
| 6 | Điện thoại thật | Chưa |
| 7 | Đóng gói APK phát hành, thử 20–30 trái | Chưa |
| 8 | Giá tham khảo, gửi dữ liệu về | **Khóa**, chờ chủ dự án chốt nguồn giá và server |

Lần chạy gần nhất theo `reports/phase-1c-3-5.md`: 55/55 test trên máy ảo đạt.

## 6. Hạn chế đã biết

**Mô hình và dữ liệu**
- 99,1% là Macro-F1 trên 528 bản ghi nội bộ, mô hình epoch 45. Trong đó 4 lỗi đều thuộc nhóm bản ghi quay màn hình (đúng 4/8); các nguồn khác đúng 520/520. Có khả năng mô hình học cả đặc điểm của nguồn thu.
- Có nhóm file cùng dung lượng nằm ở cả train lẫn test, ví dụ 77 file 122.188 byte. Chưa có WAV để xác nhận có phải bản gần trùng hay không.
- Mã trái `_T<số>` trong tên file bị dùng lại giữa các đợt: 816 trên 2.473 số `_T` xuất hiện ở nhiều ngày thu (ví dụ số 251 và 252 ở cả 27/11 và 14/12/2026), và 560 số gắn với nhiều hơn một nhãn độ chín. Code chia dữ liệu (`extract_physical_fruit_tag` trong `src/dataset.rs`) chỉ lấy phần số để gộp nhóm, nên có thể gộp nhầm các trái khác nhau. Đã đo ngày 21/12/2026 trên `data/metadata_android.csv`.
- Code hiện tại chia ra 530 bản ghi test, còn mô hình được train với 528. Danh sách đúng nằm trong `.meta.json`.
- CSV không ghi giống sầu riêng, cách gõ hay loại điện thoại.

**App**
- Chưa chạy trên âm thanh gõ thật và điện thoại thật.
- Hai cú gõ cách nhau dưới 0,4 giây có thể bị đếm là một. Hướng dẫn trong app chưa nhắc gõ chậm.
- Ngưỡng trong `thresholds.json` đều là tạm.
- Tốc độ và RAM mới đo trên máy ảo, không đại diện cho máy thật.

## 7. Việc nên làm tiếp

1. Thử WAV thật thuộc tập **test** (theo `test_fruit_ids` trong meta) qua code gốc, lõi và app; so với kết quả của máy train. Không dùng file thuộc tập train.
2. Thêm lời nhắc "Gõ chậm, mỗi giây một cú" vào hướng dẫn, cả tiếng Việt và tiếng Anh.
3. Hiệu chỉnh ngưỡng trên tập **validation**, không dùng tập test.
4. Chạy trên điện thoại thật: tốc độ, micro, thư viện arm64.
5. Gõ 20–30 trái mới, bổ ra đối chiếu.

## 8. Cách làm việc với chủ dự án

- Giao tiếp bằng tiếng Việt, ngắn gọn.
- Làm từng phase. Xong thì viết `reports/phase-<tên>.md` rồi **dừng chờ duyệt**.
- Báo cáo ghi đúng sự thật: việc chưa chạy thì ghi "chưa chạy", số đo trên máy ảo thì ghi rõ là máy ảo.
- Mỗi việc một commit. Không push, không cài thêm công cụ nếu chưa được đồng ý.
- Không dùng emoji trong code và tài liệu (theo `.specify/memory/constitution.md`).
