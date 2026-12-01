package com.quachduchuy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.quachduchuy.dto.AiSuggestion;
import com.quachduchuy.dto.BookingForm;
import com.quachduchuy.dto.ReviewForm;
import com.quachduchuy.dto.SearchForm;
import com.quachduchuy.entity.*;
import com.quachduchuy.repository.*;
import com.quachduchuy.service.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Kiểm thử ba tính năng AI. Gemini được giả lập, không gọi dịch vụ thật. */
@SpringBootTest(properties = "ai.max-calls-per-hour=3")
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class AiFeatureTests {

    @MockitoBean GeminiService gemini;

    @Autowired MockMvc mvc;
    @Autowired SmartSearchService smartSearch;
    @Autowired AiAssistantService assistant;
    @Autowired AiRateLimiter rateLimiter;
    @Autowired BookingService bookingService;
    @Autowired ReviewService reviewService;
    @Autowired com.quachduchuy.repository.RefundRepository refundRepository;
    @Autowired BookingRepository bookingRepository;
    @Autowired PaymentRepository paymentRepository;
    @Autowired ReviewRepository reviewRepository;
    @Autowired UserRepository userRepository;
    @Autowired RoomRepository roomRepository;
    @Autowired HomestayRepository homestayRepository;

    final ObjectMapper mapper = new ObjectMapper();
    final LocalDate today = LocalDate.now();

    @BeforeEach
    @AfterEach
    void clean() {
        reviewRepository.deleteAll();
        paymentRepository.deleteAll();
        refundRepository.deleteAll();
        bookingRepository.deleteAll();
        homestayRepository.findAll().forEach(h -> homestayRepository.saveReviewSummary(h.getId(), null, null));
        rateLimiter.reset();
    }

    private User guest() {
        return userRepository.findByEmail("user@staygo.vn").orElseThrow();
    }

    private Booking book(Room room, LocalDate from, LocalDate to) {
        BookingForm f = new BookingForm();
        f.setRoomId(room.getId());
        f.setCheckIn(from);
        f.setCheckOut(to);
        return bookingService.createBooking(guest(), f);
    }

    private JsonNode json(String text) throws Exception {
        return mapper.readTree(text);
    }

    // ---------------- Lịch trình chỉ gợi ý phòng còn trống ----------------

    @Test
    void plannerSkipsRoomsBookedOnTravelDates() throws Exception {
        Room cheapest = roomRepository.findAll().stream()
                .filter(r -> r.getPricePerNight().intValue() == 550_000).findFirst().orElseThrow();
        LocalDate start = today.plusDays(10);
        book(cheapest, start.plusDays(1), start.plusDays(2));

        var form = new com.quachduchuy.dto.TripPlanRequest();
        form.setDestination("Đà Lạt");
        form.setDays(3);
        form.setGuests(2);
        form.setBudget(new BigDecimal("5000000"));
        form.setStartDate(start);
        AiSuggestion busy = assistant.planTrip(guest(), form);

        assertThat(busy.suggestedRooms()).extracting(Room::getId).isNotEmpty().doesNotContain(cheapest.getId());
        assertThat(busy.checkOut()).isEqualTo(start.plusDays(2));

        form.setStartDate(start.plusDays(5));
        assertThat(assistant.planTrip(guest(), form).suggestedRooms())
                .extracting(Room::getId).contains(cheapest.getId());

        mvc.perform(post("/ai/plan").with(user("user@staygo.vn")).with(csrf())
                        .param("destination", "Đà Lạt").param("days", "3").param("guests", "2")
                        .param("budget", "5000000").param("startDate", start.toString()))
                .andExpect(content().string(containsString("/bookings/confirm?roomId=")))
                .andExpect(content().string(containsString("checkIn=" + start)));
        mvc.perform(post("/ai/plan").with(user("user@staygo.vn")).with(csrf())
                        .param("destination", "Đà Lạt").param("budget", "5000000")
                        .param("startDate", today.minusDays(1).toString()))
                .andExpect(model().attributeHasFieldErrors("form", "startDate"));
    }

    // ---------------- Tìm phòng bằng câu nói ----------------

    @Test
    void rulesUnderstandCommonVietnameseRequests() {
        LocalDate saturday = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY));
        SearchForm f = smartSearch.interpret("phòng cho 4 người ở Đà Lạt cuối tuần này, dưới 1 triệu", "t").form();
        assertThat(f.getKeyword()).isEqualTo("Đà Lạt");
        assertThat(f.getGuests()).isEqualTo(4);
        assertThat(f.getCheckIn()).isEqualTo(saturday);
        assertThat(f.getCheckOut()).isEqualTo(saturday.plusDays(1));
        assertThat(f.getMaxPrice()).isEqualByComparingTo("1000000");

        f = smartSearch.interpret("sapa gia re ngay mai 3 dem 500k", "t").form();
        assertThat(f.getKeyword()).isEqualTo("Sa Pa");
        assertThat(f.getCheckOut()).isEqualTo(today.plusDays(4));
        assertThat(f.getSort()).isEqualTo("priceAsc");

        assertThat(smartSearch.interpret("Hội An tối đa 1tr5", "t").form().getMaxPrice())
                .isEqualByComparingTo("1500000");
        assertThat(smartSearch.interpret("không quá 800.000", "t").form().getMaxPrice())
                .isEqualByComparingTo("800000");
        assertThat(smartSearch.interpret("homestay ở Huế cho 2 khách", "t").form().getKeyword()).isEqualTo("Huế");

        LocalDate from = today.plusDays(20);
        LocalDate to = today.plusDays(23);
        f = smartSearch.interpret("từ %d/%d đến %d/%d".formatted(from.getDayOfMonth(), from.getMonthValue(),
                to.getDayOfMonth(), to.getMonthValue()), "t").form();
        assertThat(f.getCheckIn()).isEqualTo(from);
        assertThat(f.getCheckOut()).isEqualTo(to);

        f = smartSearch.interpret("31/2 xin chào", "t").form();
        assertThat(f.getCheckIn()).isNull();
        assertThat(f.getGuests()).isNull();
        verify(gemini, never()).generateJson(anyString());
    }

    @Test
    void aiAnswerIsValidatedAndPersonalDataIsMasked() throws Exception {
        when(gemini.isConfigured()).thenReturn(true);
        LocalDate in = today.plusDays(3);
        when(gemini.generateJson(anyString())).thenReturn(Optional.of(json("""
                {"keyword":"da lat","checkIn":"%s","checkOut":"2000-01-01","guests":999,
                 "maxPrice":-5,"sort":"DROP TABLE"}""".formatted(in))));

        var result = smartSearch.interpret("gọi tôi 0912 345 678 hoặc a.b@gmail.com", "t");

        assertThat(result.fromAi()).isTrue();
        assertThat(result.form().getKeyword()).isEqualTo("Đà Lạt");
        assertThat(result.form().getCheckOut()).isEqualTo(in.plusDays(1));
        assertThat(result.form().getGuests()).isNull();
        assertThat(result.form().getMaxPrice()).isNull();
        assertThat(result.form().getSort()).isNull();
        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(gemini).generateJson(prompt.capture());
        assertThat(prompt.getValue()).doesNotContain("0912", "gmail.com");
    }

    @Test
    void fallsBackToRulesWhenAiFailsOrLimitIsReached() {
        when(gemini.isConfigured()).thenReturn(true);
        when(gemini.generateJson(anyString())).thenReturn(Optional.empty());

        for (int i = 0; i < 5; i++) {
            var result = smartSearch.interpret("Đà Lạt 2 người", "same-caller");
            assertThat(result.fromAi()).isFalse();
            assertThat(result.form().getGuests()).isEqualTo(2);
        }
        verify(gemini, times(3)).generateJson(anyString());
    }

    @Test
    void smartSearchPageRedirectsWithFiltersAndShowsResults() throws Exception {
        MvcResult redirect = mvc.perform(get("/homestays/smart").param("q", "đà lạt cho 2 người dưới 600k"))
                .andExpect(status().is3xxRedirection()).andReturn();
        String url = redirect.getResponse().getRedirectedUrl();
        assertThat(url).startsWith("/homestays?").contains("guests=2", "maxPrice=600000", "keyword=");

        mvc.perform(get("/homestays").param("keyword", "Đà Lạt").param("guests", "2")
                        .flashAttrs(redirect.getFlashMap()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("tối đa 600.000đ/đêm")))
                .andExpect(content().string(containsString("Mây Lang Thang")));
        mvc.perform(get("/homestays/smart")).andExpect(redirectedUrl("/homestays"));
        mvc.perform(get("/")).andExpect(content().string(containsString("/homestays/smart")));
    }

    // ---------------- Tóm tắt đánh giá ----------------

    private void review(Room room, int dayOffset, int stars, String comment) {
        Booking b = book(room, today.plusDays(dayOffset), today.plusDays(dayOffset + 1));
        b = bookingRepository.findById(b.getId()).orElseThrow();
        b.setStatus(BookingStatus.COMPLETED);
        bookingRepository.save(b);
        ReviewForm f = new ReviewForm();
        f.setRating(stars);
        f.setComment(comment);
        reviewService.create(guest(), b.getId(), f);
    }

    @Test
    void reviewSummaryIsGeneratedOnceThenCachedAndRefreshedOnChange() throws Exception {
        Room room = roomRepository.findAll().get(0);
        Long homestayId = room.getHomestay().getId();
        review(room, 1, 5, "View đẹp, liên hệ 0987654321");
        review(room, 3, 2, "Hơi xa trung tâm");
        String page = "/homestays/" + homestayId;

        // chưa cấu hình AI: hiện trích đoạn, không gọi Gemini
        mvc.perform(get(page)).andExpect(content().string(containsString("Trích từ đánh giá")));
        verify(gemini, never()).generateJson(anyString());

        when(gemini.isConfigured()).thenReturn(true);
        when(gemini.generateJson(anyString())).thenReturn(Optional.of(json("""
                {"praise":["Cảnh quan đẹp","xem tại http://la.example"],"complaints":["Xa trung tâm"]}""")));
        mvc.perform(get(page)).andExpect(status().isOk());
        waitForSummary(homestayId);

        mvc.perform(get(page))
                .andExpect(content().string(containsString("Tóm tắt bởi AI")))
                .andExpect(content().string(containsString("Cảnh quan đẹp")))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("la.example"))));
        mvc.perform(get(page));
        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(gemini, times(1)).generateJson(prompt.capture());
        assertThat(prompt.getValue()).contains("View đẹp").doesNotContain("0987654321", "Trần Thị Khách");

        // thêm đánh giá mới → bản cũ hết hiệu lực, tạo lại
        review(room, 5, 4, "Sạch sẽ");
        mvc.perform(get(page)).andExpect(content().string(containsString("Trích từ đánh giá")));
        verify(gemini, timeout(5000).times(2)).generateJson(anyString());
    }

    private void waitForSummary(Long homestayId) throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            if (homestayRepository.findById(homestayId).orElseThrow().getReviewSummary() != null) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Không thấy bản tóm tắt được lưu");
    }
}
