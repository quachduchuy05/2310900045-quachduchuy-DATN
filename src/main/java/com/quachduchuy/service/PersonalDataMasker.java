package com.quachduchuy.service;

import java.util.regex.Pattern;

/** Che email và số điện thoại trong văn bản người dùng nhập trước khi gửi cho dịch vụ AI. */
public final class PersonalDataMasker {

    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+");
    /** Từ 9 chữ số trở lên (có thể cách nhau bằng khoảng trắng, dấu chấm, gạch ngang). */
    private static final Pattern PHONE = Pattern.compile("\\+?\\d(?:[ .-]?\\d){8,}");

    private PersonalDataMasker() {
    }

    public static String mask(String text) {
        if (text == null) {
            return "";
        }
        String masked = EMAIL.matcher(text).replaceAll("[email]");
        return PHONE.matcher(masked).replaceAll("[số điện thoại]");
    }
}
