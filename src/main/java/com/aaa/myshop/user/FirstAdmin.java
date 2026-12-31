package com.aaa.myshop.user;

import com.aaa.myshop.config.ShopProperties;
import java.security.SecureRandom;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Seeds the admin account on the first start, and resets its password when SHOP_RESET_PASSWORD=true.
 * Without a password in the settings it makes up a random one. An existing account is otherwise never touched.
 */
@Component
@Order(1)
class FirstAdmin implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(FirstAdmin.class);
    private static final String LETTERS = "abcdefghjkmnpqrstuvwxyz23456789";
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
        String password = given ? shop.adminPassword() : randomPassword();
        service.ensureAdmin(shop.adminUser(), password);
        log.info("Admin account '{}' is ready.", shop.adminUser());
        if (!given) {
            log.warn("No SHOP_PASSWORD is set, so its password is: {}  Write it down now; it is not shown again.", password);
        } else if (password.length() < 8) {
            log.warn("Its password is short and easy to guess. Change it under your name in the menu.");
        }
    }

    /** 12 letters and digits, without those that look alike. */
    private static String randomPassword() {
        return new SecureRandom().ints(12, 0, LETTERS.length()).mapToObj(i -> LETTERS.substring(i, i + 1)).collect(Collectors.joining());
    }
}
