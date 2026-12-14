package com.quachduchuy.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.quachduchuy.config.SepaySettings;
import com.quachduchuy.config.SepayWebhookVerifier;
import com.quachduchuy.dto.SepayTransaction;
import com.quachduchuy.service.PaymentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.Map;

/**
 * Nhận thông báo tiền về từ SePay. SePay chỉ coi là thành công khi nhận HTTP 200 kèm {"success": true}.
 * Đường dẫn này không dùng phiên đăng nhập hay token CSRF (xem SecurityConfig); mọi yêu cầu được xác thực bằng
 * chữ ký hoặc khóa API do SePay gửi kèm.
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class SepayWebhookController {

    private static final int MAX_BODY_BYTES = 20_000;

    private final SepaySettings settings;
    private final SepayWebhookVerifier verifier;
    private final PaymentService paymentService;
    private final ObjectMapper objectMapper;

    @PostMapping("/payment/sepay-webhook")
    public ResponseEntity<Map<String, Object>> receive(
            @RequestBody byte[] body,
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestHeader(value = "X-SePay-Signature", required = false) String signature,
            @RequestHeader(value = "X-SePay-Timestamp", required = false) String timestamp) {
        if (!settings.isEnabled()) {
            return reply(HttpStatus.SERVICE_UNAVAILABLE, false, "Chưa bật nhận thông báo từ SePay");
        }
        if (!verifier.isValid(body, authorization, signature, timestamp)) {
            log.warn("Webhook SePay bị từ chối: sai khóa hoặc chữ ký");
            return reply(HttpStatus.UNAUTHORIZED, false, "Unauthorized");
        }
        if (body.length > MAX_BODY_BYTES) {
            return reply(HttpStatus.BAD_REQUEST, false, "Payload quá lớn");
        }

        SepayTransaction tx;
        try {
            tx = objectMapper.readValue(body, SepayTransaction.class);
        } catch (IOException e) {
            return reply(HttpStatus.BAD_REQUEST, false, "Payload không hợp lệ");
        }

        try {
            PaymentService.BankTransferOutcome outcome = paymentService.handleBankTransfer(tx);
            log.info("Webhook SePay giao dịch {}: {}", tx.id(), outcome);
        } catch (DataIntegrityViolationException e) {
            // Hai lần gửi cùng một giao dịch đến đồng thời: lần kia đã ghi nhận rồi
            log.info("Webhook SePay giao dịch {}: đã ghi nhận trước đó", tx.id());
        } catch (RuntimeException e) {
            log.error("Webhook SePay giao dịch {} xử lý lỗi", tx.id(), e);
            return reply(HttpStatus.INTERNAL_SERVER_ERROR, false, "Lỗi xử lý, vui lòng gửi lại");
        }
        return reply(HttpStatus.OK, true, null);
    }

    private ResponseEntity<Map<String, Object>> reply(HttpStatus status, boolean success, String message) {
        Map<String, Object> body = message == null
                ? Map.of("success", success)
                : Map.of("success", success, "message", message);
        return ResponseEntity.status(status).body(body);
    }
}
