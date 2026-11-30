package com.quachduchuy.service;

import java.util.LinkedHashMap;
import java.util.Map;
import com.quachduchuy.dto.SearchForm;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import com.quachduchuy.dto.HomestayForm;
import com.quachduchuy.dto.RoomForm;
import com.quachduchuy.entity.Homestay;
import com.quachduchuy.entity.Role;
import com.quachduchuy.entity.Room;
import com.quachduchuy.entity.User;
import com.quachduchuy.exception.BusinessException;
import com.quachduchuy.repository.HomestayRepository;
import com.quachduchuy.repository.RoomRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Nghiệp vụ quản lý homestay và phòng. */
@Service
@RequiredArgsConstructor
public class HomestayService {

    private static final BigDecimal NO_PRICE_LIMIT = new BigDecimal("999999999999");

    // cùng giới hạn với RoomForm
    private static final BigDecimal MIN_PRICE = new BigDecimal("10000");
    private static final BigDecimal MAX_PRICE = new BigDecimal("999999999");

    private static final int MAX_REASON_LENGTH = 300; // cùng độ dài cột rejection_reason

    private final HomestayRepository homestayRepository;
    private final RoomRepository roomRepository;

    // ===================== DÀNH CHO KHÁCH =====================

    /** Homestay đang hoạt động, mới nhất trước (trang chủ). */
    public List<Homestay> findLatest() {
        return homestayRepository.findOpen();
    }

    /** Tìm kiếm nâng cao: từ khóa, ngày còn trống, số khách, giá tối đa, sắp xếp. */
    public List<Homestay> search(SearchForm form) {
        LocalDate checkIn = form.getCheckIn();
        LocalDate checkOut = form.getCheckOut();
        boolean hasDates = checkIn != null || checkOut != null;
        if (hasDates) {
            if (checkIn == null || checkOut == null) {
                throw new BusinessException("Hãy chọn cả ngày nhận và ngày trả phòng");
            }
            if (checkIn.isBefore(LocalDate.now()) || !checkOut.isAfter(checkIn)) {
                throw new BusinessException("Khoảng ngày không hợp lệ");
            }
        } else {
            // khoảng rỗng trong quá khứ: không đơn nào giao nhau
            checkIn = checkOut = LocalDate.of(1900, 1, 1);
        }
        boolean filterRooms = hasDates || form.getGuests() != null || form.getMaxPrice() != null;
        List<Homestay> found = new ArrayList<>(homestayRepository.filter(
                form.getKeyword() == null ? "" : form.getKeyword().trim(),
                filterRooms,
                form.getGuests() == null ? 1 : form.getGuests(),
                form.getMaxPrice() == null ? NO_PRICE_LIMIT : form.getMaxPrice().min(NO_PRICE_LIMIT),
                checkIn, checkOut, BookingService.ACTIVE_STATUSES));

        Comparator<Homestay> byPrice = Comparator.comparing(Homestay::getMinPrice,
                Comparator.nullsLast(Comparator.naturalOrder()));
        switch (form.getSort() == null ? "" : form.getSort()) {
            case "priceAsc" -> found.sort(byPrice);
            case "priceDesc" -> found.sort(Comparator.comparing(Homestay::getMinPrice,
                    Comparator.nullsLast(Comparator.reverseOrder())));
            case "rating" -> found.sort(Comparator.comparingDouble(Homestay::getAverageRating).reversed());
            default -> { /* giữ thứ tự mới nhất */ }
        }
        return found;
    }

    /** Danh sách thành phố đã chuẩn hóa, không trùng nhau dù dữ liệu cũ viết khác kiểu chữ. */
    public List<String> findAllCities() {
        Map<String, String> unique = new LinkedHashMap<>();
        for (String city : homestayRepository.findAllCities()) {
            String name = CityNames.normalize(city);
            unique.putIfAbsent(name.toLowerCase(), name);
        }
        return List.copyOf(unique.values());
    }

    /** Chuẩn hóa tên và dùng lại cách viết đã có trên website nếu chỉ khác chữ hoa, thường. */
    private String canonicalCity(String input) {
        String name = CityNames.normalize(input);
        return findAllCities().stream().filter(name::equalsIgnoreCase).findFirst().orElse(name);
    }

    /**
     * Homestay để xem trang chi tiết. Bài chưa được duyệt chỉ chủ bài và Admin xem trước được.
     *
     * @param viewer người đang xem, null nếu chưa đăng nhập
     */
    public Homestay getViewableHomestay(Long id, User viewer) {
        Homestay h = getHomestay(id);
        boolean preview = !h.isApproved() && viewer != null
                && (viewer.getRole() == Role.ADMIN || h.getHost().getId().equals(viewer.getId()));
        if (!h.isOpen() && !preview) {
            throw new BusinessException("Homestay này tạm thời không hoạt động");
        }
        return h;
    }

    public Homestay getHomestay(Long id) {
        return homestayRepository.findById(id)
                .orElseThrow(() -> new BusinessException("Không tìm thấy homestay"));
    }

    public Room getRoom(Long id) {
        return roomRepository.findById(id)
                .orElseThrow(() -> new BusinessException("Không tìm thấy phòng"));
    }

    public List<Room> getRooms(Homestay homestay) {
        return roomRepository.findByHomestay(homestay);
    }

    // ===================== DÀNH CHO HOST =====================

    public List<Homestay> findByHost(User host) {
        return homestayRepository.findByHost(host);
    }

    @Transactional
    public Homestay createHomestay(User host, HomestayForm form) {
        Homestay h = new Homestay();
        h.setHost(host);
        copyForm(form, h);
        if (host.getRole() != Role.ADMIN) {
            h.setApprovalRequestedAt(LocalDateTime.now());
        }
        return homestayRepository.save(h);
    }

    /** @return true nếu bài từng bị từ chối và lần sửa này gửi nó đi duyệt lại */
    @Transactional
    public boolean updateHomestay(User currentUser, Long id, HomestayForm form) {
        Homestay h = getOwnedHomestay(currentUser, id);
        copyForm(form, h);
        // chỉ chủ bài sửa mới tính là gửi lại
        boolean resubmitted = h.isRejected() && h.getHost().getId().equals(currentUser.getId());
        if (resubmitted) {
            h.setRejectionReason(null);
            h.setApprovalRequestedAt(LocalDateTime.now());
        }
        return resubmitted;
    }

    @Transactional
    public void deleteHomestay(User currentUser, Long id) {
        Homestay h = getOwnedHomestay(currentUser, id);
        homestayRepository.delete(h);
    }

    @Transactional
    public Room addRoom(User currentUser, Long homestayId, RoomForm form) {
        Homestay h = getOwnedHomestay(currentUser, homestayId);
        Room r = new Room();
        r.setHomestay(h);
        copyForm(form, r);
        return roomRepository.save(r);
    }

    @Transactional
    public void updateRoom(User currentUser, Long roomId, RoomForm form) {
        Room r = getOwnedRoom(currentUser, roomId);
        copyForm(form, r);
    }

    @Transactional
    public void updateRoomPrice(User currentUser, Long roomId, BigDecimal price) {
        Room room = getOwnedRoom(currentUser, roomId);
        if (price == null || price.compareTo(MIN_PRICE) < 0 || price.compareTo(MAX_PRICE) > 0
                || price.stripTrailingZeros().scale() > 0) {
            throw new BusinessException("Giá phải là số nguyên từ 10.000đ đến 999.999.999đ");
        }
        room.setPricePerNight(price);
    }

    @Transactional
    public void deleteRoom(User currentUser, Long roomId) {
        Room r = getOwnedRoom(currentUser, roomId);
        roomRepository.delete(r);
    }

    /** Lấy homestay và kiểm tra người đang thao tác có phải chủ nhà (hoặc Admin) không. */
    public Homestay getOwnedHomestay(User currentUser, Long id) {
        Homestay h = getHomestay(id);
        boolean isOwner = h.getHost().getId().equals(currentUser.getId());
        if (!isOwner && currentUser.getRole() != Role.ADMIN) {
            throw new BusinessException("Bạn không có quyền sửa homestay này");
        }
        return h;
    }

    public Room getOwnedRoom(User currentUser, Long roomId) {
        Room r = getRoom(roomId);
        getOwnedHomestay(currentUser, r.getHomestay().getId()); // kiểm tra quyền
        return r;
    }

    // ===================== DÀNH CHO ADMIN =====================

    public List<Homestay> findAll() {
        return homestayRepository.findAll();
    }

    @Transactional
    public void toggleActive(Long id) {
        Homestay h = getHomestay(id);
        h.setActive(!h.isActive());
    }

    // ---------------- Duyệt bài đăng ----------------

    public List<Homestay> findPendingApproval() {
        return homestayRepository.findByApprovalRequestedAtIsNotNullOrderByApprovalRequestedAt();
    }

    @Transactional
    public void approve(Long id) {
        getPendingHomestay(id).setApprovalRequestedAt(null);
    }

    @Transactional
    public void reject(Long id, String reason) {
        String text = reason == null ? "" : reason.strip();
        if (text.isEmpty() || text.length() > MAX_REASON_LENGTH) {
            throw new BusinessException("Hãy nhập lý do từ chối, tối đa " + MAX_REASON_LENGTH + " ký tự");
        }
        Homestay h = getPendingHomestay(id);
        h.setApprovalRequestedAt(null);
        h.setRejectionReason(text);
    }

    private Homestay getPendingHomestay(Long id) {
        Homestay h = getHomestay(id);
        if (!h.isPendingApproval()) {
            throw new BusinessException("Bài đăng này không còn chờ duyệt");
        }
        return h;
    }

    // ===================== CHUYỂN DỮ LIỆU FORM ↔ ENTITY =====================

    public HomestayForm toForm(Homestay h) {
        HomestayForm f = new HomestayForm();
        f.setName(h.getName());
        f.setCity(h.getCity());
        f.setAddress(h.getAddress());
        f.setDescription(h.getDescription());
        f.setImageUrl(h.getImageUrl());
        f.setAmenities(h.getAmenities());
        return f;
    }

    public RoomForm toForm(Room r) {
        RoomForm f = new RoomForm();
        f.setName(r.getName());
        f.setPricePerNight(r.getPricePerNight());
        f.setCapacity(r.getCapacity());
        f.setDescription(r.getDescription());
        f.setImageUrl(r.getImageUrl());
        f.setAvailable(r.isAvailable());
        return f;
    }

    private void copyForm(HomestayForm f, Homestay h) {
        h.setName(f.getName());
        h.setCity(canonicalCity(f.getCity()));
        h.setAddress(f.getAddress());
        h.setDescription(f.getDescription());
        h.setImageUrl(f.getImageUrl());
        h.setAmenities(f.getAmenities());
    }

    private void copyForm(RoomForm f, Room r) {
        r.setName(f.getName());
        r.setPricePerNight(f.getPricePerNight());
        r.setCapacity(f.getCapacity());
        r.setDescription(f.getDescription());
        r.setImageUrl(f.getImageUrl());
        r.setAvailable(f.isAvailable());
    }
}
