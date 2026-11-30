package com.quachduchuy.service;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/** Chuẩn hóa tên thành phố do chủ nhà gõ, để "hà nội", "Hà  Nội" và "HÀ NỘI" là một nơi. */
public final class CityNames {

    private static final Locale VIETNAMESE = Locale.of("vi", "VN");

    private CityNames() {
    }

    public static String normalize(String city) {
        if (city == null) {
            return "";
        }
        // NFC: chữ có dấu gõ kiểu tổ hợp hay dựng sẵn đều thành một dạng
        String text = Normalizer.normalize(city, Normalizer.Form.NFC).strip().replaceAll("\\s+", " ");
        // Viết hoa toàn bộ chữ tiếng Việt thì hạ xuống; viết tắt không dấu như "TP HCM" giữ nguyên
        boolean hasAccent = text.chars().anyMatch(c -> c > 127);
        if (hasAccent && text.equals(text.toUpperCase(VIETNAMESE))) {
            text = text.toLowerCase(VIETNAMESE);
        }
        return Arrays.stream(text.split(" "))
                .map(CityNames::capitalize)
                .collect(Collectors.joining(" "));
    }

    /** Chỉ viết hoa chữ đầu của từ đang viết thường hoàn toàn. */
    private static String capitalize(String word) {
        if (word.isEmpty() || !word.equals(word.toLowerCase(VIETNAMESE))) {
            return word;
        }
        return word.substring(0, 1).toUpperCase(VIETNAMESE) + word.substring(1);
    }
}
