package com.aaa.myshop.config;

import com.aaa.myshop.cash.*;
import com.aaa.myshop.user.AppUser;
import com.aaa.myshop.user.AppUserRepository;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Values every page needs, plus the login page. */
@Controller
@ControllerAdvice
public class GlobalModel {
    private final ShopProperties shop;
    private final AppUserRepository users;
    private final CashService cash;
    private final Clock clock;

    GlobalModel(ShopProperties shop, AppUserRepository users, CashService cash, Clock clock) {
        this.shop = shop;
        this.users = users;
        this.cash = cash;
        this.clock = clock;
    }

    @ModelAttribute("shopName")
    String shopName() {
        return shop.name();
    }

    @ModelAttribute("today")
    LocalDate today() {
        return LocalDate.now(clock);
    }

    @ModelAttribute("path")
    String path(HttpServletRequest request) {
        return request.getRequestURI();
    }

    /** The ways to pay that forms offer. Null until the cash book is started, and then no form asks. */
    @ModelAttribute("wallets")
    Wallet[] wallets(HttpServletRequest request) {
        return request.getRemoteUser() == null || cash.startedOn() == null ? null : Wallet.values();
    }

    /** Full name and initials for the user card in the sidebar. */
    @ModelAttribute
    void person(HttpServletRequest request, Model model) {
        String user = request.getRemoteUser();
        if (user == null) {
            return;
        }
        String name = users.findByUsername(user).map(AppUser::getFullName).orElse(user);
        model.addAttribute("fullName", name);
        model.addAttribute("initials", Arrays.stream(name.split("\\s+")).filter(w -> !w.isEmpty()).limit(2)
                .map(w -> w.substring(0, w.offsetByCodePoints(0, 1))).collect(Collectors.joining()).toUpperCase(Locale.ROOT));
    }

    @ModelAttribute("me")
    String me(HttpServletRequest request) {
        return request.getRemoteUser();
    }

    /** Templates use this to hide costs, profit and admin actions from staff. */
    @ModelAttribute("admin")
    boolean admin(HttpServletRequest request) {
        return request.isUserInRole("ADMIN");
    }

    @GetMapping("/login")
    String login() {
        return "login";
    }
}
