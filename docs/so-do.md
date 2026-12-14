# Sơ đồ hệ thống Staygo

Sơ đồ viết bằng Mermaid, hiển thị trực tiếp trên GitHub.

1. [Use case](#1-use-case)
2. [Mô hình dữ liệu (ERD)](#2-mô-hình-dữ-liệu-erd)
3. [Trạng thái đơn đặt phòng](#3-trạng-thái-đơn-đặt-phòng)
4. [Đặt phòng và thanh toán VNPay](#4-đặt-phòng-và-thanh-toán-vnpay)
5. [Chuyển khoản mã QR](#5-chuyển-khoản-mã-qr)
6. [Tìm phòng bằng câu nói](#6-tìm-phòng-bằng-câu-nói)
7. [Duyệt bài đăng homestay](#7-duyệt-bài-đăng-homestay)
8. [Hủy đơn và hoàn tiền](#8-hủy-đơn-và-hoàn-tiền)
9. [Lịch trình AI gắn dữ liệu thật](#9-lịch-trình-ai-gắn-dữ-liệu-thật)
10. [Tự xác nhận chuyển khoản bằng SePay](#10-tự-xác-nhận-chuyển-khoản-bằng-sepay)

## 1. Use case

Khách đã đăng nhập làm được mọi việc của khách vãng lai. Admin vào được cả khu vực chủ nhà.

```mermaid
flowchart LR
    G(["Khách vãng lai"])
    U(["Khách (USER)"])
    H(["Chủ nhà (HOST)"])
    A(["Quản trị (ADMIN)"])

    subgraph Staygo
        UC1(["Tìm và xem homestay"])
        UC2(["Tìm bằng câu nói"])
        UC3(["Đăng ký, đăng nhập"])
        UC4(["Đặt phòng"])
        UC5(["Thanh toán VNPay hoặc QR"])
        UC6(["Quản lý đơn của tôi"])
        UC7(["Đánh giá homestay"])
        UC8(["Lập lịch trình bằng AI"])
        UC9(["Quản lý hồ sơ"])
        UC10(["Quản lý homestay, phòng, giá"])
        UC11(["Cập nhật đơn của homestay"])
        UC12(["Xem doanh thu, giao dịch"])
        UC13(["Quản lý người dùng"])
        UC14(["Ẩn homestay, xóa đánh giá"])
        UC15(["Xác nhận chuyển khoản"])
        UC16(["Duyệt yêu cầu làm chủ nhà"])
        UC17(["Xin làm chủ nhà"])
        UC18(["Duyệt bài đăng homestay"])
        UC19(["Hủy đơn đã thanh toán"])
        UC20(["Xác nhận đã hoàn tiền"])
    end

    G --- UC1
    G --- UC2
    G --- UC3
    U --- UC4
    U --- UC5
    U --- UC6
    U --- UC7
    U --- UC8
    U --- UC9
    H --- UC10
    H --- UC11
    H --- UC12
    A --- UC11
    A --- UC12
    A --- UC13
    A --- UC14
    A --- UC15
    A --- UC16
    U --- UC17
    A --- UC18
    U --- UC19
    A --- UC20
```

## 2. Mô hình dữ liệu (ERD)

Chi tiết kiểu dữ liệu và ràng buộc: [database/schema.sql](../database/schema.sql).

```mermaid
erDiagram
    users ||--o{ homestays : "làm chủ"
    users ||--o{ bookings : "đặt"
    users ||--o{ reviews : "viết"
    users ||--o{ trip_plans : "lưu"
    homestays ||--o{ rooms : "có"
    homestays ||--o{ reviews : "nhận"
    rooms ||--o{ bookings : "được đặt"
    bookings ||--o{ payments : "thanh toán"
    bookings ||--o{ refunds : "hoàn tiền"
    bookings ||--o| reviews : "được đánh giá"

    users {
        bigint id PK
        varchar email UK
        varchar password
        varchar full_name
        varchar phone
        enum role
        bit enabled
        varchar google_id UK
        bit google_only
        datetime host_requested_at
        datetime created_at
    }
    homestays {
        bigint id PK
        bigint host_id FK
        varchar name
        varchar city
        varchar address
        text description
        varchar image_url
        varchar amenities
        bit active
        varchar review_summary
        varchar review_summary_key
        datetime approval_requested_at
        varchar rejection_reason
        datetime created_at
    }
    rooms {
        bigint id PK
        bigint homestay_id FK
        varchar name
        decimal price_per_night
        int capacity
        text description
        varchar image_url
        bit available
    }
    bookings {
        bigint id PK
        bigint user_id FK
        bigint room_id FK
        date check_in
        date check_out
        int guests
        decimal total_price
        enum status
        varchar note
        datetime transfer_reported_at
        datetime created_at
    }
    payments {
        bigint id PK
        bigint booking_id FK
        varchar txn_ref UK
        decimal amount
        enum status
        varchar method
        varchar vnp_transaction_no
        varchar response_code
        varchar bank_code
        datetime created_at
        datetime paid_at
    }
    refunds {
        bigint id PK
        bigint booking_id FK
        decimal amount
        varchar reason
        varchar receiver_account
        datetime created_at
        datetime completed_at
        varchar reference
    }
    reviews {
        bigint id PK
        bigint booking_id FK
        bigint user_id FK
        bigint homestay_id FK
        int rating
        varchar comment
        datetime created_at
    }
    trip_plans {
        bigint id PK
        bigint user_id FK
        varchar destination
        int days
        decimal budget
        varchar interests
        text content
        datetime created_at
    }
```

## 3. Trạng thái đơn đặt phòng

Đơn ở trạng thái `PENDING`, `PAID` và `COMPLETED` đều giữ lịch phòng.

```mermaid
stateDiagram-v2
    [*] --> PENDING : Khách xác nhận đặt
    PENDING --> PAID : VNPay thành công hoặc Admin xác nhận tiền
    PENDING --> CANCELLED : Khách, chủ nhà hoặc Admin hủy
    PENDING --> CANCELLED : Quá hạn thanh toán (trừ đơn đã báo chuyển khoản)
    PAID --> COMPLETED : Chủ nhà hoặc Admin (từ ngày nhận phòng)
    PAID --> COMPLETED : Tự động sau ngày trả phòng
    PAID --> CANCELLED : Khách (trước ngày nhận), chủ nhà hoặc Admin hủy, tạo khoản hoàn tiền
    CANCELLED --> PAID : Tiền đến muộn, phòng còn trống, đơn chưa có khoản hoàn
    COMPLETED --> [*]
    CANCELLED --> [*]
```

## 4. Đặt phòng và thanh toán VNPay

```mermaid
sequenceDiagram
    actor K as Khách
    participant W as Staygo
    participant DB as CSDL
    participant V as VNPay

    K->>W: Chọn phòng, ngày, số khách
    W-->>K: Trang xác nhận (số đêm, tổng tiền)
    K->>W: Xác nhận đặt
    W->>DB: Khóa người dùng và phòng, kiểm tra trùng lịch
    alt Phòng còn trống
        W->>DB: Tạo đơn PENDING
        K->>W: Thanh toán VNPay
        W->>DB: Tạo giao dịch PENDING
        W-->>K: Chuyển sang VNPay (URL có chữ ký)
        K->>V: Thanh toán
        V->>W: IPN (máy chủ gọi máy chủ)
        V-->>K: Chuyển về Return URL
        K->>W: Kết quả kèm chữ ký
        W->>W: Kiểm tra chữ ký và số tiền
        W->>DB: Giao dịch SUCCESS, đơn PAID (chỉ xử lý một lần)
    else Đã có người đặt
        W-->>K: Báo phòng đã kín
    end
```

Khi chưa cấu hình VNPay, bước chuyển sang VNPay được thay bằng cổng thanh toán giả lập trong website.

## 5. Chuyển khoản mã QR

```mermaid
sequenceDiagram
    actor K as Khách
    actor A as Quản trị
    participant W as Staygo
    participant B as Ngân hàng

    K->>W: Chọn "Chuyển khoản bằng mã QR"
    W-->>K: Mã QR (số tiền, nội dung STAYGO + số đơn)
    K->>B: Quét mã và chuyển tiền
    K->>W: Bấm "Tôi đã chuyển khoản"
    W->>W: Giữ đơn, tạo giao dịch chờ xác nhận
    A->>B: Kiểm tra sao kê
    alt Đã nhận tiền
        A->>W: Xác nhận
        W->>W: Giao dịch SUCCESS, đơn PAID
    else Không nhận được
        A->>W: Từ chối
        W->>W: Giao dịch FAILED, đơn CANCELLED
    end
```

## 6. Tìm phòng bằng câu nói

```mermaid
flowchart TD
    Q["Câu tìm kiếm của người dùng"] --> C{"Có khóa Gemini và còn lượt?"}
    C -- Có --> M["Che email, số điện thoại"] --> AI["Gemini trả về JSON"]
    AI --> V{"JSON hợp lệ?"}
    V -- Có --> F["Kiểm tra từng giá trị, tạo bộ lọc"]
    V -- Không --> R["Bộ quy tắc dự phòng"]
    C -- Không --> R
    F --> S["Tìm kiếm trong CSDL"]
    R --> S
    S --> KQ["Kết quả và bộ lọc để người dùng chỉnh"]
```

## 7. Duyệt bài đăng homestay

Chỉ bài **đã duyệt** mới hiển thị cho khách và đặt được. Chủ bài và Admin xem trước được bài chưa duyệt. Homestay do Admin tạo không cần duyệt.

```mermaid
stateDiagram-v2
    state "Chờ duyệt" as P
    state "Đã duyệt" as A
    state "Bị từ chối" as R
    [*] --> P : Chủ nhà đăng bài
    P --> A : Admin duyệt
    P --> R : Admin từ chối, ghi lý do
    R --> P : Chủ nhà sửa và gửi lại
    A --> A : Sửa nội dung, phòng, giá (không cần duyệt lại)
```

## 8. Hủy đơn và hoàn tiền

Khách hủy trước ngày nhận phòng từ 3 ngày được hoàn 100%, muộn hơn được 50% (đổi được trong cấu hình). Từ ngày nhận phòng không tự hủy được. Chủ nhà hoặc Admin hủy thì khách được hoàn đủ.

```mermaid
sequenceDiagram
    actor K as Khách
    actor A as Quản trị
    participant W as Staygo
    participant B as Ngân hàng / VNPay

    K->>W: Xem đơn đã thanh toán
    W-->>K: Số tiền được hoàn nếu hủy bây giờ
    K->>W: Hủy đơn, gửi tài khoản nhận tiền
    W->>W: Khóa đơn, kiểm tra lại mức hoàn
    W->>W: Đơn CANCELLED, nhả phòng, tạo khoản chờ hoàn
    A->>B: Chuyển tiền cho khách
    A->>W: Ghi mã giao dịch, xác nhận đã hoàn
    W-->>K: Khoản hoàn chuyển sang "Đã hoàn"
```

Thanh toán trùng, hoặc tiền đến khi phòng đã có người khác đặt, cũng tạo khoản chờ hoàn.

## 9. Lịch trình AI gắn dữ liệu thật

AI chỉ được chọn trong các phòng **thật, còn trống đúng ngày đi**. Phòng AI chọn có nút đặt ngay.

```mermaid
sequenceDiagram
    actor K as Khách
    participant W as Staygo
    participant DB as CSDL
    participant G as Gemini

    K->>W: Điểm đến, ngày đi, số người, ngân sách, sở thích
    W->>DB: Phòng còn trống ngày đó, đủ chỗ, giá phù hợp
    DB-->>W: Danh sách phòng và điểm đánh giá
    W->>G: Yêu cầu + danh sách phòng thật (có mã phòng)
    G-->>W: Lịch trình, gắn thẻ [[room:mã]] sau phòng đã chọn
    W->>W: Kiểm tra từng mã với danh sách thật, bỏ mã lạ và thẻ lặp
    W-->>K: Lịch trình + thẻ phòng (giá, tổng tiền, đánh giá)
    K->>W: Bấm "Đặt phòng này" (đã điền ngày, số khách)
    W-->>K: Trang xác nhận đặt phòng
```

Khi chưa có khóa Gemini hoặc AI lỗi, lịch trình mẫu vẫn gắn thẻ phòng rẻ nhất nên khách vẫn đặt được.

## 10. Tự xác nhận chuyển khoản bằng SePay

SePay báo biến động số dư của tài khoản ngân hàng qua webhook, nên đơn chuyển khoản QR không cần quản trị viên bấm xác nhận. Cách cấu hình: [huong-dan-sepay.md](huong-dan-sepay.md).

```mermaid
sequenceDiagram
    actor K as Khách
    participant B as Ngân hàng
    participant S as SePay
    participant W as Staygo

    K->>B: Quét mã QR, chuyển đúng số tiền, nội dung "STAYGO 12"
    B-->>S: Biến động số dư
    S->>W: POST /payment/sepay-webhook (kèm chữ ký HMAC hoặc khóa API)
    W->>W: Kiểm tra chữ ký, tài khoản nhận, giao dịch "tiền vào"
    W->>W: Tìm đơn 12, khóa đơn, kiểm tra giao dịch chưa xử lý
    alt Đủ tiền
        W->>W: Giao dịch SUCCESS, đơn PAID
    else Thiếu tiền
        W->>W: Giao dịch FAILED, tạo khoản chờ hoàn
    else Dư tiền
        W->>W: Đơn PAID, phần dư thành khoản chờ hoàn
    end
    W-->>S: 200 {"success": true}
    W-->>K: Trang đơn tự cập nhật sau vài giây
```
