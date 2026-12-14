# Hướng dẫn bật tự xác nhận chuyển khoản bằng SePay

Khi bật, khách quét mã QR chuyển khoản thì đơn **tự chuyển sang Đã thanh toán trong vài giây** sau khi tiền về tài khoản, không cần quản trị viên bấm xác nhận.

```
Khách chuyển khoản (nội dung "STAYGO <số đơn>")
   → ngân hàng → SePay thấy biến động số dư
   → SePay gọi  POST  <địa chỉ website>/payment/sepay-webhook
   → Staygo kiểm tra khóa, tài khoản, số tiền → đơn thành Đã thanh toán
```

Phần mã nguồn đã sẵn sàng. Bạn chỉ cần làm 5 bước cấu hình dưới đây. Nên thử bằng **Test Mode** của SePay trước (giao dịch giả, không mất tiền), sau đó mới chuyển một khoản nhỏ thật.

## Bước 1. Tài khoản SePay

1. Đăng ký tại https://my.sepay.vn và liên kết **tài khoản ngân hàng** của bạn (làm theo hướng dẫn của SePay).
2. Nhớ ba thông tin của tài khoản đó: **mã ngân hàng** (ví dụ `MB`, `VCB`, `ACB`), **số tài khoản**, **tên chủ tài khoản viết hoa không dấu**.

## Bước 2. Điền cấu hình vào `secrets.properties`

File này nằm cạnh `pom.xml` và **không bao giờ được đưa lên GitHub**. Thêm các dòng sau (đừng dán khóa vào chat hay gửi cho người khác):

```properties
# Tài khoản nhận tiền: PHẢI là tài khoản đã liên kết với SePay
vietqr.bank=MB
vietqr.account-number=0123456789
vietqr.account-name=NGUYEN VAN A

# Chọn MỘT trong hai (khuyên dùng chữ ký HMAC):
sepay.webhook-secret=chuoi-bi-mat-do-ban-tu-dat-dai-va-kho-doan
#sepay.api-key=khoa-api-do-ban-tu-dat
```

- Đặt `sepay.webhook-secret` thì Staygo chỉ chấp nhận yêu cầu có **chữ ký HMAC-SHA256 hợp lệ** (chống sửa nội dung và chống gửi lại). Chuỗi này dài, khó đoán; bạn tự đặt rồi nhập đúng chuỗi đó vào SePay ở bước 4.
- Chỉ đặt `sepay.api-key` thì Staygo chấp nhận yêu cầu có header `Authorization: Apikey <khóa>`. Kém an toàn hơn chữ ký.
- Để trống cả hai thì tính năng tắt, đơn QR vẫn chờ quản trị viên xác nhận như cũ.

Khởi động lại web sau khi sửa file.

## Bước 3. Cho SePay gọi được vào máy bạn

SePay là dịch vụ trên mạng nên **không gọi được `localhost`**. Cách nhanh nhất để thử là mở một đường hầm tạm bằng Cloudflare (không cần tài khoản):

```powershell
winget install Cloudflare.cloudflared
cloudflared tunnel --url http://localhost:8080
```

Lệnh in ra một địa chỉ dạng `https://xxxx-xxxx.trycloudflare.com`. Giữ cửa sổ đó mở trong lúc thử. Địa chỉ này **đổi mỗi lần chạy lại**, nên mỗi lần phải cập nhật lại ở bước 4. Khi đưa web lên máy chủ thật có tên miền riêng thì dùng địa chỉ cố định đó.

> Chỉ chia sẻ địa chỉ này cho SePay. Trong lúc đường hầm mở, ai biết địa chỉ cũng vào được website của bạn trên máy này.

## Bước 4. Tạo webhook trong SePay

Vào https://my.sepay.vn/webhooks, chọn **+ Thêm webhook**, điền:

| Mục | Giá trị |
|---|---|
| Sự kiện | **Có tiền vào** |
| URL nhận webhook | `https://xxxx-xxxx.trycloudflare.com/payment/sepay-webhook` |
| Tài khoản ngân hàng | Tài khoản ở bước 1 |
| Định dạng dữ liệu | **JSON** (mặc định) |
| Bảo mật | **HMAC-SHA256** và nhập đúng chuỗi `sepay.webhook-secret` (hoặc **API Key** và nhập đúng `sepay.api-key`) |

SePay chỉ hiện khóa đầy đủ một lần khi lưu, nên nhập đúng chuỗi bạn đã ghi trong `secrets.properties`.

## Bước 5. Thử

### 5a. Không mất tiền: Test Mode

1. Bật công tắc **Test mode** ở thanh menu trái của my.sepay.vn. Webhook, tài khoản ngân hàng và khóa trong Test Mode **tách riêng** với Live, nên tạo lại webhook (bước 4) và tài khoản trong Test Mode.
2. Trên Staygo: đăng nhập khách, đặt phòng, bấm **Chuyển khoản bằng mã QR**, nhớ **số đơn** (nội dung dạng `STAYGO 12`).
3. Trong SePay Test Mode: **Giao dịch → Mô phỏng giao dịch**, chọn tài khoản, nhập **đúng số tiền** của đơn, **nội dung `STAYGO 12`** (đúng số đơn), bấm **Gửi giao dịch thử**.
4. Trang QR của khách tự đổi sang **Đã thanh toán** sau vài giây.

### 5b. Tiền thật: chuyển một khoản nhỏ

Tắt Test Mode, tạo đơn có giá nhỏ (ví dụ phòng 200.000đ), quét mã QR bằng ứng dụng ngân hàng và chuyển đúng số tiền. Đơn tự xác nhận sau vài giây. Xem lịch sử gọi webhook ở https://my.sepay.vn/webhookslog.

## Quy tắc xử lý của Staygo

| Tình huống | Kết quả |
|---|---|
| Đúng số tiền, đơn đang chờ | Đơn **Đã thanh toán** |
| Chuyển **dư** | Đơn Đã thanh toán, phần dư thành khoản chờ hoàn |
| Chuyển **thiếu** | Đơn **không** được xác nhận, số đã nhận thành khoản chờ hoàn |
| Đơn đã hủy, phòng còn trống | Khôi phục đơn thành Đã thanh toán |
| Đơn đã hủy mà phòng đã có người đặt, hoặc đơn đã trả rồi | Toàn bộ khoản thành khoản chờ hoàn |
| SePay gửi lại cùng một giao dịch | Chỉ tính một lần |
| Nội dung không có mã đơn, tiền ra, sai tài khoản | Bỏ qua |

Các khoản chờ hoàn hiện ở mục **Hoàn tiền chờ xử lý** của trang quản trị. **Việc chuyển tiền hoàn vẫn do bạn làm thủ công** (SePay chỉ báo tiền vào).

## Khi không thấy đơn tự xác nhận

| Dấu hiệu | Nguyên nhân thường gặp |
|---|---|
| Nhật ký webhook của SePay báo lỗi 401 | Sai chuỗi bí mật hoặc khóa, hoặc đồng hồ máy lệch quá 5 phút so với giờ chuẩn (khi dùng chữ ký) |
| Nhật ký báo 503 | Chưa điền `sepay.webhook-secret` hoặc `sepay.api-key`, hoặc chưa khởi động lại web |
| Nhật ký báo không kết nối được | Đường hầm đã tắt hoặc địa chỉ đã đổi |
| Nhật ký báo 200 nhưng đơn không đổi | Sai số tài khoản trong `vietqr.account-number`, sai nội dung (thiếu `STAYGO <số đơn>`), hoặc giao dịch ra chứ không phải vào. Xem log của Staygo dòng "Webhook SePay giao dịch ...: IGNORED" |
| Khách chuyển xong nhưng chưa thấy đổi | Bấm **Tôi đã chuyển khoản** để đơn được giữ cho quản trị viên xác nhận tay |

## Bảo mật

- Khóa và chuỗi bí mật chỉ nằm trong `secrets.properties`. Nếu nghi ngờ lộ, tạo chuỗi mới ở cả hai nơi (Staygo và SePay).
- Địa chỉ webhook không đòi đăng nhập nhưng **từ chối mọi yêu cầu không có chữ ký hoặc khóa hợp lệ**.
- Dùng HTTPS khi đưa lên mạng thật. Có thể giới hạn chỉ cho phép các địa chỉ IP gửi webhook của SePay (danh sách công khai trong tài liệu của SePay).
