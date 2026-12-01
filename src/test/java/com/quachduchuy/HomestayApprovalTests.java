package com.quachduchuy;

import com.quachduchuy.dto.BookingForm;
import com.quachduchuy.dto.HomestayForm;
import com.quachduchuy.dto.RoomForm;
import com.quachduchuy.dto.SearchForm;
import com.quachduchuy.entity.*;
import com.quachduchuy.exception.BusinessException;
import com.quachduchuy.repository.*;
import com.quachduchuy.service.BookingService;
import com.quachduchuy.service.HomestayService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Kiểm thử duyệt bài đăng homestay. */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:homestayapproval;MODE=MySQL;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class HomestayApprovalTests {

    private static final String OTHER_HOST = "chu.khac@example.com";
    private static final String CITY = "Phú Quốc";
    private static final String BOOKING_BUTTON = "/bookings/confirm";

    @Autowired MockMvc mvc;
    @Autowired HomestayService homestayService;
    @Autowired BookingService bookingService;
    @Autowired HomestayRepository homestayRepository;
    @Autowired RoomRepository roomRepository;
    @Autowired com.quachduchuy.repository.RefundRepository refundRepository;
    @Autowired BookingRepository bookingRepository;
    @Autowired UserRepository userRepository;
    @Autowired PasswordEncoder passwordEncoder;

    private Long id;
    private Room room;

    @BeforeEach
    void createPost() {
        if (userRepository.findByEmail(OTHER_HOST).isEmpty()) {
            User other = new User();
            other.setEmail(OTHER_HOST);
            other.setFullName("Chủ Khác");
            other.setPassword(passwordEncoder.encode("123456"));
            other.setRole(Role.HOST);
            userRepository.save(other);
        }
        Homestay created = homestayService.createHomestay(find("host@staygo.vn"), form("Nhà Chờ Duyệt"));
        id = created.getId();
        RoomForm roomForm = new RoomForm();
        roomForm.setName("Phòng mới");
        roomForm.setPricePerNight(BigDecimal.valueOf(300_000));
        roomForm.setCapacity(2);
        roomForm.setAvailable(true);
        room = homestayService.addRoom(find("host@staygo.vn"), id, roomForm);
    }

    @AfterEach
    void clean() {
        refundRepository.deleteAll();
        bookingRepository.deleteAll();
        homestayRepository.deleteById(id);
    }

    private User find(String email) {
        return userRepository.findByEmail(email).orElseThrow();
    }

    private static HomestayForm form(String name) {
        HomestayForm form = new HomestayForm();
        form.setName(name);
        form.setCity(CITY);
        form.setAddress("1 Đường Biển");
        return form;
    }

    private static RequestPostProcessor admin() {
        return user("admin@staygo.vn").roles("ADMIN");
    }

    private static RequestPostProcessor owner() {
        return user("host@staygo.vn").roles("HOST");
    }

    private static RequestPostProcessor otherHost() {
        return user(OTHER_HOST).roles("HOST");
    }

    private static RequestPostProcessor guest() {
        return user("user@staygo.vn").roles("USER");
    }

    private Homestay saved() {
        return homestayRepository.findById(id).orElseThrow();
    }

    private BookingForm stay() {
        BookingForm form = new BookingForm();
        form.setRoomId(room.getId());
        form.setCheckIn(LocalDate.now().plusDays(10));
        form.setCheckOut(LocalDate.now().plusDays(11));
        return form;
    }

    private boolean foundBySearch() {
        SearchForm search = new SearchForm();
        search.setKeyword(CITY);
        return homestayService.search(search).stream().anyMatch(h -> h.getId().equals(id));
    }

    private boolean offeredToTripPlanner() {
        return !roomRepository.findCandidates(CITY, 1, BigDecimal.valueOf(1_000_000),
                LocalDate.now().plusDays(10), LocalDate.now().plusDays(11), BookingService.ACTIVE_STATUSES).isEmpty();
    }

    @Test
    void newPostIsHiddenAndNotBookableUntilApproved() throws Exception {
        assertThat(saved().isPendingApproval()).isTrue();
        assertThat(homestayService.findLatest()).extracting(Homestay::getId).doesNotContain(id);
        assertThat(homestayService.findAllCities()).doesNotContain(CITY);
        assertThat(foundBySearch()).isFalse();
        assertThat(offeredToTripPlanner()).isFalse();
        mvc.perform(get("/homestays/" + id)).andExpect(status().isBadRequest());
        mvc.perform(get("/homestays/" + id).with(guest())).andExpect(status().isBadRequest());
        mvc.perform(get("/homestays/" + id).with(otherHost())).andExpect(status().isBadRequest());
        assertThatThrownBy(() -> bookingService.createBooking(find("user@staygo.vn"), stay()))
                .isInstanceOf(BusinessException.class);

        mvc.perform(post("/admin/homestays/" + id + "/approve").with(admin()).with(csrf()))
                .andExpect(redirectedUrl("/admin"));

        assertThat(saved().isApproved()).isTrue();
        assertThat(homestayService.findLatest()).extracting(Homestay::getId).contains(id);
        assertThat(homestayService.findAllCities()).contains(CITY);
        assertThat(foundBySearch()).isTrue();
        assertThat(offeredToTripPlanner()).isTrue();
        mvc.perform(get("/homestays/" + id))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Bản xem trước"))));
        mvc.perform(get("/homestays/" + id).with(guest()))
                .andExpect(content().string(containsString(BOOKING_BUTTON)));
        assertThat(bookingService.createBooking(find("user@staygo.vn"), stay()).getId()).isNotNull();
    }

    @Test
    void ownerAndAdminCanPreviewPendingPost() throws Exception {
        mvc.perform(get("/homestays/" + id).with(owner()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Bản xem trước")))
                .andExpect(content().string(not(containsString(BOOKING_BUTTON))))
                .andExpect(content().string(not(containsString("/admin/homestays/" + id + "/approve"))));
        mvc.perform(get("/homestays/" + id).with(admin()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/admin/homestays/" + id + "/approve")));
        mvc.perform(get("/admin").with(admin()))
                .andExpect(content().string(containsString("Bài đăng chờ duyệt")))
                .andExpect(content().string(containsString("/admin/homestays/" + id + "/reject")));
        mvc.perform(get("/host").with(owner())).andExpect(content().string(containsString("Chờ duyệt")));
    }

    @Test
    void onlyAdminDecidesAndOnlyWhilePending() throws Exception {
        for (RequestPostProcessor who : new RequestPostProcessor[]{owner(), guest()}) {
            mvc.perform(post("/admin/homestays/" + id + "/approve").with(who).with(csrf()))
                    .andExpect(status().isForbidden());
        }
        assertThat(saved().isPendingApproval()).isTrue();

        homestayService.approve(id);
        mvc.perform(post("/admin/homestays/" + id + "/approve").with(admin()).with(csrf()))
                .andExpect(status().isBadRequest());
        assertThatThrownBy(() -> homestayService.reject(id, "muộn")).isInstanceOf(BusinessException.class);
        assertThat(saved().isApproved()).isTrue();
    }

    @Test
    void rejectedPostShowsReasonAndCanBeResubmitted() throws Exception {
        assertThatThrownBy(() -> homestayService.reject(id, "   ")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> homestayService.reject(id, "x".repeat(301))).isInstanceOf(BusinessException.class);

        mvc.perform(post("/admin/homestays/" + id + "/reject").with(admin()).with(csrf())
                        .param("reason", "Ảnh chưa rõ"))
                .andExpect(redirectedUrl("/admin"));

        assertThat(saved().isRejected()).isTrue();
        assertThat(saved().isPendingApproval()).isFalse();
        assertThat(foundBySearch()).isFalse();
        mvc.perform(get("/homestays/" + id)).andExpect(status().isBadRequest());
        for (String page : new String[]{"/host", "/host/homestays/" + id + "/edit", "/homestays/" + id}) {
            mvc.perform(get(page).with(owner()))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("Ảnh chưa rõ")));
        }

        // Admin sửa hộ thì chưa tính là chủ bài gửi lại
        homestayService.updateHomestay(find("admin@staygo.vn"), id, form("Nhà Sửa Hộ"));
        assertThat(saved().isRejected()).isTrue();

        mvc.perform(post("/host/homestays/" + id + "/edit").with(owner()).with(csrf())
                        .param("name", "Nhà Đã Sửa").param("city", CITY).param("address", "1 Đường Biển"))
                .andExpect(redirectedUrl("/host"))
                .andExpect(flash().attribute("success", containsString("gửi duyệt lại")));

        assertThat(saved().isPendingApproval()).isTrue();
        assertThat(saved().isRejected()).isFalse();
    }

    @Test
    void editingApprovedPostKeepsItVisibleAndAdminPostsNeedNoReview() {
        homestayService.approve(id);
        assertThat(homestayService.updateHomestay(find("host@staygo.vn"), id, form("Tên Mới"))).isFalse();
        assertThat(saved().isApproved()).isTrue();

        Homestay byAdmin = homestayService.createHomestay(find("admin@staygo.vn"), form("Nhà Của Admin"));
        try {
            assertThat(byAdmin.isApproved()).isTrue();
        } finally {
            homestayRepository.deleteById(byAdmin.getId());
        }
    }
}
