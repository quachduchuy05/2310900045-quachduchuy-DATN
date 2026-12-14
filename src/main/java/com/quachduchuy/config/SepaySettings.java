package com.quachduchuy.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Cấu hình nhận thông báo tiền về từ SePay (webhook). Để trống cả hai thì tắt, đơn chuyển khoản QR chờ Admin xác nhận.
 * <ul>
 *   <li>sepay.webhook-secret: xác thực HMAC-SHA256 (an toàn nhất, nên dùng).</li>
 *   <li>sepay.api-key: xác thực bằng khóa gửi kèm trong header Authorization.</li>
 * </ul>
 * Có cả hai thì bắt buộc dùng chữ ký. Khóa nằm trong secrets.properties, không đưa lên git.
 */
@Component
public class SepaySettings {

    private final String apiKey;
    private final String webhookSecret;

    public SepaySettings(@Value("${sepay.api-key:}") String apiKey,
                         @Value("${sepay.webhook-secret:}") String webhookSecret) {
        this.apiKey = apiKey.trim();
        this.webhookSecret = webhookSecret.trim();
    }

    public boolean isEnabled() {
        return !apiKey.isEmpty() || !webhookSecret.isEmpty();
    }

    /** Dùng chữ ký HMAC thay cho khóa API. */
    public boolean usesSignature() {
        return !webhookSecret.isEmpty();
    }

    String apiKey() {
        return apiKey;
    }

    String webhookSecret() {
        return webhookSecret;
    }
}
