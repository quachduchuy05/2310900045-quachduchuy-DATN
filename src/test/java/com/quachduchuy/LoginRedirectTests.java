package com.quachduchuy;

import com.quachduchuy.entity.User;
import com.quachduchuy.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

/** Sau đăng nhập: chỉ quay lại trang HTML khách mở, không quay lại /sw.js hay các yêu cầu ngầm. */
@SpringBootTest(properties = "app.upload-dir=target/test-uploads")
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class LoginRedirectTests {

    @Autowired MockMvc mvc;
    @Autowired UserRepository userRepository;
    @Autowired PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        User u = userRepository.findByEmail("user@staygo.vn").orElseThrow();
        u.setEnabled(true);
        u.setPassword(passwordEncoder.encode("123456"));
        userRepository.save(u);
    }

    private String loginRedirect(MockHttpSession session) throws Exception {
        return mvc.perform(post("/login").session(session).with(csrf())
                        .param("email", "user@staygo.vn").param("password", "123456"))
                .andReturn().getResponse().getRedirectedUrl();
    }

    @Test
    void backgroundRequestIsNotRememberedAsLoginDestination() throws Exception {
        MockHttpSession session = new MockHttpSession();
        // Trình duyệt tự gọi /sw.js với Accept */* trước khi khách đăng nhập
        mvc.perform(get("/sw.js").session(session).header("Accept", "*/*"));
        org.assertj.core.api.Assertions.assertThat(loginRedirect(session)).isEqualTo("/");
    }

    @Test
    void htmlPageIsStillRememberedAsLoginDestination() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mvc.perform(get("/bookings").session(session).header("Accept", "text/html,application/xhtml+xml"))
                .andExpect(redirectedUrl("http://localhost/login"));
        org.assertj.core.api.Assertions.assertThat(loginRedirect(session)).contains("/bookings");
    }
}
