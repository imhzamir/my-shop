package com.aaa.myshop;

import static org.assertj.core.api.Assertions.*;

import com.aaa.myshop.common.BusinessException;
import com.aaa.myshop.customer.*;
import com.aaa.myshop.customer.CustomerService.*;
import com.aaa.myshop.dashboard.AnalyticsService;
import com.aaa.myshop.dashboard.Period;
import com.aaa.myshop.product.CatalogService;
import com.aaa.myshop.product.CatalogService.ProductInput;
import com.aaa.myshop.purchase.PurchaseService;
import com.aaa.myshop.sale.*;
import com.aaa.myshop.sale.SaleService.Buyer;
import com.aaa.myshop.stock.StockService.Line;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
@Import(TestDatabase.class)
class DuesTest {
    @Autowired CustomerService customers;
    @Autowired CustomerRepository repository;
    @Autowired SaleService sales;
    @Autowired CatalogService catalog;
    @Autowired PurchaseService purchases;
    @Autowired AnalyticsService analytics;
    @Autowired JdbcTemplate jdbc;
    @Autowired Clock clock;
    LocalDate today;
    String rice;

    @BeforeEach
    void setUp() {
        for (String t : List.of("cash_entry", "cash_count", "cash_book", "stock_movement", "sale_item_batch", "sale_item", "sale", "customer_entry", "customer", "purchase_item", "purchase", "batch", "product", "supplier", "category", "expense")) {
            jdbc.update("delete from " + t);
        }
        today = LocalDate.now(clock);
        rice = catalog.addProduct(catalog.addCategory("Rice", "RICE").getId(), "Karwan Bazar",
                new ProductInput("Miniket", "kg", d("100"), d("0"), true)).getCode();
        purchases.create(today.minusDays(200), null, null, List.of(new Line(rice, d("1000"), d("60"))));
    }

    static BigDecimal d(String s) { return new BigDecimal(s); }

    /** Sells qty kg at 100 taka. */
    Sale sell(LocalDate day, Buyer buyer, String qty, String received) {
        return sales.create(day, buyer, null, received == null ? null : d(received), "staff", List.of(new Line(rice, d(qty), d("100"))));
    }

    Account account(Long id) {
        return customers.accounts().stream().filter(a -> a.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void partPaidSaleOpensAnAccountAndPaymentsReduceIt() {
        Sale s = sell(today, new Buyer(null, "Karim", "+880 1711-000001"), "5", "200");
        Long id = s.getCustomer().getId();
        assertThat(s.getOnCredit()).isEqualByComparingTo("300");
        assertThat(customers.get(id).getPhone()).isEqualTo("01711000001");
        customers.pay(id, null, d("120.50"), null, "staff");
        assertThat(customers.balance(id)).isEqualByComparingTo("179.50");
        assertThatThrownBy(() -> customers.pay(id, null, d("179.51"), null, "staff")).hasMessageContaining("owes only ৳179.50");
        assertThat(customers.ledger(id)).extracting(LedgerRow::kind).containsExactly("SALE", "PAYMENT");
        assertThat(customers.ledger(id).getLast().balance()).isEqualByComparingTo("179.50");
    }

    @Test
    void paidSalesNeedNoCustomerAndChangeIsNotAPrepayment() {
        assertThat(sell(today, new Buyer(null, null, null), "1", null).getOnCredit()).isZero();
        Sale s = sell(today, new Buyer(null, "Walk in", null), "1", "500");
        assertThat(s.getPaidAmount()).isEqualByComparingTo("100");
        assertThat(s.getCustomerName()).isEqualTo("Walk in");
        assertThat(repository.count()).isZero();
    }

    @Test
    void creditWithoutACustomerSavesNothing() {
        assertThatThrownBy(() -> sell(today, new Buyer(null, " ", null), "1", "0")).hasMessageContaining("Choose or enter a customer");
        assertThat(catalog.product(rice).getStockQty()).isEqualByComparingTo("1000");
        assertThat(jdbc.queryForObject("select count(*) from sale", Long.class)).isZero();
    }

    @Test
    void theSamePersonIsNotAddedTwice() {
        Long id = sell(today, new Buyer(null, "Karim", "01711000001"), "1", "0").getCustomer().getId();
        assertThat(sell(today, new Buyer(null, "karim", "০১৭১১-০০০০০১"), "1", "0").getCustomer().getId()).isEqualTo(id);
        assertThat(sell(today, new Buyer(id, "ignored", null), "1", "0").getCustomer().getId()).isEqualTo(id);
        assertThatThrownBy(() -> sell(today, new Buyer(null, "Rahim", "01711000001"), "1", "0")).hasMessageContaining("belongs to Karim");
        assertThatThrownBy(() -> sell(today, new Buyer(null, "Karim", null), "1", "0")).hasMessageContaining("already a customer");
        assertThat(customers.balance(id)).isEqualByComparingTo("300");
    }

    @Test
    void cancellingABillOrPaymentPutsTheBalanceRight() {
        Sale s = sell(today, new Buyer(null, "Karim", null), "5", "0");
        Long id = s.getCustomer().getId();
        customers.pay(id, null, d("200"), null, "staff");
        Long payment = customers.ledger(id).getLast().ref();
        sales.cancel(s.getId());
        assertThat(customers.balance(id)).isEqualByComparingTo("-200");
        assertThat(account(id).isOwing()).isFalse();
        customers.cancelEntry(id, payment);
        assertThat(customers.balance(id)).isZero();
        assertThatThrownBy(() -> customers.cancelEntry(id, payment)).isInstanceOf(BusinessException.class);
    }

    @Test
    void ageCountsFromTheOldestUnpaidCharge() {
        Long id = customers.add("Karim", null, null).getId();
        customers.addOldDue(id, today.minusDays(100), d("300"), null, "admin");
        sell(today.minusDays(40), new Buyer(id, null, null), "2", "0");
        sell(today.minusDays(5), new Buyer(id, null, null), "1", "0");
        assertThat(account(id).days()).isEqualTo(100);
        customers.pay(id, today.minusDays(2), d("300"), null, "staff"); // clears the old due exactly
        assertThat(account(id).days()).isEqualTo(40);
        assertThat(customers.isLate(account(id))).isTrue();
        customers.pay(id, null, d("250"), null, "staff");
        assertThat(account(id).days()).isEqualTo(5);
        assertThat(customers.isLate(account(id))).isFalse();
        customers.pay(id, null, d("50"), null, "staff");
        assertThat(account(id).since()).isNull();
    }

    @Test
    void duesDoNotChangeProfit() {
        Long id = customers.add("Karim", null, null).getId();
        customers.addOldDue(id, today, d("1000"), null, "admin");
        sell(today, new Buyer(id, null, null), "5", "100");
        customers.pay(id, today, d("700"), null, "staff");
        AnalyticsService.Result r = analytics.result(Period.of("today", null, null, today));
        assertThat(r.revenue()).isEqualByComparingTo("500");
        assertThat(r.getNetProfit()).isEqualByComparingTo("200");
        DueFlow flow = customers.flow(today, today);
        assertThat(flow.given()).isEqualByComparingTo("400");
        assertThat(flow.collected()).isEqualByComparingTo("700");
    }

    @Test
    void twoPaymentsAtOnceCannotOverpay() throws Exception {
        Long id = customers.add("Karim", null, null).getId();
        customers.addOldDue(id, today, d("100"), null, "admin");
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> pay = () -> {
                try {
                    customers.pay(id, null, d("100"), null, "staff");
                    return true;
                } catch (BusinessException e) {
                    return false;
                }
            };
            List<Future<Boolean>> results = pool.invokeAll(List.of(pay, pay));
            assertThat(List.of(results.get(0).get(), results.get(1).get())).containsExactlyInAnyOrder(true, false);
        }
        assertThat(customers.balance(id)).isZero();
    }
}
