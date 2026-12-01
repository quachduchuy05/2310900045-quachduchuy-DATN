package com.quachduchuy.config;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import com.quachduchuy.service.VnPayService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** Kiểm thử mã QR mô phỏng: quét được, và chỉ bật khi cả website đang demo. */
class QrDemoImageTests {

    private static VnPayService vnPay(String tmnCode, String secret) {
        VnPayService service = new VnPayService();
        ReflectionTestUtils.setField(service, "tmnCode", tmnCode);
        ReflectionTestUtils.setField(service, "hashSecret", secret);
        return service;
    }

    @Test
    void demoModeOnlyWhenNothingRealIsConfigured() {
        VnPayService demoVnPay = vnPay("YOUR_TMN_CODE", "YOUR_HASH_SECRET");

        VietQrSettings demo = new VietQrSettings("", "", "", true, demoVnPay);
        assertThat(demo.isDemo()).isTrue();
        assertThat(demo.isEnabled()).isTrue();
        assertThat(demo.getAccountNumber()).doesNotContainPattern("\\d");

        // tắt bằng cấu hình, hoặc website đã dùng VNPay thật
        assertThat(new VietQrSettings("", "", "", false, demoVnPay).isEnabled()).isFalse();
        assertThat(new VietQrSettings("", "", "", true, vnPay("TMN", "secret")).isEnabled()).isFalse();

        VietQrSettings real = new VietQrSettings("MB", "123456789", "TEN", true, demoVnPay);
        assertThat(real.isDemo()).isFalse();
        assertThat(real.isEnabled()).isTrue();
        assertThat(real.imageUrl(BigDecimal.TEN, "STAYGO 1")).startsWith("https://img.vietqr.io/");
    }

    @Test
    void demoCodeCanBeScannedEvenWithLogoOnTop() throws Exception {
        VietQrSettings demo = new VietQrSettings("", "", "", true, vnPay("", ""));
        String uri = demo.imageUrl(BigDecimal.valueOf(1_100_000), "STAYGO 12345");
        assertThat(uri).startsWith("data:image/svg+xml;base64,");
        String svg = new String(Base64.getDecoder().decode(uri.substring(uri.indexOf(',') + 1)), StandardCharsets.UTF_8);

        assertThat(scan(svg)).isEqualTo(VietQrSettings.demoText(BigDecimal.valueOf(1_100_000), "STAYGO 12345"))
                .contains("không dùng để chuyển tiền", "STAYGO 12345", "1100000");
    }

    /** Vẽ lại các ô của SVG thành ảnh điểm, che vùng logo, rồi giải mã như máy quét. */
    private static String scan(String svg) throws Exception {
        Matcher view = Pattern.compile("viewBox=\"-4 -4 (\\d+) ").matcher(svg);
        assertThat(view.find()).isTrue();
        int full = Integer.parseInt(view.group(1));
        int scale = 8;
        int width = full * scale;
        int[] pixels = new int[width * width];
        Arrays.fill(pixels, 0xFFFFFFFF);

        Matcher cell = Pattern.compile("M(\\d+) (\\d+)h1v1h-1z").matcher(svg);
        while (cell.find()) {
            paint(pixels, width, scale, Integer.parseInt(cell.group(1)) + 4,
                    Integer.parseInt(cell.group(2)) + 4, 1, 0xFF000000);
        }
        Matcher logo = Pattern.compile("<rect x=\"([\\d.]+)\" y=\"[\\d.]+\" width=\"(\\d+)\"").matcher(svg);
        assertThat(logo.find()).isTrue();
        paint(pixels, width, scale, Double.parseDouble(logo.group(1)) + 4,
                Double.parseDouble(logo.group(1)) + 4, Integer.parseInt(logo.group(2)), 0xFF808080);

        BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(width, width, pixels)));
        return new QRCodeReader().decode(bitmap,
                Map.of(DecodeHintType.CHARACTER_SET, "UTF-8", DecodeHintType.TRY_HARDER, true)).getText();
    }

    private static void paint(int[] pixels, int width, int scale, double x, double y, int size, int color) {
        for (int py = (int) (y * scale); py < (int) ((y + size) * scale); py++) {
            for (int px = (int) (x * scale); px < (int) ((x + size) * scale); px++) {
                pixels[py * width + px] = color;
            }
        }
    }
}
