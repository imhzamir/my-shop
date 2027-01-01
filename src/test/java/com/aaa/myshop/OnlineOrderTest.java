package com.aaa.myshop;

import static org.assertj.core.api.Assertions.*;

import com.aaa.myshop.customer.CustomerService;
import com.aaa.myshop.dashboard.*;
import com.aaa.myshop.dashboard.AnalyticsService.*;
import com.aaa.myshop.product.CatalogService;
import com.aaa.myshop.product.CatalogService.ProductInput;
import com.aaa.myshop.purchase.PurchaseService;
import com.aaa.myshop.sale.*;
import com.aaa.myshop.sale.SaleService.*;
import com.aaa.myshop.stock.StockService.Line;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
@Import(TestDatabase.class)
class OnlineOrderTest {
    @Autowired SaleService sales;
    @Autowired OnlineOrderService orders;
    @Autowired CustomerService customers;
    @Autowired CatalogService catalog;
    @Autowired PurchaseService purchases;
    @Autowired AnalyticsService analytics;
    @Autowired JdbcTemplate jdbc;
    @Autowired Clock clock;
    LocalDate today;
    Period period;
    String shirt;

    @BeforeEach
    void setUp() {
        for (String t : List.of("cash_entry", "cash_count", "cash_book", "stock_movement", "sale_item_batch", "sale_item", "sale", "customer_entry", "customer", "purchase_item", "purchase", "batch", "expense", "product", "supplier", "category")) {
            jdbc.update("delete from " + t);
        }
        today = LocalDate.now(clock);
        period = Period.of("today", null, null, today);
        shirt = catalog.addProduct(catalog.addCategory("Shirt").getId(), "Islampur Fabrics", new ProductInput("Shirt", "pcs", d("100"), d("0"), true)).getCode();
        purchases.create(today, null, null, List.of(new Line(shirt, d("10"), d("60"))));
    }

    static BigDecimal d(String s) { return new BigDecimal(s); }

    Sale order(Buyer buyer, String qty, String advance, Delivery delivery) {
        return sales.create(today, buyer, null, advance == null ? null : d(advance), "staff", List.of(new Line(shirt, d(qty), d("100"))), 10, delivery);
    }

    /** qty shirts at 100 taka each, and 80 taka for delivery. */
    Long order(String qty, String advance) {
        return order(new Buyer(null, "Nusrat", "01911-000001"), qty, advance, new Delivery("Facebook", "Mirpur 10", d("80"))).getId();
    }

    Sale send(Long id) {
        orders.move(id, OrderStatus.PACKED, null, null);
        orders.move(id, OrderStatus.SENT, "Pathao", "P-1");
        return sales.bill(id);
    }

    BigDecimal stock() { return catalog.product(shirt).getStockQty(); }

    @Test
    void storeAndOnlineShareOneStock() {
        order("7", null);
        assertThat(stock()).isEqualByComparingTo("3");
        assertThatThrownBy(() -> sales.createPaid(today, null, null, null, "staff", List.of(new Line(shirt, d("4"), d("100"))))).hasMessageContaining("3");
        assertThatThrownBy(() -> order("4", null)).hasMessageContaining("3");
        sales.createPaid(today, null, null, null, "staff", List.of(new Line(shirt, d("3"), d("100"))));
        assertThat(stock()).isZero();
        assertThat(analytics.byDetail(period, Detail.CHANNEL)).extracting(Performance::name).containsExactly("Online", "Store");
    }

    @Test
    void theCourierCollectsTheRestAndItIsNobodysDue() {
        Long id = order("2", "50");
        assertThat(sales.bill(id).getToCollect()).isEqualByComparingTo("230");
        assertThat(sales.bill(id).getBillTotal()).isEqualByComparingTo("280");
        assertThat(sales.bill(id).getOnCredit()).isZero();
        assertThat(sales.bill(id).getCustomerPhone()).isEqualTo("01911000001");
        assertThat(customers.accounts()).isEmpty();
        assertThat(customers.flow(today, today).given()).isZero();

        // Also for a customer with an account, whose phone and address are used when none is typed.
        Long karim = customers.add("Karim", "01711000001", "Road 1").getId();
        Sale known = order(new Buyer(karim, "Karim (01711000001)", null), "1", null, new Delivery("Phone", " ", null));
        assertThat(known.getAddress()).isEqualTo("Road 1");
        assertThat(known.getCustomerName()).isEqualTo("Karim");
        assertThat(known.getToCollect()).isEqualByComparingTo("100");
        assertThat(order(new Buyer(karim, "Karim", "01811000009"), "1", null, new Delivery("Phone", "Office", null)).getCustomerPhone()).isEqualTo("01811000009");
        assertThat(customers.balance(karim)).isZero();
        assertThat(customers.ledger(karim)).isEmpty();
        assertThat(customers.get(karim).getPhone()).isEqualTo("01711000001");
    }

    @Test
    void anOrderNeedsSomeoneToDeliverTo() {
        Delivery delivery = new Delivery("Facebook", "Mirpur 10", d("80"));
        assertThatThrownBy(() -> order(new Buyer(null, " ", "01911000001"), "1", null, delivery)).hasMessage("Customer name is required.");
        assertThatThrownBy(() -> order(new Buyer(null, "Nusrat", null), "1", null, delivery)).hasMessage("Phone is required.");
        assertThatThrownBy(() -> order(new Buyer(null, "Nusrat", "01911000001"), "1", null, new Delivery("Facebook", "", null))).hasMessage("Address is required.");
        assertThatThrownBy(() -> order(new Buyer(null, "Nusrat", "01911000001"), "1", null, new Delivery("Radio", "Mirpur", null))).hasMessageContaining("came from");
        assertThatThrownBy(() -> order("1", "181")).hasMessage("The advance is more than the bill.");
        assertThat(order("1", "180")).isNotNull();
        assertThat(stock()).isEqualByComparingTo("9");
    }

    @Test
    void staffDiscountLimitIgnoresTheDelivery() {
        Buyer buyer = new Buyer(null, "Nusrat", "01911000001");
        assertThatThrownBy(() -> sales.create(today, buyer, d("11"), null, "staff", List.of(new Line(shirt, d("1"), d("100"))), 10,
                new Delivery("Facebook", "Mirpur", d("80")))).hasMessageContaining("at most 10%");
    }

    @Test
    void aCompletedOrderCountsItsDelivery() {
        Long id = order("2", null);
        assertThat(analytics.result(period).getNetProfit()).isEqualByComparingTo("80"); // 200 less 120; no delivery yet
        assertThatThrownBy(() -> orders.complete(id, d("60"))).hasMessageContaining("Only an order that was sent");
        send(id);
        assertThatThrownBy(() -> orders.complete(id, null)).hasMessage("Courier cost is required.");
        orders.complete(id, d("60"));
        Result result = analytics.result(period);
        assertThat(result.revenue()).isEqualByComparingTo("200");
        assertThat(result.delivery()).isEqualByComparingTo("20");
        assertThat(result.getNetProfit()).isEqualByComparingTo("100");
        assertThat(analytics.trend(period).getFirst().profit()).isEqualByComparingTo("100");
        assertThat(sales.bill(id).getToCollect()).isZero();
        assertThat(orders.open()).isEmpty();
        assertThatThrownBy(() -> orders.complete(id, d("60"))).hasMessageContaining("is completed");

        orders.reopen(id);
        assertThat(analytics.result(period).delivery()).isZero();
        assertThat(sales.bill(id).getToCollect()).isEqualByComparingTo("280");
        assertThatThrownBy(() -> orders.reopen(id)).hasMessageContaining("not completed");
    }

    @Test
    void aReturnPutsGoodsBackAndKeepsTheCourierCostAsALoss() {
        Long id = order("2", null);
        assertThatThrownBy(() -> orders.takeBack(id, d("90"))).hasMessageContaining("Cancel it instead");
        send(id);
        assertThatThrownBy(() -> sales.cancel(id)).hasMessageContaining("Use Returned");
        orders.takeBack(id, d("90"));
        assertThat(stock()).isEqualByComparingTo("10");
        Result result = analytics.result(period);
        assertThat(result.revenue()).isZero();
        assertThat(result.sales()).isZero();
        assertThat(result.delivery()).isEqualByComparingTo("-90");
        assertThat(analytics.trend(period).getFirst().profit()).isEqualByComparingTo("-90");
        assertThatThrownBy(() -> orders.takeBack(id, d("90"))).hasMessageContaining("already returned");
        assertThatThrownBy(() -> sales.cancel(id)).hasMessageContaining("already cancelled");

        Long paid = order("1", null); // returned after its money came
        send(paid);
        orders.complete(paid, d("60"));
        orders.takeBack(paid, d("70"));
        assertThat(analytics.result(period).delivery()).isEqualByComparingTo("-160");
        assertThat(stock()).isEqualByComparingTo("10");
    }

    @Test
    void stepsGoOneAtATimeAndCanBeCorrected() {
        Long id = order("1", null);
        assertThatThrownBy(() -> orders.move(id, OrderStatus.SENT, null, null)).hasMessageContaining("is now new");
        Sale sent = send(id);
        assertThat(sent.getCourier()).isEqualTo("Pathao");
        assertThat(sent.getTrackingNumber()).isEqualTo("P-1");
        assertThatThrownBy(() -> orders.move(id, OrderStatus.SENT, null, null)).hasMessageContaining("is now sent");
        orders.move(id, OrderStatus.DELIVERED, null, null);
        assertThatThrownBy(() -> orders.move(id, OrderStatus.COMPLETED, null, null)).hasMessageContaining("is now delivered");
        orders.move(id, OrderStatus.SENT, null, null);
        assertThat(sales.bill(id).getCourier()).isEqualTo("Pathao");
        orders.move(id, OrderStatus.PACKED, null, null);
        sales.cancel(id); // not sent after all
        assertThat(stock()).isEqualByComparingTo("10");
        assertThat(orders.open()).isEmpty();
        assertThatThrownBy(() -> orders.move(id, OrderStatus.NEW, null, null)).hasMessageContaining("is cancelled");
    }

    @Test
    void aParcelIsLateAfterSevenDays() {
        Long id = order("1", null);
        send(id);
        jdbc.update("update sale set sent_on = ?", today.minusDays(7));
        assertThat(orders.isLate(orders.open().getFirst())).isFalse();
        jdbc.update("update sale set sent_on = ?", today.minusDays(8));
        assertThat(orders.isLate(orders.open().getFirst())).isTrue();
        orders.move(id, OrderStatus.DELIVERED, null, null);
        assertThat(orders.isLate(orders.open().getFirst())).isFalse();
    }
}
