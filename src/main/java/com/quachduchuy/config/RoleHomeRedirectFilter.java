package com.quachduchuy.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Trang chủ dành cho khách. Quản trị viên và chủ nhà đã đăng nhập vào "/" thì được đưa
 * thẳng về khu quản lý của mình (/admin hoặc /host).
 * Chạy sau AccountStatusFilter nên vai trò đã được đối chiếu với CSDL.
 * Không khai báo @Component để filter chỉ chạy trong chuỗi bảo mật (xem SecurityConfig).
 */
public class RoleHomeRedirectFilter extends OncePerRequestFilter {

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return !"GET".equals(request.getMethod()) || !path.equals("/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated()) {
            boolean admin = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
            boolean host = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_HOST"));
            if (admin || host) {
                response.sendRedirect(request.getContextPath() + (admin ? "/admin" : "/host"));
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
