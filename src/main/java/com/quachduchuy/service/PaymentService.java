package com.quachduchuy.service;

import com.quachduchuy.config.VietQrSettings;
import com.quachduchuy.dto.SepayTransaction;
import com.quachduchuy.entity.*;
import com.quachduchuy.exception.BusinessException;
import com.quachduchuy.exception.PaymentException;
import com.quachduchuy.repository.BookingRepository;
import com.quachduchuy.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Nghiệp vụ thanh toán: tạo giao dịch và xử lý kết quả VNPay trả về. */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    private static final String METHOD_QR = "QR";
    /** Các tình huống lỗi cổng giả lập cho phép chọn: khách hủy, thiếu số dư, sai OTP. */
    private static final Set<String> DEMO_FAILURES = Set.of("24", "51", "13");

    private final PaymentRepository paymentRepository;
    private final BookingRepository bookingRepository;
    private final BookingService bookingService;
    private final VnPayService vnPayService;
    private final VietQrSettings vietQrSettings;
    private final RefundService refundService;

    /** Số giờ để Admin xác nhận tiền chuyển khoản trước khi đơn tự hủy. */
    @Value("${booking.transfer-review-hours:24}")
    private int transferReviewHours;

    /**
     * Tạo bản ghi Payment và trả về URL để chuyển khách đi thanh toán.
     * Nếu chưa cấu hình VNPay thật → trả về trang cổng giả lập trong website.
     */
    @Transactional
    public String createPaymentUrl(User user, Long bookingId, String clientIp) {
        Booking booking = bookingService.getOwnedBooking(user, bookingId);
        if (booking.getStatus() != BookingStatus.PENDING) {
            throw new BusinessException("Đơn này không ở trạng thái chờ thanh toán");
        }
        if (booking.isAwaitingTransferCheck()) {
            throw new BusinessException("Đơn đang chờ xác nhận chuyển khoản, không cần thanh toán thêm");
        }
        if (LocalDateTime.now().isAfter(bookingService.paymentDeadline(booking))) {
            throw new BusinessException("Đơn đã quá hạn thanh toán, vui lòng đặt lại");
        }

        if (!booking.getRoom().getHomestay().isOpen()) {
            throw new BusinessException("Homestay này đang tạm ngưng nhận thanh toán");
        }

        Payment payment = new Payment();
        payment.setBooking(booking);
        payment.setAmount(booking.getTotalPrice());
        // Mã giao dịch phải duy nhất mỗi lần thanh toán: mã đơn + thời gian
        payment.setTxnRef(booking.getId() + "_" + System.currentTimeMillis());
        paymentRepository.save(payment);

        Map<String, String> params = vnPayService.buildPaymentParams(
                payment.getTxnRef(), payment.getAmount(),
                "Thanh toan don dat phong " + booking.getId(), clientIp,
                bookingService.paymentDeadline(booking)); // hạn VNPay trùng hạn giữ phòng

        if (!vnPayService.isConfigured()) {
            return "/payment/demo-gateway?txnRef=" + payment.getTxnRef();
        }
        return vnPayService.buildPaymentUrl(params);
    }

    /** Kết quả xử lý: alreadyProcessed = true nếu giao dịch đã được ghi nhận từ trước. */
    public record PaymentResult(Payment payment, boolean alreadyProcessed) {
    }

    /**
     * Xử lý kết quả VNPay gửi về (dùng chung cho Return URL và IPN).
     * Hàm này chạy được nhiều lần cho cùng một giao dịch mà không bị cộng trùng.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PaymentResult handleVnPayResult(Map<String, String> params) {
        if (!vnPayService.verifySignature(params)) {
            throw new PaymentException("97", "Chữ ký không hợp lệ, dữ liệu thanh toán có thể đã bị sửa");
        }

        Payment payment = paymentRepository.findByTxnRefForUpdate(params.get("vnp_TxnRef"))
                .orElseThrow(() -> new PaymentException("01", "Không tìm thấy giao dịch"));

        // Số tiền VNPay trả về phải khớp số tiền đã lưu
        if (!amountMatches(params.get("vnp_Amount"), payment.getAmount())) {
            throw new PaymentException("04", "Số tiền thanh toán không khớp");
        }

        if (payment.getStatus() != PaymentStatus.PENDING) {
            return new PaymentResult(payment, true); // đã xử lý rồi (ví dụ IPN đến trước Return URL)
        }

        boolean success = "00".equals(params.get("vnp_ResponseCode"))
                && "00".equals(params.getOrDefault("vnp_TransactionStatus", "00"));

        payment.setResponseCode(params.get("vnp_ResponseCode"));
        payment.setVnpTransactionNo(params.get("vnp_TransactionNo"));
        payment.setBankCode(params.get("vnp_BankCode"));

        if (success) {
            payment.setStatus(PaymentStatus.SUCCESS);
            payment.setPaidAt(LocalDateTime.now());
            confirmBooking(bookingService.lockBooking(payment.getBooking().getId()), payment);
        } else {
            payment.setStatus(PaymentStatus.FAILED);
        }
        return new PaymentResult(payment, false);
    }

    /** vnp_Amount là số tiền nhân 100. */
    private boolean amountMatches(String vnpAmount, BigDecimal expected) {
        if (vnpAmount == null) {
            return false;
        }
        try {
            return new BigDecimal(vnpAmount).compareTo(expected.multiply(BigDecimal.valueOf(100))) == 0;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /**
     * Thanh toán thành công → chuyển đơn sang PAID.
     *
     * @return true nếu khoản này làm đơn thành đã thanh toán; false nếu phải hoàn lại toàn bộ khoản
     */
    private boolean confirmBooking(Booking booking, Payment payment) {
        switch (booking.getStatus()) {
            case PENDING -> {
                booking.setStatus(BookingStatus.PAID);
                return true;
            }
            case CANCELLED -> {
                // Đơn từng được trả tiền rồi hủy: không khôi phục, trả lại khoản mới
                if (refundService.existsFor(booking)) {
                    requireRefund(booking, payment, "Thanh toán thêm cho đơn đã hủy");
                    return false;
                }
                // Đơn đã bị hủy nhưng khách vẫn trả tiền: còn trống thì khôi phục, ngược lại cần hoàn tiền
                Long roomId = booking.getRoom().getId();
                bookingService.lockRoom(roomId);
                if (bookingService.isRoomFree(roomId, booking.getCheckIn(), booking.getCheckOut())) {
                    booking.setStatus(BookingStatus.PAID);
                    return true;
                }
                requireRefund(booking, payment, "Đã thanh toán nhưng phòng không còn trống");
                return false;
            }
            default -> {
                requireRefund(booking, payment, "Khách thanh toán trùng");
                return false;
            }
        }
    }

    private void requireRefund(Booking booking, Payment payment, String reason) {
        refundService.create(booking, payment.getAmount(), reason + " (giao dịch " + payment.getTxnRef() + ")", null);
        booking.setNote(bookingService.appendNote(booking.getNote(), reason + " - CẦN HOÀN TIỀN"));
    }

    // ===================== CHUYỂN KHOẢN QR =====================

    /** Nội dung chuyển khoản để Admin đối chiếu với sao kê. */
    public String transferContent(Booking booking) {
        return "STAYGO " + booking.getId();
    }

    /** Đơn của khách, còn được phép thanh toán bằng QR. */
    @Transactional(readOnly = true)
    public Booking getBookingForTransfer(User user, Long bookingId) {
        Booking booking = bookingService.getOwnedBooking(user, bookingId);
        checkCanTransfer(booking);
        booking.getRoom().getName(); // nạp sẵn cho giao diện
        return booking;
    }

    /** Khách báo đã chuyển khoản: giữ đơn và tạo giao dịch chờ Admin xác nhận. Bấm lại không tạo thêm. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void reportTransfer(User user, Long bookingId) {
        bookingService.lockBooking(bookingId);
        Booking booking = bookingService.getOwnedBooking(user, bookingId);
        if (booking.isAwaitingTransferCheck()) {
            return;
        }
        checkCanTransfer(booking);
        booking.setTransferReportedAt(LocalDateTime.now());

        Payment payment = new Payment();
        payment.setBooking(booking);
        payment.setAmount(booking.getTotalPrice());
        payment.setMethod(METHOD_QR);
        // "DEMO" đánh dấu giao dịch thử nghiệm, không có tiền thật
        payment.setBankCode(vietQrSettings.isDemo() ? "DEMO" : "QR " + vietQrSettings.getBank());
        payment.setTxnRef("QR_" + booking.getId() + "_" + System.currentTimeMillis());
        paymentRepository.save(payment);
    }

    /** Số giờ Admin có để xác nhận tiền; quá hạn thì đơn tự hủy và nhả phòng. */
    public int getTransferReviewHours() {
        return transferReviewHours;
    }

    /**
     * Đơn đã báo chuyển khoản không bị hủy theo hạn 15 phút, nên nếu không ai xác nhận thì phòng bị giữ mãi.
     * Quá {@code booking.transfer-review-hours} giờ chưa xác nhận thì hủy đơn và đóng giao dịch chờ.
     * Nếu tiền về muộn qua SePay, handleBankTransfer sẽ khôi phục đơn (còn trống phòng) hoặc tạo khoản hoàn.
     *
     * @return số đơn đã hủy
     */
    @Scheduled(fixedRate = 600_000)
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public int cancelUnconfirmedTransfers() {
        LocalDateTime cutoff = LocalDateTime.now().minusHours(transferReviewHours);
        int cancelled = 0;
        for (Booking stale : bookingRepository.findByStatusAndTransferReportedAtBefore(BookingStatus.PENDING, cutoff)) {
            // Khóa lại và kiểm tra lần nữa: Admin hoặc SePay có thể vừa xác nhận đơn này
            Booking booking = bookingService.lockBooking(stale.getId());
            if (!booking.isAwaitingTransferCheck() || !booking.getTransferReportedAt().isBefore(cutoff)) {
                continue;
            }
            booking.setStatus(BookingStatus.CANCELLED);
            booking.setNote(bookingService.appendNote(booking.getNote(),
                    "Tự hủy: quá " + transferReviewHours + " giờ chưa xác nhận được tiền chuyển khoản"));
            for (Payment p : paymentRepository.findByBookingAndMethodAndStatus(booking, METHOD_QR, PaymentStatus.PENDING)) {
                p.setStatus(PaymentStatus.FAILED);
            }
            cancelled++;
        }
        if (cancelled > 0) {
            log.info("Đã tự hủy {} đơn báo chuyển khoản quá {} giờ chưa được xác nhận", cancelled, transferReviewHours);
        }
        return cancelled;
    }

    private void checkCanTransfer(Booking booking) {
        if (!vietQrSettings.isEnabled()) {
            throw new BusinessException("Website chưa bật thanh toán chuyển khoản QR");
        }
        if (booking.getStatus() != BookingStatus.PENDING) {
            throw new BusinessException("Đơn này không ở trạng thái chờ thanh toán");
        }
        if (booking.isAwaitingTransferCheck()) {
            throw new BusinessException("Bạn đã báo chuyển khoản, vui lòng chờ xác nhận");
        }
        if (LocalDateTime.now().isAfter(bookingService.paymentDeadline(booking))) {
            throw new BusinessException("Đơn đã quá hạn thanh toán, vui lòng đặt lại");
        }
        if (!booking.getRoom().getHomestay().isOpen()) {
            throw new BusinessException("Homestay này đang tạm ngưng nhận thanh toán");
        }
    }

    // ===================== TỰ XÁC NHẬN BẰNG SEPAY =====================

    /** Kết quả xử lý một giao dịch tiền về. */
    public enum BankTransferOutcome {
        /** Đã ghi nhận khoản tiền (đơn chuyển sang đã thanh toán, hoặc đã tạo khoản hoàn nếu không nhận được nữa). */
        CONFIRMED,
        /** Số tiền ít hơn giá đơn: không xác nhận, tạo khoản hoàn cho số đã nhận. */
        UNDERPAID,
        /** Giao dịch này đã xử lý rồi (SePay gửi lại). */
        DUPLICATE,
        /** Không phải khoản của Staygo: tiền ra, sai tài khoản, hoặc nội dung không có mã đơn. */
        IGNORED
    }

    private static final Pattern ORDER_CODE = Pattern.compile("(?i)STAYGO\\s*(\\d{1,12})(?!\\d)");
    private static final BigDecimal MAX_TRANSFER = new BigDecimal("1000000000000");

    /**
     * Xử lý thông báo tiền về từ SePay: tìm đơn theo nội dung "STAYGO &lt;số đơn&gt;", đối chiếu số tiền rồi tự xác nhận.
     * Gọi lại nhiều lần với cùng một giao dịch chỉ tính một lần (khóa theo mã giao dịch của SePay).
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BankTransferOutcome handleBankTransfer(SepayTransaction tx) {
        BigDecimal received = tx.transferAmount();
        if (tx.id() == null || !"in".equalsIgnoreCase(tx.transferType())
                || received == null || received.signum() <= 0 || received.compareTo(MAX_TRANSFER) >= 0
                || !vietQrSettings.receives(tx.accountNumber(), tx.subAccount())) {
            return BankTransferOutcome.IGNORED;
        }
        Long bookingId = orderIdOf(tx);
        if (bookingId == null) {
            return BankTransferOutcome.IGNORED;
        }
        Booking booking;
        try {
            booking = bookingService.lockBooking(bookingId);
        } catch (BusinessException e) {
            return BankTransferOutcome.IGNORED; // mã đơn không tồn tại
        }
        String bankId = String.valueOf(tx.id());
        if (paymentRepository.existsByBankTransactionId(bankId)) {
            return BankTransferOutcome.DUPLICATE;
        }

        BigDecimal total = booking.getTotalPrice();
        if (received.compareTo(total) < 0) {
            Payment partial = newBankPayment(booking, tx, received);
            partial.setStatus(PaymentStatus.FAILED);
            partial.setResponseCode("UNDERPAID");
            paymentRepository.save(partial);
            refundService.create(booking, received, "Chuyển thiếu tiền: nhận " + received.toBigInteger()
                    + "đ, đơn cần " + total.toBigInteger() + "đ (giao dịch " + partial.getTxnRef() + ")", null);
            booking.setNote(bookingService.appendNote(booking.getNote(), "Chuyển khoản thiếu tiền - CẦN HOÀN TIỀN"));
            return BankTransferOutcome.UNDERPAID;
        }

        // Khách đã bấm "Tôi đã chuyển khoản" thì dùng lại giao dịch chờ đó thay vì tạo thêm một dòng
        Payment payment = paymentRepository.findByBookingOrderByCreatedAtDesc(booking).stream()
                .filter(p -> METHOD_QR.equals(p.getMethod()) && p.getStatus() == PaymentStatus.PENDING && !p.isTest())
                .findFirst().orElseGet(() -> newBankPayment(booking, tx, received));
        payment.setAmount(received);
        payment.setBankTransactionId(bankId);
        payment.setBankCode(cut(tx.gateway(), 30));
        payment.setVnpTransactionNo(cut(tx.referenceCode(), 50));
        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setPaidAt(LocalDateTime.now());
        paymentRepository.save(payment);

        boolean applied = confirmBooking(booking, payment);
        if (applied && received.compareTo(total) > 0) {
            BigDecimal extra = received.subtract(total);
            refundService.create(booking, extra, "Chuyển dư " + extra.toBigInteger()
                    + "đ (giao dịch " + payment.getTxnRef() + ")", null);
            booking.setNote(bookingService.appendNote(booking.getNote(), "Khách chuyển dư - CẦN HOÀN TIỀN"));
        }
        return BankTransferOutcome.CONFIRMED;
    }

    private Payment newBankPayment(Booking booking, SepayTransaction tx, BigDecimal amount) {
        Payment payment = new Payment();
        payment.setBooking(booking);
        payment.setMethod(METHOD_QR);
        payment.setTxnRef("SEPAY_" + tx.id());
        payment.setAmount(amount);
        payment.setBankTransactionId(String.valueOf(tx.id()));
        payment.setBankCode(cut(tx.gateway(), 30));
        payment.setVnpTransactionNo(cut(tx.referenceCode(), 50));
        return payment;
    }

    /** Mã đơn trong nội dung chuyển khoản; ngân hàng có thể thêm chữ phía trước hoặc bỏ khoảng trắng. */
    private static Long orderIdOf(SepayTransaction tx) {
        for (String text : new String[]{tx.content(), tx.code()}) {
            if (text == null) {
                continue;
            }
            Matcher m = ORDER_CODE.matcher(text);
            if (m.find()) {
                return Long.valueOf(m.group(1));
            }
        }
        return null;
    }

    private static String cut(String text, int max) {
        return text == null ? null : text.substring(0, Math.min(text.length(), max));
    }

    public List<Payment> pendingTransfers() {
        return paymentRepository.findByMethodAndStatus(METHOD_QR, PaymentStatus.PENDING);
    }

    /** Admin đã kiểm tra tài khoản: received = true nếu tiền đã về, false thì hủy đơn. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void resolveTransfer(Long paymentId, boolean received) {
        Payment payment = paymentRepository.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy giao dịch"));
        if (!METHOD_QR.equals(payment.getMethod()) || payment.getStatus() != PaymentStatus.PENDING) {
            throw new BusinessException("Giao dịch này không còn chờ xác nhận");
        }
        Booking booking = bookingService.lockBooking(payment.getBooking().getId());
        if (received) {
            payment.setStatus(PaymentStatus.SUCCESS);
            payment.setPaidAt(LocalDateTime.now());
            confirmBooking(booking, payment);
        } else {
            payment.setStatus(PaymentStatus.FAILED);
            if (booking.isAwaitingTransferCheck()) {
                booking.setStatus(BookingStatus.CANCELLED);
                booking.setNote(bookingService.appendNote(booking.getNote(), "Không nhận được tiền chuyển khoản"));
            }
        }
    }

    // ---- Lịch sử thanh toán ----
    public List<Payment> historyOfGuest(User guest) {
        return paymentRepository.findByGuest(guest);
    }

    public List<Payment> historyOfHost(User host) {
        return paymentRepository.findByHost(host);
    }

    public List<Payment> historyAll() {
        return paymentRepository.findAllWithDetails();
    }

    public List<Payment> historyOfBooking(Booking booking) {
        return paymentRepository.findByBookingOrderByCreatedAtDesc(booking);
    }

    /** Lấy giao dịch và đảm bảo nó thuộc đơn của người đang đăng nhập. */
    @Transactional(readOnly = true)
    public Payment getOwnedPayment(User user, String txnRef) {
        Payment payment = paymentRepository.findByTxnRef(txnRef)
                .orElseThrow(() -> new BusinessException("Không tìm thấy giao dịch"));
        if (!payment.getBooking().getUser().getId().equals(user.getId())) {
            throw new BusinessException("Bạn không có quyền với giao dịch này");
        }
        return payment;
    }

    /**
     * CHỈ DÙNG KHI DEMO (chưa có tài khoản VNPay sandbox):
     * tạo bộ tham số giống hệt VNPay trả về, có chữ ký hợp lệ, để chạy đủ luồng thanh toán.
     */
    @Transactional(readOnly = true)
    public String buildDemoReturnQuery(User user, String txnRef, boolean success) {
        return buildDemoReturnQuery(user, txnRef, success, null);
    }

    /** @param failureCode mã lỗi muốn mô phỏng khi thất bại; mã lạ được coi là khách hủy */
    @Transactional(readOnly = true)
    public String buildDemoReturnQuery(User user, String txnRef, boolean success, String failureCode) {
        Payment payment = getOwnedPayment(user, txnRef);
        Map<String, String> result = new java.util.TreeMap<>();
        result.put("vnp_TxnRef", txnRef);
        result.put("vnp_Amount", payment.getAmount().multiply(BigDecimal.valueOf(100)).toBigInteger().toString());
        String failure = failureCode != null && DEMO_FAILURES.contains(failureCode) ? failureCode : "24";
        result.put("vnp_ResponseCode", success ? "00" : failure);
        result.put("vnp_TransactionStatus", success ? "00" : "02");
        result.put("vnp_TransactionNo", String.valueOf(System.currentTimeMillis() % 100000000));
        result.put("vnp_BankCode", "DEMO");
        return vnPayService.signAndBuildQuery(result);
    }
}
