package com.quachduchuy.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;

/**
 * Giao dịch SePay gửi qua webhook khi có biến động số dư (xem tài liệu SePay "Tích hợp webhook").
 *
 * @param id             mã giao dịch trên SePay, không đổi qua các lần gửi lại, dùng để chống xử lý trùng
 * @param gateway        tên ngân hàng
 * @param accountNumber  số tài khoản nhận
 * @param subAccount     tài khoản ảo khớp giao dịch (có thể rỗng)
 * @param content        nội dung chuyển khoản gốc từ ngân hàng
 * @param transferType   "in" (tiền vào) hoặc "out" (tiền ra)
 * @param transferAmount số tiền, luôn dương
 * @param referenceCode  mã tham chiếu của ngân hàng (có thể rỗng)
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SepayTransaction(Long id, String gateway, String transactionDate, String accountNumber,
                               String subAccount, String code, String content, String transferType,
                               BigDecimal transferAmount, String referenceCode) {
}
