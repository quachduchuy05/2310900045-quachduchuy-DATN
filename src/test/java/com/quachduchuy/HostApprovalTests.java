package com.quachduchuy;

import com.quachduchuy.dto.BookingForm;
import com.quachduchuy.dto.HomestayForm;
import com.quachduchuy.entity.*;
import com.quachduchuy.exception.BusinessException;
import com.quachduchuy.repository.*;
import com.quachduchuy.service.BookingService;
import com.quachduchuy.service.CityNames;
import com.quachduchuy.service.HomestayService;
import com.quachduchuy.service.PaymentService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Kiểm thử duyệt chủ nhà, homestay của người không còn là chủ nhà và tên thành phố. */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:hostapproval;MODE=MySQL;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class HostApprovalTests {

    private static final String NEW_EMAIL = "chu.moi@example.com";

    @Autowired MockMvc mvc;
    @Autowired BookingService bookingService;
    @Autowired PaymentService paymentService;
    @Autowired HomestayService homestayService;
    @Autowired com.quachduchuy.repository.RefundRepository refundRepository;
    @Autowired BookingRepository bookingRepository;
    @Autowired PaymentRepository paymentRepository;
    @Autowired UserRepository userRepository;
    @Autowired RoomRepository roomRepository;
    @Autowired HomestayRepository homestayRepository;

    @BeforeEach
    @AfterEach
    void clean() {
        paymentRepository.deleteAll();
        refundRepository.deleteAll();
        bookingRepository.deleteAll();
        userRepository.findByEmail(NEW_EMAIL).ifPresent(userRepository::delete);
        userRepository.findByEmail("host@staygo.vn").ifPresent(h -> {
            h.setRole(Role.HOST);
            userRepository.save(h);
        });
    }

    private User find(String email) {
        return userRepository.findByEmail(email).orElseThrow();
    }

    private static RequestPostProcessor admin() {
        return user("admin@staygo.vn").roles("ADMIN");
    }

    private static RequestPostProcessor applicant() {
        return user(NEW_EMAIL).roles("USER");
    }

    private User registerAsHost() throws Exception {
        mvc.perform(post("/register").with(csrf())
                        .param("fullName", "Chủ Mới").param("email", NEW_EMAIL)
                        .param("password", "123456").param("confirmPassword", "123456")
                        .param("registerAsHost", "true"))
                .andExpect(redirectedUrl("/login"))
                .andExpect(flash().attribute("success", containsString("chờ quản trị viên duyệt")));
        return find(NEW_EMAIL);
    }

    @Test
    void hostRegistrationNeedsAdminApproval() throws Exception {
        User created = registerAsHost();
        assertThat(created.getRole()).isEqualTo(Role.USER);
        assertThat(created.getHostRequestedAt()).isNotNull();
        mvc.perform(get("/host").with(applicant())).andExpect(status().isForbidden());

        String approve = "/admin/host-requests/" + created.getId() + "/approve";
        mvc.perform(get("/admin").with(admin())).andExpect(content().string(containsString(approve)));
        mvc.perform(post(approve).with(applicant()).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(post(approve).with(admin()).with(csrf())).andExpect(redirectedUrl("/admin"));

        assertThat(find(NEW_EMAIL).getRole()).isEqualTo(Role.HOST);
        assertThat(find(NEW_EMAIL).getHostRequestedAt()).isNull();
        // phiên đang mở (còn quyền USER) vào được ngay khu vực chủ nhà
        mvc.perform(get("/host").with(applicant())).andExpect(status().isOk());
        mvc.perform(post(approve).with(admin()).with(csrf())).andExpect(status().isBadRequest());
    }

    @Test
    void rejectedApplicantCanAskAgainFromProfile() throws Exception {
        User created = registerAsHost();
        mvc.perform(post("/admin/host-requests/" + created.getId() + "/reject").with(admin()).with(csrf()))
                .andExpect(redirectedUrl("/admin"));
        assertThat(find(NEW_EMAIL).getRole()).isEqualTo(Role.USER);
        assertThat(find(NEW_EMAIL).getHostRequestedAt()).isNull();

        mvc.perform(get("/profile").with(applicant()))
                .andExpect(content().string(containsString("/profile/host-request")));
        mvc.perform(post("/profile/host-request").with(applicant()).with(csrf()))
                .andExpect(redirectedUrl("/profile"));
        assertThat(find(NEW_EMAIL).getHostRequestedAt()).isNotNull();
        mvc.perform(get("/profile").with(applicant()))
                .andExpect(content().string(containsString("đang chờ duyệt")));
        mvc.perform(post("/profile/host-request").with(applicant()).with(csrf()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void demotedHostHomestaysStopTakingBookings() throws Exception {
        Room room = roomRepository.findAll().get(0);
        Long homestayId = room.getHomestay().getId();
        BookingForm form = new BookingForm();
        form.setRoomId(room.getId());
        form.setCheckIn(LocalDate.now().plusDays(5));
        form.setCheckOut(LocalDate.now().plusDays(6));
        Booking waiting = bookingService.createBooking(find("user@staygo.vn"), form);

        User host = find("host@staygo.vn");
        host.setRole(Role.USER);
        userRepository.save(host);

        mvc.perform(get("/")).andExpect(model().attribute("homestays", empty()))
                .andExpect(model().attribute("cities", empty()));
        mvc.perform(get("/homestays").param("guests", "1")).andExpect(model().attribute("homestays", empty()));
        mvc.perform(get("/homestays/" + homestayId)).andExpect(status().isBadRequest());
        assertThat(roomRepository.findCandidates("", 1, new java.math.BigDecimal("999999999"),
                LocalDate.now().plusDays(50), LocalDate.now().plusDays(51), BookingService.ACTIVE_STATUSES))
                .isEmpty();
        form.setCheckIn(LocalDate.now().plusDays(20));
        form.setCheckOut(LocalDate.now().plusDays(21));
        assertThatThrownBy(() -> bookingService.createBooking(find("user@staygo.vn"), form))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> paymentService.createPaymentUrl(find("user@staygo.vn"), waiting.getId(), "1.1.1.1"))
                .isInstanceOf(BusinessException.class);
        mvc.perform(get("/admin/homestays").with(admin()))
                .andExpect(content().string(containsString("Chủ nhà không hoạt động")));
    }

    @Test
    void cityNamesAreNormalized() {
        assertThat(CityNames.normalize("  hà   nội ")).isEqualTo("Hà Nội");
        assertThat(CityNames.normalize("HÀ NỘI")).isEqualTo("Hà Nội");
        assertThat(CityNames.normalize("Đà Lạt")).isEqualTo("Đà Lạt");
        assertThat(CityNames.normalize("TP HCM")).isEqualTo("TP HCM");
        // chữ có dấu gõ dạng tổ hợp
        assertThat(CityNames.normalize("Huế")).isEqualTo("Huế");
    }

    @Test
    void savedAndListedCitiesDoNotDuplicate() throws Exception {
        HomestayForm form = new HomestayForm();
        form.setName("Nhà thử thành phố");
        form.setCity("  đà   LẠT ");
        form.setAddress("1 Đường Thử");
        Homestay saved = homestayService.createHomestay(find("host@staygo.vn"), form);
        homestayService.approve(saved.getId()); // chỉ bài đã duyệt mới hiện ở trang chủ
        Homestay legacy = new Homestay(); // dữ liệu cũ chưa chuẩn hóa
        legacy.setHost(find("host@staygo.vn"));
        legacy.setName("Dữ liệu cũ");
        legacy.setCity("hội an");
        legacy.setAddress("2 Đường Thử");
        legacy = homestayRepository.save(legacy);
        try {
            assertThat(saved.getCity()).isEqualTo("Đà Lạt"); // theo cách viết đã có sẵn
            assertThat(homestayService.findAllCities()).containsOnlyOnce("Đà Lạt", "Hội An")
                    .doesNotContain("hội an");
            @SuppressWarnings("unchecked")
            Map<String, List<Homestay>> destinations = (Map<String, List<Homestay>>) mvc.perform(get("/"))
                    .andReturn().getModelAndView().getModel().get("destinations");
            assertThat(destinations.get("Hội An")).hasSize(2);
            assertThat(destinations.get("Đà Lạt")).hasSize(2);
            assertThat(destinations).hasSize(3);
        } finally {
            homestayRepository.deleteById(saved.getId());
            homestayRepository.deleteById(legacy.getId());
        }
    }
}
