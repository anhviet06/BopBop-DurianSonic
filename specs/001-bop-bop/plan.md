# Kế hoạch "Bộp Bộp" (NHÁP, thiếu spec.md)

Trạng thái: nháp từ Phase 0. Chưa đối chiếu `spec.md` vì file chưa có. Xem `reports/phase-0.md`.

## Kiến trúc
- `durian-sonic-core` (crate Rust mới, Phase 1): DSP + mô hình + gộp entropy, backend `flex` (CPU), **không** có wgpu, symphonia, clap, csv, train. Crate gốc `durian-sonic` phụ thuộc lại crate này để train/CLI vẫn build.
- `durian-sonic-android` (cdylib, Phase 2): lớp JNI mỏng, bắt panic, trả lỗi về Kotlin.
- Ứng dụng Kotlin + Compose, một Activity, minSdk 26.
- Trọng số + `.meta.json` (kèm mean/std chuẩn hóa) đóng gói trong assets.

## API lõi (dự kiến)
`analyze(pcm: &[f32], sample_rate: u32) -> Result<Analysis, AnalysisError>` với `Analysis { valid_taps, per_tap_probs, recording_probs, entropy }`. Lỗi: rỗng, quá ngắn, không có cú gõ, tần số lấy mẫu không hợp lệ.

## Dữ liệu cần để tiếp tục
Spec; `durian_android.mpk` + `.meta.json`; WAV (≥5 file/lớp cho chuẩn, tập validation cho hiệu chỉnh); điện thoại thật.

## Môi trường
SDK `D:\Android-SDK`, NDK 28.2, JDK 21. Cần thêm: target `aarch64-linux-android`, `x86_64-linux-android`, `cargo-ndk`.

## Rủi ro chính
Burn `flex` trên Android arm64 (tốc độ, biên dịch); thống kê chuẩn hóa không đi cùng trọng số; hành vi bộ phát hiện cú gõ khi ồn/im lặng.
