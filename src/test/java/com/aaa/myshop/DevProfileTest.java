package com.aaa.myshop;

import static org.assertj.core.api.Assertions.assertThat;

import com.aaa.myshop.product.ProductRepository;
import com.aaa.myshop.sale.SaleRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;

/** The settings below stand in for the shop's .env file. */
@SpringBootTest(properties = {"DB_HOST=live", "DB_PORT=5433", "DB_NAME=myshop", "DB_USER=live", "DB_PASSWORD=live"})
@ActiveProfiles("dev")
@Import(TestDatabase.class)
class DevProfileTest {
    @Autowired Environment env;
    @Autowired ProductRepository products;
    @Autowired SaleRepository sales;
    @Autowired ApplicationRunner demoData;

    @Test
    void ignoresTheLiveShopsSettings() {
        assertThat(env.getProperty("spring.datasource.url")).doesNotContain("live").doesNotContain(":5433");
        assertThat(env.getProperty("spring.datasource.username")).isNotEqualTo("live");
        assertThat(env.getProperty("spring.datasource.password")).isNotEqualTo("live");
    }

    @Test
    void sampleDataIsAddedOnlyOnce() throws Exception {
        long before = sales.count();
        assertThat(products.count()).isEqualTo(22);
        demoData.run(null);
        assertThat(products.count()).isEqualTo(22);
        assertThat(sales.count()).isEqualTo(before).isPositive();
    }
}
