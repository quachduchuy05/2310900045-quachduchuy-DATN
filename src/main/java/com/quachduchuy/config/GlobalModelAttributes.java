package com.quachduchuy.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.time.LocalDate;

/** Thêm vài biến dùng chung cho mọi trang Thymeleaf. */
@ControllerAdvice
public class GlobalModelAttributes {

    private final GoogleLoginSettings googleLoginSettings;

    public GlobalModelAttributes(GoogleLoginSettings googleLoginSettings) {
        this.googleLoginSettings = googleLoginSettings;
    }

    @ModelAttribute("googleEnabled")
    public boolean googleEnabled() {
        return googleLoginSettings.isConfigured();
    }

    @Value("${app.demo-data:false}")
    private boolean demoData;

    /** Chỉ chế độ dữ liệu mẫu mới hiện gợi ý tài khoản trên trang đăng nhập. */
    @ModelAttribute("demoData")
    public boolean demoData() {
        return demoData;
    }

    @ModelAttribute("today")
    public LocalDate today() {
        return LocalDate.now();
    }
}
