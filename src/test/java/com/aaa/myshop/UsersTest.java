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
    @Autowired Clock clock;

    static RequestPostProcessor staff() {
        return user("staff").roles("STAFF");
    }

    MockHttpSession login(String name, String password) throws Exception {
        return (MockHttpSession) mvc.perform(formLogin().user(name).password(password))
                .andExpect(authenticated()).andReturn().getRequest().getSession();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/reports", "/reports/products.csv?from=2026-01-01&to=2026-12-31", "/purchases", "/purchases/1",
            "/purchases/new", "/products/new", "/products/RICE-00001/edit", "/categories", "/adjustments", "/expenses",
            "/settings", "/suppliers", "/suppliers/1", "/batches", "/users", "/users/1", "/anything-added-later"})
    void staffCannotOpen(String url) throws Exception {
        mvc.perform(get(url).with(staff())).andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/sales/1/cancel", "/purchases", "/purchases/1/cancel", "/products", "/products/RICE-00001/edit",
            "/categories", "/categories/1", "/categories/1/delete", "/adjustments", "/expenses", "/expenses/1/delete",
            "/settings", "/suppliers", "/suppliers/1", "/batches/1/price", "/batches/1/cost", "/users", "/users/1", "/users/1/password", "/customers", "/customers/1", "/customers/1/old-dues",
            "/customers/1/entries/1/cancel"})
    void staffCannotPost(String url) throws Exception {
        mvc.perform(post(url).with(staff()).with(csrf())).andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/sales", "/sales/1", "/sales/new", "/products", "/products/RICE-00001",
            "/products/RICE-00001/qr.svg", "/products/PANJ-00001", "/labels", "/labels?code=PANJ-00001", "/account", "/customers", "/customers/1"})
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
                        .param("lines[0].code", "SNK-00003").param("lines[0].quantity", "1").param("lines[0].price", "850"))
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
    @ValueSource(strings = {"/login?logout", "/login?expired", "/login?error"})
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
}
