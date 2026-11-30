package com.quachduchuy.config;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

/**
 * Tài khoản nhận chuyển khoản QR (VietQR). Để trống thì phương thức này tắt.
 * Ảnh QR do dịch vụ img.vietqr.io tạo từ các thông tin trên đường dẫn.
 */
@Getter
@Component
public class VietQrSettings {

    private final String bank;
    private final String accountNumber;
    private final String accountName;

    public VietQrSettings(@Value("${vietqr.bank:}") String bank,
                          @Value("${vietqr.account-number:}") String accountNumber,
                          @Value("${vietqr.account-name:}") String accountName) {
        this.bank = bank.trim();
        this.accountNumber = accountNumber.replace(" ", "");
        this.accountName = accountName.trim();
    }

    public boolean isConfigured() {
        return bank.matches("[A-Za-z0-9]{2,20}")
                && accountNumber.matches("[A-Za-z0-9]{4,30}")
                && !accountName.isEmpty();
    }

    /** Ảnh QR đã điền sẵn số tiền và nội dung chuyển khoản. */
    public String imageUrl(BigDecimal amount, String content) {
        return "https://img.vietqr.io/image/" + bank + "-" + accountNumber + "-compact2.png"
                + "?amount=" + amount.toBigInteger()
                + "&addInfo=" + encode(content)
                + "&accountName=" + encode(accountName);
    }

    private String encode(String value) {
        return UriUtils.encode(value, StandardCharsets.UTF_8);
    }
}
