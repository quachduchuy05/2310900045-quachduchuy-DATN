package com.quachduchuy;

import com.quachduchuy.dto.BookingForm;
import com.quachduchuy.entity.*;
import com.quachduchuy.exception.BusinessException;
import com.quachduchuy.repository.*;
import com.quachduchuy.service.BookingService;
import com.quachduchuy.service.PaymentService;
import com.quachduchuy.service.RefundService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.util.UriComponentsBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Kiểm thử khách hủy đơn đã thanh toán và quy trình hoàn tiền. */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:refund;MODE=MySQL;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class RefundTests {

    private static final String ACCOUNT = "VCB 0123456789 TRAN THI KHACH";
    private static final String OTHER = "khach.khac@example.com";

    @Autowired MockMvc mvc;
    @Autowired BookingService bookingService;
    @Autowired PaymentService paymentService;
    @Autowired RefundService refundService;
    @Autowired RefundRepository refundRepository;
    @Autowired PaymentRepository paymentRepository;
    @Autowired BookingRepository bookingRepository;
    @Autowired UserRepository userRepository;
    @Autowired RoomRepository roomRepository;
    @Autowired PasswordEncoder passwordEncoder;

    private User guest;
    private User host;
    private User admin;
    private Room room;

    @BeforeEach
    void setUp() {
        clean();
        guest = find("user@staygo.vn");
        host = find("host@staygo.vn");
        admin = find("admin@staygo.vn");
        room = roomRepository.findAll().get(0); // 550.000đ / đêm
        if (userRepository.findByEmail(OTHER).isEmpty()) {
            User other = new User();
            other.setEmail(OTHER);
            other.setFullName("Khách Khác");
            other.setPassword(passwordEncoder.encode("123456"));
            other.setRole(Role.USER);
            userRepository.save(other);
        }
    }

    @AfterEach
    void clean() {
        refundRepository.deleteAll();
        paymentRepository.deleteAll();
        bookingRepository.deleteAll();
    }

    private User find(String email) {
        return userRepository.findByEmail(email).orElseThrow();
    }

    private static RequestPostProcessor asGuest() {
        return user("user@staygo.vn").roles("USER");
    }

    private static RequestPostProcessor asOther() {
        return user(OTHER).roles("USER");
    }

    private static RequestPostProcessor asHost() {
        return user("host@staygo.vn").roles("HOST");
    }

    private static RequestPostProcessor asAdmin() {
        return user("admin@staygo.vn").roles("ADMIN");
    }

    /** Đơn 1 đêm bắt đầu sau hôm nay "days" ngày. */
    private Booking book(int days) {
        BookingForm form = new BookingForm();
        form.setRoomId(room.getId());
        form.setCheckIn(LocalDate.now().plusDays(days));
        form.setCheckOut(LocalDate.now().plusDays(days + 1));
        return bookingService.createBooking(guest, form);
    }

    private Booking paid(int days) {
        Booking b = book(days);
        bookingService.updateStatusByManager(admin, b.getId(), BookingStatus.PAID);
        return reload(b);
    }

    private Booking reload(Booking b) {
        return bookingRepository.findById(b.getId()).orElseThrow();
    }

    private List<Refund> refunds() {
        return refundRepository.findAll();
    }

    private Refund onlyRefund() {
        assertThat(refunds()).hasSize(1);
        return refunds().get(0);
    }

    private void cancel(Booking b, String amount, String account) {
        bookingService.cancelPaidByUser(guest, b.getId(), new BigDecimal(amount), account);
    }

    @Test
    void earlyCancellationRefundsAllAndFreesRoom() throws Exception {
        Booking b = paid(3);
        mvc.perform(get("/bookings/" + b.getId()).with(asGuest()))
                .andExpect(content().string(containsString("/bookings/" + b.getId() + "/cancel-paid")))
                .andExpect(content().string(containsString("550.000đ (100%)")));

        mvc.perform(post("/bookings/" + b.getId() + "/cancel-paid").with(asGuest()).with(csrf())
                        .param("expectedAmount", "550000").param("receiverAccount", "  " + ACCOUNT + " "))
                .andExpect(redirectedUrl("/bookings/" + b.getId()))
                .andExpect(flash().attributeExists("success"));

        assertThat(reload(b).getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(reload(b).getNote()).contains("CẦN HOÀN TIỀN");
        Refund refund = onlyRefund();
        assertThat(refund.getAmount()).isEqualByComparingTo("550000");
        assertThat(refund.getReceiverAccount()).isEqualTo(ACCOUNT);
        assertThat(refund.isCompleted()).isFalse();
        assertThat(book(3).getStatus()).isEqualTo(BookingStatus.PENDING); // phòng đã được nhả
    }

    @Test
    void lateCancellationRefundsPartOnly() {
        for (int days : new int[]{1, 2}) {
            Booking b = paid(days);
            assertThat(bookingService.refundQuote(b)).hasValueSatisfying(q -> {
                assertThat(q.percent()).isEqualTo(50);
                assertThat(q.amount()).isEqualByComparingTo("275000");
            });
        }
        Booking b = bookingRepository.findAll().get(0);
        cancel(b, "275000", ACCOUNT);
        assertThat(onlyRefund().getAmount()).isEqualByComparingTo("275000");
    }

    @Test
    void cannotCancelFromCheckInDay() throws Exception {
        Booking b = paid(0);
        assertThat(bookingService.refundQuote(b)).isEmpty();
        assertThatThrownBy(() -> cancel(b, "275000", ACCOUNT)).isInstanceOf(BusinessException.class);
        mvc.perform(get("/bookings/" + b.getId()).with(asGuest()))
                .andExpect(content().string(not(containsString("/cancel-paid"))))
                .andExpect(content().string(containsString("không tự hủy được")));
        assertThat(reload(b).getStatus()).isEqualTo(BookingStatus.PAID);
        assertThat(refunds()).isEmpty();
    }

    @Test
    void invalidRequestsLeaveBookingUntouched() throws Exception {
        Booking b = paid(5);
        // thiếu tài khoản nhận
        mvc.perform(post("/bookings/" + b.getId() + "/cancel-paid").with(asGuest()).with(csrf())
                        .param("expectedAmount", "550000").param("receiverAccount", "  "))
                .andExpect(flash().attributeExists("error"));
        // số tiền khách thấy không còn đúng
        assertThatThrownBy(() -> cancel(b, "275000", ACCOUNT)).hasMessageContaining("đã thay đổi");
        // người khác
        mvc.perform(post("/bookings/" + b.getId() + "/cancel-paid").with(asOther()).with(csrf())
                        .param("expectedAmount", "550000").param("receiverAccount", ACCOUNT))
                .andExpect(status().isBadRequest());
        assertThat(reload(b).getStatus()).isEqualTo(BookingStatus.PAID);
        assertThat(refunds()).isEmpty();

        // đơn chưa thanh toán không đi đường này
        Booking unpaid = book(8);
        assertThatThrownBy(() -> cancel(unpaid, "550000", ACCOUNT)).isInstanceOf(BusinessException.class);

        // hủy hai lần chỉ tạo một khoản hoàn
        cancel(b, "550000", ACCOUNT);
        assertThatThrownBy(() -> cancel(b, "550000", ACCOUNT)).isInstanceOf(BusinessException.class);
        assertThat(refunds()).hasSize(1);
    }

    @Test
    void managerCancellationRefundsAll() {
        Booking b = paid(1);
        bookingService.updateStatusByManager(host, b.getId(), BookingStatus.CANCELLED);
        Refund refund = onlyRefund();
        assertThat(refund.getAmount()).isEqualByComparingTo("550000");
        assertThat(refund.getReason()).contains("Chủ nhà");
        assertThat(refund.getReceiverAccount()).isNull();
    }

    @Test
    void extraPaymentAfterCancellationIsRefundedAndDoesNotRevive() throws Exception {
        Booking b = book(6);
        String first = txnRef(paymentService.createPaymentUrl(guest, b.getId(), "127.0.0.1"));
        Thread.sleep(5); // mã giao dịch gắn theo mili giây
        String second = txnRef(paymentService.createPaymentUrl(guest, b.getId(), "127.0.0.1"));
        pay(first);
        cancel(b, "550000", ACCOUNT);

        pay(second);

        assertThat(reload(b).getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(refunds()).hasSize(2).allSatisfy(f -> assertThat(f.getAmount()).isEqualByComparingTo("550000"));
        assertThat(refunds()).anySatisfy(f -> assertThat(f.getReason()).contains(second));
    }

    private static String txnRef(String url) {
        return url.substring(url.indexOf('=') + 1);
    }

    private void pay(String txnRef) {
        String query = paymentService.buildDemoReturnQuery(guest, txnRef, true);
        paymentService.handleVnPayResult(UriComponentsBuilder.newInstance().query(query).build()
                .getQueryParams().toSingleValueMap());
    }

    @Test
    void onlyAdminCompletesRefundOnce() throws Exception {
        Booking b = paid(5);
        cancel(b, "550000", ACCOUNT);
        Long refundId = onlyRefund().getId();
        String complete = "/admin/refunds/" + refundId + "/complete";

        mvc.perform(get("/admin").with(asAdmin()))
                .andExpect(content().string(containsString(complete)))
                .andExpect(content().string(containsString(ACCOUNT)));
        for (RequestPostProcessor who : new RequestPostProcessor[]{asGuest(), asHost()}) {
            mvc.perform(post(complete).with(who).with(csrf()).param("reference", "FT1"))
                    .andExpect(status().isForbidden());
        }
        assertThatThrownBy(() -> refundService.complete(refundId, "  ")).isInstanceOf(BusinessException.class);
        assertThat(onlyRefund().isCompleted()).isFalse();

        mvc.perform(post(complete).with(asAdmin()).with(csrf()).param("reference", "FT26335001"))
                .andExpect(redirectedUrl("/admin"));

        assertThat(onlyRefund().isCompleted()).isTrue();
        assertThat(onlyRefund().getReference()).isEqualTo("FT26335001");
        assertThat(reload(b).getNote()).contains("ĐÃ HOÀN TIỀN").doesNotContain("CẦN HOÀN TIỀN");
        mvc.perform(post(complete).with(asAdmin()).with(csrf()).param("reference", "FT2"))
                .andExpect(status().isBadRequest());
        assertThatThrownBy(() -> refundService.updateReceiverAccount(guest, b.getId(), refundId, ACCOUNT))
                .isInstanceOf(BusinessException.class);
        mvc.perform(get("/bookings/" + b.getId()).with(asGuest()))
                .andExpect(content().string(containsString("FT26335001")));
    }

    @Test
    void guestAddsAccountAndOnlyOwnerAndAdminSeeIt() throws Exception {
        Booking b = paid(5);
        bookingService.updateStatusByManager(host, b.getId(), BookingStatus.CANCELLED);
        Long refundId = onlyRefund().getId();
        String url = "/bookings/" + b.getId() + "/refunds/" + refundId + "/account";

        mvc.perform(post(url).with(asOther()).with(csrf()).param("receiverAccount", "Tai khoan la 999999"))
                .andExpect(status().isBadRequest());
        assertThatThrownBy(() -> refundService.updateReceiverAccount(find(OTHER), b.getId(), refundId, ACCOUNT))
                .isInstanceOf(BusinessException.class);
        assertThat(onlyRefund().getReceiverAccount()).isNull();

        mvc.perform(post(url).with(asGuest()).with(csrf()).param("receiverAccount", ACCOUNT))
                .andExpect(redirectedUrl("/bookings/" + b.getId()));
        assertThat(onlyRefund().getReceiverAccount()).isEqualTo(ACCOUNT);

        for (String page : new String[]{"/bookings", "/bookings/" + b.getId()}) {
            mvc.perform(get(page).with(asGuest())).andExpect(content().string(containsString("Chờ hoàn")));
        }
        mvc.perform(get("/host").with(asHost()))
                .andExpect(content().string(containsString("Chờ hoàn")))
                .andExpect(content().string(not(containsString(ACCOUNT))));
    }
}
