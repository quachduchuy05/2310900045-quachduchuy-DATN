package com.quachduchuy;

import com.quachduchuy.config.DataInitializer;
import com.quachduchuy.dto.AiSuggestion;
import com.quachduchuy.dto.TripPlanRequest;
import com.quachduchuy.entity.Homestay;
import com.quachduchuy.entity.Room;
import com.quachduchuy.entity.User;
import com.quachduchuy.repository.*;
import com.quachduchuy.service.AiAssistantService;
import com.quachduchuy.service.CityNames;
import com.quachduchuy.service.GeminiService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Dữ liệu mẫu phong phú và lịch trình AI gắn với dữ liệu thật. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:showcase;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "app.demo-data.showcase=true"
})
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class ShowcaseDataTests {

    @MockitoBean GeminiService gemini;

    @Autowired MockMvc mvc;
    @Autowired DataInitializer initializer;
    @Autowired AiAssistantService assistant;
    @Autowired HomestayRepository homestayRepository;
    @Autowired RoomRepository roomRepository;
    @Autowired ReviewRepository reviewRepository;
    @Autowired BookingRepository bookingRepository;
    @Autowired UserRepository userRepository;

    private User guest() {
        return userRepository.findByEmail("user@staygo.vn").orElseThrow();
    }

    private TripPlanRequest dalatTrip() {
        TripPlanRequest form = new TripPlanRequest();
        form.setDestination("Đà Lạt");
        form.setDays(3);
        form.setGuests(2);
        form.setBudget(new BigDecimal("6000000"));
        form.setStartDate(LocalDate.now().plusDays(20));
        return form;
    }

    @Test
    @Transactional
    void sampleDataCoversManyPlacesWithImagesThatExist() {
        List<Homestay> homestays = homestayRepository.findAll();
        Set<String> cities = new HashSet<>();
        homestays.forEach(h -> cities.add(CityNames.normalize(h.getCity())));

        assertThat(homestays.size()).isGreaterThanOrEqualTo(15);
        assertThat(cities).hasSizeGreaterThanOrEqualTo(12)
                .contains("Phú Quốc", "Nha Trang", "Hà Nội", "Huế", "Hạ Long", "Đà Nẵng", "TP Hồ Chí Minh");
        for (Homestay h : homestays) {
            assertThat(h.isOpen()).as(h.getName()).isTrue();
            assertThat(h.getRooms()).as(h.getName()).hasSizeGreaterThanOrEqualTo(2);
            assertThat(h.getReviews()).as(h.getName()).hasSizeGreaterThanOrEqualTo(3);
            assertThat(h.getMinPrice()).isNotNull();
            assertThat(imageExists(h.getImageUrl())).as("ảnh " + h.getName()).isTrue();
            h.getRooms().forEach(r -> assertThat(imageExists(r.getImageUrl())).as("ảnh " + r.getName()).isTrue());
        }
        // khoảng giá đa dạng: từ phòng tập thể tới villa nguyên căn
        assertThat(roomRepository.findAll()).extracting(Room::getPricePerNight)
                .anyMatch(p -> p.compareTo(new BigDecimal("300000")) < 0)
                .anyMatch(p -> p.compareTo(new BigDecimal("2500000")) > 0);
    }

    /** Ảnh mẫu phải nằm trong dự án để demo không cần mạng. */
    private boolean imageExists(String url) {
        return url != null && url.startsWith("/images/sample/") && new ClassPathResource("static" + url).exists();
    }

    @Test
    void reseedingOnlyFillsGapsAndMovesRemoteImagesToLocal() {
        long homestays = homestayRepository.count();
        long users = userRepository.count();
        long bookings = bookingRepository.count();
        long reviews = reviewRepository.count();

        Homestay first = homestayRepository.findAll().get(0);
        String local = first.getImageUrl();
        first.setImageUrl("https://images.unsplash.com/photo-old?w=800");
        homestayRepository.save(first);

        initializer.run();

        assertThat(homestayRepository.count()).isEqualTo(homestays);
        assertThat(userRepository.count()).isEqualTo(users);
        assertThat(bookingRepository.count()).isEqualTo(bookings);
        assertThat(reviewRepository.count()).isEqualTo(reviews);
        assertThat(homestayRepository.findById(first.getId()).orElseThrow().getImageUrl()).isEqualTo(local);
    }

    @Test
    void sampleReviewersCannotLogIn() throws Exception {
        User reviewer = userRepository.findByEmail("khach.mau1@staygo.vn").orElseThrow();
        mvc.perform(post("/login").with(csrf()).param("email", reviewer.getEmail()).param("password", "123456"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl("/login?error"));
    }

    @Test
    void plannerFeedsRealRoomsAndRatingsToAiAndDropsInventedRooms() {
        when(gemini.isConfigured()).thenReturn(true);
        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        when(gemini.generate(prompt.capture())).thenAnswer(call -> {
            Matcher id = Pattern.compile("\\[ID (\\d+)]").matcher((String) call.getArgument(0));
            assertThat(id.find()).isTrue();
            return Optional.of("## Gợi ý chỗ ở\n- Phòng đầu tiên [[room:" + id.group(1) + "]] rất hợp.\n"
                    + "- Phòng tự bịa [[room:999999]] và [[ room : 888888 ]].\n## Lịch trình\n### Ngày 1\n"
                    + "- Nhận phòng đầu tiên [[ ROOM: " + id.group(1) + " ]]\n");
        });

        AiSuggestion result = assistant.planTrip(guest(), dalatTrip());

        String sent = prompt.getValue();
        assertThat(sent).contains("[ID ", "Mây Lang Thang Homestay", "Sương Mù Cabin", "tổng 2 đêm", "khách đánh giá",
                        "/5 từ 4 lượt", "/5 từ 3 lượt", "## Trải nghiệm nên thử", "[[room:ID]]")
                .doesNotContain("Biển Xanh Bungalow"); // chỉ phòng đúng điểm đến mới được đưa vào
        assertThat(result.fromAi()).isTrue();
        assertThat(result.content()).doesNotContain("999999", "888888").contains("[[room:");
        assertThat(result.content().split("\\[\\[room:", -1)).hasSize(2); // thẻ lặp của cùng phòng đã bị bỏ
        assertThat(result.recommendedRoomIds()).hasSize(1);
        Long picked = result.recommendedRoomIds().iterator().next();
        assertThat(result.suggestedRooms().get(0).getId()).isEqualTo(picked); // phòng AI chọn xếp trước
        assertThat(result.suggestedRooms()).extracting(r -> r.getHomestay().getCity()).containsOnly("Đà Lạt");
        assertThat(result.ratings()).isNotEmpty().allSatisfy((homestayId, rating) -> {
            assertThat(rating.count()).isBetween(3L, 4L);
            assertThat(rating.average()).isBetween(4.0, 5.0);
        });
    }

    @Test
    void aiPageShowsActionableCardsAndInlineBookingTags() throws Exception {
        when(gemini.isConfigured()).thenReturn(false); // lịch trình mẫu vẫn phải có nút đặt phòng
        String start = LocalDate.now().plusDays(20).toString();

        mvc.perform(post("/ai/plan").with(user("user@staygo.vn")).with(csrf())
                        .param("destination", "Đà Lạt").param("days", "3").param("guests", "2")
                        .param("budget", "6000000").param("startDate", start))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-book-base=\"/bookings/confirm?checkIn=" + start)))
                .andExpect(content().string(containsString("[[room:")))
                .andExpect(content().string(containsString("Đặt phòng này")))
                .andExpect(content().string(containsString("Xem homestay")))
                .andExpect(content().string(containsString("Sương Mù Cabin")))
                .andExpect(content().string(containsString("★ 4,")))
                .andExpect(content().string(containsString("Tổng 2 đêm:")))
                .andExpect(content().string(containsString("Gợi ý chính")))
                .andExpect(content().string(not(containsString("AI đề xuất"))));
    }

    @Test
    void emptyResultOffersWayForward() throws Exception {
        mvc.perform(post("/ai/plan").with(user("user@staygo.vn")).with(csrf())
                        .param("destination", "Đà Lạt").param("days", "2").param("guests", "2")
                        .param("budget", "100000").param("startDate", LocalDate.now().plusDays(20).toString()))
                .andExpect(content().string(containsString("Chưa có phòng trống phù hợp")))
                .andExpect(content().string(containsString("/homestays?keyword=")));
    }

    @Test
    void homePageAndSearchShowTheWholeCollection() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Phú Quốc"))) // mỗi điểm đến có một thẻ
                .andExpect(content().string(containsString("Hà Giang")))
                .andExpect(content().string(containsString("/images/sample/")));
        mvc.perform(get("/homestays").param("keyword", "Phú Quốc")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Biển Xanh Bungalow")))
                .andExpect(content().string(not(containsString("Cát Vàng Villa"))));
        verify(gemini, never()).generate(anyString());
    }
}
