package com.quachduchuy.controller;

import com.quachduchuy.config.VietQrSettings;
import com.quachduchuy.service.PaymentService;
import com.quachduchuy.dto.ReviewForm;
import com.quachduchuy.service.ReviewService;
import com.quachduchuy.dto.BookingForm;
import com.quachduchuy.entity.Booking;
import com.quachduchuy.entity.User;
import com.quachduchuy.exception.BusinessException;
import com.quachduchuy.service.BookingService;
import com.quachduchuy.service.HomestayService;
import com.quachduchuy.service.RefundService;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import com.quachduchuy.entity.BookingStatus;
import com.quachduchuy.entity.Payment;
import com.quachduchuy.entity.PaymentStatus;
import com.quachduchuy.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.security.Principal;

/** Khách đặt phòng, xem và hủy đơn của mình. */
@Controller
@RequestMapping("/bookings")
@RequiredArgsConstructor
public class BookingController {

    private final BookingService bookingService;
    private final HomestayService homestayService;
    private final UserService userService;
    private final ReviewService reviewService;
    private final PaymentService paymentService;
    private final VietQrSettings vietQrSettings;
    private final RefundService refundService;

    /** Danh sách đơn của tôi. */
    @GetMapping
    public String myBookings(Principal principal, Model model) {
        User user = userService.getCurrentUser(principal);
        model.addAttribute("bookings", bookingService.findByUser(user));
        return "booking/my-bookings";
    }

    /** Trang xác nhận: hiện số đêm và tổng tiền trước khi tạo đơn. */
    @GetMapping("/confirm")
    public String confirm(@Valid @ModelAttribute("form") BookingForm form, BindingResult result,
                          Model model, RedirectAttributes redirect) {
        if (form.getRoomId() == null) {
            throw new BusinessException("Thiếu thông tin phòng");
        }
        String backUrl = "redirect:/homestays/"
                + homestayService.getRoom(form.getRoomId()).getHomestay().getId();
        if (result.hasErrors()) {
            redirect.addFlashAttribute("error", result.getAllErrors().get(0).getDefaultMessage());
            return backUrl;
        }
        try {
            model.addAttribute("quote", bookingService.preview(form));
        } catch (BusinessException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return backUrl;
        }
        model.addAttribute("holdMinutes", bookingService.getPendingExpireMinutes());
        addRefundPolicy(model);
        return "booking/confirm";
    }

    /** Khách bấm "Đặt phòng" trên trang chi tiết homestay. */
    @PostMapping
    public String create(@Valid @ModelAttribute BookingForm form, BindingResult result,
                         Principal principal, RedirectAttributes redirect) {
        if (form.getRoomId() == null) {
            throw new BusinessException("Thiếu thông tin phòng");
        }
        Long homestayId = homestayService.getRoom(form.getRoomId()).getHomestay().getId();
        String backUrl = "redirect:/homestays/" + homestayId;

        if (result.hasErrors()) {
            redirect.addFlashAttribute("error", result.getAllErrors().get(0).getDefaultMessage());
            return backUrl;
        }
        try {
            Booking booking = bookingService.createBooking(userService.getCurrentUser(principal), form);
            return "redirect:/bookings/" + booking.getId();
        } catch (BusinessException e) {
            redirect.addFlashAttribute("error", e.getMessage());
            return backUrl;
        }
    }

    /** Chi tiết đơn + nút thanh toán. */
    @GetMapping("/{id}")
    public String detail(@PathVariable Long id, Principal principal, Model model) {
        Booking booking = bookingService.getOwnedBooking(userService.getCurrentUser(principal), id);
        model.addAttribute("booking", booking);
        model.addAttribute("payments", paymentService.historyOfBooking(booking));
        model.addAttribute("qrEnabled", vietQrSettings.isEnabled());
        model.addAttribute("transferReviewHours", paymentService.getTransferReviewHours());
        model.addAttribute("deadline", bookingService.paymentDeadline(booking));
        model.addAttribute("secondsLeft", bookingService.secondsLeftToPay(booking));
        model.addAttribute("hasReceipt", hasReceipt(booking, paymentService.historyOfBooking(booking)));
        model.addAttribute("review", reviewService.findByBooking(booking));
        model.addAttribute("canReview", reviewService.canReview(booking));
        model.addAttribute("refunds", refundService.findByBooking(booking));
        model.addAttribute("refundQuote", bookingService.refundQuote(booking).orElse(null));
        addRefundPolicy(model);
        return "booking/detail";
    }

    /** Khách đánh giá homestay sau khi đơn hoàn tất. */
    @PostMapping("/{id}/review")
    public String review(@PathVariable Long id, @Valid @ModelAttribute ReviewForm form, BindingResult result,
                         Principal principal, RedirectAttributes redirect) {
        if (result.hasErrors()) {
            redirect.addFlashAttribute("error", result.getAllErrors().get(0).getDefaultMessage());
        } else {
            reviewService.create(userService.getCurrentUser(principal), id, form);
            redirect.addFlashAttribute("success", "Cảm ơn bạn đã đánh giá!");
        }
        return "redirect:/bookings/" + id;
    }

    /** Trạng thái hiện tại, để trang đơn tự cập nhật khi đang chờ thanh toán. */
    @GetMapping("/{id}/state")
    @ResponseBody
    public Map<String, String> state(@PathVariable Long id, Principal principal) {
        Booking booking = bookingService.getOwnedBooking(userService.getCurrentUser(principal), id);
        return Map.of("state", booking.isAwaitingTransferCheck() ? "AWAITING" : booking.getStatus().name());
    }

    /** Phiếu xác nhận thanh toán để in hoặc lưu PDF. */
    @GetMapping("/{id}/receipt")
    public String receipt(@PathVariable Long id, Principal principal, Model model) {
        Booking booking = bookingService.getOwnedBooking(userService.getCurrentUser(principal), id);
        List<Payment> history = paymentService.historyOfBooking(booking);
        if (!hasReceipt(booking, history)) {
            throw new BusinessException("Đơn này chưa có khoản thanh toán nào");
        }
        List<Payment> received = history.stream().filter(p -> p.getStatus() == PaymentStatus.SUCCESS).toList();
        model.addAttribute("booking", booking);
        model.addAttribute("payments", received);
        model.addAttribute("testPayment", received.stream().anyMatch(Payment::isTest));
        model.addAttribute("refunds", refundService.findByBooking(booking));
        return "payment/receipt";
    }

    /** Đã nhận tiền: đơn đang ở trạng thái đã trả, hoặc từng có giao dịch thành công. */
    private boolean hasReceipt(Booking booking, List<Payment> history) {
        return booking.getStatus() == BookingStatus.PAID || booking.getStatus() == BookingStatus.COMPLETED
                || history.stream().anyMatch(p -> p.getStatus() == PaymentStatus.SUCCESS);
    }

    /** Khách hủy đơn đã thanh toán và gửi tài khoản nhận tiền hoàn. */
    @PostMapping("/{id}/cancel-paid")
    public String cancelPaid(@PathVariable Long id,
                             @RequestParam(required = false) BigDecimal expectedAmount,
                             @RequestParam(required = false) String receiverAccount,
                             Principal principal, RedirectAttributes redirect) {
        User user = userService.getCurrentUser(principal);
        bookingService.getOwnedBooking(user, id);
        try {
            BookingService.RefundQuote quote =
                    bookingService.cancelPaidByUser(user, id, expectedAmount, receiverAccount);
            redirect.addFlashAttribute("success", quote.amount().signum() == 0
                    ? "Đã hủy đơn #" + id
                    : "Đã hủy đơn #" + id + ". Khoản hoàn tiền đang chờ quản trị viên chuyển.");
        } catch (BusinessException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/bookings/" + id;
    }

    /** Khách bổ sung hoặc sửa tài khoản nhận tiền hoàn. */
    @PostMapping("/{id}/refunds/{refundId}/account")
    public String refundAccount(@PathVariable Long id, @PathVariable Long refundId,
                                @RequestParam(required = false) String receiverAccount,
                                Principal principal, RedirectAttributes redirect) {
        User user = userService.getCurrentUser(principal);
        bookingService.getOwnedBooking(user, id);
        try {
            refundService.updateReceiverAccount(user, id, refundId, receiverAccount);
            redirect.addFlashAttribute("success", "Đã lưu tài khoản nhận tiền");
        } catch (BusinessException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/bookings/" + id;
    }

    private void addRefundPolicy(Model model) {
        model.addAttribute("fullRefundDays", bookingService.getFullRefundDays());
        model.addAttribute("partialRefundPercent", bookingService.getPartialRefundPercent());
    }

    @PostMapping("/{id}/cancel")
    public String cancel(@PathVariable Long id, Principal principal, RedirectAttributes redirect) {
        bookingService.cancelByUser(userService.getCurrentUser(principal), id);
        redirect.addFlashAttribute("success", "Đã hủy đơn #" + id);
        return "redirect:/bookings";
    }
}
