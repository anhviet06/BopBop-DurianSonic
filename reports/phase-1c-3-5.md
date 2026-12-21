# Báo cáo Phase 1c, 3, 5: Mô hình thật, thu âm, lưu trữ

Xem ảnh: mở `reports/images/1c-3-5/index.html`. Ảnh `real-*` chụp từ ứng dụng chạy thật (hộp thoại quyền của hệ thống, micro ảo, cuộc gọi đến); ảnh trong `tests/` do test tự chụp.

## 1. Tóm tắt
- Trạng thái: **ĐẠT** theo phạm vi yêu cầu, với các giới hạn ở mục 7. 1c đạt nên mới làm Phase 3 và 5.
- Mô hình thật nạp được ở code gốc, lõi Rust và máy ảo; trên tín hiệu **tổng hợp** kết quả khớp (PC: 0, máy ảo: 7,9e-6). Phase 3 (thu âm, bộ đếm, lọc ồn, quyền micro, cuộc gọi, xuống nền) và Phase 5 (lịch sử lưu trên máy, "Sai" hỏi độ chín thật, hướng dẫn lần đầu, tiếng Anh) chạy trên máy ảo. **55/55 test qua** bằng `gradlew connectedDebugAndroidTest`.
- Cần biết nhất: **chưa kiểm trên âm thanh thật** (chưa có WAV, chưa gõ trái thật). Mọi ngưỡng (lọc ồn, "Chưa chắc", Cao/Vừa) đều **TẠM**, chưa hiệu chỉnh. Không dùng con số 99,1% ở bất cứ đâu. Ở lần này mình **chưa kiểm lại nội dung APK release** vì lệnh kiểm bị dừng giữa chừng (mục 4.6).

## 2. Task
| Task | Trạng thái | Bằng chứng |
|---|---|---|
| 1c: `num_parameters = 0` = "không ghi"; model phải đúng 2.752.835 tham số; số khác 0 phải khớp | Xong | commit `3c66b85`; `analyzer.rs` (`EXPECTED_NUM_PARAMS`); 2 test mới trong `tests/core_load_e2e.rs` |
| 1c: nạp mô hình thật trên PC và `BopBop_Test`, so khớp (PC 1e-5, máy ảo 0,01) | Xong (chỉ tín hiệu tổng hợp) | `tests/real_model_pc.rs`; `RealModelParityTest`; mục 4.1 |
| 1c: đổi nhãn Overripe "Chín quá" thành "Già" (UI, lời khuyên, spec.md); không đổi tên lớp trong mô hình | Xong | commit `92da31c`; `strings.xml`, `spec.md` |
| Phase 3: nguồn đo thật (AudioRecord → `CoreEngine`, Strict) | Xong | `audio/MicInput.kt`, `RealMeasureSource.kt` |
| Phase 3: UNPROCESSED nếu hỗ trợ, ngược lại VOICE_RECOGNITION; tắt AGC/NS/AEC khi có thể; ghi lại nguồn thực tế | Xong | `MicInput`; `RecordingInfo`; mục 4.3 |
| Phase 3: xin quyền khi bấm "Gõ thử"; từ chối, từ chối vĩnh viễn; cuộc gọi đến; xuống nền; micro bị chiếm | Xong | `FlowLogicTest`, `RecordingPipelineTest`, chạy thật mục 4.4 |
| Phase 3: bộ đếm chỉ để hiện số và tự dừng, kết quả từ lõi trên cả bản ghi; thu thêm ≥ 0,8 s sau cú cuối | Xong | `RealMeasureSource`; test `cleanTaps_...` |
| Phase 3: lọc ồn trong Strict (nhiễu trắng không là cú gõ; không loại vì âm đanh) | Xong (chưa kiểm trên âm thanh thật) | `taps.rs` (`StrictGate`); mục 4.2 |
| Phase 3: ngưỡng trong một file, đánh dấu TẠM | Xong | `assets/thresholds.json` |
| Phase 3 debug: phát tín hiệu tổng hợp qua đúng luồng thu (sạch, ồn, không có cú gõ), nhãn DỮ LIỆU GIẢ | Xong | `SyntheticInput`, bảng debug |
| Phase 3 debug: nút lưu WAV; release không có | Debug xong; **release chưa kiểm lại** | `WavFile`; mục 4.6 |
| Phase 5: lịch sử lưu trên máy, xóa từng mục và xóa hết (có hỏi lại), không lẫn dữ liệu giả | Xong | `HistoryStore`; `Phase5UiTest`, `FlowLogicTest` |
| Phase 5: "Sai" hỏi độ chín thật, sửa lại được | Xong | `TrueKindDialog` |
| Phase 5: hướng dẫn tự hiện lần đầu | Xong | mục 4.5, ảnh `real-01` |
| Phase 5: tiếng Anh đầy đủ, đổi trong Cài đặt; không quyền Internet | Xong | `values-en`, `LanguageTest`, `FlowLogicTest` |
| Sửa nhỏ: màn lỗi bỏ dòng "Kết quả chỉ là ước lượng" | Xong | `Phase3UiTest`; ảnh `21-…28` |
| APK debug cho điện thoại thật | Xong | mục 8 |

## 3. Điều kiện đạt
| Điều kiện | Kết quả thật | Đạt? |
|---|---|---|
| 1c: lõi và code gốc nạp cùng mô hình thật | cả hai báo 2.752.835 tham số; `num_parameters = 0` trong meta được chấp nhận | Có |
| 1c: PC khớp ≤ 1e-5 | xác suất từng cú và cả trái: sai số **0** trên 3 tín hiệu | Có |
| 1c: máy ảo khớp ≤ 0,01 | sai số tối đa **7,9e-6**; xác suất phân tán rõ (cách đều tới 0,46) nên phép so có ý nghĩa | Có |
| Nhiễu trắng không bị tính là cú gõ | 7 mức biên độ × 3 hạt giống đều ra "không có cú gõ"; cú gõ trong ồn, cú gõ rất "đanh" và cú gõ nhỏ vẫn được giữ | Có (trên tín hiệu tổng hợp) |
| Quyền micro: từ chối và từ chối vĩnh viễn | chạy thật với hộp thoại hệ thống, 2 lần "Không cho phép" → màn "mở Cài đặt" | Có |
| Cuộc gọi đến, xuống nền | cuộc gọi GSM thật của máy ảo → "Bị gián đoạn"; về màn hình chính rồi mở lại → "Đã dừng nghe" | Có |
| Không quyền Internet | `requestedPermissions` chỉ có RECORD_AUDIO (test `noInternetPermission_onlyMicrophone`) | Có |
| Dữ liệu giả không lẫn dữ liệu thật | test: kết quả giả không ghi ra file, màn Lịch sử ở chế độ giả chỉ hiện mục giả | Có |
| **Chạy trên âm thanh thật** | **chưa kiểm trên âm thanh thật** | Chưa |

## 4. Test và số đo
Máy: **MÁY ẢO** AVD `BopBop_Test` (Pixel 6, Android 17 / API 37.2, x86_64, trang nhớ 16 KB). Không đụng `Pixel_6`. Công cụ: MinGW tại `D:\Tools`, Gradle 9.9.4, NDK 28.2.

### 4.1 Mô hình thật (1c)
Lệnh: `cargo test --offline --test real_model_pc -- --nocapture`
```
original loaded real model: params = 2752835
core loaded real model in 3.55ms, params = 2752835
taps5_22k:  original_rec=[0.2304, 0.6854, 0.0842] core_rec=[0.2304, 0.6854, 0.0842]
taps3_44k:  original_rec=[0.6790, 0.1310, 0.1900] core_rec=[0.6790, 0.1310, 0.1900]
taps14_48k: original_rec=[0.1566, 0.7923, 0.0511] core_rec=[0.1566, 0.7923, 0.0511]
max |prob diff| original vs core (real model) = 0e0
```
Máy ảo (`RealModelParityTest`): `real_model load_ms=50.8 prob_parity worst_abs=7.93e-6 max_distance_from_uniform=0.459`.
**Lưu ý:** tín hiệu là các tiếng "ting" tổng hợp, không phải tiếng gõ sầu riêng. Lớp mô hình đoán cho chúng **không có nghĩa gì**; chỉ chứng minh đường nạp và tính toán đúng. Lỗi `num_parameters = 0` có sẵn: test mới cho thấy 0 được chấp nhận, 1 / n−1 / n+1 / 2.000.000 bị từ chối.
Cập nhật: trước khi sửa, máy ảo báo `META_INVALID|parameter count mismatch: model 2752835, meta 0` (đã thấy thật khi chạy `RealModelParityTest` lần đầu).

### 4.2 Lọc ồn trong Strict (lõi Rust)
Cách làm: sau bộ phát hiện cú gõ gốc, giữ cú gõ nếu đỉnh RMS 256 mẫu ≥ `min_peak_to_floor` × nền ồn (trung vị RMS của chính bản ghi) và ≥ `min_peak_rms`. Không dùng độ "đanh" để loại. Chế độ `OriginalCompat` và bộ chuẩn gốc **không đổi** (parity vẫn 0).
Test (`cargo test -p durian-sonic-core`, 10 test qua):
- nhiễu trắng ở 0,0005 / 0,001 / 0,01 / 0,05 / 0,2 / 0,5 / 0,95, 3 hạt giống mỗi mức: **không có cú gõ**;
- cú gõ dưới nhiễu 0,08: đủ 5; cú gõ 4 kHz tắt rất nhanh ("đanh"): đủ 5; cú gõ trầm 250 Hz: đủ 5; cú gõ rất nhỏ (0,03): đủ 5;
- bộ đếm trực tiếp và phân tích cuối cho cùng số cú (5, 3, 12, 0, 0, 0) và cùng vị trí cú cuối.
Giá trị TẠM: `min_peak_to_floor = 4,0`, `min_peak_rms = 0,002`. **Chưa thử trên tiếng gõ thật hay tiếng ồn chợ thật**, nên chưa biết có loại nhầm cú gõ yếu không.

### 4.3 Thu âm (Phase 3)
- Máy ảo: nguồn thực tế `VOICE_RECOGNITION @ 48000 Hz`; `UNPROCESSED` máy ảo không báo hỗ trợ; AGC, khử ồn, khử vọng đều `n/a` (không có trên máy ảo, nên chưa thử được việc tắt chúng).
- Đường thu qua tín hiệu tổng hợp (13 test `RecordingPipelineTest`): tín hiệu sạch → đếm 5, dừng sau cú thứ 5 + ≥ 0,8 s, rồi phân tích; kết quả **bằng đúng** kết quả lõi cho toàn bộ bản ghi đã lưu (so trực tiếp); nhiễu to không cú gõ → cảnh báo ồn trực tiếp và kết thúc "Chỗ ồn quá"; im lặng → "Chưa nghe cú nào"; luồng chết → "Micro bận"; micro không mở được → "Micro bận"; âm vỡ → "Tiếng gõ bị vỡ"; bị ngắt → "Bị gián đoạn"; hủy giữa chừng → đóng micro; thiếu mô hình → "Chưa có mô hình".
- Micro ảo thật của máy ảo: đọc 96.000 mẫu / 2 s, một lần đo trọn vẹn kết thúc "Chưa nghe cú nào" (không có tiếng gõ), không crash (T3.7: chỉ xác nhận luồng chạy).
- Bộ đếm có độ trễ có chủ ý: cú gõ chỉ được đếm khi đã có đủ 0,7 s phía sau (cửa sổ phân tích 0,8 s), cộng với yêu cầu thu thêm ≥ 0,8 s.
- **Chưa đo:** thời gian chạy bộ đếm mỗi 0,4 s và thời gian phân tích với mô hình thật trên bản ghi dài.

### 4.4 Chạy thật trên máy ảo (ảnh `real-*`)
Bản cài mới, tắt quyền micro. Kết quả:
1. Mở app lần đầu: hướng dẫn gõ tự hiện (`real-01`), "Đã hiểu" → Trang chính.
2. Bấm "Gõ thử": hộp giải thích "May I listen?" (`real-03`) → "Continue" → hộp quyền của hệ thống "Allow Bộp Bộp to record audio?" (`real-04`).
3. "Don’t allow" → màn "Microphone not allowed" với nút "Allow microphone" (`real-05`) → hộp quyền lần hai (`real-06`) → "Don’t allow" → màn từ chối vĩnh viễn với nút "Open the phone's Settings" (`real-07`) → mở đúng trang App info (`real-08`).
4. Cấp quyền rồi quay lại: app rời màn quyền về Trang chính (`real-09`).
5. Nghe bằng micro thật: màn Đang nghe hiện dòng ghi nguồn thật (`real-10`); không có tiếng gõ → "No knock heard" sau ~20 s âm thanh (`real-11`).
6. Đang nghe, về màn hình chính rồi mở lại: "Stopped listening" (`real-12`).
7. Đang nghe, cuộc gọi đến (`adb emu gsm call`): "Interrupted" (`real-13`).
8. Bảng debug chọn "Signal: clean": banner FAKE DATA, đếm "Heard 2 of 5 knocks", kết quả (`real-14…16`); "Signal: noise only": cảnh báo ồn trực tiếp (`real-17`).
(Ảnh real-* là tiếng Anh vì máy ảo đặt tiếng Anh; app theo ngôn ngữ máy.)

### 4.5 Lưu trữ, phản hồi, ngôn ngữ (Phase 5)
- Lịch sử là một file JSON trong bộ nhớ riêng của app, ghi nguyên tử; file hỏng không làm app crash. Kết quả từ nguồn giả **không** ghi ra file; màn Lịch sử ở chế độ giả chỉ hiện mục giả, ở chế độ thật chỉ hiện mục thật.
- Test: lưu qua đóng/mở lại Activity; "Sai" → hộp chọn độ chín thật (không đưa lại lớp app đã đoán) → hiện "Đã báo: Sai (thật ra: Già)"; đổi sang "Đúng" thì quên câu trả lời cũ; xóa một mục (có hỏi lại); xóa hết (có hỏi lại).
- Hướng dẫn lần đầu: hiện một lần, lần sau chỉ mở qua "Xem cách gõ".
- Tiếng Anh: 119 chuỗi, test xác nhận mọi chuỗi có ở cả hai ngôn ngữ và khác nhau (trừ tên app, "Bộp Bộp", tên hai ngôn ngữ và một chuỗi chỉ gồm định dạng). Nhãn "Very ripe". Đổi ngôn ngữ trong Cài đặt giữ nguyên sau khi mở lại. Lần đầu theo ngôn ngữ máy.

### 4.6 Tổng hợp test và release
- `./gradlew connectedDebugAndroidTest assembleRelease` → **BUILD SUCCESSFUL in 8m 59s**; `tests=55 failures=0 errors=0`: CoreParityTest 6, CoreEngineLifecycleTest 2, RealModelParityTest 1, EngineSurvivesRotationTest 1, UiFlowTest 10, RecordingPipelineTest 13, FlowLogicTest 10, LanguageTest 3, Phase3UiTest 6, Phase5UiTest 3.
- Phía PC: `cargo test -p durian-sonic-core` (10 + 1 + 2), `core_load_e2e` 7, `real_model_pc` 1 đều qua.
- **Chưa kiểm lại nội dung APK release ở lần này.** Lệnh kiểm (quyền, lớp debug, symbol panic, model trong APK) bị dừng giữa chừng nên không có kết quả. Release đã build thành công. Ở Phase 4a các điểm này đã đạt, nhưng code đã đổi nhiều; cần chạy lại trước khi phát hành.

## 5. Thay đổi
- Lõi: `taps.rs` (`StrictGate`, `count_taps`), `analyzer.rs` (`EXPECTED_NUM_PARAMS`, `analyze_gated`), `testsig.rs`. JNI: `nativeCountTaps`, `nativeAnalyze` nhận ngưỡng.
- App: `Thresholds.kt` + `assets/thresholds.json`; `audio/` (MicInput, RealMeasureSource, PcmInput, RealSources); `data/` (HistoryStore, SettingsStore); `BopBopApp` (nạp mô hình thật khi khởi động); ViewModel, màn hình, `strings.xml` và `values-en/strings.xml`; `MainActivity` (ngôn ngữ, xuống nền); manifest thêm **RECORD_AUDIO**.
- Chỉ debug: `SyntheticInput`, `DebugSources`, bảng chọn nguồn, `WavFile`, `RecordingHook` (thật). Release có bản rỗng của `RecordingHook` và `DebugPanel`.
- Mô hình và meta nằm ở `android/app/src/main/assets/model/` và **không commit** (bạn đã thêm vào `.gitignore`); `android/.gitignore` có được commit. Không sửa các file đó và `android/handoff/`. Không dùng nội dung `handoff/`.
- Không dependency mới; không train lại; không cài target Android mới.

## 6. Khác với kế hoạch hoặc yêu cầu
1. **Xuống nền = dừng đo và báo**, không tiếp tục thu (Android chặn thu âm nền).
2. **Chế độ giả có lịch sử riêng trong bộ nhớ**; không hiện chung với lịch sử thật.
3. **Màn lỗi mới** (âm vỡ, micro bận, bị gián đoạn, xuống nền, lỗi chung) và màn "Chưa cho chú dùng micro": thiết kế không có, dùng lại hình chú Tư "chưa chắc".
4. **Chữ hướng dẫn quyền micro và các lời lỗi** do mình viết nháp, cần bạn duyệt.
5. `THIET-KE.md` vẫn ghi "Chín quá" ở bảng màu (bạn chỉ yêu cầu sửa `spec.md`); tên file hình `chu_tu_chin_qua` giữ nguyên.
6. Lần đo ngắn hơn cú gõ tối thiểu → "Chưa chắc" (`min_valid_taps = 3`, TẠM) thay vì báo lỗi.
7. Khi thiếu file mô hình trong APK, app báo "Chưa có mô hình" (như trước). APK hiện tại **có** mô hình.

## 7. Lỗi còn lại và rủi ro
- **CAO (từ trước):** ba vấn đề dữ liệu chờ người giữ dữ liệu (mã `_T`, file trùng, nhãn "gia" 627 file); 528 so với 530 "chờ máy train". Chưa dùng 99,1% ở đâu.
- **CAO: chưa có kết quả trên âm thanh thật.** Ngưỡng lọc ồn, "Chưa chắc" (top < 0,55), Cao/Vừa (≥ 0,80), số cú tối thiểu 3 đều TẠM, chưa hiệu chỉnh temperature, chưa dùng validation (T1.5). Có thể loại nhầm cú gõ yếu hoặc gọi nhầm "Cao".
- Trung bình: máy ảo không có UNPROCESSED/AGC/NS/AEC, nên việc tắt các hiệu ứng này và chất lượng micro thật **chưa kiểm**. Điện thoại thật có thể bật AGC trên một số máy.
- Trung bình: tốc độ và RAM khi đếm trực tiếp (gọi lõi mỗi 0,4 s trên cả bản ghi, có đổi tần số lấy mẫu mỗi lần) chưa đo; trên bản ghi dài có thể chậm dần.
- Trung bình: `.so` arm64 vẫn chưa chạy (máy ảo x86_64), chờ máy thật.
- Trung bình: "micro bị app khác chiếm" mới thử bằng luồng mô phỏng và cuộc gọi GSM; chưa thử với app thu âm thật khác.
- Trung bình: release chưa kiểm lại (mục 4.6).
- Thấp: APK có kèm mô hình 11 MB; WAV debug lưu vào `Download/BopBop` (Android 10+); lịch sử mất nếu xóa dữ liệu app; `Pixel_6` vẫn bị khóa PIN, không dùng.

## 8. APK debug cho điện thoại thật
- Đường dẫn: `D:\DurianSonic\android\app\build\outputs\apk\debug\app-debug.apk`
- Kích thước 40.579.911 byte; SHA-256 `4c81da3126b6cff32a81f3f6aed002b8c1366d2388d3b9be823e22d4b19f7dbd`.
- Có cả `arm64-v8a` và `x86_64`, kèm **mô hình thật**, quyền micro, bảng debug (mặc định dùng **micro thật**) và nút lưu WAV. Đây là bản debug: không phát hành.
- Cài: bật gỡ lỗi USB, `adb install -r <đường dẫn>`; hoặc chép file sang điện thoại và mở (cho phép cài app không rõ nguồn).
- Khi thử: gõ vào trái, quan sát số cú nghe được; nếu kết quả lạ, bấm "Lưu bản ghi (WAV)" ở màn kết quả (file ở `Download/BopBop`), cho mình WAV và độ chín khi bổ để hiệu chỉnh ngưỡng.

## 9. Câu hỏi cần quyết định
1. Bạn có WAV thật hoặc kết quả thử trên điện thoại thật chưa? Cần để T1.3–T1.5 và hiệu chỉnh ngưỡng. Đề xuất: thử APK trên máy thật, gửi WAV.
2. Duyệt lời quyền micro và các lời lỗi mới (điểm 4). Đề xuất: bạn sửa lời, mình cập nhật.
3. Có muốn mình sửa `THIET-KE.md` ("Chín quá" → "Già") không? Đề xuất: có.
4. Chạy lại kiểm tra nội dung APK release ngay đầu phase sau? Đề xuất: có.

## 10. Đề xuất phase sau
DỪNG. Việc kế tiếp hợp lý: kiểm release; đo thời gian bộ đếm và phân tích; Phase 6 (máy thật): đo tốc độ, UNPROCESSED/AGC, `.so` arm64; T1.3–T1.5 khi có WAV.
