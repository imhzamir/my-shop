package com.aaa.myshop.dashboard;

import com.aaa.myshop.cash.CashService;
import com.aaa.myshop.config.ShopProperties;
import com.aaa.myshop.customer.CustomerService;
import com.aaa.myshop.customer.CustomerService.Account;
import com.aaa.myshop.dashboard.AnalyticsService.*;
import com.aaa.myshop.sale.*;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.List;
import org.springframework.http.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
class DashboardController {
    private final AnalyticsService analytics;
    private final CustomerService customers;
    private final OnlineOrderService orders;
    private final CashService cash;
    private final ShopProperties shop;
    private final Clock clock;

    DashboardController(AnalyticsService analytics, CustomerService customers, OnlineOrderService orders,
                        CashService cash, ShopProperties shop, Clock clock) {
        this.analytics = analytics;
        this.customers = customers;
        this.orders = orders;
        this.cash = cash;
        this.shop = shop;
        this.clock = clock;
    }

    @GetMapping("/")
    String dashboard(@RequestParam(required = false) String period, @RequestParam(required = false) LocalDate from,
                     @RequestParam(required = false) LocalDate to, HttpServletRequest request, Model model) {
        if (!request.isUserInRole("ADMIN")) {
            return "redirect:/sales/new";
        }
        Period p = Period.of(period, from, to, LocalDate.now(clock));
        Result now = analytics.result(p);
        Result before = analytics.result(p.previous());
        addPeriod(model, p);
        LocalDate today = LocalDate.now(clock);
        model.addAttribute("todayResult", analytics.result(Period.of("today", null, null, today)));
        model.addAttribute("monthResult", analytics.result(Period.of("month", null, null, today)));
        model.addAttribute("result", now);
        model.addAttribute("previous", before);
        model.addAttribute("revenueChange", change(now.revenue(), before.revenue()));
        model.addAttribute("trend", analytics.trend(p));
        List<Performance> products = analytics.byProduct(p);
        model.addAttribute("topProducts", products.stream().filter(x -> x.getProfit().signum() > 0).limit(8).toList());
        model.addAttribute("byCategory", analytics.byCategory(p));
        model.addAttribute("stock", analytics.stock());
        model.addAttribute("decisions", analytics.decisions());
        model.addAttribute("byChannel", analytics.byDetail(p, Detail.CHANNEL));
        List<Sale> open = orders.open();
        model.addAttribute("openOrders", open);
        model.addAttribute("toCollect", open.stream().map(Sale::getToCollect).reduce(BigDecimal.ZERO, BigDecimal::add));
        model.addAttribute("lateParcels", open.stream().filter(orders::isLate).toList());
        List<Account> owing = customers.accounts().stream().filter(Account::isOwing).toList();
        model.addAttribute("owing", owing);
        model.addAttribute("dueTotal", owing.stream().map(Account::balance).reduce(BigDecimal.ZERO, BigDecimal::add));
        model.addAttribute("lateDues", owing.stream().filter(customers::isLate).toList());
        model.addAttribute("balances", cash.startedOn() == null ? List.of() : cash.balances());
        model.addAttribute("missedCount", cash.missedCount());
        model.addAttribute("shop", shop);
        return "dashboard";
    }

    @GetMapping("/reports")
    String reports(@RequestParam(required = false) String period, @RequestParam(required = false) LocalDate from,
                   @RequestParam(required = false) LocalDate to,
                   @RequestParam(defaultValue = "CATEGORY") Detail by, Model model) {
        Period p = Period.of(period, from, to, LocalDate.now(clock));
        addPeriod(model, p);
        model.addAttribute("result", analytics.result(p));
        model.addAttribute("byProduct", analytics.byProduct(p));
        model.addAttribute("by", by);
        model.addAttribute("details", Detail.values());
        model.addAttribute("byDetail", analytics.byDetail(p, by));
        model.addAttribute("anyOnline", analytics.byDetail(p, Detail.CHANNEL).stream().anyMatch(x -> x.name().equals("Online")) || analytics.result(p).delivery().signum() != 0);
        model.addAttribute("dues", customers.flow(p.from(), p.to()));
        return "reports";
    }

    @GetMapping("/reports/products.csv")
    ResponseEntity<byte[]> csv(@RequestParam LocalDate from, @RequestParam LocalDate to) {
        Period p = Period.of(null, from, to, LocalDate.now(clock));
        // The BOM makes Excel read Bangla product names correctly.
        StringBuilder csv = new StringBuilder("\uFEFFCode,Product,Unit,Quantity,Revenue (BDT),Cost (BDT),Profit (BDT),Margin %\r\n");
        for (Performance x : analytics.byProduct(p)) {
            csv.append(String.join(",", x.code(), quote(x.name()), quote(x.unit()), x.quantity().toPlainString(),
                    x.revenue().toPlainString(), x.cost().toPlainString(), x.getProfit().toPlainString(),
                    x.getMargin().toPlainString())).append("\r\n");
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"products-%s-to-%s.csv\"".formatted(p.from(), p.to()))
                .contentType(MediaType.valueOf("text/csv;charset=UTF-8"))
                .body(csv.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static void addPeriod(Model model, Period p) {
        model.addAttribute("period", p);
        model.addAttribute("presets", Period.PRESETS);
    }

    /** Percentage change, or null when there is nothing to compare with. */
    private static BigDecimal change(BigDecimal now, BigDecimal before) {
        return before.signum() == 0 ? null
                : now.subtract(before).multiply(BigDecimal.valueOf(100)).divide(before, 0, RoundingMode.HALF_UP);
    }

    /** Quotes a text cell; a leading apostrophe stops a spreadsheet from running it as a formula. */
    private static String quote(String text) {
        String safe = text.matches("(?s)^[=+\\-@\\t\\r].*") ? "'" + text : text;
        return '"' + safe.replace("\"", "\"\"") + '"';
    }
}
