package com.quachduchuy;

import com.quachduchuy.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tạo bảng bằng database/schema.sql rồi để Hibernate đối chiếu với các entity (ddl-auto=validate).
 * Thêm hoặc đổi cột trong entity mà quên cập nhật script thì test này báo lỗi.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:schemacheck;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=file:database/schema.sql",
        "spring.sql.init.encoding=UTF-8",
        "spring.jpa.hibernate.ddl-auto=validate"
})
@ActiveProfiles("dev")
class SchemaScriptTests {

    @Autowired UserRepository userRepository;

    @Test
    void scriptMatchesEntitiesAndAcceptsData() {
        assertThat(userRepository.count()).isPositive(); // dữ liệu mẫu ghi được vào bảng do script tạo
    }
}
