package com.quachduchuy.service;

import com.quachduchuy.dto.SearchForm;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hiểu câu tìm kiếm bằng quy tắc đơn giản, dùng khi không gọi được Gemini.
 * So khớp trên văn bản đã bỏ dấu nên gõ "da lat" hay "Đà Lạt" đều được.
 */
final class QueryRuleParser {

    private static final Pattern GUESTS = Pattern.compile("(\\d{1,2})\\s*(?:nguoi|khach)");
    private static final Pattern NIGHTS = Pattern.compile("(\\d{1,2})\\s*dem");
    private static final Pattern DATE = Pattern.compile("(?<![\\d/])(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}))?(?![\\d/])");
    private static final Pattern PRICE = Pattern.compile(
            "(?:duoi|toi da|khong qua|gia|tam|khoang|<)\\s*"
                    + "(\\d+(?:[.,]\\d+)*)\\s*(trieu|tr(?=\\d|\\b)|k\\b|nghin|ngan)?\\s*(ruoi|\\d(?!\\d))?");
    /** Địa danh viết hoa sau "ở/tại/đi/đến", cho thành phố chưa có trên website. */
    private static final Pattern PLACE = Pattern.compile(
            "(?:(?<!\\p{L})(?:ở|tại|đi|đến|Ở|Tại|Đi|Đến))\\s+(\\p{Lu}\\p{Ll}*(?:\\s+\\p{Lu}\\p{Ll}*)*)");

    private QueryRuleParser() {
    }

    static SearchForm parse(String query, List<String> cities, LocalDate today) {
        String original = Normalizer.normalize(query, Normalizer.Form.NFC);
        String plain = strip(original);
        SearchForm form = new SearchForm();
        form.setKeyword(findCity(original, plain, cities));

        Matcher guests = GUESTS.matcher(plain);
        if (guests.find()) {
            int n = Integer.parseInt(guests.group(1));
            if (n >= 1 && n <= 50) {
                form.setGuests(n);
            }
        }
        form.setMaxPrice(findPrice(plain));
        findDates(plain, today, form);

        if (plain.matches(".*\\b(re nhat|gia re|re)\\b.*")) {
            form.setSort("priceAsc");
        } else if (plain.contains("danh gia cao") || plain.contains("danh gia tot")) {
            form.setSort("rating");
        }
        return form;
    }

    /** Chữ thường, bỏ dấu tiếng Việt. */
    static String strip(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replace('đ', 'd')
                .replaceAll("\\s+", " ")
                .strip();
    }

    private static String findCity(String original, String plain, List<String> cities) {
        String compact = " " + plain + " ";
        for (String city : cities) {
            String name = strip(city);
            // khớp cả "sa pa" lẫn "sapa"
            if (compact.matches(".*\\b" + Pattern.quote(name) + "\\b.*")
                    || compact.matches(".*\\b" + Pattern.quote(name.replace(" ", "")) + "\\b.*")) {
                return city;
            }
        }
        Matcher place = PLACE.matcher(original);
        return place.find() ? place.group(1) : null;
    }

    private static BigDecimal findPrice(String plain) {
        Matcher m = PRICE.matcher(plain);
        if (!m.find()) {
            return null;
        }
        String number = m.group(1);
        String unit = m.group(2);
        String extra = m.group(3);
        BigDecimal value;
        if (unit != null && unit.startsWith("tr")) {
            value = new BigDecimal(number.replace(',', '.').replaceFirst("(\\.\\d+)\\..*", "$1"))
                    .movePointRight(6);
            if ("ruoi".equals(extra)) {
                value = value.add(BigDecimal.valueOf(500_000));
            } else if (extra != null) {
                value = value.add(BigDecimal.valueOf(Long.parseLong(extra) * 100_000)); // "1tr5"
            }
        } else {
            value = new BigDecimal(number.replaceAll("[.,]", ""));
            if (unit != null || value.compareTo(BigDecimal.valueOf(10_000)) < 0) {
                value = value.movePointRight(3); // "500k", "dưới 500"
            }
        }
        boolean sensible = value.compareTo(BigDecimal.valueOf(10_000)) >= 0
                && value.compareTo(BigDecimal.valueOf(1_000_000_000)) <= 0;
        return sensible ? new BigDecimal(value.toBigInteger()) : null;
    }

    private static void findDates(String plain, LocalDate today, SearchForm form) {
        List<LocalDate> dates = new ArrayList<>();
        Matcher m = DATE.matcher(plain);
        while (m.find() && dates.size() < 2) {
            LocalDate date = toDate(m, today);
            if (date != null) {
                dates.add(date);
            }
        }
        LocalDate checkIn = null;
        LocalDate checkOut = null;
        if (!dates.isEmpty()) {
            checkIn = dates.get(0);
            if (dates.size() == 2 && dates.get(1).isAfter(checkIn)) {
                checkOut = dates.get(1);
            }
        } else if (plain.contains("cuoi tuan")) {
            checkIn = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY));
            if (plain.contains("cuoi tuan sau") || plain.contains("cuoi tuan toi")) {
                checkIn = checkIn.plusWeeks(1);
            }
        } else if (plain.contains("hom nay") || plain.contains("toi nay")) {
            checkIn = today;
        } else if (plain.contains("ngay mai") || plain.contains("toi mai")) {
            checkIn = today.plusDays(1);
        }
        if (checkIn == null) {
            return; // chỉ nói số đêm mà không nói ngày thì không lọc theo ngày
        }
        if (checkOut == null) {
            Matcher nights = NIGHTS.matcher(plain);
            int n = nights.find() ? Math.max(1, Integer.parseInt(nights.group(1))) : 1;
            checkOut = checkIn.plusDays(Math.min(n, 30));
        }
        form.setCheckIn(checkIn);
        form.setCheckOut(checkOut);
    }

    /** "5/12" → ngày 5 tháng 12 sắp tới. */
    private static LocalDate toDate(Matcher m, LocalDate today) {
        try {
            int day = Integer.parseInt(m.group(1));
            int month = Integer.parseInt(m.group(2));
            if (m.group(3) != null) {
                LocalDate exact = LocalDate.of(Integer.parseInt(m.group(3)), month, day);
                return exact.isBefore(today) ? null : exact;
            }
            LocalDate date = LocalDate.of(today.getYear(), month, day);
            return date.isBefore(today) ? date.plusYears(1) : date;
        } catch (DateTimeException e) {
            return null;
        }
    }
}
