package com.quachduchuy.controller;

import com.quachduchuy.dto.SearchForm;
import com.quachduchuy.service.SmartSearchService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.security.Principal;

/** Nhận câu tìm kiếm tự nhiên rồi chuyển sang trang tìm kiếm với bộ lọc đã điền sẵn. */
@Controller
@RequiredArgsConstructor
public class SmartSearchController {

    private final SmartSearchService smartSearchService;

    @GetMapping("/homestays/smart")
    public String search(@RequestParam(defaultValue = "") String q, Principal principal,
                         HttpServletRequest request, RedirectAttributes redirect) {
        if (q.isBlank()) {
            return "redirect:/homestays";
        }
        String caller = principal != null ? principal.getName() : "ip:" + request.getRemoteAddr();
        SmartSearchService.Result result = smartSearchService.interpret(q, caller);

        SearchForm form = result.form();
        if (form.getKeyword() != null) {
            redirect.addAttribute("keyword", form.getKeyword());
        }
        if (form.getCheckIn() != null) {
            redirect.addAttribute("checkIn", form.getCheckIn().toString());
            redirect.addAttribute("checkOut", form.getCheckOut().toString());
        }
        if (form.getGuests() != null) {
            redirect.addAttribute("guests", form.getGuests());
        }
        if (form.getMaxPrice() != null) {
            redirect.addAttribute("maxPrice", form.getMaxPrice().toPlainString());
        }
        if (form.getSort() != null) {
            redirect.addAttribute("sort", form.getSort());
        }
        redirect.addFlashAttribute("smartQuery", q);
        redirect.addFlashAttribute("smartNote", result.description());
        redirect.addFlashAttribute("smartFromAi", result.fromAi());
        return "redirect:/homestays";
    }
}
