package com.quachduchuy.config;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.csrf.CsrfException;
import com.quachduchuy.repository.UserRepository;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Cấu hình PHÂN QUYỀN: trang nào ai được vào.
 * Người dùng được nạp từ CSDL bởi CustomUserDetailsService (package service).
 */
@Configuration
public class SecurityConfig {

    /** Khớp với spring.servlet.multipart.max-file-size. */
    private static final long MAX_UPLOAD_BYTES = 5L * 1024 * 1024;

    /**
     * Trình duyệt tự gọi ngầm những địa chỉ như /sw.js (kiểm tra service worker), /manifest.json...
     * với Accept là *&#47;*. Nếu nhớ chúng thì đăng nhập xong khách bị chuyển tới một trang 404.
     * Vì vậy chỉ nhớ yêu cầu GET mà trình duyệt đang đòi một trang HTML.
     */
    private static HttpSessionRequestCache htmlPagesOnlyRequestCache() {
        HttpSessionRequestCache cache = new HttpSessionRequestCache();
        cache.setRequestMatcher(request -> "GET".equals(request.getMethod())
                && request.getHeader("X-Requested-With") == null
                && request.getHeader("Accept") != null
                && request.getHeader("Accept").contains("text/html"));
        return cache;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, UserRepository userRepository,
                                           GoogleLoginSettings google,
                                           GoogleLoginSuccessHandler googleSuccessHandler) throws Exception {
        http
            .authorizeHttpRequests(auth -> auth
                // Trang công khai: ai cũng xem được
                .requestMatchers("/", "/homestays/**", "/login", "/register",
                        "/css/**", "/js/**", "/images/**", "/uploads/**", "/error", "/error/**",
                        // VNPay gọi về / chuyển khách về, dữ liệu được xác thực bằng chữ ký
                        "/payment/vnpay-return", "/payment/vnpay-ipn",
                        // SePay báo tiền về, được xác thực bằng chữ ký hoặc khóa API (SepayWebhookVerifier)
                        "/payment/sepay-webhook").permitAll()
                // Khu vực riêng theo vai trò
                .requestMatchers("/admin/**").hasRole("ADMIN")
                // Khu quản lý nhà chỉ dành cho chủ nhà; admin có khu /admin riêng
                .requestMatchers("/host/**").hasRole("HOST")
                // Khu vực của khách (đặt phòng, đơn, thanh toán, trợ lý AI): chỉ vai trò USER.
                // Quản trị viên và chủ nhà không vào được. Các địa chỉ VNPay/SePay gọi về đã
                // được permitAll ở trên nên không bị ảnh hưởng.
                .requestMatchers("/bookings/**", "/payments/**", "/payment/**", "/ai/**").hasRole("USER")
                // Còn lại (hồ sơ cá nhân...) chỉ cần đăng nhập
                .anyRequest().authenticated()
            )
            // Máy chủ SePay gọi vào nên không có token CSRF của trình duyệt
            .csrf(csrf -> csrf.ignoringRequestMatchers("/payment/sepay-webhook"))
            .addFilterBefore(new AccountStatusFilter(userRepository), AuthorizationFilter.class)
            // Admin/chủ nhà vào trang chủ "/" thì được đưa về khu quản lý của mình
            .addFilterAfter(new RoleHomeRedirectFilter(), AccountStatusFilter.class)
            // Chỉ nhớ trang HTML khách thật sự mở, để sau đăng nhập quay lại đúng trang đó
            .requestCache(cache -> cache.requestCache(htmlPagesOnlyRequestCache()))
            .formLogin(form -> form
                .loginPage("/login")
                .usernameParameter("email")
                .defaultSuccessUrl("/", false)
                .failureUrl("/login?error")
                .permitAll()
            )
            .logout(logout -> logout
                .logoutUrl("/logout")
                .logoutSuccessUrl("/?logout")
                .permitAll()
            )
            .exceptionHandling(ex -> ex.accessDeniedHandler(accessDeniedHandler()));

        if (google.isConfigured()) {
            http.oauth2Login(oauth -> oauth
                    .clientRegistrationRepository(google.clientRegistrations())
                    .loginPage("/login")
                    .successHandler(googleSuccessHandler)
                    .failureUrl("/login?google=failed"));
        }

        return http.build();
    }

    /**
     * Phiên làm việc hết hạn (token CSRF cũ) → chuyển hướng để người dùng lấy trang mới.
     * Thiếu quyền → trang 403.
     */
    private AccessDeniedHandler accessDeniedHandler() {
        AccessDeniedHandlerImpl forbidden = new AccessDeniedHandlerImpl();
        forbidden.setErrorPage("/error/403");
        return (request, response, exception) -> {
            if (exception instanceof CsrfException) {
                // Ảnh quá lớn làm máy chủ không đọc được form (kể cả token), không phải do hết phiên
                String type = request.getContentType();
                if (type != null && type.startsWith("multipart/") && request.getContentLengthLong() > MAX_UPLOAD_BYTES) {
                    response.sendRedirect(request.getContextPath() + "/error/too-large");
                    return;
                }
                Authentication auth = SecurityContextHolder.getContext().getAuthentication();
                boolean loggedIn = auth != null && auth.isAuthenticated()
                        && !(auth instanceof AnonymousAuthenticationToken);
                response.sendRedirect(request.getContextPath() + (loggedIn ? "/error/expired" : "/login?expired"));
                return;
            }
            forbidden.handle(request, response, exception);
        };
    }

    /** Mã hóa mật khẩu bằng BCrypt trước khi lưu vào DB. */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
