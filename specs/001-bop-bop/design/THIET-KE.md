# Thiết kế Bộp Bộp cho Android

Ảnh mẫu: `man-hinh/` (390 × 844 dp). Hình chú Tư: `chu-tu/` (`.webp` nền trong suốt để dùng trong app, `.svg` là bản gốc). SVG có `<pattern>` nên không đổi thẳng sang VectorDrawable được; dùng `.webp`.

## Màu
| Tên | Mã | Dùng cho |
|---|---|---|
| Giấy | #F2E6C8 | Nền |
| Thẻ | #FBF4E0 | Thẻ, bong bóng lời thoại, nút phụ |
| Mực | #33230F | Chữ |
| Xanh lá | #2F4A24 | Tên app, liên kết, vạch độ chắc chắn |
| Vàng cơm | #F2BE3A | Nút chính, nhãn "Chín" (chữ Mực) |
| Vàng đậm | #B98213 | Bóng cứng dưới nút chính |
| Nâu đất | #6B4226 | Viền |
| Chưa chín | #466B2A | Nhãn, chữ trắng |
| Chín quá | #8A4B1F | Nhãn, chữ trắng |
| Chưa chắc | #DCCB9E | Nhãn, chữ Mực |
| Vạch trống | #D3C195 | Độ chắc chắn |

## Chữ
- Tiêu đề, nút chính, nhãn kết quả: **Baloo 2** ExtraBold. Tên app 38 sp, tiêu đề màn 26 sp, nút chính 28 sp, kết quả 52 sp.
- Nội dung: **Be Vietnam Pro** 400/600/700, cỡ 16–20 sp, nhỏ nhất 14 sp.
- Đóng gói font trong app kèm giấy phép OFL. Không tải font lúc chạy.

## Kích thước
- Lề ngang 22 dp, khoảng cách 16 dp. Nút chính cao 72 dp, bo 22 dp, bóng cứng 5 dp. Nút phụ cao 56 dp, viền 2,5 dp. Vùng chạm tối thiểu 48 dp.
- Chữ phóng to 200% hoặc máy nhỏ: cho cuộn, không cắt chữ, thu nhỏ chú Tư trước.

## Khác với ảnh mẫu
- Bỏ dòng "Xem thử kết quả" ở màn Đang nghe (chỉ có trong bản phác).
- Không hiện thẻ giá cho đến Phase 8.
- Ẩn mục "Gửi bản ghi giúp chú" trong Cài đặt cho đến Phase 8.
- Lịch sử trong ảnh là dữ liệu ví dụ.
- Độ chắc chắn hiện Cao / Vừa, không hiện phần trăm. Ngưỡng chờ T1.5.
