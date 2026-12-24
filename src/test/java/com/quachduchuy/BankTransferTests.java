package com.quachduchuy;

import com.quachduchuy.config.VietQrSettings;
import com.quachduchuy.dto.BookingForm;
import com.quachduchuy.entity.*;
import com.quachduchuy.exception.BusinessException;
import com.quachduchuy.repository.*;
import com.quachduchuy.service.BookingService;
import com.quachduchuy.service.PaymentService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Kiểm thử thanh toán bằng chuyển khoản QR. */
@SpringBootTest(properties = {"vietqr.bank=MB", "vietqr.account-number=0123456789",
        "vietqr.account-name=NGUYEN VAN A"})
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class BankTransferTests {

    @Autowired MockMvc mvc;
    @Autowired BookingService bookingService;
    @Autowired com.quachduchuy.service.VnPayService vnPayService;
    @Autowired PaymentService paymentService;
    @Autowired com.quachduchuy.repository.RefundRepository refundRepository;
    @Autowired BookingRepository bookingRepository;
    @Autowired PaymentRepository paymentRepository;
    @Autowired ReviewRepository reviewRepository;
    @Autowired UserRepository userRepository;
    @Autowired RoomRepository roomRepository;

    Booking booking;

    @BeforeEach
    void setUp() {
        clean();
        BookingForm f = new BookingForm();
        f.setRoomId(roomRepository.findAll().get(0).getId());
        f.setCheckIn(LocalDate.now().plusDays(5));
        f.setCheckOut(LocalDate.now().plusDays(7));
        booking = bookingService.createBooking(find("user@staygo.vn"), f);
    }

    @AfterEach
    void clean() {
        reviewRepository.deleteAll();
        paymentRepository.deleteAll();
        refundRepository.deleteAll();
        bookingRepository.deleteAll();
    }

    private User find(String email) {
        return userRepository.findByEmail(email).orElseThrow();
    }

    /** Một khách khác (không phải chủ đơn), tạo nếu chưa có. */
    private RequestPostProcessor otherGuest() {
        if (userRepository.findByEmail("khach.khac@staygo.vn").isEmpty()) {
            User u = new User();
            u.setEmail("khach.khac@staygo.vn");
            u.setFullName("Khách khác");
            u.setPassword("khong-dang-nhap-duoc");
            u.setRole(Role.USER);
            userRepository.save(u);
        }
        return org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
                .user("khach.khac@staygo.vn").roles("USER");
    }

    private static RequestPostProcessor guest() {
        return user("user@staygo.vn").roles("USER");
    }

    private static RequestPostProcessor host() {
        return user("host@staygo.vn").roles("HOST");
    }

    private static RequestPostProcessor admin() {
        return user("admin@staygo.vn").roles("ADMIN");
    }

    private Booking reload() {
        return bookingRepository.findById(booking.getId()).orElseThrow();
    }

    private Payment report() throws Exception {
        mvc.perform(post("/payment/qr/" + booking.getId() + "/reported").with(guest()).with(csrf()))
                .andExpect(redirectedUrl("/bookings/" + booking.getId()));
        return paymentRepository.findAll().get(0);
    }

    @Test
    void qrPageShowsAmountAndContentOnlyToOwner() throws Exception {
        String url = "/payment/qr/" + booking.getId();
        mvc.perform(get("/bookings/" + booking.getId()).with(guest()))
                .andExpect(content().string(containsString(url)));
        mvc.perform(get(url).with(guest()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("img.vietqr.io/image/MB-0123456789-compact2.png")))
                .andExpect(content().string(containsString("amount=1100000")))
                .andExpect(content().string(containsString("addInfo=STAYGO%20" + booking.getId())))
                .andExpect(content().string(containsString("NGUYEN VAN A")));
        // khách khác không xem được; chủ nhà thì không có khu vực này
        mvc.perform(get(url).with(otherGuest())).andExpect(status().isBadRequest());
        mvc.perform(get(url).with(host())).andExpect(status().isForbidden());
    }

    @Test
    void reportedTransferIsHeldUntilAdminDecides() throws Exception {
        Payment payment = report();
        report(); // bấm lần nữa không tạo thêm giao dịch
        assertThat(paymentRepository.count()).isEqualTo(1);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(reload().getTransferReportedAt()).isNotNull();

        // quá hạn giữ phòng cũng không tự hủy
        Booking old = reload();
        old.setCreatedAt(LocalDateTime.now().minusHours(3));
        bookingRepository.save(old);
        bookingService.cancelExpiredBookings();
        assertThat(reload().getStatus()).isEqualTo(BookingStatus.PENDING);

        // khách, chủ nhà không hủy được; không thanh toán thêm qua VNPay
        User guestUser = find("user@staygo.vn");
        assertThatThrownBy(() -> bookingService.cancelByUser(guestUser, booking.getId()))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> bookingService.updateStatusByManager(
                find("host@staygo.vn"), booking.getId(), BookingStatus.CANCELLED))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> paymentService.createPaymentUrl(guestUser, booking.getId(), "127.0.0.1"))
                .isInstanceOf(BusinessException.class);

        mvc.perform(get("/bookings/" + booking.getId()).with(guest()))
                .andExpect(content().string(containsString("chờ quản trị viên xác nhận")))
                .andExpect(content().string(not(containsString("/payment/create/"))))
                .andExpect(content().string(not(containsString("/cancel\""))));
        mvc.perform(get("/payments").with(guest()))
                .andExpect(content().string(containsString("Chờ xác nhận")));
        mvc.perform(get("/host").with(host()))
                .andExpect(content().string(containsString("Chờ xác nhận chuyển khoản")));
    }

    @Test
    void reportedTransferNobodyConfirmsIsCancelledAfterReviewWindow() throws Exception {
        Payment payment = report();

        // mới báo 1 giờ: vẫn giữ
        Booking recent = reload();
        recent.setTransferReportedAt(LocalDateTime.now().minusHours(1));
        bookingRepository.save(recent);
        assertThat(paymentService.cancelUnconfirmedTransfers()).isZero();
        assertThat(reload().getStatus()).isEqualTo(BookingStatus.PENDING);

        // báo quá 24 giờ mà chưa ai xác nhận: hủy đơn, nhả phòng, đóng giao dịch chờ
        Booking stale = reload();
        stale.setTransferReportedAt(LocalDateTime.now().minusHours(25));
        bookingRepository.save(stale);
        assertThat(paymentService.cancelUnconfirmedTransfers()).isEqualTo(1);
        assertThat(reload().getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(reload().getNote()).contains("quá 24 giờ");
        assertThat(paymentRepository.findById(payment.getId()).orElseThrow().getStatus())
                .isEqualTo(PaymentStatus.FAILED);

        // chạy lại không hủy thêm; đơn đã hủy thì khách đặt lại được đúng ngày đó
        assertThat(paymentService.cancelUnconfirmedTransfers()).isZero();
        BookingForm again = new BookingForm();
        again.setRoomId(booking.getRoom().getId());
        again.setCheckIn(booking.getCheckIn());
        again.setCheckOut(booking.getCheckOut());
        assertThat(bookingService.createBooking(find("user@staygo.vn"), again).getId()).isNotNull();
    }

    @Test
    void confirmedTransferIsNeverCancelledByReviewWindow() throws Exception {
        Payment payment = report();
        paymentService.resolveTransfer(payment.getId(), true);
        Booking paid = reload();
        paid.setTransferReportedAt(LocalDateTime.now().minusHours(48));
        bookingRepository.save(paid);

        assertThat(paymentService.cancelUnconfirmedTransfers()).isZero();
        assertThat(reload().getStatus()).isEqualTo(BookingStatus.PAID);
    }

    @Test
    void onlyAdminConfirmsAndOnlyOnce() throws Exception {
        Payment payment = report();
        String url = "/admin/transfers/" + payment.getId() + "/confirm";

        mvc.perform(get("/admin").with(admin())).andExpect(content().string(containsString(url)));
        mvc.perform(post(url).with(guest()).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(post(url).with(host()).with(csrf())).andExpect(status().isForbidden());

        mvc.perform(post(url).with(admin()).with(csrf())).andExpect(redirectedUrl("/admin"));
        assertThat(reload().getStatus()).isEqualTo(BookingStatus.PAID);
        Payment saved = paymentRepository.findById(payment.getId()).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(saved.getPaidAt()).isNotNull();

        mvc.perform(post(url).with(admin()).with(csrf())).andExpect(status().isBadRequest());
        mvc.perform(get("/admin").with(admin())).andExpect(content().string(not(containsString(url))));
    }

    @Test
    void rejectingTransferCancelsBookingAndFreesRoom() throws Exception {
        Payment payment = report();
        mvc.perform(post("/admin/transfers/" + payment.getId() + "/reject").with(admin()).with(csrf()))
                .andExpect(redirectedUrl("/admin"));

        assertThat(reload().getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(reload().getNote()).contains("Không nhận được tiền");
        assertThat(paymentRepository.findById(payment.getId()).orElseThrow().getStatus())
                .isEqualTo(PaymentStatus.FAILED);
        assertThat(bookingService.isRoomFree(booking.getRoom().getId(), booking.getCheckIn(), booking.getCheckOut()))
                .isTrue();
    }

    @Test
    void adminCannotConfirmNonQrPayment() throws Exception {
        paymentService.createPaymentUrl(find("user@staygo.vn"), booking.getId(), "127.0.0.1");
        Long vnpayId = paymentRepository.findAll().get(0).getId();
        mvc.perform(post("/admin/transfers/" + vnpayId + "/confirm").with(admin()).with(csrf()))
                .andExpect(status().isBadRequest());
        assertThat(reload().getStatus()).isEqualTo(BookingStatus.PENDING);
    }

    @Test
    void methodIsOffWithoutAccount() {
        assertThat(new VietQrSettings("", "", "", false, vnPayService).isEnabled()).isFalse();
        assertThat(new VietQrSettings("MB", "12 34/../x", "A", false, vnPayService).isEnabled()).isFalse();
    }
}
