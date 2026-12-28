package com.aaa.myshop.user;

import com.aaa.myshop.config.ShopProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Seeds the admin account on the first start, and resets its password when SHOP_RESET_PASSWORD=true.
 * An existing account is otherwise never touched.
 */
@Component
@Order(1)
class FirstAdmin implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(FirstAdmin.class);
    static final String DEFAULT_PASSWORD = "12345";
    private final AppUserRepository users;
    private final UserService service;
    private final ShopProperties shop;

    FirstAdmin(AppUserRepository users, UserService service, ShopProperties shop) {
        this.users = users;
        this.service = service;
        this.shop = shop;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (users.count() > 0 && !shop.resetPassword()) {
            return;
        }
        boolean given = shop.adminPassword() != null && !shop.adminPassword().isBlank();
        String password = given ? shop.adminPassword() : DEFAULT_PASSWORD;
        service.ensureAdmin(shop.adminUser(), password);
        log.info("Admin account '{}' is ready.", shop.adminUser());
        if (!given) {
            log.warn("It has the default password. Change it under your name in the menu.");
        }
    }
}
