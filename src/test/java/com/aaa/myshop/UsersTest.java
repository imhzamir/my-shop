package com.aaa.myshop;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.aaa.myshop.common.BusinessException;
import com.aaa.myshop.sale.*;
import com.aaa.myshop.user.*;
import java.math.BigDecimal;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest(properties = "shop.admin-password=first-admin-pw")
@AutoConfigureMockMvc
@ActiveProfiles("demo")
@Import(TestDatabase.class)
class UsersTest {
    @Autowired MockMvc mvc;
    @Autowired UserService users;
    @Autowired SaleRepository sales;
    @Autowired com.aaa.myshop.customer.CustomerService customers;
    @Autowired com.aaa.myshop.cash.CashService cash;
    @Autowired Clock clock;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Autowired com.aaa.myshop.dashboard.AnalyticsService analytics;

    static RequestPostProcessor staff() {
        return user("staff").roles("STAFF");
    }

    MockHttpSession login(String name, String password) throws Exception {
        return (MockHttpSession) mvc.perform(formLogin().user(name).password(password))
                .andExpect(authenticated()).andReturn().getRequest().getSession();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/reports", "/reports/products.csv?from=2026-01-01&to=2026-12-31", "/purchases", "/purchases/1",
            "/purchases/new", "/products/new", "/products/DRESSES-GAUS-001/edit", "/categories", "/adjustments", "/expenses",
            "/settings", "/suppliers", "/suppliers/1", "/batches", "/users", "/users/1", "/cash", "/anything-added-later"})
    void staffCannotOpen(String url) throws Exception {
        mvc.perform(get(url).with(staff())).andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/sales/1/cancel", "/purchases", "/purchases/1/cancel", "/products", "/products/DRESSES-GAUS-001/edit",
            "/categories", "/categories/1", "/categories/1/delete", "/adjustments", "/expenses", "/expenses/1/cancel",
            "/settings", "/suppliers", "/suppliers/1", "/batches/1/price", "/batches/1/cost", "/users", "/users/1", "/users/1/password", "/customers", "/customers/1", "/customers/1/old-dues",
            "/customers/1/entries/1/cancel", "/cash/start", "/cash/move", "/cash/moves/1/cancel", "/online/1/complete", "/online/1/reopen", "/online/1/return"})
    void staffCannotPost(String url) throws Exception {
        mvc.perform(post(url).with(staff()).with(csrf())).andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/sales", "/sales/1", "/sales/new", "/sales/products?q=dress", "/sales/customers?q=a", "/products", "/products/DRESSES-GAUS-001",
            "/products/DRESSES-GAUS-001/qr.svg", "/products/PANJ-ISLA-001", "/labels", "/labels?code=PANJ-ISLA-001", "/account", "/customers", "/customers/1", "/online", "/online?status=SENT", "/sales?channel=ONLINE", "/sales/new?online=true", "/cash/count"})
    void staffPagesShowNoCostOrProfit(String url) throws Exception {
        String html = mvc.perform(get(url).with(staff())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html.toLowerCase()).doesNotContain("cost", "profit", "stock value", "/purchases", "/reports", "supplier", "islampur", "/price", "/cancel", "/old-dues");
    }

    @Test
    void staffStartOnNewSaleAndAdminOnDashboard() throws Exception {
        mvc.perform(get("/").with(staff())).andExpect(redirectedUrl("/sales/new"));
        mvc.perform(get("/").with(user("admin").roles("ADMIN"))).andExpect(status().isOk());
    }

    @Test
    void staffSaleIsDatedTodayAndNamesTheSeller() throws Exception {
        mvc.perform(post("/sales").with(staff()).with(csrf()).param("date", "2026-01-01")
                        .param("lines[0].code", "DRESSES-GAUS-003").param("lines[0].quantity", "1").param("lines[0].price", "850"))
                .andExpect(status().is3xxRedirection());
        Sale sale = sales.findAllByOrderByIdDesc(PageRequest.of(0, 1)).getContent().getFirst();
        assertThat(sale.getSaleDate()).isEqualTo(LocalDate.now(clock));
        assertThat(sale.getSoldBy()).isEqualTo("staff");
    }

    @Test
    void staffCanTakeAPaymentDatedToday() throws Exception {
        mvc.perform(post("/customers/1/payments").with(staff()).with(csrf()).param("date", "2026-01-01").param("amount", "10"))
                .andExpect(flash().attributeExists("message"));
        var last = customers.ledger(1L).getLast();
        assertThat(last.date()).isEqualTo(LocalDate.now(clock));
        assertThat(last.by()).isEqualTo("staff");
    }

    @Test
    void staffCountCashWithoutSeeingWhatShouldBeThere() throws Exception {
        mvc.perform(post("/cash/count").with(staff()).with(csrf()).param("counted", "1234").param("wallet", "BANK"))
                .andExpect(redirectedUrl("/cash/count")).andExpect(flash().attribute("message", "Count saved: ৳1,234.00."));
        var count = cash.counts(1).getFirst();
        assertThat(count.wallet()).isEqualTo(com.aaa.myshop.cash.Wallet.CASH);
        assertThat(count.by()).isEqualTo("staff");
        assertThat(page("/cash/count")).contains("৳1,234.00").doesNotContain("hould be", "hort", "extra", "name=\"wallet\"", new com.aaa.myshop.common.Bdt().money(count.expected()));
        mvc.perform(get("/cash/count").with(user("admin").roles("ADMIN"))).andExpect(content().string(org.hamcrest.Matchers.containsString("name=\"wallet\"")));
        mvc.perform(post("/cash/count").with(user("admin").roles("ADMIN")).with(csrf()).param("counted", "1200"))
                .andExpect(redirectedUrl("/cash")).andExpect(flash().attribute("error", "Cash is short by ৳34.00."));
    }

    @Test
    void realLoginsCarryTheirRole() throws Exception {
        mvc.perform(formLogin().user("Admin").password("first-admin-pw")).andExpect(authenticated().withRoles("ADMIN"));
        mvc.perform(formLogin().user("staff").password("staff-demo")).andExpect(authenticated().withRoles("STAFF"));
        mvc.perform(formLogin().user("staff").password("wrong")).andExpect(unauthenticated());
        mvc.perform(formLogin().user("nobody").password("wrong")).andExpect(unauthenticated());
    }

    @Test
    void changingAUserEndsTheirSession() throws Exception {
        AppUser u = users.add("karim", "Karim", "password-1", Role.ADMIN);
        MockHttpSession session = login("karim", "password-1");
        mvc.perform(get("/reports").session(session)).andExpect(status().isOk());

        users.change(u.getId(), "Karim", Role.STAFF, true, "admin");
        mvc.perform(get("/reports").session(session)).andExpect(redirectedUrl("/login?expired"));

        session = login("karim", "password-1");
        users.change(u.getId(), "Karim", Role.STAFF, false, "admin");
        mvc.perform(get("/sales").session(session)).andExpect(redirectedUrl("/login?expired"));
        mvc.perform(formLogin().user("karim").password("password-1")).andExpect(unauthenticated());
    }

    @Test
    void ownPasswordChangeKeepsThisSessionOnly() throws Exception {
        users.add("rina", "Rina", "password-1", Role.STAFF);
        MockHttpSession here = login("rina", "password-1");
        MockHttpSession elsewhere = login("rina", "password-1");
        mvc.perform(post("/account").session(here).with(csrf()).param("current", "wrong").param("password", "password-2"))
                .andExpect(flash().attributeExists("error"));
        mvc.perform(post("/account").session(here).with(csrf()).param("current", "password-1").param("password", "password-2"))
                .andExpect(flash().attributeExists("message"));
        mvc.perform(get("/sales").session(here)).andExpect(status().isOk());
        mvc.perform(get("/sales").session(elsewhere)).andExpect(redirectedUrl("/login?expired"));
        login("rina", "password-2");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/login?logout", "/login?expired", "/login?error", "/login?locked"})
    void loginPageOpensWithItsMessage(String url) throws Exception {
        String html = mvc.perform(get(url)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html).contains("class=\"notice");
    }

    @Test
    void accountRules() {
        AppUser u = users.add("Salma", "Salma", "password-1", Role.ADMIN);
        assertThat(u.getUsername()).isEqualTo("salma");
        assertThatThrownBy(() -> users.add("SALMA", "x", "password-1", Role.STAFF)).hasMessageContaining("already");
        assertThatThrownBy(() -> users.add("short", "x", "1234567", Role.STAFF)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> users.change(u.getId(), "Salma", Role.STAFF, true, "salma")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> users.change(u.getId(), "Salma", Role.ADMIN, false, "salma")).isInstanceOf(BusinessException.class);
    }

    @Test
    void guessingAPasswordIsStoppedAfterFiveTries() throws Exception {
        users.add("guessed", "Guessed", "password-1", Role.STAFF);
        for (int i = 0; i < 4; i++) {
            mvc.perform(formLogin().user("guessed").password("wrong")).andExpect(redirectedUrl("/login?error"));
        }
        login("guessed", "password-1"); // a good login starts the count again
        for (int i = 0; i < 5; i++) {
            mvc.perform(formLogin().user("guessed").password("wrong")).andExpect(redirectedUrl("/login?error"));
        }
        mvc.perform(formLogin().user(" GUESSED").password("password-1")).andExpect(redirectedUrl("/login?locked")).andExpect(unauthenticated());
        login("staff", "staff-demo"); // others are not affected
    }

    @Test
    void onlyStaffHaveADiscountLimit() throws Exception {
        for (var who : java.util.List.of(staff(), user("admin").roles("ADMIN"))) {
            boolean admin = who != null && mvc.perform(get("/reports").with(who)).andReturn().getResponse().getStatus() == 200;
            mvc.perform(post("/sales").with(who).with(csrf()).param("lines[0].code", "DRESSES-GAUS-003")
                            .param("lines[0].quantity", "1").param("lines[0].price", "700"))
                    .andExpect(admin ? status().is3xxRedirection() : content().string(org.hamcrest.Matchers.containsString("lowest total for this bill is ৳765.00")));
        }
    }

    @Test
    void changesKeepTheNameOfWhoMadeThem() throws Exception {
        var owner = user("owner").roles("ADMIN");
        mvc.perform(post("/expenses").with(owner).with(csrf()).param("type", "Rent").param("amount", "123")).andExpect(flash().attributeExists("message"));
        Long expense = jdbc.queryForObject("select max(id) from expense where entered_by = 'owner' and amount = 123", Long.class);
        BigDecimal before = expenses();
        mvc.perform(post("/expenses/" + expense + "/cancel").with(user("boss").roles("ADMIN")).with(csrf())).andExpect(flash().attributeExists("message"));
        mvc.perform(post("/expenses/" + expense + "/cancel").with(owner).with(csrf()));
        assertThat(jdbc.queryForObject("select cancelled_by from expense where voided and id = ?", String.class, expense)).isEqualTo("boss");
        assertThat(before.subtract(expenses())).isEqualByComparingTo("123");
        mvc.perform(get("/expenses").with(owner)).andExpect(content().string(org.hamcrest.Matchers.containsString("Cancelled by boss")));

        String purchase = mvc.perform(post("/purchases").with(owner).with(csrf()).param("lines[0].code", "DRESSES-GAUS-003").param("lines[0].quantity", "1")
                .param("lines[0].price", "640")).andReturn().getResponse().getRedirectedUrl();
        mvc.perform(post(purchase + "/cancel").with(user("boss").roles("ADMIN")).with(csrf()));
        mvc.perform(get(purchase).with(owner)).andExpect(content().string(org.hamcrest.Matchers.containsString("entered by owner")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Cancelled by boss")));
        mvc.perform(post("/adjustments").with(owner).with(csrf()).param("code", "DRESSES-GAUS-003").param("quantity", "1").param("increase", "false").param("reason", "Broken box"));
        assertThat(jdbc.queryForObject("select entered_by from stock_movement where note = 'Broken box'", String.class)).isEqualTo("owner");
    }
    BigDecimal expenses() {
        return analytics.result(com.aaa.myshop.dashboard.Period.of("today", null, null, LocalDate.now(clock))).expenses();
    }

    @Test
    void theSaleFormLooksThingsUp() throws Exception {
        assertThat(page("/sales/new")).doesNotContain("data-name=", "data-product=", "data-balance="); // neither products nor customers
        assertThat(page("/sales/products?q=")).doesNotContain("<option");
        String found = page("/sales/products?q=panj-isla-001-02");
        assertThat(found).contains("value=\"PANJ-ISLA-001\"", "data-code=\"PANJ-ISLA-001-02\"").doesNotContain("PANJ-ISLA-002", "data-cost");
        assertThat(page("/sales/products?q=42 cotton panjabi")).contains("PANJ-ISLA-002").doesNotContain("PANJ-ISLA-001");
        assertThat(page("/sales/products?q=%25")).doesNotContain("<option");
        assertThat(page("/sales/customers?q=KARIM")).contains("Abdul Karim (01711000001)").doesNotContain("Rahima");
        assertThat(page("/sales/new?customer=1")).contains("Abdul Karim (01711000001)").doesNotContain("Rahima");
    }
    String page(String url) throws Exception {
        return mvc.perform(get(url).with(staff())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }
}
