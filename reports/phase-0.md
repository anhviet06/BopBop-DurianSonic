# Báo cáo Phase 0: Khảo sát và lập kế hoạch

## 1. Tóm tắt
- Trạng thái: **ĐẠT MỘT PHẦN**. Khảo sát code, dữ liệu, môi trường máy ảo và spec đã xong (cập nhật theo prompt dùng máy ảo và spec đã có). Còn thiếu: file trọng số và file âm thanh.
- Spec đã đọc, không mâu thuẫn trực tiếp với prompt (mục 6 liệt kê điểm cần lưu ý). `plan.md` và `tasks.md` đã viết lại theo prompt mới (Phase 0–8).
- Quan trọng nhất: repo **chưa có code suy luận** (Phase 4 cũ mới chỉ là tài liệu) và **không có trọng số huấn luyện, không có WAV** trên ổ D. Không có hai thứ này thì không làm được T1.3, T1.4 và T2.4. Máy ảo `Pixel_6` (x86_64) đã có và chạy được; chưa cài target Rust cho Android.

## 2. Task
| Task | Trạng thái | Bằng chứng |
|---|---|---|
| T0.1 Cấu trúc, phiên bản, dependency | Xong | Mục 4.1 |
| T0.2 Luồng WAV → kết quả | Xong (đối chiếu mục 2 của prompt ở 4.2) | `src/dsp.rs`, `src/training/extraction.rs`, `src/training/aggregation.rs`, `src/model.rs` |
| T0.3 Trọng số | **BỊ CHẶN**: không có file | Mục 4.3 |
| T0.4 Dữ liệu | Một phần: có CSV, không có WAV | Mục 4.4 |
| T0.5 Môi trường (máy ảo) | Xong | Mục 4.5 |
| T0.6 plan.md, tasks.md | Xong, theo spec và prompt mới | `specs/001-bop-bop/plan.md`, `tasks.md` |

## 3. Điều kiện đạt
| Điều kiện | Kết quả thật | Đạt? |
|---|---|---|
| Có đủ câu trả lời | Thiếu: trọng số, WAV (T0.3, một phần T0.4). Spec và máy ảo đã có | Một phần |
| Có danh sách rủi ro | Mục 7 | Có |
| Code gốc chưa bị sửa | Chỉ thêm `reports/`, `specs/001-bop-bop/` trên nhánh `feat/bop-bop-android`. Chưa chạy build nào, nên `target/` không đổi | Có |

## 4. Kết quả khảo sát

### 4.1 Dự án (T0.1)
- Thư mục: `D:\DurianSonic`, nhánh `main` đồng bộ với origin. Đã tạo nhánh `feat/bop-bop-android`.
- Một crate duy nhất `durian-sonic` (lib + bin). Rust `rustc 1.100.1`, toolchain `stable-x86_64-pc-windows-gnu`, edition 2021.
- Burn **0.22.1**, `default-features = false`, features: `std, optim, wgpu, flex, autodiff, store`.
- Backend suy luận/huấn luyện: `Device::flex()` (CPU). Có thử `wgpu` khi train, rồi lùi về flex (`src/main.rs:394-433`). Chỉ `flex` phù hợp cho app.
- Dependency khó cho Android:
  - `burn` feature `wgpu` kéo theo wgpu/naga: nặng, không cần cho app. Cần tắt khi tách crate lõi.
  - `symphonia` giải mã m4a/aac: không cần cho app (app đưa PCM).
  - `clap`, `csv`, `criterion`, bộ vẽ PNG/SVG trong `training/visualization`: thuộc phần train.
  - `rubato 5.1.1`, `realfft`, `ndarray`: Rust thuần, dự kiến biên dịch được. **Chưa thử**.
- Chưa chạy `cargo build` hay `cargo test`.
- **Sửa theo chủ dự án (Phase 1a):** "408K" là ghi chú cũ ở đầu `model.rs`; test yêu cầu 2,5–3,2 triệu. Số đo thật của kiến trúc gốc: **2.752.835 tham số**, file `.mpk` FP32 khoảng 11,0 MB (xem `reports/phase-1a.md`).

### 4.2 Luồng thật (T0.2)
```
WAV/PCM
 → dsp::decode_audio_to_mono / resample_mono (dsp.rs:116, :45) → mono 22.050 Hz
 → dsp::detect_onset_centers (dsp.rs:433), ngưỡng 0.25, khoảng cách tối thiểu 0.4 s
 → training::extraction::extract_tap_samples_from_waveform (extraction.rs:55)
     · giữ tối đa 12 đỉnh có RMS cao nhất
     · không có đỉnh nào → dùng khung RMS lớn nhất (không báo lỗi)
     · cửa sổ 0,8 s, trước onset 0,1 s
     · mỗi cú: log-Mel (n_fft 1024, hop 128, 128 mel, 50–8000 Hz, top_db 80)
       → build_3ch_spectrogram (gốc, Δ, ΔΔ) → normalize_3ch_spectrogram (mean/std của tập train)
       + extract_physics_features (4 số)
 → model::DurianMobileNetV4::forward_proba(mel [N,3,128,128], phys [N,4]) → softmax 3 lớp
 → training::aggregation::aggregate_recording_probabilities
     α = clamp(1 − H/ln3, 0, 1); P = Σ α·P_k / Σ α
```
Đối chiếu với mục 2 của prompt:
| Mục | Prompt | Code | Ghi chú |
|---|---|---|---|
| 22,05 kHz, 0,8 s | có | có | khớp |
| Log-Mel 128×128, 3 kênh, 4 đặc trưng vật lý | có | có | khớp |
| MobileNetV4-Conv-Small, 4 dải tần, vật lý 4→32, 3 lớp | có | có | `pooling freq_preserve`, `freq_bands=4`, `head_proj_dim=128`. **Đã xác nhận**: `AcousticFusionHead::new` có `Linear(4 → 32)` + LayerNorm + ReLU |
| Gộp bằng entropy | có | có | khớp |
| Tối đa 12 cú, fallback khi không có cú | không nhắc | **có** | Khác prompt. Phase 1 cần quyết định: app có nên cho "không có cú gõ" chạy ra kết quả không? (xem câu hỏi 2) |
| Z-score theo thống kê train | không nhắc | có | **Sửa theo chủ dự án:** `training/pipeline.rs` ghi mean/std thật vào `.meta.json`; chỉ `save_bundle` ghi 0/1. App chỉ dùng meta từ pipeline và từ chối meta mean=0, std=1 (đã cài ở core, Phase 1a). R3 hạ xuống trung bình |
| Số tham số, dưới 20 MB | có | cấu hình `max_model_size_bytes = 20_000_000` | chưa đo |
| Macro-F1 99,1% / 528 bản ghi Android | có | **Không khớp dữ liệu**: CSV Android có 3.525 bản ghi | Không tìm thấy 528 ở đâu. Không đưa vào app (đúng prompt) |

Lưu ý lớn: **không có đường code suy luận** (`src/inference.rs`, `src/ffi.rs` chưa tồn tại). Phần tiền xử lý nằm trong `training::extraction`, gắn chặt với `TapSample` của train.

### 4.3 Trọng số (T0.3) — BỊ CHẶN
- Tìm `*.mpk`, `*.burnpack`, `*.safetensors` trên D (độ sâu 3, bỏ qua thư mục SDK/hệ thống): **không thấy**. Không có `artifacts/`, không có `pretrained/` (cả hai bị `.gitignore`).
- Định dạng theo code: `save_mpk` ghi `.mpk` (Burn record) và `save_bundle` ghi thêm `.meta.json` (schema_version 2). Cần xác nhận kiểu số (FP32?) khi có file.
- Chưa nạp thử được. Cần người dùng cung cấp `durian_android.mpk` + `.meta.json`, đúng bản cho kết quả 99,1%.

### 4.4 Dữ liệu (T0.4)
- **WAV/M4A không có trên D**. `data/` chỉ có hai CSV. Code mong đợi `data/sound_android/` và `data/sound_iphone/` (không tồn tại). Thư mục `D:\dataset` là ảnh không liên quan.
- Android (`metadata_android.csv`): 3.525 bản ghi, 3.513 `fruit_id` khác nhau, WAV. Unripe 2.009, Ripe 838, Overripe 678. Mỗi `fruit_id` có 1–3 bản ghi. Ngày ghi 2025-09-06 → 2025-10-07, rồi 2026-11-27/28 và 2026-12-14 (đợt thêm sau).
- iPhone: 281 bản ghi, 175 `fruit_id`, M4A. Unripe 171, Ripe 66, Overripe 44.
- Chia train/val/test: 70/15/15, seed 42, theo trái, phân tầng theo (nguồn, lớp hiếm nhất), hợp nhất `fruit_id` trùng và thẻ `_T<số>` (`dataset.rs:306`). **Số bản ghi mỗi tập chưa tính** (cần chạy code, chưa chạy).
- Giống, buổi thu, loại điện thoại: **không có** trong CSV (chỉ có tên file gốc dạng `IM_CA_UN_1.wav` và ngày giờ). Cách gán nhãn: cột `ripeness` trong CSV; cách xác định nhãn (bổ trái hay cảm quan) **không có tài liệu**.
- Con số 528 bản ghi ở prompt chưa khớp với 3.525. Có thể 528 là tập test của một bản chia cũ. Cần người dùng xác nhận.

### 4.5 Môi trường (T0.5)
| Mục | Kết quả |
|---|---|
| Android Studio | `D:\Android` (có `studio64.exe`) |
| Android SDK | `D:\Android-SDK` (ANDROID_HOME đúng). Platform 34, 35, 36, 37.0; build-tools 35.0.0, 36.0.0; cmake 3.22.1 |
| NDK | 28.2.13676358 và 30.0.16248370. `ANDROID_NDK_HOME` chưa đặt. Cả hai hỗ trợ trang nhớ 16 KB (r28+) |
| Java | `JAVA_HOME` = JDK 21; `java` trên PATH là JDK 25. Dùng JDK 21 cho Gradle |
| Target Rust Android | **Chưa cài** (`rustup target list --installed` chỉ có `x86_64-pc-windows-gnu`) |
| cargo-ndk | **Chưa cài**. Gradle wrapper sẽ có khi tạo dự án Android |
| Máy tính | AMD Ryzen 5 6600H (x86_64) → máy ảo chạy ABI `x86_64`. WHPX dùng được (`emulator-check accel`: "WHPX(10.0.26300) is installed and usable") |
| System image đã cài | `android-37.2` `google_apis_ps16k` x86_64 (không có Play) và `google_apis_playstore_ps16k` x86_64. Cả hai là **trang nhớ 16 KB** |
| Máy ảo đang có | 1 AVD: `Pixel_6` (`D:\.android\avd`), Android API 37.2, x86_64, RAM 2 GB, 4 nhân, `hw.audioInput=yes` (có micro ảo). Chưa khởi động thử |
| Không có sẵn | Image `arm64-v8a`. Máy ảo Intel/AMD không chạy arm64 → `arm64-v8a` chỉ build `.so` để kiểm tra biên dịch, không chạy được ở Phase 0–5 |
| Máy thật | Không cần đến Phase 6. `adb devices` hiện không có thiết bị |
| Ổ D trống | ~99,8 GB. CARGO_HOME/RUSTUP_HOME ở `D:\Rust` |
- Không cần tạo máy ảo mới. Nếu cần máy ảo thứ hai (ví dụ Android 14 cho minSdk): Android Studio → Device Manager → Create Device → chọn image x86_64 đã tải.
- Chưa dùng `emulator`/`adb` để chạy thật, nên chưa biết app chạy trên máy ảo có RAM 2 GB đủ không.

## 5. Thay đổi
- Thêm: `reports/phase-0.md`, `specs/001-bop-bop/plan.md`, `specs/001-bop-bop/tasks.md`. Tạo nhánh `feat/bop-bop-android`. Không sửa, xóa file có sẵn. Không thêm dependency.

## 6. Khác với kế hoạch hoặc spec
Đã đọc `spec.md` (bản nháp, 2026-12-21). Không có mâu thuẫn trực tiếp với prompt. Điểm cần lưu ý:
- **Chỗ lệch giữa code/tài liệu cũ và spec:** `docs/phases/PHASE_4` đề xuất tối thiểu 3 cú gõ và chỉ áp ngưỡng cho lớp Ripe; spec đề xuất 5 cú và "Chưa chắc" áp cho mọi lớp (US1.4). Theo prompt, chốt ở T1.5 bằng validation.
- **FR-06 / mục 10.1:** spec yêu cầu ghi "đã thử trên giống nào" nhưng CSV **không có cột giống**. Không biết điền gì cho tới khi bạn trả lời.
- **FR-01 (tay, cán dao, que gỗ):** dữ liệu không ghi cách gõ nên không kiểm chứng được app hoạt động với cả ba.
- **FR-04, SC-03:** "khớp mô hình gốc / 100%" cần trọng số và WAV mới kiểm được. Prompt dùng sai số xác suất 0,001 trên máy tính và 0,01 trên máy ảo; spec không nêu số.
- **SC-01 (≤ 2 giây):** đo trên máy ảo chỉ để tham khảo; kết luận ở Phase 6.
- **US3.4, US4:** cần mạng; prompt khóa tới Phase 8 và không khai quyền Internet trước đó. Phù hợp.
- Phase 8 trong prompt mới (trước là 7) tương ứng phần giá/gửi dữ liệu của spec.
- Tên thư mục `specs/001-phase1-data-config` trùng số `001` với `001-bop-bop`. Không ảnh hưởng chức năng.
- 528 bản ghi so với 3.525 (mục 4.4). Tham số: 408K trong doc so với 2,5–3,2 triệu.

## 7. Lỗi còn lại và rủi ro
- R1 (cao): không có trọng số và WAV, nên không có chuẩn đối chiếu, các phase 1, 2 bị chặn.
- R2 (cao): `flex` backend của Burn 0.22 trên Android arm64 chưa thử. Có thể chậm hoặc lỗi biên dịch. Đây là rủi ro lớn nhất của Phase 2.
- R3 (trung bình, đã giảm): thống kê chuẩn hóa. Pipeline ghi mean/std thật; core từ chối meta giữ chỗ 0/1. Vẫn cần kiểm tra `.meta.json` thật khi có file.
- R4 (trung bình): bộ phát hiện cú gõ có fallback và giới hạn 12 cú. Hành vi với tiếng ồn, tiếng nói, im lặng chưa rõ. Phải kiểm ở T1.2.
- R5 (trung bình): model huấn luyện trên điện thoại cụ thể. Chưa kiểm chứng trên trái mới và máy khác.
- R8 (trung bình): máy ảo x86_64 không phản ánh tốc độ arm64 và micro thật; con số SC-01 chỉ kết luận được ở Phase 6. Thư viện arm64 chưa chạy thử được tới đó.
- R9 (thấp): máy ảo `Pixel_6` chỉ có 2 GB RAM; mô hình + Burn có thể thiếu RAM. Đo ở T2.5.
- R6 (thấp): nhiều crate có thể không build trên Android (wgpu). Giải pháp: crate lõi tắt `wgpu`.
- R7 (thấp): trang nhớ 16 KB cần NDK r28+ hoặc cờ liên kết. NDK 28.2 đã có.

## 8. Câu hỏi cần quyết định
1. **Trọng số ở đâu?** Cần `durian_android.mpk` + `.meta.json` đúng bản 99,1%. Nếu mất, train lại cần bạn duyệt riêng. Đề xuất: bạn tìm lại file và chép vào `D:\DurianSonic\artifacts\`.
2. **WAV ở đâu?** Cần `data\sound_android\` (ít nhất tập validation và ≥5 file mỗi lớp). Đề xuất: chép nguyên thư mục.
3. **Spec mục 10:** hai giống chính là gì (cũng để điền FR-06)? Cú gõ tối thiểu: 5 như spec hay 3 như tài liệu cũ? Đề xuất: chốt ở T1.5 theo validation.
4. **Không phát hiện cú gõ:** app báo lỗi "chưa nghe thấy tiếng gõ" (khác code gốc, dùng khung to nhất) hay giữ như gốc? Đề xuất: báo lỗi.
5. **Con số 528 bản ghi:** từ đâu? Đề xuất: bạn cho biết để ghi đúng cỡ mẫu.
6. **Cài công cụ (cần tải về):** `rustup target add aarch64-linux-android x86_64-linux-android` và `cargo install cargo-ndk`. Đề xuất: đồng ý, đặt ở `D:\Rust`.

## 9. Đề xuất phase sau
Phase 1 vẫn làm được T1.1 và T1.2 (tách crate, API, test bằng tín hiệu tổng hợp). T1.3–T1.5 chờ trọng số và WAV (câu 1–2). Câu 6 cần cho Phase 2. Bạn nhắn `DUYỆT PHASE 1` khi sẵn sàng.
