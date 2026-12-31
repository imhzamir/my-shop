package com.aaa.myshop;

import static org.assertj.core.api.Assertions.assertThat;

import com.aaa.myshop.product.CatalogService;
import com.aaa.myshop.product.CategoryRepository;
import com.aaa.myshop.user.UserService;
import java.util.regex.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.system.*;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Data and changed passwords must survive a restart, and Liquibase must accept a schema it has already made. */
@ExtendWith(OutputCaptureExtension.class)
class RestartTest {

    @Test
    void dataSurvivesARestart(CapturedOutput log) {
        try (var db = new PostgreSQLContainer(TestDatabase.IMAGE)) {
            db.start();
            try (var first = start(db)) {
                assertThat(passwordIs(first, "12345")).isFalse();
                Matcher shown = Pattern.compile("its password is: (\\S{12}) ").matcher(log.getOut());
                assertThat(shown.find()).isTrue();
                String password = shown.group(1);
                assertThat(passwordIs(first, password)).isTrue();
                first.getBean(UserService.class).changeOwnPassword("admin", password, "my-own-password", null);
                first.getBean(CatalogService.class).addCategory("Rice", "RICE");
            }
            try (var second = start(db)) {
                assertThat(second.getBean(CategoryRepository.class).existsByCode("RICE")).isTrue();
                assertThat(passwordIs(second, "my-own-password")).isTrue();
            }
        }
    }

    private static boolean passwordIs(ConfigurableApplicationContext app, String password) {
        return app.getBean(PasswordEncoder.class).matches(password,
                app.getBean(UserService.class).loadUserByUsername("admin").getPassword());
    }

    private static ConfigurableApplicationContext start(PostgreSQLContainer db) {
        return new SpringApplicationBuilder(MyShopApplication.class).run("--server.port=0", "--shop.admin-password=",
                "--spring.datasource.url=" + db.getJdbcUrl(), "--spring.datasource.username=" + db.getUsername(),
                "--spring.datasource.password=" + db.getPassword());
    }
}
