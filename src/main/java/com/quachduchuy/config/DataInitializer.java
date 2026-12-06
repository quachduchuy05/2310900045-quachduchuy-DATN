package com.quachduchuy.config;

import com.quachduchuy.entity.*;
import com.quachduchuy.repository.BookingRepository;
import com.quachduchuy.repository.HomestayRepository;
import com.quachduchuy.repository.ReviewRepository;
import com.quachduchuy.repository.UserRepository;
import com.quachduchuy.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/**
 * Khởi tạo dữ liệu khi chạy.
 * <ul>
 *   <li>app.demo-data=true: tạo tài khoản, homestay, đánh giá mẫu để demo. Chạy lại được nhiều lần:
 *       chỉ bổ sung phần còn thiếu, không xóa hay ghi đè dữ liệu đang có (ngoại trừ đổi link ảnh mẫu
 *       trên mạng sang ảnh trong dự án).</li>
 *   <li>app.demo-data.showcase=false: chỉ tạo bộ gốc (3 homestay, chưa có đánh giá), bỏ homestay thêm và đánh giá minh họa.</li>
 *   <li>Ngược lại: khi bảng users còn trống thì chỉ tạo tài khoản Admin từ app.admin.email và app.admin.password.</li>
 * </ul>
 * Tài khoản mẫu (mật khẩu đều là 123456):
 *   admin@staygo.vn  - ADMIN
 *   host@staygo.vn   - HOST
 *   user@staygo.vn   - USER
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private static final String REMOTE_IMAGE_PREFIX = "https://images.unsplash.com";

    private final UserRepository userRepository;
    private final HomestayRepository homestayRepository;
    private final BookingRepository bookingRepository;
    private final ReviewRepository reviewRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.demo-data:false}")
    private boolean demoData;

    @Value("${app.demo-data.showcase:true}")
    private boolean showcase;

    @Value("${app.admin.email:}")
    private String adminEmail;

    @Value("${app.admin.password:}")
    private String adminPassword;

    @Override
    @Transactional
    public void run(String... args) {
        if (demoData) {
            seedDemo();
            return;
        }
        if (userRepository.count() > 0) {
            return; // đã có dữ liệu thì không tạo lại
        }
        createFirstAdmin();
    }

    private void seedDemo() {
        ensureUser("admin@staygo.vn", "Quản trị viên", Role.ADMIN);
        User host = ensureUser("host@staygo.vn", "Nguyễn Văn Chủ", Role.HOST);
        ensureUser("user@staygo.vn", "Trần Thị Khách", Role.USER);

        int added = 0;
        for (SampleData.Home home : SampleData.BASE) {
            added += ensureHome(host, home) ? 1 : 0;
        }
        if (showcase) {
            for (SampleData.Home home : SampleData.SHOWCASE) {
                added += ensureHome(host, home) ? 1 : 0;
            }
        }
        if (added > 0) {
            log.info("Dữ liệu mẫu: đã thêm {} homestay", added);
        }
    }

    /** Tạo homestay mẫu nếu chưa có (so theo tên trong cùng chủ nhà). Trả về true nếu vừa tạo mới. */
    private boolean ensureHome(User host, SampleData.Home sample) {
        Homestay existing = homestayRepository.findByHostAndName(host, sample.name()).stream().findFirst().orElse(null);
        if (existing != null) {
            useLocalImages(existing, sample);
            if (showcase && existing.getReviews().isEmpty()) {
                addReviews(existing, sample);
            }
            return false;
        }

        Homestay h = new Homestay();
        h.setHost(host);
        h.setName(sample.name());
        h.setCity(sample.city());
        h.setAddress(sample.address());
        h.setDescription(sample.description());
        h.setAmenities(sample.amenities());
        h.setImageUrl(sample.image());
        for (SampleData.Room r : sample.rooms()) {
            Room room = new Room();
            room.setHomestay(h);
            room.setName(r.name());
            room.setPricePerNight(BigDecimal.valueOf(r.price()));
            room.setCapacity(r.capacity());
            room.setImageUrl(r.image());
            room.setDescription(r.description());
            h.getRooms().add(room);
        }
        h = homestayRepository.save(h);
        if (showcase) {
            addReviews(h, sample);
        }
        return true;
    }

    /** Homestay mẫu tạo từ bản cũ dùng link ảnh trên mạng; đổi sang ảnh trong dự án để chạy được khi không có mạng. */
    private void useLocalImages(Homestay h, SampleData.Home sample) {
        if (h.getImageUrl() != null && h.getImageUrl().startsWith(REMOTE_IMAGE_PREFIX)) {
            h.setImageUrl(sample.image());
        }
        for (Room room : h.getRooms()) {
            if (room.getImageUrl() == null || !room.getImageUrl().startsWith(REMOTE_IMAGE_PREFIX)) {
                continue;
            }
            sample.rooms().stream().filter(r -> r.name().equals(room.getName())).findFirst()
                    .ifPresent(r -> room.setImageUrl(r.image()));
        }
    }

    /** Mỗi đánh giá đi kèm một đơn đã hoàn tất trong quá khứ (đánh giá chỉ viết được cho đơn hoàn tất). */
    private void addReviews(Homestay homestay, SampleData.Home sample) {
        if (homestay.getRooms().isEmpty()) {
            return;
        }
        Room[] rooms = homestay.getRooms().toArray(new Room[0]);
        int index = 0;
        for (SampleData.Review r : sample.reviews()) {
            Room room = rooms[index % rooms.length];
            LocalDate checkIn = LocalDate.now().minusDays(20L + 9L * index);
            User reviewer = ensureReviewer(r.reviewer());

            Booking booking = new Booking();
            booking.setUser(reviewer);
            booking.setRoom(room);
            booking.setCheckIn(checkIn);
            booking.setCheckOut(checkIn.plusDays(2));
            booking.setGuests(Math.min(2, room.getCapacity()));
            booking.setTotalPrice(room.getPricePerNight().multiply(BigDecimal.valueOf(2)));
            booking.setStatus(BookingStatus.COMPLETED);
            booking.setCreatedAt(checkIn.minusDays(7).atTime(LocalTime.of(9, 0)));
            booking = bookingRepository.save(booking);

            Review review = new Review();
            review.setBooking(booking);
            review.setUser(reviewer);
            review.setHomestay(homestay);
            review.setRating(r.rating());
            review.setComment(r.comment());
            review.setCreatedAt(checkIn.plusDays(3).atTime(LocalTime.of(10, 30)));
            reviewRepository.save(review);
            index++;
        }
    }

    private void createFirstAdmin() {
        if (adminEmail.isBlank() || adminPassword.length() < 8) {
            log.warn("Chưa có tài khoản nào. Đặt app.admin.email và app.admin.password (từ 8 ký tự) "
                    + "trong secrets.properties, hoặc app.demo-data=true để tạo dữ liệu mẫu.");
            return;
        }
        User admin = new User();
        admin.setEmail(UserService.normalizeEmail(adminEmail));
        admin.setFullName("Quản trị viên");
        admin.setPassword(passwordEncoder.encode(adminPassword));
        admin.setRole(Role.ADMIN);
        userRepository.save(admin);
        log.info("Đã tạo tài khoản Admin đầu tiên");
    }

    private User ensureUser(String email, String name, Role role) {
        return userRepository.findByEmail(email).orElseGet(() -> {
            User u = new User();
            u.setEmail(email);
            u.setFullName(name);
            u.setPassword(passwordEncoder.encode("123456"));
            u.setPhone("0900000000");
            u.setRole(role);
            return userRepository.save(u);
        });
    }

    /** Người đánh giá mẫu: mật khẩu ngẫu nhiên không ai biết nên không đăng nhập được. */
    private User ensureReviewer(int index) {
        String email = "khach.mau" + (index + 1) + "@staygo.vn";
        return userRepository.findByEmail(email).orElseGet(() -> {
            User u = new User();
            u.setEmail(email);
            u.setFullName(SampleData.REVIEWERS.get(index));
            u.setPassword(passwordEncoder.encode(UUID.randomUUID().toString()));
            u.setRole(Role.USER);
            return userRepository.save(u);
        });
    }
}
