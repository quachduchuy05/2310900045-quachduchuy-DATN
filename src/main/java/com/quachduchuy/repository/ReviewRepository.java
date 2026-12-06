package com.quachduchuy.repository;

import com.quachduchuy.entity.Booking;
import com.quachduchuy.entity.Review;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ReviewRepository extends JpaRepository<Review, Long> {

    Optional<Review> findByBooking(Booking booking);

    boolean existsByBooking(Booking booking);

    /** Điểm trung bình và số đánh giá của từng homestay: mỗi dòng là [mã homestay, điểm, số lượt]. */
    @Query("SELECT r.homestay.id, AVG(r.rating), COUNT(r) FROM Review r WHERE r.homestay.id IN :ids GROUP BY r.homestay.id")
    List<Object[]> averageRatings(@Param("ids") Collection<Long> ids);
}
