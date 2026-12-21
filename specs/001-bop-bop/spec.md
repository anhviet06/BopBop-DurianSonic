# Đặc tả: Bộp Bộp, app đoán độ chín sầu riêng

- **Ngày tạo:** 2026-12-21
- **Trạng thái:** Bản nháp, chờ duyệt
- **Phạm vi:** Bản đầu (v1), Android, phát hành bằng file APK

Tài liệu này chỉ nói app **làm gì** và **vì sao**. Công nghệ nằm ở bước `plan`.

## 1. Mục tiêu

Người mua sầu riêng thường không biết trái đã chín chưa nếu chưa bổ. Bộp Bộp nghe tiếng gõ vào vỏ và ước lượng trái **Chưa chín / Chín / Chín quá**, để người mua chọn trái dễ hơn ngay tại chợ hoặc siêu thị.

## 2. Người dùng chính

Người mua ăn, thường đang đứng ngoài chợ: ồn, nắng, một tay cầm điện thoại, một tay gõ, có khi không có mạng.

## 3. Câu chuyện người dùng

### US1. Gõ và biết độ chín (P1, bắt buộc)

Người mua bấm "Gõ thử", gõ vài cú và nhận kết quả.

**Điều kiện chấp nhận**
1. Khi đã cho phép dùng micro và bấm "Gõ thử", app bắt đầu nghe và đếm từng cú gõ rõ.
2. Khi đủ số cú gõ rõ, app tự dừng và phân tích.
3. Khi có kết quả, app hiện độ chín, độ chắc chắn và một lời khuyên ngắn.
4. Khi mô hình không đủ chắc, app hiện "Chưa chắc" và mời gõ lại, không đưa ra độ chín.
5. Khi xung quanh quá ồn hoặc chờ lâu không có cú gõ, app báo lý do và cách khắc phục.
6. Khi không có mạng, toàn bộ US1 vẫn chạy.

### US2. Xem lại lịch sử (P2)

**Điều kiện chấp nhận**
1. Mỗi lần đo có kết quả được lưu trên máy, kèm ngày giờ, độ chín và độ chắc chắn.
2. Người dùng xóa được từng lần đo hoặc toàn bộ lịch sử.

### US3. Báo kết quả đúng hay sai (P2)

Sau khi bổ trái, người dùng báo lại kết quả thật.

**Điều kiện chấp nhận**
1. Báo được ở màn hình kết quả hoặc trong lịch sử.
2. Nếu chọn "Sai", app hỏi độ chín thật là gì.
3. Mặc định phản hồi chỉ lưu trên máy.
4. App chỉ gửi phản hồi và bản ghi âm về khi người dùng đã đồng ý rõ ràng. Quyền này mặc định tắt và tắt lại được bất cứ lúc nào.

### US4. Xem giá tham khảo (P3)

**Điều kiện chấp nhận**
1. Thẻ giá ở trang chính hiện khoảng giá theo giống, loại giá (bán lẻ, chợ đầu mối, tại vườn), nguồn và ngày cập nhật.
2. Khi mất mạng, thẻ hiện giá đã lưu gần nhất kèm ngày.
3. Khi chưa từng có dữ liệu, thẻ ghi "Chưa có giá" và không ảnh hưởng phần đo.
4. Không trộn giá tại vườn với giá bán lẻ thành một con số.

### US5. Đổi ngôn ngữ (P3)

App có tiếng Việt và tiếng Anh, lần đầu mở theo ngôn ngữ máy, đổi được trong cài đặt.

## 4. Màn hình

1. **Trang chính:** nút lớn "Gõ thử", thẻ giá tham khảo, lối vào lịch sử và cài đặt
2. **Đang nghe:** số cú gõ đã nhận, cảnh báo ồn, nút hủy
3. **Kết quả:** độ chín, độ chắc chắn, lời khuyên, nút Đúng / Sai, nút gõ lại
4. **Lịch sử**
5. **Cài đặt:** ngôn ngữ, quyền gửi dữ liệu, thông tin app

## 5. Yêu cầu chức năng

- **FR-01:** Chấp nhận cú gõ bằng tay, cán dao hoặc que gỗ.
- **FR-02:** Không loại cú gõ chỉ vì âm đanh, vì đó có thể là trái chưa chín.
- **FR-03:** Phân tích âm thanh ngay trên máy.
- **FR-04:** Kết quả phải khớp với mô hình gốc khi dùng cùng một file ghi âm.
- **FR-05:** Luôn ghi kết quả bằng chữ, không chỉ bằng màu hoặc hình nhân vật.
- **FR-06:** Ghi rõ kết quả là ước lượng và app đã được kiểm tra trên giống nào.
- **FR-07:** Không yêu cầu đăng nhập.
- **FR-08:** Chỉ xin quyền micro khi người dùng bấm đo lần đầu, kèm giải thích ngắn.
- **FR-09:** Có hướng dẫn gõ ngắn ở lần đầu, xem lại được sau.

## 6. Nhân vật: Chú Tư

Bác nhà vườn miền Tây hiền, vui tính: áo bà ba nâu, nón lá hơi hất ra sau để lộ mặt, khăn rằn, tay cầm que gỗ.

| Trạng thái | Chú Tư | Lời thoại nháp |
|---|---|---|
| Trang chính | Cười, giơ que gõ | "Gõ thử trái nào, chú nghe cho!" |
| Đang nghe | Nghiêng đầu, áp tai vào trái | "Gõ đi con, chú đang nghe..." |
| Chưa chín | Lắc đầu, xua tay | "Chưa ăn được đâu, để thêm rồi gõ lại nghen." |
| Chín | Cười tươi, giơ ngón cái | "Vừa ăn rồi đó!" |
| Chín quá | Bật cười, gãi má | "Chín kỹ rồi, cơm có thể nhão. Hợp ai thích ăn mềm." |
| Chưa chắc | Gãi đầu | "Chú nghe chưa rõ, gõ lại giúp chú nghen." |

Bản đầu dùng 6 hình tĩnh, chuyển động nhẹ.

## 7. Phong cách

- Mộc mạc: nền giấy cũ, xanh lá đậm, vàng cơm sầu riêng, nâu đất.
- Chữ to, tương phản cao, nút lớn, dùng được bằng một tay ngoài nắng.

## 8. Tiêu chí thành công (đề xuất, chờ duyệt)

- **SC-01:** Từ cú gõ cuối đến khi có kết quả không quá 2 giây trên máy thử.
- **SC-02:** Người mới dùng tự đo được lần đầu mà không cần ai chỉ.
- **SC-03:** Với bộ WAV mẫu, độ chín app dự đoán trùng 100% với mô hình trên máy tính.
- **SC-04:** Đã thử trên 20–30 trái mới, có bổ ra đối chiếu và ghi lại kết quả.

## 9. Ngoài phạm vi bản đầu

Chatbot, so sánh nhiều trái, iPhone, tài khoản, phát hành trên Google Play.

## 10. Cần làm rõ

1. Hai giống sầu riêng chính trong dữ liệu là gì?
2. Cần tối thiểu bao nhiêu cú gõ? Tạm đề xuất 5, chốt sau khi thử trên dữ liệu.
3. Ngưỡng "Chưa chắc" là bao nhiêu? Chốt sau khi hiệu chỉnh độ tin cậy của mô hình.
4. Lấy giá từ nguồn nào? Cần kiểm tra điều khoản hoặc xin phép trước.
5. Ai vận hành và trả phí server cho phần giá và phần nhận bản ghi?
