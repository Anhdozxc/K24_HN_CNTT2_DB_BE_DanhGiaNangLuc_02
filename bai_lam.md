# Bài làm CinemaBox – Database + Backend

Họ tên: Đỗ Hoàng Anh
Mã sinh viên: B24DTCN300
Lớp: HN_KS24_CNTT2

## Pha 1 (không dùng AI)

Tự đánh dấu phần đã xong trước mốc 1 (chỉ để GV tham khảo, không thay cho kết quả chấm):

- [x] I1  - [x] I2  - [x] I3  - [x] Endpoint GET /api/bookings/{id}
- [x] F1  - [x] F2  - [x] F3  - [x] API khách hàng (tạo, xem, danh sách, validate, lỗi)

Ghi chú (nếu có): Đã rà soát và sửa các lỗi cú pháp/alias ở các câu SQL (I1, I3, F2, F3) và sửa kiểu dữ liệu/tên trường trong `BookingDetailResponse`.

## Pha 2 (được dùng AI)

### Cách bạn chống bán vượt số ghế khi nhiều người đặt cùng lúc

Em kết hợp 3 lớp bảo vệ: khóa theo từng `showtimeId` bằng `ConcurrentHashMap<Long, ReentrantLock>` ở `BookingService` (nằm ngoài transaction), khóa bi quan `LockModeType.PESSIMISTIC_WRITE` khi đọc `Showtime` trong `BookingTransactionService`, và ràng buộc `CHECK (available_seats >= 0)` ở bảng `showtimes` trong `schema.sql`.
Việc đặt `ReentrantLock` theo từng `showtimeId` bên ngoài `@Transactional` giúp các request vào cùng một suất chiếu xếp hàng tuần tự trước khi mượn kết nối DB (tránh nghẽn connection pool hay H2 lock timeout khi cổng thanh toán giả lập mất 80ms mỗi lượt), trong khi các request đặt ở 2 suất chiếu khác nhau vẫn chạy song song bình thường.
Em đã kiểm chứng bằng các test đa luồng (`ExecutorService` + `CountDownLatch`) trong `BookingApiTest`: đặt đồng thời 15 luồng vào suất còn 5 ghế, đặt đồng thời vào 2 suất khác nhau, đặt lẫn request thanh toán lỗi và huỷ vé đồng thời; toàn bộ ghế bán ra khớp đúng số ghế còn lại và không bao giờ âm.

### Cách bạn hoàn tác khi thanh toán lỗi

Toàn bộ nghiệp vụ tạo vé được tách sang bean riêng `BookingTransactionService` với `@Transactional(rollbackFor = Exception.class)` để Spring AOP proxy mở transaction thật (tránh lỗi self-invocation nếu gọi nội bộ cùng class).
Trong transaction đó, em kiểm tra và trừ `availableSeats` trước rồi gọi `paymentGateway.charge(...)`; nếu tổng tiền vượt 1.000.000đ và `FakePaymentGateway` ném `PaymentFailedException`, Spring tự động rollback toàn bộ thay đổi ghế ở DB, không lưu bản ghi `Booking` nào và trả về HTTP 402 `PAYMENT_FAILED` qua `GlobalExceptionHandler`. Nhờ giữ `ReentrantLock` đến khi transaction kết thúc hẳn (commit hoặc rollback xong mới `unlock`), request đến ngay sau đó nhìn thấy đúng số ghế vừa được hoàn tác.

### Test bạn đã viết (tên lớp, tên test, mỗi test kiểm tra điều gì)

1. `SqlQueryVerificationTest`: chạy kiểm tra cả 6 file SQL trên H2 chế độ MySQL
   - `i1PhimDaiDungCotVaThuTu`: kiểm tra cột, điều kiện thể loại DRAMA/COMEDY, thời lượng >= 100 và thứ tự sắp xếp.
   - `i2SuatTheoGiaDungCotVaLocGhe`: kiểm tra lọc giá 90.000–110.000, loại suất hết ghế và sắp xếp.
   - `i3VeDaHuyDungCotVaThuTu`: kiểm tra join vé CANCELLED cùng khách và phim, sắp xếp `created_at` giảm dần.
   - `f1TaoBangPromotionsVaKiemTraRangBuoc`: chạy tạo bảng `promotions` và thử chèn dữ liệu hợp lệ lẫn vi phạm UNIQUE, CHECK, FK.
   - `f2DoanhThuTheoPhongGomPhongChuaBanVe`: thêm phòng chưa có suất và phòng chỉ có vé huỷ để kiểm tra `LEFT JOIN`, `COUNT(DISTINCT s.id)` và `COALESCE(..., 0)`.
   - `f3PhimBanChayDungDieuKienHavingVaThuTu`: kiểm tra lọc phim có >= 2 vé CONFIRMED, tổng lượt đặt và tổng vé.
2. `CustomerApiTest`: kiểm thử CRUD, phân trang và xử lý lỗi API khách hàng
   - `taoKhachHangHopLeMacDinhStandardVaGold`: tạo khách mới mặc định `STANDARD`, tạo khách `GOLD` có số điện thoại.
   - `taoKhachHangSaiValidationTra400CoDetails`: gửi sai tên, email, SĐT, `memberLevel` lạ để kiểm tra 400 `VALIDATION_FAILED` kèm `details` đúng tên trường.
   - `taoKhachHangTrungEmailTra409Conflict`: kiểm tra trùng email trả 409 `CONFLICT` và không tăng số dòng DB.
   - `xemChiTietKhachHang200Va404`: lấy khách theo id (200) và id không tồn tại (404 `NOT_FOUND`).
   - `phanTrangMacDinhSapXepGiamDanVaTrangVuotQua`: kiểm tra mặc định `page=0, size=5`, sắp xếp `createdAt` giảm dần và trang vượt tổng số trang vẫn trả 200 với `content` rỗng.
   - `thamSoPhanTrangHoacJsonSaiTra400BadRequest`: kiểm tra `page < 0`, `size < 1`, `size > 20`, `page=abc` và JSON hỏng trả 400 `BAD_REQUEST`.
3. `BookingApiTest`: kiểm thử đặt vé, hoàn tác, huỷ vé, ràng buộc DB và chạy đồng thời
   - `xemChiTietVeMoiTrangThaiVa404`: kiểm tra `GET /api/bookings/{id}` xem được cả `CONFIRMED` và `CANCELLED` đủ 7 trường, không có trả 404.
   - `datVeStandardVaGoldGiam15PhanTramLamTronXuong`: kiểm tra đặt vé trả 201 đủ 8 trường và khách `GOLD` được giảm 15% làm tròn xuống.
   - `datVeLoiValidation404VaKhongDuGhe`: kiểm tra `quantity` ngoài 1..8 (400), thiếu khách/suất (404), thiếu ghế (409 `NOT_ENOUGH_SEATS`).
   - `thanhToanBiTuChoiTra402VaHoanTacGheTrongDb`: đặt vé > 1.000.000đ nhận 402 `PAYMENT_FAILED`, kiểm tra DB giữ nguyên số ghế và không có vé CONFIRMED mới.
   - `huyVeThanhCongTraGheHuyLan2Tra409VaKhongCoTra404`: huỷ vé 200 cộng lại ghế, huỷ lại lần 2 trả 409 `INVALID_STATE`, id không có trả 404.
   - `jsonHongHoacThamSoIdSaiKieuTra400BadRequest`: kiểm tra JSON lỗi và path param sai kiểu trả 400 `BAD_REQUEST`.
   - `huyCungMotVeDongThoiChiThanhCongMotLan`: 5 luồng cùng huỷ 1 vé, chỉ 1 luồng thành công 200 và ghế chỉ cộng trả đúng 1 lần.
   - `rangBuocDbTuChanUpdateGheAm`: thử `UPDATE available_seats = -1` trực tiếp xuống DB, xác nhận bị chặn bằng `DataIntegrityViolationException`.
   - `datVeDongThoiCungSuatChieuKhongBanVuotGhe`: 15 luồng đặt cùng suất 5 ghế, chỉ 5 thành công 201, 10 nhận 409 `NOT_ENOUGH_SEATS`.
   - `datVeDongThoiHaiSuatChieuKhacNhau`: 12 luồng đặt đồng thời vào 2 suất khác nhau, cả 2 suất bán đúng số ghế.
   - `datVeDongThoiLanRequestThanhToanLoiGiuDungSoGhe`: chạy đồng thời luồng hợp lệ và luồng vượt hạn mức thanh toán, xác nhận mã HTTP và `số ghế ban đầu = ghế còn lại + tổng vé CONFIRMED mới`.

### Nhật ký dùng AI

| # | Bạn hỏi AI điều gì | AI gợi ý gì | Bạn giữ / sửa / bỏ, vì sao |
|---|---|---|---|
| 1 | Cách chống bán vượt ghế khi có nhiều request đặt cùng suất chiếu cùng lúc | Ban đầu AI gợi ý chỉ dùng `@Lock(LockModeType.PESSIMISTIC_WRITE)` trong phương thức `@Transactional` | Sửa: khi ghép với `FakePaymentGateway` ngủ 80ms và chạy nhiều luồng, giữ transaction mở lâu dễ chiếm hết connection pool và tăng nguy cơ lock timeout trên H2. Em thêm `ConcurrentHashMap<Long, ReentrantLock>` theo `showtimeId` bên ngoài `@Transactional` để xếp hàng trước khi mở connection, và đã kiểm chứng lại bằng test đa luồng `datVeDongThoiCungSuatChieuKhongBanVuotGhe` và `datVeDongThoiLanRequestThanhToanLoiGiuDungSoGhe`. |
| 2 | Cách đảm bảo rollback đúng và không dính self-invocation khi tách transaction | AI gợi ý tách phần chạy DB sang một bean riêng (`BookingTransactionService`) thay vì gọi nội bộ trong `BookingService` | Giữ: tách bean riêng giúp `@Transactional(rollbackFor = Exception.class)` luôn đi qua Spring AOP proxy, đảm bảo khi `PaymentFailedException` xảy ra thì transaction rollback thật trước khi nhả `ReentrantLock`. |
| 3 | Cách validate `memberLevel` là `"STANDARD"` hoặc `"GOLD"` mà giá trị lạ trả 400 rõ trường thay vì 500 | AI gợi ý dùng `Enum` trên request DTO hoặc dùng `String` kết hợp `@Pattern` | Giữ phương án `String` + `@Pattern(regexp = "^(STANDARD\|GOLD)$")`: vì nếu dùng `Enum`, khi client truyền giá trị lạ Jackson ném `HttpMessageNotReadableException` nên không trả được `details` chỉ rõ field `memberLevel` như `MethodArgumentNotValidException`. |
| 4 | Có cần trả Entity trực tiếp hoặc dùng `open-in-view` để tránh `LazyInitializationException` không | AI nhắc giữ `open-in-view=false` và chuyển Entity sang DTO bên trong `@Transactional` | Giữ: tuân theo cấu trúc mẫu ở `MovieService`, toàn bộ việc đọc quan hệ `LAZY` như `booking.getCustomer()`, `booking.getShowtime().getMovie()` đều map sang record DTO ngay trong service `@Transactional`. |
