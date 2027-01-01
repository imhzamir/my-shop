package com.aaa.myshop;

import static org.assertj.core.api.Assertions.*;

import com.aaa.myshop.cash.*;
import com.aaa.myshop.cash.CashService.*;
import com.aaa.myshop.customer.CustomerService;
import com.aaa.myshop.dashboard.*;
import com.aaa.myshop.expense.ExpenseService;
import com.aaa.myshop.product.CatalogService;
import com.aaa.myshop.product.CatalogService.ProductInput;
import com.aaa.myshop.purchase.PurchaseService;
import com.aaa.myshop.sale.*;
import com.aaa.myshop.sale.SaleService.*;
import com.aaa.myshop.stock.StockService.Line;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
@Import(TestDatabase.class)
class CashTest {
    @Autowired CashService cash;
    @Autowired SaleService sales;
    @Autowired OnlineOrderService orders;
    @Autowired CustomerService customers;
    @Autowired CatalogService catalog;
    @Autowired PurchaseService purchases;
    @Autowired ExpenseService expenses;
    @Autowired AnalyticsService analytics;
    @Autowired JdbcTemplate jdbc;
    @Autowired Clock clock;
    LocalDate today;
    String shirt;

    @BeforeEach
    void setUp() {
        for (String t : List.of("cash_entry", "cash_count", "cash_book", "stock_movement", "sale_item_batch", "sale_item", "sale", "customer_entry", "customer", "purchase_item", "purchase", "batch", "expense", "product", "supplier", "category")) {
            jdbc.update("delete from " + t);
        }
        today = LocalDate.now(clock);
        shirt = catalog.addProduct(catalog.addCategory("Shirt").getId(), "Islampur Fabrics", new ProductInput("Shirt", "pcs", d("100"), d("0"), true)).getCode();
        purchases.create(today, null, null, List.of(new Line(shirt, d("50"), d("60"))));
    }

    static BigDecimal d(String s) { return new BigDecimal(s); }

    void start(int daysAgo) { cash.start(today.minusDays(daysAgo), Map.of(Wallet.CASH, d("1000"), Wallet.BKASH, d("500"))); }

    Sale sell(LocalDate day, String qty, String received, Buyer buyer, Payment payment) {
        return sales.create(day, buyer, null, received == null ? null : d(received), "staff", List.of(new Line(shirt, d(qty), d("100"))), null, null, payment);
    }

    Sale sell(String qty, Payment payment) { return sell(today, qty, null, new Buyer(null, null, null), payment); }

    void has(Wallet wallet, String amount) {
        assertThat(cash.balances()).filteredOn(p -> p.wallet() == wallet).singleElement().satisfies(p -> assertThat(p.amount()).isEqualByComparingTo(amount));
    }

    DayRow drawer(LocalDate day) { return cash.day(day).getFirst(); }

    @Test
    void nothingIsRecordedBeforeTheBookStarts() {
        Sale old = sell("1", Payment.CASH);
        assertThat(cash.startedOn()).isNull();
        assertThatThrownBy(() -> cash.count(today, Wallet.CASH, d("1"), null)).hasMessage("Start the cash book first.");
        assertThatThrownBy(() -> cash.move(Wallet.CASH, null, d("1"), null)).hasMessage("Start the cash book first.");
        start(0);
        assertThatThrownBy(() -> start(0)).hasMessageContaining("already started");
        sales.cancel(old.getId()); // its money was never in the book
        has(Wallet.CASH, "1000");
        sell(today.minusDays(1), "1", null, new Buyer(null, null, null), Payment.CASH); // the opening balance already has it
        has(Wallet.CASH, "1000");
        assertThat(drawer(today).opening()).isEqualByComparingTo("1000");
        assertThat(drawer(today).in()).isZero();
    }

    @Test
    void everyKindOfMoneyIsRecorded() {
        start(0);
        sell("3", Payment.CASH);
        has(Wallet.CASH, "1300");
        purchases.create(today, null, null, null, List.of(new Line(shirt, d("2"), d("60"))), Wallet.BKASH);
        has(Wallet.BKASH, "380");
        purchases.create(today, "opening stock", null, null, List.of(new Line(shirt, d("2"), d("60"))), Wallet.CASH);
        purchases.create(today, null, null, null, List.of(new Line(shirt, d("2"), d("60"))), null); // nothing was paid
        has(Wallet.CASH, "1300");
        expenses.add(today, "Rent", d("200"), null, null);
        has(Wallet.CASH, "1100");

        // Only what is paid comes in; the due comes in when it is paid.
        Long karim = customers.add("Karim", "01711000001", null).getId();
        sell(today, "2", "50", new Buyer(karim, null, null), Payment.CASH);
        has(Wallet.CASH, "1150");
        customers.pay(karim, today, d("150"), null, "staff", Wallet.NAGAD);
        has(Wallet.NAGAD, "150");
        assertThat(cash.entries(today)).filteredOn(e -> e.kind() == MoneyKind.PAYMENT).singleElement()
                .satisfies(e -> assertThat(e.getLink()).isEqualTo("/customers/" + karim));
        sell(today, "1", "1000", new Buyer(null, null, null), Payment.CASH); // 900 is given back
        has(Wallet.CASH, "1250");
        assertThat(drawer(today).in()).isEqualByComparingTo("450");
        assertThat(drawer(today).out()).isEqualByComparingTo("200");
        assertThat(drawer(today).getClosing()).isEqualByComparingTo("1250");
    }

    @Test
    void oneBillCanBePaidInTwoWays() {
        start(0);
        Sale sale = sell("3", new Payment(Wallet.CASH, Wallet.BKASH, d("120")));
        has(Wallet.CASH, "1180");
        has(Wallet.BKASH, "620");
        assertThat(cash.paid(sale.getId())).extracting(Part::wallet).containsExactlyInAnyOrder(Wallet.CASH, Wallet.BKASH);
        sales.cancel(sale.getId());
        has(Wallet.CASH, "1000");
        has(Wallet.BKASH, "500");
        assertThat(cash.paid(sale.getId())).isEmpty();
        BigDecimal stock = catalog.product(shirt).getStockQty();
        assertThatThrownBy(() -> sell("1", new Payment(Wallet.CASH, Wallet.CASH, d("50")))).hasMessage("Choose two different ways to pay.");
        assertThatThrownBy(() -> sell("1", new Payment(Wallet.CASH, Wallet.BKASH, d("101")))).hasMessage("The second part is more than the bill.");
        assertThat(catalog.product(shirt).getStockQty()).isEqualByComparingTo(stock);
        sell("1", new Payment(Wallet.CASH, Wallet.BKASH, d("100")));
        has(Wallet.CASH, "1000");
        has(Wallet.BKASH, "600");
    }

    @Test
    void cancellingTakesTheMoneyBackOnce() {
        start(0);
        Long purchase = purchases.create(today, null, null, List.of(new Line(shirt, d("2"), d("60")))).getId();
        expenses.add(today, "Rent", d("200"), null, Wallet.CASH);
        has(Wallet.CASH, "680");
        purchases.cancel(purchase);
        has(Wallet.CASH, "800");
        Long rent = jdbc.queryForObject("select max(id) from expense", Long.class);
        expenses.cancel(rent);
        expenses.cancel(rent);
        has(Wallet.CASH, "1000");
        Long karim = customers.add("Karim", "01711000001", null).getId();
        customers.addOldDue(karim, today, d("300"), null, "admin");
        has(Wallet.CASH, "1000");
        customers.pay(karim, today, d("100"), null, "staff");
        has(Wallet.CASH, "1100");
        customers.cancelEntry(karim, jdbc.queryForObject("select id from customer_entry where type = 'PAYMENT'", Long.class));
        has(Wallet.CASH, "1000");
    }

    @Test
    void onlineMoneyComesWithTheAdvanceAndFromTheCourier() {
        start(0);
        Long id = sales.create(today, new Buyer(null, "Nusrat", "01911000001"), null, d("50"), "staff", List.of(new Line(shirt, d("2"), d("100"))), null,
                new Delivery("Facebook", "Mirpur", d("80")), new Payment(Wallet.BKASH, null, null)).getId();
        has(Wallet.BKASH, "550");
        orders.move(id, OrderStatus.PACKED, null, null);
        orders.move(id, OrderStatus.SENT, null, null);
        orders.complete(id, d("60"), Wallet.BANK);
        has(Wallet.BANK, "170"); // 280 less the advance and the courier cost
        orders.reopen(id);
        has(Wallet.BANK, "0");
        has(Wallet.BKASH, "550");
        orders.complete(id, d("60"), Wallet.BANK);
        orders.takeBack(id, d("90"), Wallet.CASH);
        has(Wallet.BANK, "0");
        has(Wallet.BKASH, "500");
        has(Wallet.CASH, "910");
    }

    @Test
    void aCountShowsWhatIsMissingAndGoesOnFromTheRealMoney() {
        start(0);
        sell("2", Payment.CASH);
        BigDecimal profit = analytics.result(Period.of("today", null, null, today)).getNetProfit();
        assertThat(cash.count(today, Wallet.CASH, d("1150"), "Night").getDifference()).isEqualByComparingTo("-50");
        has(Wallet.CASH, "1150");
        assertThat(drawer(today).difference()).isEqualByComparingTo("-50");
        sell("1", Payment.CASH); // after the count
        has(Wallet.CASH, "1250");
        assertThat(cash.count(today, Wallet.CASH, d("1300"), null).getDifference()).isEqualByComparingTo("50"); // found again
        assertThat(drawer(today).difference()).isZero();
        assertThat(cash.count(today, Wallet.CASH, d("1300"), null).getDifference()).isZero();
        assertThat(cash.counts(10)).hasSize(3);
        assertThat(analytics.result(Period.of("today", null, null, today)).getNetProfit().subtract(profit)).isEqualByComparingTo("40"); // only the sale
        assertThatThrownBy(() -> cash.count(today, Wallet.CASH, d("-1"), null)).hasMessageContaining("cannot be negative");
    }

    @Test
    void aCountedDayNeverChanges() {
        start(3);
        LocalDate day = today.minusDays(2);
        Sale sale = sell(day, "2", null, new Buyer(null, null, null), Payment.CASH);
        assertThat(cash.missedCount()).isEqualTo(day);
        cash.count(day, Wallet.CASH, d("1200"), null);
        assertThat(cash.missedCount()).isNull();
        sales.cancel(sale.getId());
        sell(day, "1", null, new Buyer(null, "Rina", null), Payment.CASH); // entered late
        sell(day, "1", null, new Buyer(null, null, null), new Payment(Wallet.BKASH, null, null)); // bKash was not counted
        assertThat(drawer(day).getClosing()).isEqualByComparingTo("1200");
        assertThat(drawer(today).out()).isEqualByComparingTo("200");
        assertThat(drawer(today).in()).isEqualByComparingTo("100");
        assertThat(cash.entries(today)).extracting(Entry::note).anySatisfy(n -> assertThat(n).startsWith("Rina, dated "));
        assertThat(cash.day(day).get(1).in()).isEqualByComparingTo("100");
        sell(today.minusDays(1), "1", null, new Buyer(null, null, null), Payment.CASH);
        assertThat(cash.missedCount()).isEqualTo(today.minusDays(1));
        cash.count(today, Wallet.CASH, d("1200"), null);
        assertThat(cash.missedCount()).isNull();
    }

    @Test
    void movedMoneyIsNeitherExpenseNorProfit() {
        start(0);
        cash.move(Wallet.CASH, Wallet.BANK, d("300"), "Deposit");
        has(Wallet.CASH, "700");
        has(Wallet.BANK, "300");
        cash.move(Wallet.CASH, null, d("200"), null);
        cash.move(null, Wallet.NAGAD, d("70"), null);
        has(Wallet.CASH, "500");
        has(Wallet.NAGAD, "70");
        assertThat(analytics.result(Period.of("today", null, null, today)).getNetProfit()).isZero();
        assertThatThrownBy(() -> cash.move(null, null, d("1"), null)).hasMessageContaining("two different");
        assertThatThrownBy(() -> cash.move(Wallet.CASH, Wallet.CASH, d("1"), null)).hasMessageContaining("two different");
        Entry moved = cash.entries(today).stream().filter(e -> e.kind() == MoneyKind.TRANSFER).findFirst().orElseThrow();
        assertThat(moved.open()).isTrue();
        cash.cancelMove(moved.ref());
        cash.cancelMove(moved.ref());
        has(Wallet.CASH, "800");
        has(Wallet.BANK, "0");
        assertThat(cash.entries(today)).filteredOn(e -> e.kind() == MoneyKind.TRANSFER).hasSize(4).noneMatch(Entry::open);
    }
}
