package com.quachduchuy.config;

import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.google.zxing.qrcode.encoder.ByteMatrix;
import com.google.zxing.qrcode.encoder.Encoder;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

/**
 * Vẽ mã QR mô phỏng ngay trên máy chủ (ảnh SVG), không cần mạng.
 * Nội dung là chữ thường chứ không theo chuẩn VietQR, nên ứng dụng ngân hàng không thể chuyển tiền.
 */
final class DemoQrImage {

    /** Viền trắng quanh mã, tính theo số ô; chuẩn QR yêu cầu 4. */
    private static final int QUIET_ZONE = 4;

    private DemoQrImage() {
    }

    /** Trả về ảnh dạng data URI để đặt thẳng vào thẻ img. */
    static String dataUri(String content) {
        return "data:image/svg+xml;base64,"
                + Base64.getEncoder().encodeToString(svg(content).getBytes(StandardCharsets.UTF_8));
    }

    static String svg(String content) {
        ByteMatrix matrix = encode(content);
        int size = matrix.getWidth();
        StringBuilder path = new StringBuilder();
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (matrix.get(x, y) == 1) {
                    path.append('M').append(x).append(' ').append(y).append("h1v1h-1z");
                }
            }
        }
        // Logo che khoảng 4% diện tích; mức sửa lỗi H cho phép mất tới 30% nên vẫn quét được
        int logo = Math.max(5, size / 5) | 1;
        double start = (size - logo) / 2.0;
        int full = size + 2 * QUIET_ZONE;
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"480\" height=\"480\" viewBox=\""
                + -QUIET_ZONE + ' ' + -QUIET_ZONE + ' ' + full + ' ' + full + "\">"
                + "<rect x=\"" + -QUIET_ZONE + "\" y=\"" + -QUIET_ZONE + "\" width=\"" + full
                + "\" height=\"" + full + "\" fill=\"#fff\"/>"
                + "<path fill=\"#0f3d33\" shape-rendering=\"crispEdges\" d=\"" + path + "\"/>"
                + "<rect x=\"" + start + "\" y=\"" + start + "\" width=\"" + logo + "\" height=\"" + logo
                + "\" rx=\"1.4\" fill=\"#fff\"/>"
                + "<rect x=\"" + (start + 0.8) + "\" y=\"" + (start + 0.8) + "\" width=\"" + (logo - 1.6)
                + "\" height=\"" + (logo - 1.6) + "\" rx=\"1.2\" fill=\"#e8613c\"/>"
                + "<text x=\"" + size / 2.0 + "\" y=\"" + size / 2.0 + "\" fill=\"#fff\" font-family=\"Georgia,serif\""
                + " font-weight=\"700\" font-size=\"" + logo * 0.62 + "\" text-anchor=\"middle\""
                + " dominant-baseline=\"central\">S</text></svg>";
    }

    private static ByteMatrix encode(String content) {
        try {
            return Encoder.encode(content, ErrorCorrectionLevel.H,
                    Map.of(EncodeHintType.CHARACTER_SET, "UTF-8")).getMatrix();
        } catch (WriterException e) {
            throw new IllegalStateException("Không tạo được mã QR", e);
        }
    }
}
