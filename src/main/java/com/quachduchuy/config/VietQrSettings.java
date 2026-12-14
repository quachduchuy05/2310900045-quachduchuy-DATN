package com.quachduchuy.config;

import com.quachduchuy.service.VnPayService;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

/**
 * Thanh toán bằng mã QR, có ba trạng thái:
 * <ul>
 *   <li><b>Thật</b>: đã điền đủ tài khoản nhận tiền, ảnh VietQR do img.vietqr.io tạo.</li>
 *   <li><b>Mô phỏng</b>: chưa điền tài khoản và cả website đang demo (VNPay cũng chưa cấu hình);
 *       mã QR vẽ tại chỗ, không chuyển được tiền.</li>
 *   <li><b>Tắt</b>: các trường hợp còn lại.</li>
 * </ul>
 */
@Getter
@Component
public class VietQrSettings {

    private final String bank;
    private final String accountNumber;
    private final String accountName;
    /** Đã điền tài khoản nhận tiền thật. */
    private final boolean configured;
    private final boolean demo;

    public VietQrSettings(@Value("${vietqr.bank:}") String bank,
                          @Value("${vietqr.account-number:}") String accountNumber,
                          @Value("${vietqr.account-name:}") String accountName,
                          @Value("${vietqr.demo:false}") boolean demoAllowed,
                          VnPayService vnPayService) {
        String code = bank.trim();
        String number = accountNumber.replace(" ", "");
        String name = accountName.trim();
        this.configured = code.matches("[A-Za-z0-9]{2,20}")
                && number.matches("[A-Za-z0-9]{4,30}")
                && !name.isEmpty();
        this.demo = !configured && demoAllowed && !vnPayService.isConfigured();
        // Khi mô phỏng, cố ý dùng giá trị không phải số tài khoản để không ai chuyển nhầm
        this.bank = demo ? "Ngân hàng thử nghiệm" : code;
        this.accountNumber = demo ? "DEMO-STAYGO" : number;
        this.accountName = demo ? "STAYGO DEMO" : name;
    }

    /** Giao dịch tiền về có vào đúng tài khoản (hoặc tài khoản ảo) đã cấu hình không. Mô phỏng thì luôn false. */
    public boolean receives(String receivedAccount, String receivedSubAccount) {
        return configured && (sameAccount(receivedAccount) || sameAccount(receivedSubAccount));
    }

    private boolean sameAccount(String other) {
        return other != null && !other.isBlank() && other.replace(" ", "").equalsIgnoreCase(accountNumber);
    }

    /** Khách có được chọn thanh toán bằng QR không. */
    public boolean isEnabled() {
        return configured || demo;
    }

    /** Ảnh QR của một đơn, đã có sẵn số tiền và nội dung chuyển khoản. */
    public String imageUrl(BigDecimal amount, String content) {
        if (demo) {
            return DemoQrImage.dataUri(demoText(amount, content));
        }
        return "https://img.vietqr.io/image/" + bank + "-" + accountNumber + "-compact2.png"
                + "?amount=" + amount.toBigInteger()
                + "&addInfo=" + encode(content)
                + "&accountName=" + encode(accountName);
    }

    /** Chữ hiện ra khi quét mã mô phỏng. */
    static String demoText(BigDecimal amount, String content) {
        return "STAYGO - MÃ QR MÔ PHỎNG, không dùng để chuyển tiền.\n"
                + "Nội dung: " + content + "\n"
                + "Số tiền: " + amount.toBigInteger() + " VND";
    }

    private String encode(String value) {
        return UriUtils.encode(value, StandardCharsets.UTF_8);
    }
}
