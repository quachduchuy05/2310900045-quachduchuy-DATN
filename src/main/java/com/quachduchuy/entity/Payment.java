package com.quachduchuy.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Bảng payments: mỗi lần khách bấm thanh toán VNPay tạo ra một bản ghi. */
@Entity
@Table(name = "payments")
@Getter
@Setter
@NoArgsConstructor
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id", nullable = false)
    private Booking booking;

    @Column(nullable = false, unique = true, length = 50)
    private String txnRef; // mã giao dịch gửi sang VNPay (vnp_TxnRef)

    @Column(nullable = false, precision = 14, scale = 0)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private PaymentStatus status = PaymentStatus.PENDING;

    @Column(length = 50)
    private String vnpTransactionNo; // mã giao dịch phía VNPay trả về

    @Column(length = 10)
    private String responseCode; // "00" = thành công

    @Column(length = 30)
    private String bankCode;

    @Column(length = 10)
    private String method; // "QR" = chuyển khoản QR; null = VNPay

    /** Mã giao dịch phía SePay khi tiền về được tự xác nhận; duy nhất nên một giao dịch không bị tính hai lần. */
    @Column(length = 50, unique = true)
    private String bankTransactionId;

    private LocalDateTime createdAt = LocalDateTime.now();
    private LocalDateTime paidAt;

    /** Tên phương thức để hiển thị. */
    public String getMethodName() {
        if ("QR".equals(method)) {
            return isTest() ? "Chuyển khoản QR (mô phỏng)" : "Chuyển khoản QR";
        }
        return isTest() ? "Cổng giả lập" : "VNPay";
    }

    /** Giao dịch qua cổng giả lập hoặc QR mô phỏng, không có tiền thật. */
    public boolean isTest() {
        return "DEMO".equals(bankCode);
    }

    /** Vì sao thất bại, theo bảng mã vnp_ResponseCode của VNPay; null nếu không thất bại. */
    public String getFailureReason() {
        if (status != PaymentStatus.FAILED) {
            return null;
        }
        if ("QR".equals(method)) {
            return "Không nhận được tiền chuyển khoản";
        }
        return switch (responseCode == null ? "" : responseCode) {
            case "07" -> "Giao dịch bị nghi ngờ, tiền có thể đã bị trừ. Hãy liên hệ quản trị viên";
            case "09" -> "Thẻ hoặc tài khoản chưa đăng ký Internet Banking";
            case "10" -> "Xác thực thông tin thẻ sai quá số lần cho phép";
            case "11" -> "Hết thời gian chờ thanh toán";
            case "12" -> "Thẻ hoặc tài khoản đang bị khóa";
            case "13" -> "Nhập sai mã xác thực OTP";
            case "24" -> "Bạn đã hủy giao dịch";
            case "51" -> "Tài khoản không đủ số dư";
            case "65" -> "Vượt hạn mức giao dịch trong ngày";
            case "75" -> "Ngân hàng đang bảo trì";
            case "79" -> "Nhập sai mật khẩu thanh toán quá số lần cho phép";
            default -> "Giao dịch bị từ chối";
        };
    }
}
