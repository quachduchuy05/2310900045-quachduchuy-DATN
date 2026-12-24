package com.quachduchuy.controller;

import com.quachduchuy.service.PaymentService;
import com.quachduchuy.service.RefundService;
import com.quachduchuy.service.ReviewService;
import com.quachduchuy.entity.Booking;
import com.quachduchuy.entity.BookingStatus;
import com.quachduchuy.entity.Homestay;
import com.quachduchuy.entity.Payment;
import com.quachduchuy.entity.Refund;
import com.quachduchuy.entity.Role;
import com.quachduchuy.entity.User;
import com.quachduchuy.service.BookingService;
import com.quachduchuy.service.HomestayService;
import com.quachduchuy.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.security.Principal;
import java.util.List;

/** Khu vực QUẢN TRỊ (/admin/**): tổng quan và các trang quản lý người dùng, homestay, đơn đặt. */
@Controller
@RequestMapping("/admin")
@RequiredArgsConstructor
public class AdminController {

    private final UserService userService;
    private final HomestayService homestayService;
    private final BookingService bookingService;
    private final ReviewService reviewService;
    private final PaymentService paymentService;
    private final RefundService refundService;

    /** Tổng quan: số liệu chính và những việc đang chờ admin xử lý. */
    @GetMapping
    public String dashboard(Model model) {
        model.addAttribute("totalUsers", userService.findAll().size());
        model.addAttribute("totalHomestays", homestayService.findAll().size());
        model.addAttribute("pendingCount", bookingService.countByStatus(BookingStatus.PENDING));
        model.addAttribute("paidCount", bookingService.countByStatus(BookingStatus.PAID));
        model.addAttribute("revenue", bookingService.totalRevenue());
        addQueues(model);
        return "admin/dashboard";
    }

    /** Danh sách người dùng, lọc theo từ khóa và vai trò. */
    @GetMapping("/users")
    public String users(@RequestParam(required = false) String q,
                        @RequestParam(required = false) Role role, Model model) {
        List<User> all = userService.findAll();
        List<User> shown = all.stream()
                .filter(u -> role == null || u.getRole() == role)
                .filter(u -> matches(q, u.getFullName(), u.getEmail(), u.getPhone()))
                .toList();
        model.addAttribute("users", shown);
        model.addAttribute("total", all.size());
        model.addAttribute("roles", Role.values());
        model.addAttribute("q", q);
        model.addAttribute("role", role);
        addQueueCount(model);
        return "admin/users";
    }

    /** Danh sách homestay, lọc theo từ khóa và trạng thái. */
    @GetMapping("/homestays")
    public String homestays(@RequestParam(required = false) String q,
                            @RequestParam(required = false) String state, Model model) {
        List<Homestay> all = homestayService.findAll();
        List<Homestay> shown = all.stream()
                .filter(h -> matchesHomestayState(h, state))
                .filter(h -> matches(q, h.getName(), h.getCity(), h.getAddress(), h.getHost().getFullName()))
                .toList();
        model.addAttribute("homestays", shown);
        model.addAttribute("total", all.size());
        model.addAttribute("q", q);
        model.addAttribute("state", state);
        addQueueCount(model);
        return "admin/homestays";
    }

    /** Danh sách đơn đặt phòng, lọc theo từ khóa và trạng thái. */
    @GetMapping("/bookings")
    public String bookings(@RequestParam(required = false) String q,
                           @RequestParam(required = false) BookingStatus status, Model model) {
        List<Booking> all = bookingService.findAll();
        List<Booking> shown = all.stream()
                .filter(b -> status == null || b.getStatus() == status)
                .filter(b -> matches(q, "#" + b.getId(), String.valueOf(b.getId()), b.getUser().getFullName(),
                        b.getUser().getEmail(), b.getRoom().getHomestay().getName(), b.getRoom().getName()))
                .toList();
        model.addAttribute("bookings", shown);
        model.addAttribute("total", all.size());
        model.addAttribute("statuses", BookingStatus.values());
        model.addAttribute("q", q);
        model.addAttribute("status", status);
        addQueueCount(model);
        return "admin/bookings";
    }

    /** Các việc chờ admin: yêu cầu làm chủ nhà, bài chờ duyệt, chuyển khoản, hoàn tiền. */
    private void addQueues(Model model) {
        List<User> hostRequests = userService.pendingHostRequests();
        List<Homestay> pendingHomestays = homestayService.findPendingApproval();
        List<Payment> transfers = paymentService.pendingTransfers();
        List<Refund> pendingRefunds = refundService.findPending();
        model.addAttribute("hostRequests", hostRequests);
        model.addAttribute("pendingHomestays", pendingHomestays);
        model.addAttribute("transfers", transfers);
        model.addAttribute("pendingRefunds", pendingRefunds);
        model.addAttribute("queueCount", hostRequests.size() + pendingHomestays.size()
                + transfers.size() + pendingRefunds.size());
    }

    /** Chỉ cần số việc chờ để hiện trên thanh bên của các trang danh sách. */
    private void addQueueCount(Model model) {
        model.addAttribute("queueCount", userService.pendingHostRequests().size()
                + homestayService.findPendingApproval().size()
                + paymentService.pendingTransfers().size()
                + refundService.findPending().size());
    }

    /** Khớp không phân biệt hoa thường; không nhập từ khóa thì khớp tất cả. */
    private static boolean matches(String q, String... fields) {
        if (q == null || q.isBlank()) {
            return true;
        }
        String needle = q.trim().toLowerCase();
        for (String field : fields) {
            if (field != null && field.toLowerCase().contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesHomestayState(Homestay h, String state) {
        if (state == null || state.isBlank()) {
            return true;
        }
        return switch (state) {
            case "pending" -> h.isPendingApproval();
            case "rejected" -> h.isRejected();
            case "visible" -> h.isApproved() && h.isOpen();
            case "hidden" -> h.isApproved() && !h.isActive();
            default -> true;
        };
    }

    @PostMapping("/users/{id}/toggle")
    public String toggleUser(@PathVariable Long id, RedirectAttributes redirect) {
        userService.toggleEnabled(id);
        redirect.addFlashAttribute("success", "Đã đổi trạng thái tài khoản #" + id);
        return "redirect:/admin/users";
    }

    @PostMapping("/users/{id}/role")
    public String changeRole(@PathVariable Long id, @RequestParam Role role,
                             Principal principal, RedirectAttributes redirect) {
        userService.changeRole(userService.getCurrentUser(principal), id, role);
        redirect.addFlashAttribute("success", "Đã đổi vai trò tài khoản #" + id);
        return "redirect:/admin/users";
    }

    @PostMapping("/homestays/{id}/toggle")
    public String toggleHomestay(@PathVariable Long id, RedirectAttributes redirect) {
        homestayService.toggleActive(id);
        redirect.addFlashAttribute("success", "Đã đổi trạng thái homestay #" + id);
        return "redirect:/admin/homestays";
    }

    @PostMapping("/homestays/{id}/approve")
    public String approveHomestay(@PathVariable Long id, RedirectAttributes redirect) {
        homestayService.approve(id);
        redirect.addFlashAttribute("success", "Đã duyệt bài đăng homestay #" + id);
        return "redirect:/admin";
    }

    @PostMapping("/homestays/{id}/reject")
    public String rejectHomestay(@PathVariable Long id, @RequestParam String reason, RedirectAttributes redirect) {
        homestayService.reject(id, reason);
        redirect.addFlashAttribute("success", "Đã từ chối bài đăng homestay #" + id);
        return "redirect:/admin";
    }

    @PostMapping("/reviews/{id}/delete")
    public String deleteReview(@PathVariable Long id, RedirectAttributes redirect) {
        Long homestayId = reviewService.delete(id);
        redirect.addFlashAttribute("success", "Đã xóa đánh giá");
        return "redirect:/homestays/" + homestayId;
    }

    @PostMapping("/host-requests/{userId}/approve")
    public String approveHost(@PathVariable Long userId, RedirectAttributes redirect) {
        userService.resolveHostRequest(userId, true);
        redirect.addFlashAttribute("success", "Đã duyệt tài khoản #" + userId + " làm chủ nhà");
        return "redirect:/admin";
    }

    @PostMapping("/host-requests/{userId}/reject")
    public String rejectHost(@PathVariable Long userId, RedirectAttributes redirect) {
        userService.resolveHostRequest(userId, false);
        redirect.addFlashAttribute("success", "Đã từ chối yêu cầu của tài khoản #" + userId);
        return "redirect:/admin";
    }

    @PostMapping("/transfers/{paymentId}/confirm")
    public String confirmTransfer(@PathVariable Long paymentId, RedirectAttributes redirect) {
        paymentService.resolveTransfer(paymentId, true);
        redirect.addFlashAttribute("success", "Đã xác nhận nhận được tiền");
        return "redirect:/admin";
    }

    @PostMapping("/transfers/{paymentId}/reject")
    public String rejectTransfer(@PathVariable Long paymentId, RedirectAttributes redirect) {
        paymentService.resolveTransfer(paymentId, false);
        redirect.addFlashAttribute("success", "Đã hủy đơn vì không nhận được tiền");
        return "redirect:/admin";
    }

    @PostMapping("/refunds/{id}/complete")
    public String completeRefund(@PathVariable Long id, @RequestParam String reference, RedirectAttributes redirect) {
        refundService.complete(id, reference);
        redirect.addFlashAttribute("success", "Đã ghi nhận hoàn tiền");
        return "redirect:/admin";
    }

    @PostMapping("/bookings/{id}/status")
    public String bookingStatus(@PathVariable Long id, @RequestParam BookingStatus status,
                                Principal principal, RedirectAttributes redirect) {
        bookingService.updateStatusByManager(userService.getCurrentUser(principal), id, status);
        redirect.addFlashAttribute("success", "Đã cập nhật đơn #" + id);
        return "redirect:/admin/bookings";
    }
}
