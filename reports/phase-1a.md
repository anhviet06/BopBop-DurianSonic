# Báo cáo Phase 1a: Tách lõi Rust (T1.1, T1.2)

## 1. Tóm tắt
- Trạng thái: **ĐẠT** cho phạm vi đã duyệt (T1.1, T1.2, bước A–E). T1.3–T1.5 chưa làm (đúng yêu cầu), vẫn chờ trọng số và WAV.
- Đã tạo crate `crates/durian-sonic-core` (không wgpu, symphonia, clap, csv, train). Đối với tín hiệu tổng hợp cố định, kết quả DSP và mô hình khớp code gốc với **sai số 0** (yêu cầu ≤ 1e-5). Code train vẫn build và test như trước.
- Cần biết nhất: (1) máy chưa build được ban đầu, mình đã tải MinGW vào `D:\Tools`; (2) tập test Android là **530** bản ghi, không phải 528; (3) bộ phát hiện cú gõ coi nhiễu nền đều là 6 cú gõ hợp lệ (rủi ro, mục 7); (4) chưa có trọng số thật nên độ chính xác chưa kiểm được.

## 2. Task
| Task | Trạng thái | Bằng chứng |
|---|---|---|
| A. build + test trước khi sửa | Xong | Mục 4.1 |
| B. chạy hàm chia dữ liệu | Xong | Mục 4.2, `tests/split_report.rs` |
| C. tín hiệu tổng hợp + chuẩn từ code gốc | Xong | `crates/durian-sonic-core/src/testsig.rs`, `tests/gen_core_golden.rs`, `crates/durian-sonic-core/tests/golden/` |
| T1.1 tách crate lõi | Xong | commit `53a506d`; `cargo tree`: crate lõi 423 dòng so với 1.125 của crate gốc, không có wgpu/symphonia/clap/csv |
| T1.2 API gọn, lỗi rõ ràng | Xong | `analyzer.rs`, `taps.rs`, `error.rs`, `meta.rs`; test `strict_mode.rs` |
| D. khớp chuẩn ≤ 1e-5, code train vẫn build | Xong | Mục 4.3, 4.4 |
| E. không có cú gõ → lỗi; chế độ tương thích; giữ giới hạn 12 | Xong | `DetectionMode::{Strict, OriginalCompat}`, `MAX_TAPS_PER_RECORDING = 12` |
| T1.3, T1.4, T1.5 | **Không làm** (ngoài phạm vi duyệt, thiếu dữ liệu) | |

## 3. Điều kiện đạt (do yêu cầu Phase 1a đặt ra)
| Điều kiện | Kết quả thật | Đạt? |
|---|---|---|
| Lõi khớp chuẩn C, sai số ≤ 1e-5 | Log-Mel 6 tín hiệu: max sai số **0**; đặc trưng vật lý: **0**; số cú gõ và số onset khớp; xác suất từng cú và cả trái (mô hình khởi tạo ngẫu nhiên, mục 4.4): **0** | Có |
| Code train vẫn build được | `cargo build --offline` và `cargo test --lib --bins --tests` OK: 256 + 2 + 3 test cũ vẫn qua | Có |
| Không có cú gõ → lỗi | `NoTapsDetected` (im lặng), `TooShort`, `EmptyAudio`, `InvalidSampleRate`, `InvalidSamples` | Có |

## 4. Test và số đo
Máy: PC Windows 11, AMD Ryzen 5 6600H, toolchain `stable-x86_64-pc-windows-gnu`, rustc 1.100.1, Burn 0.22.1, backend `flex` (CPU). Mọi lệnh thêm `--offline` (không tải crate).

### 4.1 A. Build và test trước khi sửa
- `cargo build --offline` lần đầu **LỖI**: `error calling dlltool 'dlltool.exe': program not found` (cũng lỗi khi thêm `dlltool` của Rust vào PATH: `dlltool.exe: CreateProcess`, vì thiếu `as`). Nguyên nhân: toolchain gnu cần MinGW mà máy không có (Visual Studio 18 không có C++ tools; WSL không có gcc/cargo).
- Giải pháp (bạn đã chọn): tải winlibs MinGW-w64 gcc 16.2.0 (276 MB, từ GitHub `brechtsanders/winlibs_mingw`) giải nén vào `D:\Tools\mingw-extract`. Chỉ đặt vào PATH trong phiên làm việc của mình, không đổi cấu hình máy hay toolchain.
- Sau đó: `cargo build --offline` → `Finished dev profile ... in 15m 17s`, 0 cảnh báo.
- `cargo test --offline` (code gốc, trước khi sửa): 
  - lib: **256 passed**, 0 failed
  - bin: 2 passed
  - `tests/integration_test.rs`: 3 passed
  - doctest: **58 passed, 3 failed**. Cả 3 lỗi là so sánh đường dẫn ghi cứng dấu `/`, trên Windows ra `\`:
    ```
    left: "data\\sound_iphone"   right: "data/sound_iphone"      (dataset.rs, PlatformTarget::audio_subdir)
    left: "data\\sound_iphone\\test.m4a" right: "data/sound_iphone/test.m4a"  (AudioMetadataRecord::audio_path)
    left: "data\\metadata_iphone.csv" right: "data/metadata_iphone.csv"       (PlatformTarget::metadata_csv_path)
    ```
    Đây là lỗi có sẵn của doc-test, không liên quan thay đổi của mình. Không sửa.
- Số tham số (test của mình dùng đúng kiến trúc gốc): **2.752.835** (nằm trong 2,5–3,2 triệu); file `.mpk` FP32 **11.043.852 byte (~11,0 MB)**, dưới 20 MB.

### 4.2 B. Chạy hàm chia dữ liệu (code gốc, `stratified_group_split_by_fruit`, 0,70/0,15, seed 42)
Lệnh: `cargo test --offline --test split_report -- --ignored --nocapture`
```
android: total records=3525
  train records= 2468 fruit_ids= 2458  Unripe=1406 Ripe= 587 Overripe= 475
  val   records=  527 fruit_ids=  525  Unripe= 300 Ripe= 126 Overripe= 101
  test  records=  530 fruit_ids=  530  Unripe= 303 Ripe= 125 Overripe= 102
  sum=3525  test==528? false
  fruit_id overlap train&val=0 train&test=0 val&test=0
iphone: total=281  train 197 / val 42 / test 42
```
**Tập test Android là 530 bản ghi, không phải 528** (val 527). Không có tập nào bằng 528. Chênh lệch nhỏ (2 bản ghi). **Trạng thái: chờ máy train** (chưa biết bản chia nào đã báo 99,1%). Giả thuyết chưa kiểm: CSV hiện đã có thêm bản ghi so với lúc báo 99,1% (cột `file_date`: 150 bản ghi 2025-09, 25 của 2025-10, 1.120 của 2026-11, 2.230 của 2026-12). Vì vậy tập test hiện tại có thể không giống tập đã báo cáo. Chỉ kiểm được tách theo `fruit_id` (không giao nhau); kiểm tra theo thẻ `_T` chưa làm (xem rủi ro).

### 4.3 C. Chuẩn từ code gốc
Tín hiệu tổng hợp cố định (không dùng thư viện ngẫu nhiên, không cần file dữ liệu): `taps5_22k`, `taps3_44k` (cần resample), `taps14_48k` (14 cú, vượt 12), `silence_22k`, `short_22k` (0,3 s), `noise_only_22k`. Tạo bằng `cargo test --offline --test gen_core_golden -- --ignored`, chạy qua `resample_mono` + `detect_onset_centers` + `extract_tap_samples_from_waveform` **của code gốc**; lưu Log-Mel (nhị phân f32) và 4 đặc trưng vật lý vào `crates/durian-sonic-core/tests/golden/` (~1,8 MB).
```
taps5_22k:      resampled=132300 onsets=5  taps=5
taps3_44k:      resampled=88200  onsets=3  taps=3
taps14_48k:     resampled=176400 onsets=14 taps=12   (giới hạn 12 hoạt động)
silence_22k:    resampled=66150  onsets=0  taps=1    (code gốc dùng khung to nhất)
short_22k:      resampled=6615   onsets=1  taps=1
noise_only_22k: resampled=66150  onsets=6  taps=6
```

### 4.4 D. Crate lõi so với chuẩn
`cargo test --offline -p durian-sonic-core -- --nocapture`: 8 test, tất cả qua.
```
max |mel diff| = 0e0, max |physics diff| = 0e0         (6 tín hiệu, chế độ OriginalCompat)
```
`cargo test --offline --test core_parity -- --nocapture` (test ở crate gốc, so lõi với model/collate/aggregation gốc):
```
original num_params = 2752835          mpk size = 11043852 bytes
max |tap prob diff| = 0e0, max |recording prob diff| = 0e0
```
**Giới hạn quan trọng:** chưa có trọng số huấn luyện, nên test này lưu một mô hình gốc **khởi tạo ngẫu nhiên** vào file tạm (chỉ trong test, tự xóa), rồi để lõi nạp và so với mô hình gốc. Nó chứng minh kiến trúc, tên tensor, tiền xử lý và phép gộp giống hệt; **không** chứng minh độ chính xác và **không** phải trọng số cho app. Xác suất của mô hình ngẫu nhiên gần đều (~0,33), nên không có ý nghĩa dự đoán.
Test thêm: meta `mean=0/std=1` bị từ chối (`placeholder_meta_is_rejected`), meta có mean khác 0 được nhận.

### 4.5 E. Hành vi với âm thanh xấu (chế độ `Strict`, test `strict_mode.rs`)
| Đầu vào | Kết quả |
|---|---|
| Rỗng | `EmptyAudio` |
| Tần số lấy mẫu 0 hoặc ngoài 1.000–384.000 Hz | `InvalidSampleRate` |
| Có NaN hoặc vô cực | `InvalidSamples` |
| Dưới 0,8 s (kể cả 1, 255, 256, 257 mẫu) | `TooShort { got_ms, need_ms }` (không panic) |
| Im lặng 3 s | `NoTapsDetected` |
| 14 cú | dùng 12 cú, theo thứ tự thời gian |
Chế độ `OriginalCompat` (chỉ để đối chiếu): im lặng → 1 cú từ khung to nhất, `used_fallback = true`; âm quá ngắn → 1 cú ở vị trí 0 (đệm 0), đúng như code gốc.

## 5. Thay đổi
- Sửa: `Cargo.toml` (thêm `[workspace] members` và dev-dependency `durian-sonic-core`), `Cargo.lock` (thêm 16 dòng cho crate mới, không đổi phiên bản crate nào). Không sửa file nguồn gốc nào trong `src/`.
- Thêm: `crates/durian-sonic-core/` (Cargo.toml, `src/{lib,dsp,model,taps,analyzer,aggregate,meta,error,testsig}.rs`, `tests/{golden_parity,strict_mode}.rs`, `tests/golden/*`), `tests/core_parity.rs`, `tests/gen_core_golden.rs`, `tests/split_report.rs`, `reports/phase-1a.md`. Sửa chữ trong `reports/phase-0.md`.
- Ngoài repo: MinGW tại `D:\Tools\mingw-extract` (và file zip tại `D:\Tools\dl`, có thể xóa).
- Dependency của lõi: burn (std, flex, store; không wgpu/autodiff/optim), ndarray, realfft, rubato, serde, serde_json, anyhow, thiserror. Cùng phiên bản với crate gốc.
- **Cách tách: SAO CHÉP, chưa phải chia sẻ.** `dsp.rs` và `model.rs` ở lõi là bản sao đã bỏ phần giải mã/train/tải trước; crate gốc chưa phụ thuộc vào lõi. Lý do: để bản gốc làm chuẩn độc lập và không sửa code gốc. Hậu quả: có hai bản code cần giữ đồng bộ; test parity bắt lỗi lệch. Đề xuất sau này: cho crate gốc dùng lại lõi (cần bạn duyệt).

## 6. Khác với kế hoạch hoặc spec
- Prompt ban đầu nói chuẩn T1.3 lấy từ WAV thật; ở đây mới có chuẩn tổng hợp (theo yêu cầu C). Chuẩn WAV thật vẫn chờ dữ liệu.
- Lõi từ chối âm thanh ngắn hơn 0,8 s và im lặng, khác code gốc (đã được duyệt ở mục E).
- Spec FR-04 "khớp mô hình gốc": hiện chỉ chứng minh trên mô hình ngẫu nhiên và tín hiệu tổng hợp.

## 7. Lỗi còn lại và rủi ro
- **CAO – dữ liệu chờ người giữ dữ liệu** (đã nhận từ bạn, chưa kiểm được, KHÔNG sửa):
  1. **Tính hợp lệ của mã trái `_T`**: bước chia dùng thẻ `_T<số>` trong tên file gốc để gom bản ghi cùng một trái (3.301 / 3.525 tên có thẻ này). Nếu mã `_T` không đúng là một trái, nhóm có thể bị gộp sai hoặc rò rỉ giữa train/val/test. Tôi chỉ kiểm được `fruit_id` không giao nhau, chưa kiểm được chính thẻ `_T`.
  2. **File trùng**: 357 nhóm file có cùng `file_size_bytes` (chưa phải bằng chứng trùng; cần so băm khi có WAV). Nếu trùng giữa các tập, độ chính xác 99,1% bị thổi phồng.
  3. **Nhãn "gia"**: tên file có các nhóm `non`, `xanh`, `chuagia` (đều gán Unripe), `chin` (Ripe), `gia` (Overripe, **627 bản ghi**: 195 đợt 27/11/2026 + 432 đợt 14/12/2026; con số 195 ban đầu chỉ đếm theo mẫu tên có số thứ tự, thiếu đợt sau — đã đối chiếu lại từ CSV). Cách gán nhãn dựa theo tên giai đoạn; chưa rõ "chuagia" và "gia" được xác định thế nào, có nhất quán không. Các bản ghi còn lại (đặt tên kiểu `IM_CA_UN_…`) không theo mẫu này.
  Cả ba có thể làm kết quả đã báo cáo không còn đáng tin. Cần chủ dữ liệu trả lời trước khi coi 99,1% là chuẩn.
- Cao: chưa có trọng số, WAV → T1.3–T1.5, chưa đo độ chính xác, chưa đo tốc độ.
- Trung bình (R4): **bộ phát hiện cú gõ không phân biệt tiếng gõ với nhiễu nền**. Nhiễu trắng biên độ 0,01 (không có cú gõ nào) cho 6 "cú gõ hợp lệ" ở cả code gốc và `Strict`. Vì ngưỡng là 25% đỉnh RMS của chính bản ghi, bản ghi toàn nhiễu luôn có "đỉnh". Với app ngoài chợ ồn, "hợp lệ" không có nghĩa là có tiếng gõ; cần cổng biên độ/tỉ lệ đỉnh trên nền (đề xuất ở Phase 1 sau, cần duyệt vì khác code gốc). Bộ đếm thời gian thực (Phase 3) cũng cần tính đến.
- Trung bình: mô hình chạy theo lô tất cả cú (≤12) một lần; RAM đỉnh và thời gian chưa đo (Phase 2).
- Thấp: 3 doctest lỗi sẵn có do dấu `/` trên Windows; cảnh báo `to_vec` cũ của Burn khi build lõi; tên `.mpk` và `.meta.json` cần đi cùng nhau (lõi kiểm số tham số bằng meta).
- Thấp: toolchain build phụ thuộc MinGW cục bộ; bạn cần thêm `D:\Tools\mingw-extract\mingw64\bin` vào PATH để tự build.

## 8. Câu hỏi cần quyết định
1. **Cổng nhiễu nền (R4):** thêm điều kiện "đỉnh phải vượt nền X lần" vào lõi (khác code gốc, chỉ ở `Strict`) hay giữ nguyên và xử lý ở lớp thu âm? Đề xuất: thêm ở lõi `Strict`, vì kết quả cuối phải đúng cả khi ồn; ngưỡng chọn sau khi có WAV thật.
2. **Cho crate gốc dùng lại lõi** để hết trùng code? Đề xuất: làm sau khi có trọng số thật, khi đã có chuẩn WAV bảo vệ.
3. **PATH MinGW:** bạn muốn mình ghi cách build vào README/Makefile, hay giữ cục bộ? Đề xuất: ghi vào `reports/` và `specs/001-bop-bop/plan.md`.
4. **Ba vấn đề dữ liệu (mục 7, mức CAO):** chủ dữ liệu có trả lời được không? Đề xuất: tạm dừng tin con số 99,1% đến khi có.
5. **528 so với 530:** bản chia nào đã báo 99,1%? (có thể là CSV cũ hơn).

## 9. Đề xuất phase sau
Chưa làm T1.3–T1.5. Cần: `durian_android.mpk` + `.meta.json` do `pipeline.rs` ghi, và `data/sound_android/`. Khi có, bước kế: chạy code gốc trên ≥5 WAV mỗi lớp lấy chuẩn thật, kiểm tra băm trùng file giữa các tập, rồi hiệu chỉnh trên validation. Phase 2 (Android) vẫn cần target Rust Android và `cargo-ndk` (chưa cài, chờ bạn duyệt).
