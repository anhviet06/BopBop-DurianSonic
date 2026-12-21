# Tasks "Bộp Bộp" (v2)

Mỗi phase dừng chờ `DUYỆT PHASE <số>`.

- [x] Phase 0: T0.1, T0.2, T0.4 (một phần), T0.5, T0.6
- [ ] Phase 0: T0.3 (chờ file trọng số), T0.4 (chờ WAV)
- [ ] Phase 1: T1.1 tách crate; T1.2 API; T1.3 chuẩn (cần trọng số + WAV); T1.4 test đối chiếu (≤0,001); T1.5 hiệu chỉnh trên validation
- [ ] Phase 2 (máy ảo): T2.1 dự án + .so; T2.2 JNI; T2.3 màn thử; T2.4 đối chiếu (≤0,01); T2.5 đo
- [ ] Phase 3 (máy ảo): T3.1–T3.5 thu âm; T3.6 nguồn âm giả lập; T3.7 micro ảo
- [ ] Phase 4: T4.1–T4.6 giao diện, Chú Tư
- [ ] Phase 5: T5.1–T5.4 lịch sử, phản hồi, ngôn ngữ
- [ ] Phase 6: máy thật T6.1–T6.6
- [ ] Phase 7: T7.1–T7.4 kiểm thử, APK
- [ ] Phase 8: KHÓA (giá, gửi dữ liệu)

## Ghi chú quyết định (sau Phase 1a)
- [ ] **Lọc nhiễu nền trong `Strict`** (lõi): hiện nhiễu trắng cho 6 "cú gõ hợp lệ". Sẽ thêm cổng ở `Strict`, **chờ WAV thật để chọn ngưỡng**. Chưa làm.
- [ ] Cho crate gốc dùng lại `durian-sonic-core`: làm sau khi có chuẩn WAV thật.
- Chưa dùng con số Macro-F1 99,1% ở bất cứ đâu. 528 so với 530 bản ghi test: **chờ máy train**.
