# Báo cáo Phase 0: Khảo sát và lập kế hoạch

## 1. Tóm tắt
- Trạng thái: **BỊ CHẶN (một phần)**. Khảo sát code, dữ liệu và môi trường đã xong. Ba thứ chưa có: `specs/001-bop-bop/spec.md`, file trọng số và file âm thanh.
- Không có file spec trên ổ D, nên chưa đối chiếu được yêu cầu sản phẩm. `plan.md` và `tasks.md` chỉ dựa trên prompt và code, ghi là "nháp".
- Quan trọng nhất: repo **chưa có code suy luận** (Phase 4 mới chỉ là tài liệu). Repo cũng **không có trọng số huấn luyện và không có WAV** trên ổ D. Không có hai thứ này thì không làm được T1.3, T1.4 và T2.4. Không có điện thoại nối máy và chưa cài target Rust cho Android.

## 2. Task
| Task | Trạng thái | Bằng chứng |
|---|---|---|
| T0.1 Cấu trúc, phiên bản, dependency | Xong | Mục 4.1 |
| T0.2 Luồng WAV → kết quả | Xong (đối chiếu mục 2 của prompt ở 4.2) | `src/dsp.rs`, `src/training/extraction.rs`, `src/training/aggregation.rs`, `src/model.rs` |
| T0.3 Trọng số | **BỊ CHẶN**: không có file | Mục 4.3 |
| T0.4 Dữ liệu | Một phần: có CSV, không có WAV | Mục 4.4 |
| T0.5 Môi trường | Xong | Mục 4.5 |
| T0.6 plan.md, tasks.md | Xong bản nháp, thiếu spec | `specs/001-bop-bop/plan.md`, `tasks.md` |

## 3. Điều kiện đạt
| Điều kiện | Kết quả thật | Đạt? |
|---|---|---|
| Có đủ câu trả lời | Thiếu: spec, trọng số, WAV, điện thoại | Không |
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
- Tài liệu doc của `model.rs` ghi "~408K tham số", lệch với "2,5–3,2 triệu" ở prompt và ở docs sau. Chưa đo thật vì không có `.mpk`.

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
| MobileNetV4-Conv-Small, 4 dải tần, vật lý 4→32, 3 lớp | có | có | `pooling freq_preserve`, `freq_bands=4`, `head_proj_dim=128`. **Chưa kiểm chứng "4→32"**, cần đọc `AcousticFusionHead` kỹ hơn |
| Gộp bằng entropy | có | có | khớp |
| Tối đa 12 cú, fallback khi không có cú | không nhắc | **có** | Khác prompt. Phase 1 cần quyết định: app có nên cho "không có cú gõ" chạy ra kết quả không? (xem câu hỏi 2) |
| Z-score theo thống kê train | không nhắc | có | **Thống kê này phải đi kèm trọng số**. `save_bundle` hiện ghi mean=0, std=1 (giá trị giữ chỗ) → xem rủi ro R3 |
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
| Android SDK | `D:\Android-SDK` (ANDROID_HOME đặt đúng). Platform 34, 35, 36, 37.0; build-tools 35.0.0, 36.0.0; cmake 3.22.1 |
| NDK | 28.2.13676358 và 30.0.16248370. `ANDROID_NDK_HOME` chưa đặt |
| Android Studio | `D:\Android` (có `studio64.exe`) |
| Java | `JAVA_HOME` = JDK 21; `java` trên PATH là JDK 25. Dùng JDK 21 cho Gradle |
| Target Rust Android | **Chưa cài** (liệt kê có sẵn nhưng không có mục "installed" cho android) |
| cargo-ndk | **Chưa cài** |
| Gradle | Chưa thấy trên PATH (dùng wrapper của dự án mới) |
| Điện thoại | `adb devices`: **không có thiết bị**. Có system-image Android 37.2 để dùng máy ảo |
| Ổ D trống | ~99,8 GB. CARGO_HOME/RUSTUP_HOME đều ở `D:\Rust` |
- Toolchain là `windows-gnu`. Dùng được cho cross-compile Android, nhưng chưa thử.

## 5. Thay đổi
- Thêm: `reports/phase-0.md`, `specs/001-bop-bop/plan.md`, `specs/001-bop-bop/tasks.md`. Tạo nhánh `feat/bop-bop-android`. Không sửa, xóa file có sẵn. Không thêm dependency.

## 6. Khác với kế hoạch hoặc spec
- **Không có `specs/001-bop-bop/spec.md`** (thư mục `specs/` chỉ có 001–005 của giai đoạn huấn luyện). Mình không tự viết spec. Các mục FR/SC/US không đối chiếu được.
- Tên thư mục `specs/001-phase1-data-config` trùng số `001` với `001-bop-bop`. Không ảnh hưởng chức năng nhưng dễ nhầm.
- 528 bản ghi so với 3.525 (mục 4.4). Tham số: 408K trong doc so với 2,5–3,2 triệu.

## 7. Lỗi còn lại và rủi ro
- R1 (cao): không có trọng số và WAV, nên không có chuẩn đối chiếu, các phase 1, 2 bị chặn.
- R2 (cao): `flex` backend của Burn 0.22 trên Android arm64 chưa thử. Có thể chậm hoặc lỗi biên dịch. Đây là rủi ro lớn nhất của Phase 2.
- R3 (cao): thống kê chuẩn hóa kênh (mean/std của train) có thể không được lưu cùng `.mpk` (bundle ghi 0/1). Thiếu nó thì kết quả trên app lệch. Cần kiểm tra khi có file.
- R4 (trung bình): bộ phát hiện cú gõ có fallback và giới hạn 12 cú. Hành vi với tiếng ồn, tiếng nói, im lặng chưa rõ. Phải kiểm ở T1.2.
- R5 (trung bình): model huấn luyện trên điện thoại cụ thể. Chưa kiểm chứng trên trái mới và máy khác.
- R6 (thấp): nhiều crate có thể không build trên Android (wgpu). Giải pháp: crate lõi tắt `wgpu`.
- R7 (thấp): trang nhớ 16 KB cần NDK r28+ hoặc cờ liên kết. NDK 28.2 đã có.

## 8. Câu hỏi cần quyết định
1. **Spec ở đâu?** (a) Bạn đặt `spec.md` vào `D:\DurianSonic\specs\001-bop-bop\`; (b) bạn dán nội dung để mình lưu lại; (c) mình viết spec nháp từ prompt để bạn duyệt. Đề xuất (a) hoặc (b).
2. **Trọng số ở đâu?** Cần `durian_android.mpk` + `.meta.json` đúng bản 99,1%. Nếu chưa có, bạn muốn train lại không? (Prompt cấm tự train khi chưa duyệt.) Đề xuất: tìm lại file, nếu mất thì bạn duyệt riêng một việc train.
3. **WAV ở đâu?** Cần `sound_android/` (ít nhất val + 15 file chuẩn). Đề xuất: bạn chép vào `D:\DurianSonic\data\sound_android\`.
4. **Điện thoại thật:** bạn nối máy và bật gỡ lỗi USB, hay tạm dùng máy ảo x86_64? Đề xuất: nối máy thật (đo thời gian trên máy ảo không có ý nghĩa).
5. **Trường hợp không phát hiện cú gõ:** app nên báo lỗi hay vẫn dùng khung ồn nhất như code gốc? Đề xuất: báo lỗi "chưa nghe thấy tiếng gõ" (khác code gốc nên cần bạn duyệt).
6. **Con số 528:** từ đâu? Đề xuất: bạn cho biết, để mình ghi đúng cỡ mẫu khi báo cáo.

## 9. Đề xuất phase sau
Chỉ làm Phase 1 khi có câu trả lời cho câu 1–3. Nếu chưa có trọng số/WAV, Phase 1 vẫn làm được T1.1 và T1.2 (tách crate, API, test với tín hiệu tổng hợp, chưa so với chuẩn). Mình đề xuất duyệt theo hướng này nhưng T1.3–T1.5 vẫn dừng đến khi đủ dữ liệu. Việc nhỏ có thể làm song song: `rustup target add aarch64-linux-android x86_64-linux-android` và cài `cargo-ndk` (cần bạn đồng ý vì tải về).
