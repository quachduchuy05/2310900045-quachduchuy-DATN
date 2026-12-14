# Staygo - Website đặt phòng homestay

Website đặt phòng homestay tại Việt Nam, tích hợp trợ lý du lịch AI (Google Gemini), thanh toán VNPay và chuyển khoản mã QR (VietQR, tự xác nhận khi tiền về qua SePay).

## Chức năng

| Vai trò | Chức năng chính |
|---|---|
| **Khách vãng lai** | Xem và tìm homestay theo từ khóa, ngày còn phòng, số khách, giá; tìm bằng câu nói tự nhiên; xem đánh giá; đăng ký, đăng nhập (mật khẩu hoặc Google) |
| **Khách (USER)** | Đặt phòng, xem tổng tiền trước khi xác nhận; thanh toán VNPay hoặc chuyển khoản QR; hủy đơn (đơn đã thanh toán được hoàn tiền theo chính sách); đếm ngược thời gian giữ phòng; xem lịch sử giao dịch, lý do thất bại và in biên lai; đánh giá sau khi ở; lập lịch trình bằng AI kèm thẻ phòng và nút đặt phòng; sửa hồ sơ, đổi mật khẩu; xin làm chủ nhà |
| **Chủ nhà (HOST)** | Đăng homestay (chờ Admin duyệt); quản lý phòng, giá và ảnh; theo dõi đơn, doanh thu, giao dịch; cập nhật trạng thái đơn |
| **Quản trị (ADMIN)** | Thống kê; duyệt yêu cầu làm chủ nhà; duyệt hoặc từ chối bài đăng homestay; khóa tài khoản, đổi vai trò; ẩn homestay; xử lý đơn; xác nhận chuyển khoản; xác nhận đã hoàn tiền; xóa đánh giá vi phạm; xem mọi giao dịch |

Sơ đồ use case, ERD, trạng thái đơn và các luồng nghiệp vụ: [docs/so-do.md](docs/so-do.md).

## Công nghệ

- Java 21, Spring Boot 3.5 (Web MVC, Security, Data JPA, Validation, OAuth2 Client)
- Thymeleaf, CSS và JavaScript thuần
- MySQL 8 (H2 trong RAM cho chế độ thử và test)
- Maven (đã kèm Maven Wrapper)

## Cài đặt và chạy

Cần có **JDK 21 trở lên**. Các lệnh dưới đây dùng PowerShell trên Windows; trên macOS/Linux thay `.\mvnw.cmd` bằng `sh mvnw`.

### Cách 1: chạy thử, không cần MySQL

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
```

Mở http://localhost:8080. Dữ liệu mẫu (15 homestay ở 14 điểm đến, kèm đánh giá) được tạo sẵn và mất khi tắt ứng dụng.

### Cách 2: chạy với MySQL

1. Cài MySQL 8 và bật dịch vụ.
2. Sao chép `secrets.example.properties` thành `secrets.properties`, điền tài khoản và mật khẩu MySQL.
3. Chọn cách khởi tạo dữ liệu cho lần chạy đầu (ghi trong `secrets.properties`):
   - Có dữ liệu mẫu để demo: `app.demo-data=true`
   - Dữ liệu trống: đặt `app.admin.email` và `app.admin.password` (từ 8 ký tự)
4. Chạy:

```powershell
.\mvnw.cmd spring-boot:run
```

Ứng dụng tự tạo database `staygo` và các bảng. Nếu muốn tạo bằng tay, chạy lần lượt [database/create-database.sql](database/create-database.sql) rồi [database/schema.sql](database/schema.sql).

### Nạp thêm dữ liệu mẫu vào CSDL đang dùng

Muốn có đủ homestay và đánh giá để demo mà không xóa dữ liệu cũ, chạy một lần:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--app.demo-data=true"
```

Hệ thống chỉ **bổ sung phần còn thiếu** (so theo tên homestay), không xóa hay ghi đè. Ảnh mẫu (nguồn Unsplash, dùng theo Unsplash License) nằm trong `static/images/sample` nên chạy được khi không có mạng. Đặt `app.demo-data.showcase=false` nếu chỉ muốn 3 homestay gốc.

### Tài khoản mẫu (khi `app.demo-data=true`)

Mật khẩu đều là `123456`. **Không dùng khi đưa website lên mạng.**

| Vai trò | Email |
|---|---|
| Quản trị | `admin@staygo.vn` |
| Chủ nhà | `host@staygo.vn` |
| Khách | `user@staygo.vn` |

## Dịch vụ bên ngoài (tùy chọn)

Điền vào `secrets.properties` (file này không đưa lên git). Để trống thì website dùng phương án thay thế.

| Dịch vụ | Thuộc tính | Khi chưa cấu hình |
|---|---|---|
| Gemini AI | `gemini.api-key` | Tìm kiếm dùng bộ quy tắc, lịch trình dùng bản mẫu, đánh giá hiện đoạn trích |
| Đăng nhập Google | `app.google.client-id`, `app.google.client-secret` | Nút Google tắt |
| Chuyển khoản QR | `vietqr.bank`, `vietqr.account-number`, `vietqr.account-name` | Hiện **mã QR mô phỏng**, không chuyển được tiền (tắt bằng `vietqr.demo=false`; tự tắt khi VNPay đã cấu hình) |
| Tự xác nhận chuyển khoản (SePay) | `sepay.webhook-secret` hoặc `sepay.api-key` | Đơn QR chờ quản trị viên xác nhận. Cách bật: [docs/huong-dan-sepay.md](docs/huong-dan-sepay.md) |
| VNPay | `vnpay.tmn-code`, `vnpay.hash-secret` | Dùng **cổng thanh toán giả lập** |

- Gemini: lấy khóa tại https://aistudio.google.com/apikey
- Google: tạo OAuth client loại *Web application*, Redirect URI là `http://localhost:8080/login/oauth2/code/google`
- VNPay sandbox: đăng ký tại https://sandbox.vnpayment.vn/devreg/

> Cổng giả lập cho phép "thanh toán" mà không mất tiền. Phải cấu hình VNPay thật trước khi đưa website vào sử dụng.

## Cấu hình nghiệp vụ

Trong [application.properties](src/main/resources/application.properties):

| Thuộc tính | Mặc định | Ý nghĩa |
|---|---|---|
| `booking.pending-expire-minutes` | 15 | Thời gian giữ phòng chờ thanh toán |
| `booking.max-pending-per-user` | 3 | Số đơn chờ thanh toán tối đa của một khách |
| `booking.refund.full-days` | 3 | Khách hủy đơn đã thanh toán trước ngày nhận phòng từ số ngày này được hoàn 100% |
| `booking.refund.partial-percent` | 50 | Phần trăm hoàn khi hủy muộn hơn; từ ngày nhận phòng không tự hủy được |
| `ai.max-calls-per-hour` | 20 | Số lần gọi AI mỗi người mỗi giờ (tìm kiếm, lịch trình) |
| `app.upload-dir` | `uploads` | Thư mục lưu ảnh tải lên (cần sao lưu riêng) |

## Kiểm thử

```powershell
.\mvnw.cmd test
```

Test chạy trên H2, giả lập Gemini và không dùng khóa thật. Đừng ghi khóa vào `src/test/resources`.

## Cấu trúc dự án

```
src/main/java/com/quachduchuy/
  config/       Bảo mật, đăng nhập Google, dữ liệu khởi tạo, VietQR
  controller/   Xử lý yêu cầu web
  service/      Nghiệp vụ: đặt phòng, thanh toán, AI, đánh giá
  repository/   Truy vấn CSDL
  entity/       Bảng dữ liệu
  dto/          Dữ liệu biểu mẫu
  exception/    Lỗi nghiệp vụ
src/main/resources/
  templates/    Giao diện Thymeleaf
  static/       CSS, JavaScript, ảnh
database/       Script MySQL
docs/           Sơ đồ
```

## Các điểm kỹ thuật đáng chú ý

- **Chống đặt trùng:** khóa dòng phòng (`SELECT ... FOR UPDATE`) rồi kiểm tra khoảng ngày giao nhau trong cùng giao dịch.
- **Thanh toán an toàn:** kiểm tra chữ ký HMAC-SHA512 và số tiền VNPay trả về; xử lý lặp lại không cộng trùng.
- **AI có kiểm soát:** AI chỉ tạo bộ lọc hoặc văn bản gợi ý; kết quả phòng lấy từ CSDL; dữ liệu AI trả về được kiểm tra lại; email và số điện thoại được che trước khi gửi.
- **AI gắn dữ liệu thật, bấm là đặt được:** lịch trình đọc phòng còn trống đúng ngày đi (giá, tiện ích, điểm đánh giá, tổng tiền) từ CSDL; phòng AI chọn có nút "Đặt phòng này" điền sẵn ngày và số khách; mã phòng AI tự nghĩ ra bị loại.
- **Kiểm duyệt hai bước:** đăng ký làm chủ nhà phải được Admin duyệt; homestay mới cũng phải được duyệt mới hiển thị, bài bị từ chối kèm lý do và gửi lại được. Homestay của tài khoản bị khóa hoặc mất quyền chủ nhà tự ngừng hiển thị.
- **Ảnh tải lên:** nhận diện loại ảnh theo nội dung file, đổi tên ngẫu nhiên, giới hạn 5MB.

## Hạn chế hiện tại

- Chưa có quên mật khẩu, gửi email, giới hạn số lần đăng nhập sai.
- Chuyển khoản QR cần quản trị viên xác nhận thủ công, trừ khi bật SePay (tiền về tự xác nhận; hoàn tiền vẫn thủ công).
- Hoàn tiền do Admin chuyển thủ công rồi đánh dấu; chưa gọi API hoàn tiền của VNPay. Phần phí giữ lại khi khách hủy muộn chưa tính vào doanh thu.
- Danh sách chưa phân trang.
