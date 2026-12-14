package com.quachduchuy;

import com.quachduchuy.dto.BookingForm;
import com.quachduchuy.entity.*;
import com.quachduchuy.repository.*;
import com.quachduchuy.service.BookingService;
import com.quachduchuy.service.PaymentService;
import com.quachduchuy.service.RefundService;
import com.quachduchuy.service.VnPayService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Kiểm thử trải nghiệm thanh toán: đếm ngược, lý do thất bại, biên lai, trạng thái và khóa ký khi demo. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:paymentux;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "vietqr.bank=VCB", "vietqr.account-number=0123456789", "vietqr.account-name=STAYGO TEST"
})
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class PaymentUxTests {

    private static final String OTHER = "nguoi.la@example.com";

    @Autowired MockMvc mvc;
    @Autowired BookingService bookingService;
    @Autowired PaymentService paymentService;
    @Autowired RefundService refundService;
    @Autowired VnPayService vnPayService;
    @Autowired RefundRepository refundRepository;
    @Autowired PaymentRepository paymentRepository;
    @Autowired BookingRepository bookingRepository;
    @Autowired UserRepository userRepository;
    @Autowired RoomRepository roomRepository;
    @Autowired PasswordEncoder passwordEncoder;

    private User guest;
    private Booking booking;

    @BeforeEach
    void setUp() {
        clean();
        guest = userRepository.findByEmail("user@staygo.vn").orElseThrow();
        if (userRepository.findByEmail(OTHER).isEmpty()) {
            User other = new User();
            other.setEmail(OTHER);
            other.setFullName("Người Lạ");
            other.setPassword(passwordEncoder.encode("123456"));
            other.setRole(Role.USER);
            userRepository.save(other);
        }
        BookingForm form = new BookingForm();
        form.setRoomId(roomRepository.findAll().get(0).getId());
        form.setCheckIn(LocalDate.now().plusDays(10));
        form.setCheckOut(LocalDate.now().plusDays(11));
        booking = bookingService.createBooking(guest, form);
    }

    @AfterEach
    void clean() {
        refundRepository.deleteAll();
        paymentRepository.deleteAll();
        bookingRepository.deleteAll();
    }

    private static RequestPostProcessor asGuest() {
        return user("user@staygo.vn").roles("USER");
    }

    private static RequestPostProcessor asOther() {
        return user(OTHER).roles("USER");
    }

    private String page(String url) {
        return "/bookings/" + booking.getId() + url;
    }

    private String startPayment() {
        String url = paymentService.createPaymentUrl(guest, booking.getId(), "127.0.0.1");
        return url.substring(url.indexOf('=') + 1);
    }

    /** Đi qua cổng giả lập như trình duyệt, trả về địa chỉ trang kết quả. */
    private String submitGateway(String txnRef, boolean success, String code) throws Exception {
        return mvc.perform(post("/payment/demo-gateway").with(asGuest()).with(csrf())
                        .param("txnRef", txnRef).param("success", String.valueOf(success)).param("code", code))
                .andExpect(status().is3xxRedirection())
                .andReturn().getResponse().getRedirectedUrl();
    }

    @Test
    void pendingPagesShowCountdownAndCopyButtons() throws Exception {
        assertThat(bookingService.secondsLeftToPay(booking)).isBetween(14 * 60L, 15 * 60L);
        mvc.perform(get(page("")).with(asGuest()))
                .andExpect(content().string(containsString("data-countdown=\"")))
                .andExpect(content().string(containsString("data-poll=\"" + page("/state") + "\"")));
        mvc.perform(get("/payment/qr/" + booking.getId()).with(asGuest()))
                .andExpect(content().string(containsString("data-countdown=\"")))
                .andExpect(content().string(containsString("data-copy=\"STAYGO " + booking.getId() + "\"")))
                .andExpect(content().string(containsString("data-copy=\"0123456789\"")))
                .andExpect(content().string(containsString("data-copy=\"550000\"")));
        mvc.perform(get("/payment/demo-gateway").param("txnRef", startPayment()).with(asGuest()))
                .andExpect(content().string(containsString("data-countdown=\"")));
    }

    @Test
    void sepayWebhookIsOffAndQrPageStaysManualUntilConfigured() throws Exception {
        mvc.perform(post("/payment/sepay-webhook").contentType("application/json").content("{}"))
                .andExpect(status().isServiceUnavailable());
        mvc.perform(get("/payment/qr/" + booking.getId()).with(asGuest()))
                .andExpect(content().string(containsString("quản trị viên thấy tiền về tài khoản")))
                .andExpect(content().string(not(containsString("tự xác nhận trong vài giây"))));
    }

    @Test
    void stateEndpointFollowsBookingAndIsPrivate() throws Exception {
        mvc.perform(get(page("/state")).with(asGuest())).andExpect(jsonPath("$.state").value("PENDING"));
        paymentService.reportTransfer(guest, booking.getId());
        mvc.perform(get(page("/state")).with(asGuest())).andExpect(jsonPath("$.state").value("AWAITING"));
        paymentService.resolveTransfer(paymentRepository.findAll().get(0).getId(), true);
        mvc.perform(get(page("/state")).with(asGuest())).andExpect(jsonPath("$.state").value("PAID"));

        mvc.perform(get(page("/state")).with(asOther())).andExpect(status().isBadRequest());
        mvc.perform(get(page("/state"))).andExpect(status().is3xxRedirection());
    }

    @Test
    void failedPaymentExplainsWhyAndOffersRetry() throws Exception {
        String result = submitGateway(startPayment(), false, "51");
        mvc.perform(get(java.net.URI.create(result)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Tài khoản không đủ số dư")))
                .andExpect(content().string(containsString("Thử thanh toán lại")));
        assertThat(paymentRepository.findAll().get(0).getFailureReason()).isEqualTo("Tài khoản không đủ số dư");
        for (String url : new String[]{"/payments", page("")}) {
            mvc.perform(get(url).with(asGuest()))
                    .andExpect(content().string(containsString("Tài khoản không đủ số dư")));
        }
    }

    @Test
    void unknownDemoFailureCodeMeansCancelled() {
        String query = paymentService.buildDemoReturnQuery(guest, startPayment(), false, "00");
        assertThat(query).contains("vnp_ResponseCode=24");
    }

    @Test
    void receiptOnlyAfterPaymentAndOnlyForOwner() throws Exception {
        mvc.perform(get(page("/receipt")).with(asGuest())).andExpect(status().isBadRequest());
        mvc.perform(get(page("")).with(asGuest())).andExpect(content().string(not(containsString(page("/receipt")))));

        String txnRef = startPayment();
        String result = submitGateway(txnRef, true, "24");
        mvc.perform(get(java.net.URI.create(result)))
                .andExpect(content().string(containsString(page("/receipt"))))
                .andExpect(content().string(not(containsString("Thử thanh toán lại"))));

        mvc.perform(get(page("")).with(asGuest())).andExpect(content().string(containsString(page("/receipt"))));
        mvc.perform(get(page("/receipt")).with(asGuest()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(txnRef)))
                .andExpect(content().string(containsString("550.000đ")))
                .andExpect(content().string(containsString("THỬ NGHIỆM")));
        mvc.perform(get(page("/receipt")).with(asOther())).andExpect(status().isBadRequest());
    }

    @Test
    void receiptAndHistoryShowRefunds() throws Exception {
        submitGatewayAndConfirm();
        bookingService.cancelPaidByUser(guest, booking.getId(), booking.getTotalPrice(), "VCB 999999 KHACH");
        mvc.perform(get(page("/receipt")).with(asGuest()))
                .andExpect(content().string(containsString("Đang chờ hoàn")));
        mvc.perform(get("/payments").with(asGuest()))
                .andExpect(model().attribute("waitingRefundAmount", booking.getTotalPrice()))
                .andExpect(content().string(containsString("Chờ hoàn 550.000đ")));

        refundService.complete(refundRepository.findAll().get(0).getId(), "FT123");
        mvc.perform(get("/payments").with(asGuest()))
                .andExpect(model().attribute("refundedAmount", booking.getTotalPrice()))
                .andExpect(content().string(containsString("Đã hoàn 550.000đ")));
    }

    private void submitGatewayAndConfirm() throws Exception {
        mvc.perform(get(java.net.URI.create(submitGateway(startPayment(), true, "24")))).andExpect(status().isOk());
    }

    @Test
    void demoModeCannotBeForgedWithPublicPlaceholderSecret() throws Exception {
        String txnRef = startPayment();
        Map<String, String> forged = new HashMap<>();
        forged.put("vnp_Amount", "55000000");
        forged.put("vnp_ResponseCode", "00");
        forged.put("vnp_TxnRef", txnRef);
        String data = "vnp_Amount=55000000&vnp_ResponseCode=00&vnp_TxnRef=" + txnRef;
        forged.put("vnp_SecureHash", sign("YOUR_HASH_SECRET", data));

        assertThat(vnPayService.verifySignature(forged)).isFalse();
    }

    @Test
    void blankSettingsMeanDemoModeAndRealSecretIsUsedWhenSet() throws Exception {
        VnPayService blank = service("", "");
        assertThat(blank.isConfigured()).isFalse();
        assertThat(blank.signAndBuildQuery(Map.of("a", "1"))).startsWith("a=1&vnp_SecureHash=");

        VnPayService real = service("TMN001", "secret-for-test");
        assertThat(real.isConfigured()).isTrue();
        assertThat(real.signAndBuildQuery(Map.of("a", "1")))
                .isEqualTo("a=1&vnp_SecureHash=" + sign("secret-for-test", "a=1"));
    }

    private static VnPayService service(String tmnCode, String secret) {
        VnPayService service = new VnPayService();
        ReflectionTestUtils.setField(service, "tmnCode", tmnCode);
        ReflectionTestUtils.setField(service, "hashSecret", secret);
        ReflectionTestUtils.invokeMethod(service, "chooseSigningKey");
        return service;
    }

    private static String sign(String key, String data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA512");
        mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
        return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
    }
}
