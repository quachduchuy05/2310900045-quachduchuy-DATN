package com.quachduchuy;

import com.quachduchuy.entity.Role;
import com.quachduchuy.entity.User;
import com.quachduchuy.repository.HomestayRepository;
import com.quachduchuy.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

/** Chạy lần đầu khi tắt dữ liệu mẫu, và việc test không dùng khóa thật. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:firstrun;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "app.demo-data=false",
        "app.admin.email=Chu.Website@Example.com",
        "app.admin.password=mot-mat-khau-dai"
})
@AutoConfigureMockMvc
@ActiveProfiles("dev")
class FirstRunTests {

    @Autowired MockMvc mvc;
    @Autowired UserRepository userRepository;
    @Autowired HomestayRepository homestayRepository;
    @Autowired Environment environment;

    @Test
    void createsOnlyTheConfiguredAdminAndHidesDemoHint() throws Exception {
        assertThat(userRepository.findAll()).extracting(User::getEmail, User::getRole)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("chu.website@example.com", Role.ADMIN));
        assertThat(homestayRepository.count()).isZero();
        mvc.perform(get("/login")).andExpect(content().string(not(containsString("123456"))));
        mvc.perform(get("/")).andExpect(content().string(containsString("showcase")));
    }

    @Test
    void testsNeverSeeRealServiceKeys() {
        assertThat(environment.getProperty("gemini.api-key")).startsWith("YOUR_");
        assertThat(environment.getProperty("app.google.client-secret")).isEmpty();
        assertThat(environment.getProperty("vietqr.account-number")).isEmpty();
    }
}
