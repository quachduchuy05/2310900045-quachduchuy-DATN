package com.quachduchuy;

import com.quachduchuy.dto.BookingForm;
import com.quachduchuy.entity.Booking;
import com.quachduchuy.entity.BookingStatus;
import com.quachduchuy.repository.*;
import com.quachduchuy.service.BookingService;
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

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Xác thực webhook SePay bằng chữ ký HMAC-SHA256 (X-SePay-Signature, X-SePay-Timestamp). */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:sepayhmac;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "vietqr.bank=MB", "vietqr.account-number=0123456789", "vietqr.account-name=STAYGO TEST",
        "sepay.webhook-secret=bi-mat-thu-nghiem", "sepay.api-key=khoa-api-khong-duoc-dung"
})
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class SepayHmacTests {

    private static final String SECRET = "bi-mat-thu-nghiem";

    @Autowired MockMvc mvc;
    @Autowired BookingService bookingService;
    @Autowired RefundRepository refundRepository;
    @Autowired PaymentRepository paymentRepository;
    @Autowired BookingRepository bookingRepository;
    @Autowired UserRepository userRepository;
    @Autowired RoomRepository roomRepository;

    private Booking booking;
    private String body;

    @BeforeEach
    void setUp() {
        clean();
        BookingForm form = new BookingForm();
        form.setRoomId(roomRepository.findAll().get(0).getId());
        form.setCheckIn(LocalDate.now().plusDays(10));
        form.setCheckOut(LocalDate.now().plusDays(11));
        booking = bookingService.createBooking(userRepository.findByEmail("user@staygo.vn").orElseThrow(), form);
        body = """
                {"id": 8001, "gateway": "MBBank", "accountNumber": "0123456789", "subAccount": "",
                 "content": "STAYGO %d chuyen tien", "transferType": "in", "transferAmount": 550000,
                 "referenceCode": "FT8001", "tenTruongMoi": "SePay co the them truong, ta bo qua"}
                """.formatted(booking.getId());
    }

    @AfterEach
    void clean() {
        refundRepository.deleteAll();
        paymentRepository.deleteAll();
        bookingRepository.deleteAll();
    }

    private static String sign(String secret, long timestamp, String text) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal((timestamp + "." + text).getBytes(StandardCharsets.UTF_8)));
    }

    private ResultActions send(String text, String signature, Long timestamp, String authorization) throws Exception {
        var request = post("/payment/sepay-webhook").contentType(MediaType.APPLICATION_JSON).content(text);
        if (signature != null) {
            request.header("X-SePay-Signature", signature);
        }
        if (timestamp != null) {
            request.header("X-SePay-Timestamp", timestamp);
        }
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        return mvc.perform(request);
    }

    private BookingStatus statusNow() {
        return bookingRepository.findById(booking.getId()).orElseThrow().getStatus();
    }

    @Test
    void acceptsOnlyAValidFreshSignatureOverTheExactBody() throws Exception {
        long now = Instant.now().getEpochSecond();

        send(body, sign("bi-mat-sai", now, body), now, null).andExpect(status().isUnauthorized());
        send(body + " ", sign(SECRET, now, body), now, null).andExpect(status().isUnauthorized()); // nội dung bị sửa
        send(body, sign(SECRET, now - 301, body), now - 301, null).andExpect(status().isUnauthorized()); // quá cũ, chống gửi lại
        send(body, null, null, null).andExpect(status().isUnauthorized());
        send(body, sign(SECRET, now, body), null, null).andExpect(status().isUnauthorized()); // thiếu thời gian
        // đã cấu hình chữ ký thì khóa API không còn tác dụng
        send(body, null, null, "Apikey khoa-api-khong-duoc-dung").andExpect(status().isUnauthorized());
        assertThat(statusNow()).isEqualTo(BookingStatus.PENDING);

        send(body, sign(SECRET, now, body).toUpperCase().replace("SHA256=", "sha256="), now, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        assertThat(statusNow()).isEqualTo(BookingStatus.PAID);
        assertThat(paymentRepository.findAll()).hasSize(1);
    }
}
