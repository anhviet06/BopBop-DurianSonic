# Báo cáo Phase 4a: Giao diện (Jetpack Compose) và sửa trước

Xem ảnh: mở `reports/images/4a/index.html` (có ảnh so sánh thiết kế và app, ảnh chữ 200%).

## 1. Tóm tắt
- Trạng thái: **ĐẠT**. 3 việc sửa trước và giao diện 4a đã xong. Bộ test **19/19 qua** trên máy ảo `BopBop_Test` bằng `gradlew connectedDebugAndroidTest`.
- Có đủ 6 màn hình (Trang chính, Hướng dẫn gõ, Đang nghe, Kết quả với 4 trạng thái, Lịch sử, Cài đặt) bám theo ảnh thiết kế, dùng nguyên hình chú Tư. Bản debug chạy bằng nguồn **giả** (luôn hiện nhãn "DỮ LIỆU GIẢ"); bản release không chứa nguồn giả và báo "Chưa có mô hình".
- Cần biết nhất: mọi kết quả trong ảnh là **dữ liệu giả**, chưa có mô hình thật và chưa có thu âm (Phase 3). Một số nội dung chữ (Hướng dẫn gõ) do mình viết nháp, cần bạn duyệt.

## 2. Task
| Task | Trạng thái | Bằng chứng |
|---|---|---|
| Sửa 1: `close()` không chặn UI; engine sống qua xoay màn hình | Xong | `CoreEngine.close()`, `BopBopApp.engine`; commit `6b10921`; test `CoreEngineLifecycleTest`, `EngineSurvivesRotationTest` |
| Sửa 2: `nativeDebugPanic` chỉ có ở bản test | Xong | cargo feature `test-hooks`; commit `0449f70`; mục 4.2 |
| Sửa 3: chạy `connectedDebugAndroidTest` trên `BopBop_Test` | Xong, 19/19 | mục 4.1 |
| 4a: Compose, một Activity, 6 màn hình | Xong | commit `6e81bdd` |
| Tách giao diện khỏi nguồn dữ liệu bằng interface | Xong | `domain/Models.kt` (`MeasureSource`), `NoModelSource.kt` |
| Nguồn giả chỉ ở debug, nhãn "DỮ LIỆU GIẢ"; release báo "Chưa có mô hình" | Xong | mục 4.3 |
| Lịch sử chỉ trong bộ nhớ | Xong | `AppViewModel.history` |
| Chuỗi trong strings.xml, chỉ tiếng Việt | Xong | 80 chuỗi; không còn chữ cứng trong code ứng dụng |
| Chú Tư nhún theo cú gõ, tắt khi giảm chuyển động | Xong (có giới hạn kiểm chứng, mục 7) | `ChuTu(bounceKey)`, `reducedMotion()` |
| Trợ năng: TalkBack, chữ 200%, vùng chạm 48 dp | Xong (mục 4.4) | `UiFlowTest` |
| Font Baloo 2, Be Vietnam Pro + OFL | Xong | commit `f406e01` |
| Không xin quyền micro/Internet, không thẻ giá | Xong | mục 4.3 |
| Ảnh từng màn hình vào `reports/images/4a/` | Xong, 28 ảnh | thư mục `reports/images/4a/` |

## 3. Điều kiện đạt (theo yêu cầu 4a)
| Điều kiện | Kết quả thật | Đạt? |
|---|---|---|
| Luồng Trang chính → Đang nghe → 4 kết quả → quay lại | `flow_home_listening_and_four_results_with_back` qua | Có |
| Nút quay lại (kể cả hủy khi đang nghe, không nhảy sang kết quả sau đó) | `back_from_listening_cancels_and_returns_home` qua | Có |
| Xoay màn hình giữ tiến độ, kết quả, lịch sử | `rotation_keeps_listening_progress_and_history` qua (xoay ngang rồi dọc) | Có |
| Chữ 200% không vỡ; ảnh chụp | `text_scaled_200_percent_does_not_cut_text` qua + 11 ảnh `x200-*` đã xem | Có (xem 4.4) |
| Release không có nguồn giả | mục 4.3 | Có |
| Không xin quyền micro hay Internet | mục 4.3 | Có |

## 4. Test và số đo
Máy: **MÁY ẢO** AVD `BopBop_Test` (Pixel 6, Android 17 / API 37.2, x86_64, trang nhớ 16 KB). Không đụng vào `Pixel_6`.

### 4.1 Gradle
`./gradlew --no-daemon connectedDebugAndroidTest assembleRelease` → **BUILD SUCCESSFUL in 5m 55s**, `tests=19 failures=0 errors=0`:
CoreParityTest 6 (đường truyền Kotlin–JNI–Rust như Phase 2a), CoreEngineLifecycleTest 2, EngineSurvivesRotationTest 1, **UiFlowTest 10**.
Trong quá trình làm, test bắt được 4 lỗi thật của mình, đã sửa: (1) nút lựa chọn kết quả giả cao 32 dp, nhỏ hơn 48 dp; (2) nút "Gõ thử" khi thiếu mô hình không mang trạng thái *disabled* ở nút bấm (TalkBack sẽ không báo bị tắt); (3) thanh độ chắc chắn bị cắt ở mép phải khi chữ 200% (phát hiện khi xem ảnh, không phải do test); (4) vài test chờ sai thời điểm.
Lệnh Gradle gây treo trước đây (AVD bị khóa) không còn xảy ra trên `BopBop_Test`.

### 4.2 Việc sửa 1 và 2
- `close()`: đo trên **luồng UI** trong lúc đang phân tích 12 cú: dưới 100 ms (test khẳng định `< 100`; không ghi giá trị chính xác). Phân tích đang chạy vẫn hoàn tất bình thường (12 cú), việc mới sau khi đóng nhận một `Future` lỗi `IllegalStateException`, không văng app. Đóng hai lần và đóng trước khi nạp đều an toàn.
- Xoay màn hình: `sc.recreate()` 3 lần, cùng một đối tượng `engine`, `loadCount` không đổi.
- Panic: symbol `DebugHooks` trong `.so`: debug x86_64/arm64 = **1**, release x86_64/arm64 = **0** (`llvm-nm -D`). Lớp Kotlin `DebugHooks` nằm ở `src/debug`, không có trong release. Bản debug dùng `.so` có `test-hooks`, bản release dùng `.so` không có; build bằng `android/build-native.sh`.

### 4.3 Bản release (kiểm bằng `apkanalyzer` và chạy thật)
- APK release chưa ký: 20.585.284 byte (~19,6 MB; gồm 2 ABI ~10,4 MB `.so`, font ~0,7 MB, hình ~0,5 MB, Compose).
- Dex không có `FakeMeasureSource`, `FakeScenario`, `DebugHooks`; chỉ còn `debug.DefaultSourceKt` (trả `NoModelSource`) và `debug.DebugPanelKt` (hàm rỗng).
- Quyền: chỉ `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (AndroidX tự thêm, nội bộ). **Không có INTERNET, RECORD_AUDIO.**
- Chạy thật trên máy ảo (ký tạm bằng khóa debug của máy, chỉ để thử, không dùng để phát hành): hiện thẻ "Chưa có mô hình", **không** có banner "DỮ LIỆU GIẢ", nút "Gõ thử" `enabled=false`, không có bảng chọn kết quả giả. Ảnh: `17-ban-release-chua-co-mo-hinh.png`.
- Thư viện `.so` trong APK căn trang 16 KB (như 2a).

### 4.4 Trợ năng (đo thật trên máy ảo)
- Chữ 200%: đặt `font_scale = 2.0`; test xác nhận `configuration.fontScale == 2.0`. Android làm co phi tuyến nên chữ lớn (52 sp) không tăng gấp đôi.
- Vùng chạm: mọi phần tử bấm được trên Trang chính, Hướng dẫn gõ (100%) và Trang chính, Hướng dẫn, Đang nghe, 3 kết quả, Lịch sử, Cài đặt (200%) đều ≥ 48×48 dp (kiểm bằng `boundsInRoot`). **Chưa kiểm** nút trong hộp thoại.
- Mọi chữ nằm trong màn hình theo chiều ngang (kiểm bằng toạ độ) ở các màn trên. Việc "không bị cắt" ở 200% xác nhận **bằng mắt qua ảnh** `x200-*.png`. Chỉ số `hasVisualOverflow` của Compose báo sai với các font này nên mình không dùng làm tiêu chí.
- Màn hình hiển thị cuộn được; ở chữ lớn chú Tư thu nhỏ trước (còn 90 dp ở ≥160%, 60% ở ≥125%), đúng yêu cầu thiết kế.
- TalkBack: kiểm bằng cây ngữ nghĩa (mô tả gộp của kết quả: "Kết quả: Chín. Độ chắc chắn: Cao. Vừa ăn rồi đó!", vùng `liveRegion` cho số cú nghe được, mô tả từng chấm "Cú 3, đã nghe", mô tả banner). **Chưa nghe bằng TalkBack thật.**
- Kết quả luôn có chữ, không chỉ màu hay hình (FR-05); độ chắc chắn ghi bằng chữ Cao/Vừa, thanh chỉ là phụ.

## 5. Thay đổi
- Mới: `android/app/src/main/kotlin/com/bopbop/app/{BopBopApp,MainActivity}.kt`, `domain/`, `ui/` (Theme, Components, Screens, AppViewModel, BopBopRoot), `src/debug/.../debug/` (FakeMeasureSource, DebugPanel, DefaultSource), `src/release/.../debug/` (bản rỗng), `res/font/`, `res/drawable-nodpi/` (6 hình chú Tư `.webp`), `res/values/strings.xml`, `assets/licenses/OFL-*.txt`, `android/build-native.sh`, test `UiFlowTest`, `EngineSurvivesRotationTest`, `CoreEngineLifecycleTest`, `specs/001-bop-bop/design/` (tài liệu thiết kế bạn đưa), `reports/images/4a/`.
- Sửa: `CoreEngine.kt`, `NativeCore.kt`, `crates/durian-sonic-android` (feature `test-hooks`), `android/app/build.gradle.kts`, `android/build.gradle.kts`, `AndroidManifest.xml`, `.gitignore`.
- Dependency mới (Maven Google, bản ổn định mới nhất lúc làm): Compose BOM 2026.12.00 (ui, foundation, material3 1.5.0), activity-compose 1.13.1, lifecycle-viewmodel-compose / runtime-compose 2.11.1, plugin `org.jetbrains.kotlin.plugin.compose` 2.2.10 (khớp Kotlin của AGP 9.5.3); test: `ui-test-junit4`, `ui-test-manifest`. Bản thật: material3 dùng cho hộp thoại và theme.
- **SDK:** cài thêm `platforms;android-37.1` (kho SDK chính thức của Google) vì Compose 1.13.1 yêu cầu `compileSdk` ≥ 37.1. `compileSdk` = 37.1; `targetSdk` vẫn 36; `minSdk` 26.
- Font: Baloo 2 (biến thể, độ đậm 800) và Be Vietnam Pro Regular/SemiBold/Bold, tải từ `github.com/google/fonts` (commit `ba5b6e57f9ba58c967fbe54dafb5eaa12fcc77c9`), kèm giấy phép OFL trong `assets/licenses/`.
- Ngoài repo: AVD `BopBop_Test` (từ 2a), Gradle cache `D:\DevCache\Gradle`.

## 6. Điểm khác so với thiết kế
1. **Hướng dẫn gõ:** thiết kế không có ảnh mẫu. Mình tự dựng theo cùng phong cách: chú Tư + 3 thẻ đánh số. **Nội dung 3 bước do mình viết nháp** từ FR-01 và spec (đứng chỗ ít ồn; gõ bằng tay, cán dao hoặc que gỗ; gõ đủ 5 cú). Cần bạn duyệt lời.
2. **Màn Đang nghe:** bỏ "Xem thử kết quả", đúng ghi chú của thiết kế. **Trang chính:** bỏ thẻ "Giá tham khảo". **Cài đặt:** ẩn "Gửi bản ghi giúp chú nghe giỏi hơn" (chờ Phase 8).
3. **Cài đặt, ngôn ngữ:** không có nút "English" (lần này chỉ tiếng Việt); thay bằng dòng "Tiếng Anh sẽ có ở bản sau". Thêm dòng "Phiên bản".
4. **Cài đặt, "App này đoán được tới đâu?":** thiết kế có chỗ trống `[TÊN 2 GIỐNG]`. Spec mục 10.1 chưa trả lời, nên mình ghi "Chưa rõ app đã được kiểm tra trên giống nào, nên chỉ nên tham khảo" thay vì điền tên.
5. **Màn lỗi khi nghe** (quá ồn, chờ lâu, chưa có mô hình): thiết kế không có. Mình dùng lại hình `chu_tu_chua_chac` với khung giống "Chưa chắc" (spec US1.5 yêu cầu báo lý do và cách khắc phục).
6. **Trang chính khi chưa có mô hình** (release): thêm thẻ "Chưa có mô hình" và tắt nút "Gõ thử".
7. **Lịch sử:** thêm trạng thái trống; hỏi xác nhận trước khi "Xóa hết lịch sử"; bấm vào một lần đo mở hộp thoại Đúng/Sai/Đóng (thiết kế chỉ ghi dòng gợi ý). Chưa có xóa từng lần đo (spec US2.2, để Phase 5).
8. **Đúng/Sai:** chỉ ghi vào lịch sử trong bộ nhớ. Chọn "Sai" **chưa** hỏi độ chín thật (spec US3.2, Phase 5). "Chưa chắc" không có nút Đúng/Sai (không có độ chín để báo).
9. **Chú Tư:** hiển thị nguyên hình (không cắt phần dưới) và tối đa 240 dp cao, nên hơi nhỏ hơn ảnh mẫu một chút; không vẽ lại.
10. **Biểu tượng** đồng hồ, thanh trượt và mũi tên quay lại tự vẽ bằng Canvas (thiết kế không kèm file icon), hơi khác nét so với ảnh mẫu.
11. **Banner đỏ "DỮ LIỆU GIẢ"** và **bảng chọn kết quả giả** (7 nút) trên Trang chính: chỉ debug, không có trong thiết kế.
12. **Ngang màn hình:** thiết kế chỉ có dọc; chế độ ngang dùng cùng bố cục, cuộn được (xem ảnh 09, 10).
13. **FR-09 (hướng dẫn tự hiện lần đầu):** chưa làm, cần lưu cờ "đã xem" (Phase 5). Hiện chỉ có liên kết "Xem cách gõ".
14. **Số cú gõ mục tiêu = 5** là giá trị tạm (spec 10.2, chờ T1.5). Độ chắc chắn chỉ có Cao/Vừa của nguồn giả, ngưỡng chờ T1.5.

## 7. Lỗi còn lại và rủi ro
- **CAO (từ trước, chưa đổi):** ba vấn đề dữ liệu chờ người giữ dữ liệu (mã `_T`, file trùng, nhãn "gia" 627 file); chưa có trọng số và WAV; **chưa dùng con số 99,1% ở bất cứ đâu**, kể cả trong app.
- Trung bình: mọi hình và kết quả trong ảnh là dữ liệu giả; chưa có đường nối thật từ `CoreEngine` vào `MeasureSource` (Phase 3).
- Trung bình: "chuyển động tắt khi giảm chuyển động" mới kiểm gián tiếp: test bật `animator_duration_scale = 0` và luồng vẫn chạy, chưa khẳng định chú Tư đứng yên (hành vi đọc cờ `ANIMATOR_DURATION_SCALE` nằm trong `reducedMotion()`). Cờ chỉ đọc một lần khi hiện màn hình.
- Trung bình: TalkBack thật chưa thử; mới kiểm cây ngữ nghĩa. Hộp thoại chưa kiểm vùng chạm.
- Thấp: lịch sử mất khi tiến trình bị hệ thống tắt (chủ ý, Phase 5 mới lưu); `Pixel_6` vẫn bị khóa PIN, không dùng; cảnh báo `createEmptyComposeRule` cũ (nên chuyển `v2`).
- Thấp: APK release 19,6 MB chủ yếu do hai `.so`; chưa tối ưu. Bản release chưa ký (người dùng tự giữ khóa, Phase 7).

## 8. Câu hỏi cần quyết định
1. **Lời hướng dẫn gõ (điểm 1):** giữ bản nháp hay bạn gửi lời chính thức? Đề xuất: bạn sửa lời, mình cập nhật `strings.xml`.
2. **Hai giống sầu riêng (điểm 4):** khi nào có tên để điền vào Cài đặt?
3. **Hộp thoại xác nhận xóa lịch sử (điểm 7):** giữ hay bỏ cho giống thiết kế? Đề xuất: giữ (tránh bấm nhầm).
4. **Chú Tư kích thước (điểm 9):** có muốn lớn hơn/cắt phần dưới như ảnh mẫu không? Đề xuất: giữ như hiện tại.
5. **Chuyển `createEmptyComposeRule` sang bản `v2`** của Compose test? Đề xuất: làm ở phase sau.

## 9. Đề xuất phase sau
DỪNG theo yêu cầu. Chưa làm Phase 3. Khi bạn duyệt Phase 3: viết `MeasureSource` thật (AudioRecord → `CoreEngine`), đếm cú gõ thời gian thực, xin quyền micro; vẫn cần mô hình thật để có kết quả thật. Song song vẫn chờ `durian_android.mpk` + `.meta.json` + `sound_android/` và ba vấn đề dữ liệu.
