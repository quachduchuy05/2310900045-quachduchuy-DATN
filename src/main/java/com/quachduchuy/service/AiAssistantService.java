package com.quachduchuy.service;

import com.quachduchuy.dto.AiSuggestion;
import com.quachduchuy.dto.TripPlanRequest;
import com.quachduchuy.entity.Room;
import com.quachduchuy.entity.TripPlan;
import com.quachduchuy.entity.User;
import com.quachduchuy.repository.ReviewRepository;
import com.quachduchuy.repository.RoomRepository;
import com.quachduchuy.repository.TripPlanRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * TRỢ LÝ AI: gợi ý phòng + lập lịch trình du lịch cá nhân hóa.
 *
 * Hai nguyên tắc:
 *  1. GẮN DỮ LIỆU THẬT: lọc trước trong CSDL những phòng THẬT còn trống đúng ngày đi, đủ chỗ, hợp ngân sách,
 *     kèm giá, tiện ích, điểm đánh giá, rồi đưa vào prompt. AI chỉ được chọn trong danh sách đó.
 *  2. HÀNH ĐỘNG ĐƯỢC NGAY: AI gắn thẻ [[room:ID]] sau phòng nó chọn. Hệ thống kiểm tra từng ID với danh sách
 *     phòng thật (ID lạ bị xóa), rồi giao diện biến thẻ thành nút "Đặt phòng này" đã điền sẵn ngày và số khách.
 */
@Service
@RequiredArgsConstructor
public class AiAssistantService {

    /** Tỉ lệ ngân sách dành cho chỗ ở (phần còn lại cho ăn uống, đi lại, vé tham quan). */
    private static final BigDecimal ACCOMMODATION_RATIO = new BigDecimal("0.5");
    private static final int MAX_ROOMS_IN_PROMPT = 6;
    /** Để danh sách đa dạng, một homestay không chiếm hết chỗ. */
    private static final int MAX_ROOMS_PER_HOMESTAY = 2;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Pattern ROOM_MARKER = Pattern.compile("\\[\\[\\s*room\\s*:\\s*(\\d+)\\s*]]", Pattern.CASE_INSENSITIVE);

    private final RoomRepository roomRepository;
    private final TripPlanRepository tripPlanRepository;
    private final ReviewRepository reviewRepository;
    private final GeminiService geminiService;
    private final AiRateLimiter rateLimiter;

    // Không đặt @Transactional: tránh giữ kết nối DB trong lúc chờ Gemini trả lời
    public AiSuggestion planTrip(User user, TripPlanRequest req) {
        int nights = Math.max(1, req.getDays() - 1);

        // Giá tối đa / đêm = (ngân sách × 50%) / số đêm
        BigDecimal maxPricePerNight = req.getBudget()
                .multiply(ACCOMMODATION_RATIO)
                .divide(BigDecimal.valueOf(nights), 0, RoundingMode.DOWN);

        LocalDate checkIn = req.getStartDate();
        LocalDate checkOut = checkIn.plusDays(nights);
        List<Room> rooms = diversify(roomRepository.findCandidates(req.getDestination().trim(), req.getGuests(),
                maxPricePerNight, checkIn, checkOut, BookingService.ACTIVE_STATUSES));
        Map<Long, AiSuggestion.Rating> ratings = ratingsOf(rooms);

        String aiText = null;
        if (geminiService.isConfigured() && rateLimiter.tryAcquire(user.getEmail())) {
            aiText = geminiService.generate(buildPrompt(req, nights, maxPricePerNight, rooms, ratings)).orElse(null);
        }
        boolean fromAi = aiText != null;
        String content = fromAi ? aiText : buildFallbackPlan(req, nights, rooms);

        Set<Long> allowed = new HashSet<>();
        rooms.forEach(r -> allowed.add(r.getId()));
        Set<Long> picked = new LinkedHashSet<>();
        content = checkMarkers(content, allowed, picked);

        saveHistory(user, req, content);
        return new AiSuggestion(content, pickedFirst(rooms, picked), fromAi, checkIn, checkOut,
                req.getGuests(), nights, picked, ratings);
    }

    public List<TripPlan> history(User user) {
        return tripPlanRepository.findTop10ByUserOrderByCreatedAtDesc(user);
    }

    /** Giữ thứ tự giá tăng dần nhưng mỗi homestay tối đa vài phòng. */
    private List<Room> diversify(List<Room> candidates) {
        Map<Long, Integer> perHomestay = new HashMap<>();
        List<Room> result = new ArrayList<>();
        for (Room room : candidates) {
            if (perHomestay.merge(room.getHomestay().getId(), 1, Integer::sum) <= MAX_ROOMS_PER_HOMESTAY) {
                result.add(room);
            }
            if (result.size() == MAX_ROOMS_IN_PROMPT) {
                break;
            }
        }
        return result;
    }

    /** Điểm đánh giá thật của các homestay có trong danh sách. */
    private Map<Long, AiSuggestion.Rating> ratingsOf(List<Room> rooms) {
        Set<Long> ids = new HashSet<>();
        rooms.forEach(r -> ids.add(r.getHomestay().getId()));
        Map<Long, AiSuggestion.Rating> result = new HashMap<>();
        if (ids.isEmpty()) {
            return result;
        }
        for (Object[] row : reviewRepository.averageRatings(ids)) {
            result.put((Long) row[0], new AiSuggestion.Rating(((Number) row[1]).doubleValue(), ((Number) row[2]).longValue()));
        }
        return result;
    }

    /**
     * Chỉ giữ thẻ [[room:ID]] của phòng có trong danh sách thật, chuẩn hóa cách viết và ghi lại các ID đã chọn.
     * Thẻ với ID lạ (AI tự nghĩ ra) và thẻ lặp lại của cùng một phòng bị xóa.
     */
    static String checkMarkers(String text, Set<Long> allowed, Set<Long> picked) {
        Matcher m = ROOM_MARKER.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            Long id = parseId(m.group(1));
            // mỗi phòng chỉ giữ thẻ đầu tiên để bài không có hàng loạt nút giống nhau
            if (id != null && allowed.contains(id) && picked.add(id)) {
                m.appendReplacement(out, Matcher.quoteReplacement("[[room:" + id + "]]"));
            } else {
                m.appendReplacement(out, "");
            }
        }
        m.appendTail(out);
        return out.toString();
    }

    private static Long parseId(String digits) {
        try {
            return Long.valueOf(digits);
        } catch (NumberFormatException e) {
            return null; // dãy số quá dài
        }
    }

    /** Phòng AI chọn xếp trước, còn lại giữ thứ tự cũ. */
    private List<Room> pickedFirst(List<Room> rooms, Set<Long> picked) {
        List<Room> sorted = new ArrayList<>(rooms);
        sorted.sort(Comparator.comparing((Room r) -> !picked.contains(r.getId())));
        return sorted;
    }

    /** Soạn câu lệnh gửi cho Gemini. Prompt càng rõ ràng thì câu trả lời càng tốt. */
    private String buildPrompt(TripPlanRequest req, int nights, BigDecimal maxPrice, List<Room> rooms,
                               Map<Long, AiSuggestion.Rating> ratings) {
        StringBuilder sb = new StringBuilder();
        sb.append("Bạn là trợ lý du lịch của website đặt phòng Staygo tại Việt Nam.\n");
        sb.append("Hãy lập lịch trình du lịch chi tiết bằng tiếng Việt, định dạng Markdown, gắn với phòng THẬT còn trống trên Staygo.\n\n");
        sb.append("THÔNG TIN KHÁCH:\n");
        sb.append("- Điểm đến: ").append(req.getDestination()).append("\n");
        sb.append("- Số ngày: ").append(req.getDays()).append(" ngày ").append(nights).append(" đêm\n");
        sb.append("- Ngày đi: ").append(DATE.format(req.getStartDate())).append("\n");
        sb.append("- Số người: ").append(req.getGuests()).append("\n");
        sb.append("- Tổng ngân sách: ").append(money(req.getBudget())).append("\n");
        sb.append("- Sở thích: ").append(blankToDefault(PersonalDataMasker.mask(req.getInterests()), "không nêu cụ thể")).append("\n\n");

        sb.append("DANH SÁCH PHÒNG CÒN TRỐNG TRÊN STAYGO (đọc từ cơ sở dữ liệu, trống trong ngày đi, giá ≤ ")
          .append(money(maxPrice)).append("/đêm):\n");
        if (rooms.isEmpty()) {
            sb.append("(Không có phòng phù hợp. Hãy gợi ý khách tăng ngân sách hoặc chọn điểm đến khác, và không dùng thẻ [[room:...]].)\n");
        } else {
            for (Room r : rooms) {
                sb.append("- [ID ").append(r.getId()).append("] ").append(r.getName()).append(" tại ").append(r.getHomestay().getName())
                  .append(" (").append(r.getHomestay().getAddress()).append("), ")
                  .append(money(r.getPricePerNight())).append("/đêm, tổng ").append(nights).append(" đêm ")
                  .append(money(r.getPricePerNight().multiply(BigDecimal.valueOf(nights)))).append(", tối đa ")
                  .append(r.getCapacity()).append(" khách, tiện ích: ")
                  .append(blankToDefault(r.getHomestay().getAmenities(), "cơ bản"));
                AiSuggestion.Rating rating = ratings.get(r.getHomestay().getId());
                if (rating != null) {
                    sb.append(", khách đánh giá ").append(String.format(Locale.of("vi", "VN"), "%.1f", rating.average()))
                      .append("/5 từ ").append(rating.count()).append(" lượt");
                }
                sb.append("\n");
            }
        }

        sb.append("\nYÊU CẦU:\n");
        sb.append("1. Mục \"## Gợi ý chỗ ở\": chọn 1-2 phòng TRONG DANH SÁCH TRÊN phù hợp nhất và giải thích ngắn (giá, tiện ích, đánh giá). ");
        sb.append("Ngay sau tên mỗi phòng được chọn, viết đúng thẻ [[room:ID]] với ID lấy từ danh sách, ví dụ [[room:12]], và chỉ viết thẻ một lần cho mỗi phòng. ");
        sb.append("Tuyệt đối không gợi ý khách sạn ngoài danh sách và không tự nghĩ ra ID.\n");
        sb.append("2. Mục \"## Trải nghiệm nên thử\": 3-4 trải nghiệm hợp sở thích tại điểm đến (hoạt động, món ăn, địa điểm), ");
        sb.append("mỗi ý một câu nói rõ vì sao hợp với khách.\n");
        sb.append("3. Mục \"## Lịch trình\": chia theo từng ngày (### Ngày 1, ### Ngày 2...), mỗi ngày có sáng/chiều/tối, ");
        sb.append("địa điểm cụ thể, món ăn nên thử. Ngày đầu nhắc nhận phòng, ngày cuối nhắc trả phòng tại phòng đã chọn, ");
        sb.append("và ưu tiên địa điểm gần địa chỉ phòng đã chọn.\n");
        sb.append("4. Mục \"## Dự trù chi phí\": bảng Markdown gồm chỗ ở (dùng đúng giá phòng đã chọn), ăn uống, di chuyển, vé tham quan, tổng; ");
        sb.append("tổng không vượt ngân sách.\n");
        sb.append("5. Mục \"## Lưu ý\": 3-5 mẹo ngắn (thời tiết, trang phục, đặt phòng sớm...).\n");
        sb.append("Viết ngắn gọn, thân thiện.");
        return sb.toString();
    }

    /** Lịch trình dự phòng khi chưa cấu hình Gemini hoặc gọi lỗi, để website vẫn hoạt động. */
    private String buildFallbackPlan(TripPlanRequest req, int nights, List<Room> rooms) {
        StringBuilder sb = new StringBuilder();
        sb.append("> ⚠️ Chưa dùng được Gemini AI (chưa cấu hình, lỗi kết nối hoặc hết lượt), ")
          .append("đây là lịch trình mẫu.\n\n");

        sb.append("## Gợi ý chỗ ở\n");
        if (rooms.isEmpty()) {
            sb.append("Không còn phòng trống phù hợp tại ").append(req.getDestination())
              .append(" trong ngày đã chọn. Bạn thử đổi ngày, tăng ngân sách hoặc chọn điểm đến khác nhé.\n\n");
        } else {
            Room best = rooms.get(0);
            sb.append("- **").append(best.getName()).append("** tại ").append(best.getHomestay().getName())
              .append(": ").append(money(best.getPricePerNight())).append("/đêm, rẻ nhất trong các phòng phù hợp. ")
              .append("[[room:").append(best.getId()).append("]]\n\n");
        }

        sb.append("## Lịch trình\n");
        for (int day = 1; day <= req.getDays(); day++) {
            sb.append("### Ngày ").append(day).append("\n");
            if (day == 1) {
                sb.append("- **Sáng:** Di chuyển tới ").append(req.getDestination()).append(", nhận phòng.\n");
            } else {
                sb.append("- **Sáng:** Tham quan điểm nổi tiếng của ").append(req.getDestination()).append(".\n");
            }
            sb.append("- **Chiều:** Khám phá theo sở thích: ")
              .append(blankToDefault(req.getInterests(), "dạo phố, chụp ảnh")).append(".\n");
            sb.append(day == req.getDays()
                    ? "- **Tối:** Mua quà, trả phòng và về.\n\n"
                    : "- **Tối:** Thưởng thức ẩm thực địa phương ở chợ đêm.\n\n");
        }

        BigDecimal stay = rooms.isEmpty() ? BigDecimal.ZERO
                : rooms.get(0).getPricePerNight().multiply(BigDecimal.valueOf(nights));
        sb.append("## Dự trù chi phí\n");
        sb.append("| Khoản | Chi phí |\n|---|---|\n");
        sb.append("| Chỗ ở (").append(nights).append(" đêm) | ").append(money(stay)).append(" |\n");
        sb.append("| Ăn uống, đi lại, vé tham quan | ").append(money(req.getBudget().subtract(stay))).append(" |\n");
        sb.append("| **Tổng ngân sách** | **").append(money(req.getBudget())).append("** |\n");
        return sb.toString();
    }

    private void saveHistory(User user, TripPlanRequest req, String content) {
        TripPlan plan = new TripPlan();
        plan.setUser(user);
        plan.setDestination(req.getDestination());
        plan.setDays(req.getDays());
        plan.setBudget(req.getBudget());
        plan.setInterests(req.getInterests());
        plan.setContent(content);
        tripPlanRepository.save(plan);
    }

    private String money(BigDecimal amount) {
        return NumberFormat.getInstance(Locale.of("vi", "VN")).format(amount) + "đ";
    }

    private String blankToDefault(String s, String def) {
        return (s == null || s.isBlank()) ? def : s;
    }
}
