package com.quachduchuy.config;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;

/**
 * Kiểm tra yêu cầu gọi vào webhook có đúng từ SePay không.
 * <ul>
 *   <li>HMAC-SHA256: SePay ký chuỗi "{timestamp}.{nội dung gốc}" bằng khóa bí mật, gửi trong header
 *       X-SePay-Signature (dạng sha256=...) kèm X-SePay-Timestamp. Thời gian lệch quá 5 phút bị từ chối để chống gửi lại.</li>
 *   <li>API Key: header "Authorization: Apikey {khóa}".</li>
 * </ul>
 * Mọi phép so sánh đều theo thời gian không đổi để không lộ khóa qua độ trễ.
 */
@Component
@RequiredArgsConstructor
public class SepayWebhookVerifier {

    private static final long MAX_CLOCK_SKEW_SECONDS = 300;
    private static final String API_KEY_PREFIX = "Apikey ";

    private final SepaySettings settings;

    public boolean isValid(byte[] rawBody, String authorization, String signature, String timestamp) {
        if (!settings.isEnabled()) {
            return false;
        }
        return settings.usesSignature()
                ? validSignature(rawBody, signature, timestamp)
                : validApiKey(authorization);
    }

    private boolean validApiKey(String authorization) {
        if (authorization == null || !authorization.regionMatches(true, 0, API_KEY_PREFIX, 0, API_KEY_PREFIX.length())) {
            return false;
        }
        return sameText(authorization.substring(API_KEY_PREFIX.length()).trim(), settings.apiKey());
    }

    private boolean validSignature(byte[] rawBody, String signature, String timestamp) {
        if (signature == null || timestamp == null) {
            return false;
        }
        long sent;
        try {
            sent = Long.parseLong(timestamp.trim());
        } catch (NumberFormatException e) {
            return false;
        }
        if (Math.abs(Instant.now().getEpochSecond() - sent) > MAX_CLOCK_SKEW_SECONDS) {
            return false;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(settings.webhookSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update((timestamp.trim() + ".").getBytes(StandardCharsets.UTF_8));
            String expected = "sha256=" + HexFormat.of().formatHex(mac.doFinal(rawBody));
            return sameText(expected, signature.trim().toLowerCase());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Không tính được chữ ký HMAC", e);
        }
    }

    private static boolean sameText(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
