package com.quachduchuy.controller;

import com.quachduchuy.service.PaymentService;
import com.quachduchuy.service.RefundService;
import com.quachduchuy.service.ReviewService;
import com.quachduchuy.entity.BookingStatus;
import com.quachduchuy.entity.Role;
import com.quachduchuy.service.BookingService;
import com.quachduchuy.service.HomestayService;
import com.quachduchuy.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.security.Principal;

/** Khu vực QUẢN TRỊ (/admin/**): thống kê, quản lý người dùng, homestay, đơn đặt. */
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

    @GetMapping
    public String dashboard(Model model) {
        model.addAttribute("totalUsers", userService.findAll().size());
        model.addAttribute("totalHomestays", homestayService.findAll().size());
        model.addAttribute("pendingCount", bookingService.countByStatus(BookingStatus.PENDING));
        model.addAttribute("paidCount", bookingService.countByStatus(BookingStatus.PAID));
        model.addAttribute("revenue", bookingService.totalRevenue());
        model.addAttribute("users", userService.findAll());
        model.addAttribute("homestays", homestayService.findAll());
        model.addAttribute("bookings", bookingService.findAll());
        model.addAttribute("roles", Role.values());
        model.addAttribute("statuses", BookingStatus.values());
        model.addAttribute("transfers", paymentService.pendingTransfers());
        model.addAttribute("hostRequests", userService.pendingHostRequests());
        model.addAttribute("pendingHomestays", homestayService.findPendingApproval());
        model.addAttribute("pendingRefunds", refundService.findPending());
        return "admin/dashboard";
    }

    @PostMapping("/users/{id}/toggle")
    public String toggleUser(@PathVariable Long id, RedirectAttributes redirect) {
        userService.toggleEnabled(id);
        redirect.addFlashAttribute("success", "Đã đổi trạng thái tài khoản #" + id);
        return "redirect:/admin#users";
    }

    @PostMapping("/users/{id}/role")
    public String changeRole(@PathVariable Long id, @RequestParam Role role,
                             Principal principal, RedirectAttributes redirect) {
        userService.changeRole(userService.getCurrentUser(principal), id, role);
        redirect.addFlashAttribute("success", "Đã đổi vai trò tài khoản #" + id);
        return "redirect:/admin#users";
    }

    @PostMapping("/homestays/{id}/toggle")
    public String toggleHomestay(@PathVariable Long id, RedirectAttributes redirect) {
        homestayService.toggleActive(id);
        redirect.addFlashAttribute("success", "Đã đổi trạng thái homestay #" + id);
        return "redirect:/admin#homestays";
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
        return "redirect:/admin#bookings";
    }
}
