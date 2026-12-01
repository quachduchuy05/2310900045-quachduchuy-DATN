package com.quachduchuy;

import com.quachduchuy.dto.BookingForm;
import com.quachduchuy.entity.*;
import com.quachduchuy.exception.BusinessException;
import com.quachduchuy.repository.*;
import com.quachduchuy.service.BookingService;
import com.quachduchuy.service.PaymentService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.empty;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Mỗi test giữ cho một lỗi đã sửa không quay lại. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class BugFixTests {

    @Autowired MockMvc mvc;
    @Autowired BookingService bookingService;
    @Autowired PaymentService paymentService;
    @Autowired com.quachduchuy.repository.RefundRepository refundRepository;
    @Autowired BookingRepository bookingRepository;
    @Autowired PaymentRepository paymentRepository;
    @Autowired ReviewRepository reviewRepository;
    @Autowired UserRepository userRepository;
    @Autowired RoomRepository roomRepository;

    User guest;
    User host;
    User admin;
    List<Room> rooms;

    @BeforeEach
    void setUp() {
        clean();
        guest = userRepository.findByEmail("user@staygo.vn").orElseThrow();
        host = userRepository.findByEmail("host@staygo.vn").orElseThrow();
        admin = userRepository.findByEmail("admin@staygo.vn").orElseThrow();
        rooms = roomRepository.findAll();
    }

    @AfterEach
    void clean() {
        reviewRepository.deleteAll();
        paymentRepository.deleteAll();
        refundRepository.deleteAll();
        bookingRepository.deleteAll();
        userRepository.findByEmail("host@staygo.vn").ifPresent(h -> {
            h.setEnabled(true);
            userRepository.save(h);
        });
    }

    private Booking book(int roomIndex, int fromDay, int toDay) {
        BookingForm f = new BookingForm();
        f.setRoomId(rooms.get(roomIndex).getId());
        f.setCheckIn(LocalDate.now().plusDays(fromDay));
        f.setCheckOut(LocalDate.now().plusDays(toDay));
        return bookingService.createBooking(guest, f);
    }

    private Booking reload(Booking b) {
        return bookingRepository.findById(b.getId()).orElseThrow();
    }

    @Test
    void earlyCompletedBookingStillBlocksItsDates() {
        Booking b = book(0, 0, 3);
        bookingService.updateStatusByManager(admin, b.getId(), BookingStatus.PAID);
        bookingService.updateStatusByManager(host, b.getId(), BookingStatus.COMPLETED);

        assertThatThrownBy(() -> book(0, 1, 2)).isInstanceOf(BusinessException.class);
        assertThat(book(0, 3, 4).getStatus()).isEqualTo(BookingStatus.PENDING); // từ ngày trả phòng thì đặt được
    }

    @Test
    void cancellingPaidBookingFlagsRefund() {
        Booking paid = book(0, 5, 7);
        bookingService.updateStatusByManager(admin, paid.getId(), BookingStatus.PAID);
        Booking unpaid = book(0, 8, 9);

        bookingService.updateStatusByManager(host, paid.getId(), BookingStatus.CANCELLED);
        bookingService.updateStatusByManager(host, unpaid.getId(), BookingStatus.CANCELLED);

        assertThat(reload(paid).getNote()).contains("Chủ nhà", "CẦN HOÀN TIỀN");
        assertThat(reload(unpaid).getNote()).isNull();
    }

    @Test
    void lockedHostHomestaysAreHiddenAndNotBookable() throws Exception {
        Booking waiting = book(0, 5, 7);
        Long homestayId = rooms.get(0).getHomestay().getId();
        host.setEnabled(false);
        userRepository.save(host);

        mvc.perform(get("/")).andExpect(model().attribute("homestays", empty()))
                .andExpect(model().attribute("cities", empty()));
        mvc.perform(get("/homestays").param("guests", "1")).andExpect(model().attribute("homestays", empty()));
        mvc.perform(get("/homestays/" + homestayId)).andExpect(status().isBadRequest());
        assertThat(roomRepository.findCandidates("", 1, new java.math.BigDecimal("999999999"),
                LocalDate.now().plusDays(100), LocalDate.now().plusDays(101), BookingService.ACTIVE_STATUSES)).isEmpty();
        assertThatThrownBy(() -> book(1, 10, 11)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> paymentService.createPaymentUrl(guest, waiting.getId(), "127.0.0.1"))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void guestCannotHoldMoreThanThreeUnpaidBookings() throws Exception {
        // 6 yêu cầu đồng thời cho 6 phòng khác nhau: chỉ 3 được giữ
        ExecutorService pool = Executors.newFixedThreadPool(6);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            int roomIndex = i;
            results.add(pool.submit(() -> {
                start.await();
                try {
                    book(roomIndex, 20, 22);
                    return true;
                } catch (BusinessException e) {
                    return false;
                }
            }));
        }
        start.countDown();
        int succeeded = 0;
        for (Future<Boolean> r : results) {
            if (r.get(30, TimeUnit.SECONDS)) {
                succeeded++;
            }
        }
        pool.shutdown();
        assertThat(succeeded).isEqualTo(3);

        // trả tiền một đơn thì đặt thêm được
        Booking first = bookingRepository.findAll().get(0);
        bookingService.updateStatusByManager(admin, first.getId(), BookingStatus.PAID);
        assertThat(book(0, 40, 41).getStatus()).isEqualTo(BookingStatus.PENDING);
    }

    @Test
    void expiredPageRedirectsInsteadOfMethodNotAllowed() throws Exception {
        mvc.perform(post("/login").with(csrf().useInvalidToken()))
                .andExpect(redirectedUrl("/login?expired"));
        mvc.perform(post("/profile").with(user("user@staygo.vn").roles("USER")).with(csrf().useInvalidToken()))
                .andExpect(redirectedUrl("/error/expired"));
        mvc.perform(post("/host/homestays/new").with(user("host@staygo.vn").roles("HOST")).with(csrf().useInvalidToken())
                        .contentType("multipart/form-data; boundary=x").content(new byte[6 * 1024 * 1024]))
                .andExpect(redirectedUrl("/error/too-large"));
        mvc.perform(get("/error/too-large")).andExpect(status().isOk());
        mvc.perform(get("/login").param("expired", "")).andExpect(status().isOk());
        mvc.perform(get("/error/expired")).andExpect(status().isOk());

        mvc.perform(post("/admin/users/1/toggle").with(user("user@staygo.vn").roles("USER")).with(csrf()))
                .andExpect(status().isForbidden()).andExpect(forwardedUrl("/error/403"));
        mvc.perform(post("/error/403").with(csrf())).andExpect(status().isOk());
    }
}
