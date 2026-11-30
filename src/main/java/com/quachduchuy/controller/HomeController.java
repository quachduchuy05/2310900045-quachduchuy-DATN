package com.quachduchuy.controller;

import com.quachduchuy.service.CityNames;
import java.util.ArrayList;
import com.quachduchuy.service.ReviewSummaryService;
import org.springframework.web.bind.annotation.RequestMapping;
import com.quachduchuy.dto.SearchForm;
import com.quachduchuy.exception.BusinessException;
import jakarta.validation.Valid;
import com.quachduchuy.entity.Booking;
import com.quachduchuy.entity.Homestay;
import com.quachduchuy.entity.Room;
import com.quachduchuy.entity.User;
import com.quachduchuy.service.UserService;
import java.security.Principal;
import com.quachduchuy.service.BookingService;
import com.quachduchuy.service.HomestayService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.validation.BindingResult;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Các trang công khai: trang chủ, tìm kiếm, chi tiết homestay. */
@Controller
@RequiredArgsConstructor
public class HomeController {

    private final HomestayService homestayService;
    private final BookingService bookingService;
    private final ReviewSummaryService reviewSummaryService;
    private final UserService userService;

    @GetMapping("/")
    public String home(Model model) {
        List<Homestay> homestays = homestayService.findLatest();
        model.addAttribute("homestays", homestays);
        // Trình chiếu đầu trang: chỉ những homestay đã có phòng để đặt
        model.addAttribute("slides", homestays.stream().filter(h -> h.getMinPrice() != null).limit(5).toList());
        // Mỗi điểm đến lấy các homestay của thành phố đó (ảnh đại diện + số lượng)
        model.addAttribute("destinations", groupByCity(homestays));
        model.addAttribute("cities", homestayService.findAllCities());
        return "index";
    }

    /** Gộp homestay theo thành phố, bỏ qua khác biệt chữ hoa, thường và khoảng trắng. */
    private Map<String, List<Homestay>> groupByCity(List<Homestay> homestays) {
        Map<String, String> names = new HashMap<>();
        Map<String, List<Homestay>> groups = new LinkedHashMap<>();
        for (Homestay h : homestays) {
            String name = CityNames.normalize(h.getCity());
            String key = names.computeIfAbsent(name.toLowerCase(), k -> name);
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(h);
        }
        return groups;
    }

    @GetMapping("/homestays")
    public String search(@Valid @ModelAttribute("search") SearchForm search, BindingResult result, Model model) {
        List<Homestay> homestays = List.of();
        if (result.hasErrors()) {
            model.addAttribute("searchError", "Bộ lọc không hợp lệ, vui lòng kiểm tra ngày, số khách và giá");
        } else {
            try {
                homestays = homestayService.search(search);
            } catch (BusinessException e) {
                model.addAttribute("searchError", e.getMessage());
            }
        }
        model.addAttribute("homestays", homestays);
        model.addAttribute("cities", homestayService.findAllCities());
        return "homestay/list";
    }

    @GetMapping("/homestays/{id}")
    public String detail(@PathVariable Long id, Principal principal, Model model) {
        User viewer = principal == null ? null : userService.getCurrentUser(principal);
        Homestay homestay = homestayService.getViewableHomestay(id, viewer);
        List<Room> rooms = homestayService.getRooms(homestay);

        // Với mỗi phòng, lấy các khoảng ngày đã kín để khách biết mà tránh
        Map<Long, List<Booking>> bookedRanges = new HashMap<>();
        for (Room room : rooms) {
            bookedRanges.put(room.getId(), bookingService.getBookedRanges(room.getId()));
        }

        model.addAttribute("homestay", homestay);
        model.addAttribute("rooms", rooms);
        model.addAttribute("bookedRanges", bookedRanges);
        model.addAttribute("reviewSummary", reviewSummaryService.summarize(homestay));
        return "homestay/detail";
    }

    @GetMapping("/error/too-large")
    public String uploadTooLarge(Model model) {
        model.addAttribute("message", "Ảnh tải lên quá lớn (tối đa 5MB)");
        return "error/business";
    }

    @GetMapping("/error/expired")
    public String sessionExpired() {
        return "error/expired";
    }

    // Nhận mọi phương thức: khi gửi form bị từ chối, yêu cầu POST được chuyển tiếp tới đây
    @RequestMapping("/error/403")
    public String accessDenied() {
        return "error/403";
    }
}
