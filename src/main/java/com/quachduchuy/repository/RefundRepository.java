package com.quachduchuy.repository;

import com.quachduchuy.entity.Booking;
import com.quachduchuy.entity.Refund;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface RefundRepository extends JpaRepository<Refund, Long> {

    List<Refund> findByBookingOrderByCreatedAtDesc(Booking booking);

    boolean existsByBooking(Booking booking);

    boolean existsByBookingAndCompletedAtIsNull(Booking booking);

    /** Khoản chờ hoàn, tạo trước xếp trước. */
    @Query("""
            SELECT f FROM Refund f
            JOIN FETCH f.booking b JOIN FETCH b.user JOIN FETCH b.room r JOIN FETCH r.homestay
            WHERE f.completedAt IS NULL ORDER BY f.createdAt
            """)
    List<Refund> findPending();

    /** Khóa khoản hoàn để không bị xác nhận hai lần, hoặc đổi tài khoản nhận đúng lúc đang xác nhận. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT f FROM Refund f WHERE f.id = :id")
    Optional<Refund> findByIdForUpdate(@Param("id") Long id);
}
