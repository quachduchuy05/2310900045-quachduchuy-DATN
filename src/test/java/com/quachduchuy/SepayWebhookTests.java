package com.quachduchuy;

import com.quachduchuy.dto.BookingForm;
import com.quachduchuy.entity.*;
import com.quachduchuy.repository.*;
import com.quachduchuy.service.BookingService;
import com.quachduchuy.service.PaymentService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Tự xác nhận chuyển khoản QR khi SePay báo tiền về (xác thực bằng khóa API). */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:sepayapikey;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "vietqr.bank=MB", "vietqr.account-number=0123456789", "vietqr.account-name=STAYGO TEST",
        "sepay.api-key=khoa-thu-nghiem-123"
})
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class SepayWebhookTests {

    private static final String KEY = "Apikey khoa-thu-nghiem-123";

    @Autowired MockMvc mvc;
    @Autowired BookingService bookingService;
    @Autowired PaymentService paymentService;
    @Autowired RefundRepository refundRepository;
    @Autowired PaymentRepository paymentRepository;
    @Autowired BookingRepository bookingRepository;
    @Autowired UserRepository userRepository;
    @Autowired RoomRepository roomRepository;

    private User guest;
    private Room room;
    private Booking booking; // 1 đêm, 550.000đ
    private long nextId = 90_000;

    @BeforeEach
    void setUp() {
        clean();
        guest = userRepository.findByEmail("user@staygo.vn").orElseThrow();
        room = roomRepository.findAll().get(0);
        booking = book(10);
    }

    @AfterEach
    void clean() {
        refundRepository.deleteAll();
        paymentRepository.deleteAll();
        bookingRepository.deleteAll();
    }

    private Booking book(int daysAhead) {
        BookingForm form = new BookingForm();
        form.setRoomId(room.getId());
        form.setCheckIn(LocalDate.now().plusDays(daysAhead));
        form.setCheckOut(LocalDate.now().plusDays(daysAhead + 1));
        return bookingService.createBooking(guest, form);
    }

    private String payload(long id, String content, long amount, String type, String account, String sub) {
        return """
                {"id": %d, "gateway": "MBBank", "transactionDate": "2026-12-13 10:00:00", "accountNumber": "%s",
                 "subAccount": "%s", "code": null, "content": "%s", "transferType": "%s", "description": "",
                 "transferAmount": %d, "accumulated": 0, "referenceCode": "FT%d"}
                """.formatted(id, account, sub, content, type, amount, id);
    }

    private ResultActions send(String json, String authorization) throws Exception {
        var request = post("/payment/sepay-webhook").contentType(MediaType.APPLICATION_JSON).content(json);
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        return mvc.perform(request); // cố ý không có phiên đăng nhập và token CSRF, đúng như SePay gọi
    }

    private ResultActions transfer(long id, String content, long amount) throws Exception {
        return send(payload(id, content, amount, "in", "0123456789", ""), KEY);
    }

    private Booking reload(Booking b) {
        return bookingRepository.findById(b.getId()).orElseThrow();
    }

    private List<Payment> payments() {
        return paymentRepository.findAll();
    }

    @Test
    void rejectsRequestsWithoutTheRightKey() throws Exception {
        String json = payload(1, "STAYGO " + booking.getId(), 550_000, "in", "0123456789", "");
        send(json, null).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.success").value(false));
        send(json, "Apikey khoa-sai").andExpect(status().isUnauthorized());
        send(json, "Bearer khoa-thu-nghiem-123").andExpect(status().isUnauthorized());
        send("không phải json", KEY).andExpect(status().isBadRequest()).andExpect(jsonPath("$.success").value(false));

        assertThat(reload(booking).getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(payments()).isEmpty();
    }

    @Test
    void exactTransferConfirmsBookingAndQrPageTellsAboutIt() throws Exception {
        mvc.perform(get("/payment/qr/" + booking.getId()).with(user("user@staygo.vn").roles("USER")))
                .andExpect(content().string(containsString("tự xác nhận trong vài giây")));

        transfer(7001, "STAYGO " + booking.getId() + " chuyen tien", 550_000)
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));

        assertThat(reload(booking).getStatus()).isEqualTo(BookingStatus.PAID);
        assertThat(payments()).hasSize(1).first().satisfies(p -> {
            assertThat(p.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
            assertThat(p.getMethod()).isEqualTo("QR");
            assertThat(p.getTxnRef()).isEqualTo("SEPAY_7001");
            assertThat(p.getBankTransactionId()).isEqualTo("7001");
            assertThat(p.getBankCode()).isEqualTo("MBBank");
            assertThat(p.getVnpTransactionNo()).isEqualTo("FT7001");
            assertThat(p.getAmount()).isEqualByComparingTo("550000");
            assertThat(p.getPaidAt()).isNotNull();
            assertThat(p.isTest()).isFalse();
        });
        assertThat(refundRepository.count()).isZero();
        mvc.perform(get("/bookings/" + booking.getId() + "/state").with(user("user@staygo.vn").roles("USER")))
                .andExpect(jsonPath("$.state").value("PAID"));
    }

    @Test
    void findsTheOrderCodeHoweverTheBankWritesIt() throws Exception {
        String[] contents = {"MBVCB.9912345.STAYGO" + booking.getId() + ".CT tu NGUYEN VAN A", "staygo  " + booking.getId()};
        long id = nextId;
        for (String content : contents) {
            Booking b = book(20 + (int) (id - nextId) * 3);
            String text = content.replace(String.valueOf(booking.getId()), String.valueOf(b.getId()));
            transfer(++id, text, 550_000).andExpect(status().isOk());
            assertThat(reload(b).getStatus()).as(text).isEqualTo(BookingStatus.PAID);
        }
    }

    @Test
    void ignoresTransfersThatAreNotOurs() throws Exception {
        String content = "STAYGO " + booking.getId();
        send(payload(7101, content, 550_000, "out", "0123456789", ""), KEY).andExpect(jsonPath("$.success").value(true));
        send(payload(7102, content, 550_000, "in", "9999999999", ""), KEY).andExpect(jsonPath("$.success").value(true));
        transfer(7103, "tien an trua", 550_000).andExpect(jsonPath("$.success").value(true));
        transfer(7104, "STAYGO 999999", 550_000).andExpect(jsonPath("$.success").value(true));
        transfer(7105, "STAYGO " + booking.getId() + "123456789012345", 550_000).andExpect(jsonPath("$.success").value(true));

        assertThat(reload(booking).getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(payments()).isEmpty();
        assertThat(refundRepository.count()).isZero();
    }

    @Test
    void virtualAccountMatchesToo() throws Exception {
        send(payload(7201, "STAYGO " + booking.getId(), 550_000, "in", "1111111111", "0123456789"), KEY)
                .andExpect(status().isOk());
        assertThat(reload(booking).getStatus()).isEqualTo(BookingStatus.PAID);
    }

    @Test
    void sameTransactionSentTwiceIsCountedOnce() throws Exception {
        for (int i = 0; i < 3; i++) {
            transfer(7301, "STAYGO " + booking.getId(), 550_000)
                    .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        }
        assertThat(payments()).hasSize(1);
        assertThat(refundRepository.count()).isZero();
        assertThat(reload(booking).getStatus()).isEqualTo(BookingStatus.PAID);
    }

    @Test
    void reusesThePendingRowCreatedWhenGuestPressedAlreadyTransferred() throws Exception {
        paymentService.reportTransfer(guest, booking.getId());
        assertThat(paymentService.pendingTransfers()).hasSize(1);

        transfer(7401, "STAYGO " + booking.getId(), 550_000).andExpect(status().isOk());

        assertThat(payments()).hasSize(1).first().satisfies(p -> {
            assertThat(p.getTxnRef()).startsWith("QR_");
            assertThat(p.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
            assertThat(p.getBankTransactionId()).isEqualTo("7401");
        });
        assertThat(paymentService.pendingTransfers()).isEmpty();
        assertThat(reload(booking).getStatus()).isEqualTo(BookingStatus.PAID);
    }

    @Test
    void shortTransferIsNotAcceptedAndIsQueuedForRefund() throws Exception {
        transfer(7501, "STAYGO " + booking.getId(), 500_000).andExpect(jsonPath("$.success").value(true));

        assertThat(reload(booking).getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(payments()).hasSize(1).first().satisfies(p -> {
            assertThat(p.getStatus()).isEqualTo(PaymentStatus.FAILED);
            assertThat(p.getResponseCode()).isEqualTo("UNDERPAID");
        });
        assertThat(refundRepository.findAll()).hasSize(1).first().satisfies(f -> {
            assertThat(f.getAmount()).isEqualByComparingTo("500000");
            assertThat(f.getReason()).contains("thiếu");
        });
        assertThat(reload(booking).getNote()).contains("CẦN HOÀN TIỀN");
    }

    @Test
    void extraMoneyIsRefundedWhileBookingIsConfirmed() throws Exception {
        transfer(7601, "STAYGO " + booking.getId(), 600_000).andExpect(status().isOk());

        assertThat(reload(booking).getStatus()).isEqualTo(BookingStatus.PAID);
        assertThat(refundRepository.findAll()).hasSize(1).first()
                .satisfies(f -> assertThat(f.getAmount()).isEqualByComparingTo("50000"));
    }

    @Test
    void secondPaymentForAnAlreadyPaidBookingIsRefundedInFull() throws Exception {
        transfer(7701, "STAYGO " + booking.getId(), 550_000).andExpect(status().isOk());
        transfer(7702, "STAYGO " + booking.getId(), 550_000).andExpect(status().isOk());

        assertThat(reload(booking).getStatus()).isEqualTo(BookingStatus.PAID);
        assertThat(payments()).hasSize(2);
        assertThat(refundRepository.findAll()).hasSize(1).first()
                .satisfies(f -> assertThat(f.getAmount()).isEqualByComparingTo("550000"));
    }

    @Test
    void cancelledBookingIsRestoredIfRoomStillFreeOtherwiseRefunded() throws Exception {
        bookingService.cancelByUser(guest, booking.getId());
        transfer(7801, "STAYGO " + booking.getId(), 550_000).andExpect(status().isOk());
        assertThat(reload(booking).getStatus()).isEqualTo(BookingStatus.PAID);
        assertThat(refundRepository.count()).isZero();

        Booking second = book(30);
        bookingService.cancelByUser(guest, second.getId());
        Booking taker = book(30); // người khác đặt đúng đêm đó
        transfer(7802, "STAYGO " + second.getId(), 550_000).andExpect(status().isOk());
        assertThat(reload(second).getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(reload(taker).getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(refundRepository.findAll()).hasSize(1).first()
                .satisfies(f -> assertThat(f.getAmount()).isEqualByComparingTo("550000"));
    }
}
