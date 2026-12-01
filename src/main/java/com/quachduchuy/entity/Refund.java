package com.quachduchuy.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Bảng refunds: một khoản tiền phải trả lại cho khách.
 * Admin tự chuyển tiền (ngân hàng hoặc trang quản trị VNPay) rồi đánh dấu đã hoàn.
 */
@Entity
@Table(name = "refunds")
@Getter
@Setter
@NoArgsConstructor
public class Refund {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id", nullable = false)
    private Booking booking;

    @Column(nullable = false, precision = 14, scale = 0)
    private BigDecimal amount;

    @Column(nullable = false, length = 300)
    private String reason;

    @Column(length = 200)
    private String receiverAccount; // khách ghi: ngân hàng, số tài khoản, tên chủ tài khoản

    private LocalDateTime createdAt = LocalDateTime.now();

    private LocalDateTime completedAt; // null = đang chờ hoàn

    @Column(length = 100)
    private String reference; // mã giao dịch Admin ghi khi đã chuyển tiền

    public boolean isCompleted() {
        return completedAt != null;
    }
}
