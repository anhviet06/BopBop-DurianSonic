# Kế hoạch "Bộp Bộp" (v2, theo prompt dùng máy ảo)

Căn cứ: `spec.md` (nháp 2026-12-21) và `reports/phase-0.md`. Chưa kiểm chứng trên trọng số/WAV vì chưa có.

## Kiến trúc
- `durian-sonic-core` (crate Rust mới, Phase 1): DSP + mô hình + gộp entropy, backend Burn `flex` (CPU), không wgpu/symphonia/clap/csv/train. Crate gốc phụ thuộc lại để train/CLI vẫn build.
- `durian-sonic-android` (cdylib, Phase 2): lớp JNI mỏng, bắt panic, trả lỗi về Kotlin.
- Kotlin + Jetpack Compose, một Activity, minSdk 26. Trọng số + `.meta.json` (kèm mean/std chuẩn hóa) trong assets.
- API lõi dự kiến: `analyze(pcm, sample_rate) -> Result<Analysis, AnalysisError>` (số cú hợp lệ, xác suất từng cú và cả trái, entropy; lỗi: rỗng, quá ngắn, không có cú gõ, tần số lấy mẫu sai).

## Máy thử
- Phase 0–5: máy ảo `Pixel_6` (Android 37.2, x86_64, 16 KB, RAM 2 GB, micro ảo bật). Số đo trên máy ảo ghi "đo trên máy ảo", không dùng kết luận.
- ABI: build cả `x86_64` (chạy được) và `arm64-v8a` (chỉ kiểm tra biên dịch tới Phase 6). 16 KB page: NDK 28.2.
- Phase 6: máy thật, hỏi người dùng tên máy/Android và hướng dẫn bật gỡ lỗi USB.

## Dữ liệu cần để tiếp tục
`durian_android.mpk` + `.meta.json`; `data/sound_android/` (≥5 WAV/lớp cho chuẩn, tập validation cho hiệu chỉnh).

## Môi trường cần thêm
Target Rust `aarch64-linux-android`, `x86_64-linux-android`; `cargo-ndk`; đặt `ANDROID_NDK_HOME` = NDK 28.2; Gradle dùng JDK 21.

## Rủi ro chính
Burn `flex` trên Android (tốc độ, biên dịch); thống kê chuẩn hóa không đi cùng trọng số; hành vi bộ phát hiện cú gõ khi ồn/im lặng; máy ảo 2 GB RAM; arm64 không chạy thử được trước Phase 6.

## Cách build trên máy này (không đổi PATH hệ thống)
Toolchain Rust là `stable-x86_64-pc-windows-gnu` và cần MinGW-w64 (winlibs gcc 16.2.0, giải nén ở `D:\Tools\mingw-extract`). Chỉ thêm vào PATH của phiên làm việc:
```
export PATH="/d/Tools/mingw-extract/mingw64/bin:$PATH"   # Git Bash
cargo build --offline ; cargo test --offline --lib --bins --tests
cargo test --offline -p durian-sonic-core
```
Không dùng `cargo test` mặc định (doctest): 3 doctest cũ lỗi do dấu `\` trên Windows (không liên quan). Dùng `$env:Path = "D:\Tools\mingw-extract\mingw64\bin;" + $env:Path` trong PowerShell.
