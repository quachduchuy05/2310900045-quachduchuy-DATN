package com.quachduchuy.dto;

import com.quachduchuy.entity.Room;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Kết quả AI trả về cho giao diện.
 *
 * @param content            nội dung lịch trình (Markdown đơn giản); thẻ [[room:ID]] chỉ còn lại với phòng có thật
 * @param suggestedRooms     các phòng thật còn trống trong ngày đi, phòng AI chọn xếp trước
 * @param fromAi             true nếu do Gemini tạo; false nếu là lịch trình mẫu khi chưa có API key hoặc AI lỗi
 * @param nights             số đêm, để tính tổng tiền từng phòng
 * @param recommendedRoomIds mã các phòng AI đã chọn trong lịch trình (luôn nằm trong suggestedRooms)
 * @param ratings            điểm đánh giá trung bình của homestay (theo mã homestay), chỉ có khi đã có đánh giá
 */
public record AiSuggestion(String content, List<Room> suggestedRooms, boolean fromAi,
                           LocalDate checkIn, LocalDate checkOut, int guests, int nights,
                           Set<Long> recommendedRoomIds, Map<Long, Rating> ratings) {

    public record Rating(double average, long count) {
    }
}
