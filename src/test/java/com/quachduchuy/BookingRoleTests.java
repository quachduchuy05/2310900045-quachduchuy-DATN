package com.quachduchuy;

import com.quachduchuy.dto.BookingForm;
import com.quachduchuy.entity.*;
import com.quachduchuy.exception.BusinessException;
import com.quachduchuy.repository.*;
import com.quachduchuy.service.BookingService;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Chỉ khách (USER) được đặt phòng; quản trị viên và chủ nhà thì không. */
@SpringBootTest(properties = "app.upload-dir=target/test-uploads")
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class BookingRoleTests {

    @Autowired MockMvc mvc;
    @Autowired BookingService bookingService;
    @Autowired BookingRepository bookingRepository;
    @Autowired PaymentRepository paymentRepository;
    @Autowired ReviewRepository reviewRepository;
    @Autowired RefundRepository refundRepository;
    @Autowired UserRepository userRepository;
    @Autowired RoomRepository roomRepository;

    Room room;

    @BeforeEach
    @AfterEach
    void reset() {
        reviewRepository.deleteAll();
        paymentRepository.deleteAll();
        refundRepository.deleteAll();
        bookingRepository.deleteAll();
        room = roomRepository.findAll().get(0);
    }

    private static RequestPostProcessor guest() {
        return user("user@staygo.vn").roles("USER");
    }

    private static RequestPostProcessor host() {
        return user("host@staygo.vn").roles("HOST");
    }

    private static RequestPostProcessor admin() {
        return user("admin@staygo.vn").roles("ADMIN");
    }

    private BookingForm form() {
        BookingForm f = new BookingForm();
        f.setRoomId(room.getId());
        f.setCheckIn(LocalDate.now().plusDays(20));
        f.setCheckOut(LocalDate.now().plusDays(22));
        f.setGuests(1);
        return f;
    }

    private User find(String email) {
        return userRepository.findByEmail(email).orElseThrow();
    }

    @Test
    void adminAndHostCannotOpenConfirmPageOrPost() throws Exception {
        for (RequestPostProcessor who : new RequestPostProcessor[]{admin(), host()}) {
            mvc.perform(get("/bookings/confirm").with(who)
                            .param("roomId", room.getId().toString())
                            .param("checkIn", LocalDate.now().plusDays(20).toString())
                            .param("checkOut", LocalDate.now().plusDays(22).toString()))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/bookings").with(who).with(csrf())
                            .param("roomId", room.getId().toString())
                            .param("checkIn", LocalDate.now().plusDays(20).toString())
                            .param("checkOut", LocalDate.now().plusDays(22).toString())
                            .param("guests", "1"))
                    .andExpect(status().isForbidden());
        }
        assertThat(bookingRepository.count()).isZero();
    }

    @Test
    void guestCanStillBook() throws Exception {
        mvc.perform(get("/bookings/confirm").with(guest())
                        .param("roomId", room.getId().toString())
                        .param("checkIn", LocalDate.now().plusDays(20).toString())
                        .param("checkOut", LocalDate.now().plusDays(22).toString())
                        .param("guests", "1"))
                .andExpect(status().isOk());
        assertThat(bookingService.createBooking(find("user@staygo.vn"), form()).getId()).isNotNull();
    }

    @Test
    void serviceRefusesNonGuestEvenIfCalledDirectly() {
        // Chủ nhà/admin dù có gọi thẳng service (bỏ qua web) cũng không đặt được
        assertThatThrownBy(() -> bookingService.createBooking(find("admin@staygo.vn"), form()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("không thể đặt phòng");
        User host = find("host@staygo.vn");
        Role old = host.getRole();
        try {
            host.setRole(Role.HOST);
            userRepository.save(host);
            assertThatThrownBy(() -> bookingService.createBooking(find("host@staygo.vn"), form()))
                    .isInstanceOf(BusinessException.class);
        } finally {
            host.setRole(old);
            userRepository.save(host);
        }
        assertThat(bookingRepository.count()).isZero();
    }

    @Test
    void adminAndHostAreSentAwayFromHomePage() throws Exception {
        mvc.perform(get("/").with(admin())).andExpect(redirectedUrl("/admin"));
        mvc.perform(get("/").with(host())).andExpect(redirectedUrl("/host"));
        // khách và người chưa đăng nhập vẫn vào trang chủ bình thường
        mvc.perform(get("/").with(guest())).andExpect(status().isOk());
        mvc.perform(get("/")).andExpect(status().isOk());
    }

    @Test
    void customerAreaIsClosedToAdminAndHost() throws Exception {
        for (RequestPostProcessor who : new RequestPostProcessor[]{admin(), host()}) {
            for (String page : new String[]{"/bookings", "/bookings/1", "/payments", "/ai", "/payment/qr/1"}) {
                mvc.perform(get(page).with(who)).andExpect(status().isForbidden());
            }
        }
        for (String page : new String[]{"/bookings", "/payments", "/ai"}) {
            mvc.perform(get(page).with(guest())).andExpect(status().isOk());
        }
        // VNPay gọi về vẫn không cần đăng nhập
        mvc.perform(get("/payment/vnpay-return")).andExpect(status().is(org.hamcrest.Matchers.not(403)));
    }

    @Test
    void adminPagesShareConsoleLayoutAndFiltersWork() throws Exception {
        for (String page : new String[]{"/admin", "/admin/users", "/admin/homestays", "/admin/bookings", "/admin/payments"}) {
            mvc.perform(get(page).with(admin()))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("adm-side")))
                    .andExpect(content().string(containsString("/admin/users")))
                    // khung quản trị không dùng thanh điều hướng của khách
                    .andExpect(content().string(not(containsString("Đơn của tôi"))))
                    .andExpect(content().string(not(containsString("class=\"topbar\""))));
            mvc.perform(get(page).with(guest())).andExpect(status().isForbidden());
            mvc.perform(get(page).with(host())).andExpect(status().isForbidden());
        }
        // lọc người dùng theo từ khóa và vai trò
        mvc.perform(get("/admin/users").with(admin()).param("q", "admin@staygo"))
                .andExpect(content().string(containsString("admin@staygo.vn")))
                .andExpect(content().string(not(containsString("user@staygo.vn"))));
        mvc.perform(get("/admin/users").with(admin()).param("role", "HOST"))
                .andExpect(content().string(containsString("host@staygo.vn")))
                .andExpect(content().string(not(containsString("user@staygo.vn"))));
        mvc.perform(get("/admin/users").with(admin()).param("q", "khong-ton-tai-xyz"))
                .andExpect(content().string(containsString("Không có tài khoản nào khớp")));
        // lọc homestay và đơn
        mvc.perform(get("/admin/homestays").with(admin()).param("state", "pending"))
                .andExpect(status().isOk());
        mvc.perform(get("/admin/bookings").with(admin()).param("status", "PAID").param("q", "#999999"))
                .andExpect(content().string(containsString("Không có đơn nào khớp")));
    }

    @Test
    void adminHasNoHostArea() throws Exception {
        for (String page : new String[]{"/host", "/host/payments", "/host/homestays/new"}) {
            mvc.perform(get(page).with(admin())).andExpect(status().isForbidden());
        }
        mvc.perform(get("/admin").with(admin()))
                .andExpect(content().string(not(containsString("Quản lý nhà"))))
                .andExpect(content().string(containsString("Quản trị")));
        mvc.perform(get("/host").with(host()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Quản lý nhà")));
    }

    @Test
    void managementPagesStillWorkAndHideCustomerMenu() throws Exception {
        mvc.perform(get("/admin").with(admin()))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Đơn của tôi"))))
                .andExpect(content().string(not(containsString("Trợ lý AI"))));
        mvc.perform(get("/host").with(host()))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Đơn của tôi"))));
        mvc.perform(get("/bookings").with(guest()))
                .andExpect(content().string(containsString("Đơn của tôi")));
    }

    @Test
    void homestayPageHidesBookingFormForAdminAndHost() throws Exception {
        String url = "/homestays/" + room.getHomestay().getId();
        mvc.perform(get(url).with(guest()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Đặt ngay")));
        for (RequestPostProcessor who : new RequestPostProcessor[]{admin(), host()}) {
            mvc.perform(get(url).with(who))
                    .andExpect(status().isOk())
                    .andExpect(content().string(not(containsString("Đặt ngay"))))
                    .andExpect(content().string(containsString("không đặt phòng được")));
        }
    }
}
