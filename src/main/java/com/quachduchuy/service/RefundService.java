package com.quachduchuy.service;

import com.quachduchuy.entity.Booking;
import com.quachduchuy.entity.Refund;
import com.quachduchuy.entity.User;
import com.quachduchuy.exception.BusinessException;
import com.quachduchuy.repository.BookingRepository;
import com.quachduchuy.repository.RefundRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Theo dõi các khoản phải hoàn cho khách. Hệ thống không tự chuyển tiền. */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefundService {

    private static final int MIN_ACCOUNT_LENGTH = 6;
    private static final int MAX_ACCOUNT_LENGTH = 200; // cùng độ dài cột receiver_account
    private static final int MAX_REASON_LENGTH = 300;
    private static final int MAX_REFERENCE_LENGTH = 100;

    private final RefundRepository refundRepository;
    private final BookingRepository bookingRepository;

    /** Tạo khoản chờ hoàn. Nơi gọi phải đang giữ khóa đơn đặt. */
    @Transactional
    public Refund create(Booking booking, BigDecimal amount, String reason, String receiverAccount) {
        Refund refund = new Refund();
        refund.setBooking(booking);
        refund.setAmount(amount);
        refund.setReason(reason.substring(0, Math.min(reason.length(), MAX_REASON_LENGTH)));
        refund.setReceiverAccount(receiverAccount);
        log.warn("Booking {} cần hoàn {}: {}", booking.getId(), amount, reason);
        return refundRepository.save(refund);
    }

    /** Kiểm tra và làm gọn thông tin tài khoản nhận tiền khách nhập. */
    public String checkAccount(String input) {
        String text = input == null ? "" : input.strip();
        if (text.length() < MIN_ACCOUNT_LENGTH || text.length() > MAX_ACCOUNT_LENGTH) {
            throw new BusinessException("Hãy ghi ngân hàng, số tài khoản và tên người nhận (tối đa "
                    + MAX_ACCOUNT_LENGTH + " ký tự)");
        }
        return text;
    }

    public boolean existsFor(Booking booking) {
        return refundRepository.existsByBooking(booking);
    }

    public List<Refund> findByBooking(Booking booking) {
        return refundRepository.findByBookingOrderByCreatedAtDesc(booking);
    }

    public List<Refund> findPending() {
        return refundRepository.findPending();
    }

    /** Khách bổ sung hoặc sửa tài khoản nhận của khoản chưa hoàn. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void updateReceiverAccount(User user, Long bookingId, Long refundId, String account) {
        Refund refund = lockPending(refundId);
        Booking booking = refund.getBooking();
        if (!booking.getId().equals(bookingId) || !booking.getUser().getId().equals(user.getId())) {
            throw new BusinessException("Bạn không có quyền với khoản hoàn tiền này");
        }
        refund.setReceiverAccount(checkAccount(account));
    }

    /** Admin đã chuyển tiền cho khách. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void complete(Long refundId, String reference) {
        String code = reference == null ? "" : reference.strip();
        if (code.isEmpty() || code.length() > MAX_REFERENCE_LENGTH) {
            throw new BusinessException("Hãy ghi mã giao dịch hoàn tiền, tối đa " + MAX_REFERENCE_LENGTH + " ký tự");
        }
        Refund refund = lockPending(refundId);
        Booking booking = bookingRepository.findByIdForUpdate(refund.getBooking().getId())
                .orElseThrow(() -> new BusinessException("Không tìm thấy đơn đặt phòng"));
        refund.setCompletedAt(LocalDateTime.now());
        refund.setReference(code);
        refundRepository.flush();
        // Khi mọi khoản của đơn đã hoàn thì sửa ghi chú cho khỏi nhắc hoàn tiền nữa
        if (booking.getNote() != null && !refundRepository.existsByBookingAndCompletedAtIsNull(booking)) {
            booking.setNote(booking.getNote().replace("CẦN HOÀN TIỀN", "ĐÃ HOÀN TIỀN"));
        }
    }

    private Refund lockPending(Long refundId) {
        Refund refund = refundRepository.findByIdForUpdate(refundId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy khoản hoàn tiền"));
        if (refund.isCompleted()) {
            throw new BusinessException("Khoản này đã được hoàn tiền");
        }
        return refund;
    }
}
