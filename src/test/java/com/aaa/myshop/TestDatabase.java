package com.aaa.myshop;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** A temporary PostgreSQL that replaces the configured database, so tests can never touch the shop's data. */
@TestConfiguration(proxyBeanMethods = false)
class TestDatabase {
    static final String IMAGE = "postgres:18"; // same as docker-compose.yml

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer(IMAGE);
    }
}
