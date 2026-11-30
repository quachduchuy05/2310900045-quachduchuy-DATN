package com.quachduchuy.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Bảng homestays: một homestay thuộc về một Host và có nhiều phòng. */
@Entity
@Table(name = "homestays")
@Getter
@Setter
@NoArgsConstructor
public class Homestay {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, length = 100)
    private String city; // dùng để tìm kiếm, ví dụ: "Đà Lạt"

    @Column(nullable = false)
    private String address;

    @Column(columnDefinition = "TEXT")
    private String description;

    private String imageUrl;

    @Column(length = 500)
    private String amenities; // tiện ích, ví dụ: "Wifi, Bể bơi, Bữa sáng"

    private boolean active = true; // Admin có thể ẩn homestay vi phạm

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "host_id", nullable = false)
    private User host;

    @OneToMany(mappedBy = "homestay", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Room> rooms = new ArrayList<>();

    @OneToMany(mappedBy = "homestay", cascade = CascadeType.REMOVE)
    @OrderBy("createdAt DESC")
    private List<Review> reviews = new ArrayList<>();

    @Column(length = 2000)
    private String reviewSummary; // bản tóm tắt đánh giá do AI tạo (JSON)

    @Column(length = 60)
    private String reviewSummaryKey; // nhận diện danh sách đánh giá đã được tóm tắt

    private LocalDateTime createdAt = LocalDateTime.now();

    /** Lúc gửi bài chờ duyệt; khác null nghĩa là đang chờ Admin duyệt. */
    private LocalDateTime approvalRequestedAt;

    @Column(length = 300)
    private String rejectionReason; // khác null: Admin từ chối, chủ nhà sửa rồi gửi lại

    public boolean isPendingApproval() {
        return approvalRequestedAt != null;
    }

    public boolean isRejected() {
        return rejectionReason != null;
    }

    /** Đã được duyệt (homestay tạo trước khi có bước duyệt cũng tính là đã duyệt). */
    public boolean isApproved() {
        return !isPendingApproval() && !isRejected();
    }

    /** Đang nhận khách: đã duyệt, không bị ẩn, chủ nhà không bị khóa và vẫn còn quyền chủ nhà. */
    public boolean isOpen() {
        return isApproved() && active && host.isEnabled() && host.getRole() != Role.USER;
    }

    /** Điểm trung bình (0 nếu chưa có đánh giá). */
    public double getAverageRating() {
        return reviews.stream().mapToInt(Review::getRating).average().orElse(0);
    }

    /** Giá thấp nhất trong các phòng (hiển thị "Từ ...đ / đêm"). Trả về null nếu chưa có phòng. */
    public BigDecimal getMinPrice() {
        return rooms.stream().map(Room::getPricePerNight).min(BigDecimal::compareTo).orElse(null);
    }
}
