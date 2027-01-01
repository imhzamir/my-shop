package com.aaa.myshop;

import static org.assertj.core.api.Assertions.*;

import com.aaa.myshop.common.BusinessException;
import com.aaa.myshop.dashboard.*;
import com.aaa.myshop.dashboard.AnalyticsService.Detail;
import com.aaa.myshop.pricing.*;
import com.aaa.myshop.product.*;
import com.aaa.myshop.product.CatalogService.ProductInput;
import com.aaa.myshop.purchase.*;
import com.aaa.myshop.sale.*;
import com.aaa.myshop.stock.*;
import com.aaa.myshop.stock.BatchService.Row;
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
class BatchTest {
    @Autowired CatalogService catalog;
    @Autowired PurchaseService purchases;
    @Autowired SaleService sales;
    @Autowired StockService stock;
    @Autowired BatchService batches;
    @Autowired AnalyticsService analytics;
    @Autowired com.aaa.myshop.supplier.SupplierService suppliers;
    @Autowired PricingService pricing;
    @Autowired JdbcTemplate jdbc;
    @Autowired Clock clock;
    LocalDate today;
    Long category;
    String p;

    @BeforeEach
    void setUp() {
        for (String t : List.of("cash_entry", "cash_count", "cash_book", "stock_movement", "sale_item_batch", "sale_item", "sale", "customer_entry", "customer",
                "purchase_item", "purchase", "batch", "expense", "product", "supplier", "category")) {
            jdbc.update("delete from " + t);
        }
        today = LocalDate.now(clock);
        category = catalog.addCategory("Panjabi", "PANJ").getId();
        p = catalog.addProduct(category, "Islampur Fabrics", input("Cotton panjabi", null, null, null)).getCode();
    }

    static BigDecimal d(String s) { return new BigDecimal(s); }
    static ProductInput input(String name, String size, String color, Origin origin) {
        return new ProductInput(name, "pcs", d("800"), d("0"), true, size, color, null, origin);
    }
    Purchase buy(int daysAgo, String qty, String cost) {
        return purchases.create(today.minusDays(daysAgo), "Islampur Fabrics", null, List.of(new Line(p, d(qty), d(cost))));
    }
    Sale sell(String... codeAndQty) {
        List<Line> lines = new java.util.ArrayList<>();
        for (int i = 0; i < codeAndQty.length; i += 2) {
            lines.add(new Line(codeAndQty[i], d(codeAndQty[i + 1]), d("800")));
        }
        return sales.createPaid(today, null, null, null, "staff", lines);
    }
    Row batch(String number) {
        return batches.ofProduct(catalog.product(p).getId()).stream().filter(b -> b.number().equals(number)).findFirst().orElseThrow();
    }
    /** The product's totals must always equal its batches. */
    void totalsMatch() {
        assertThat(jdbc.queryForObject("""
                select count(*) from product p where p.stock_qty <> (select coalesce(sum(b.stock_qty), 0) from batch b where b.product_id = p.id)
                   or (p.stock_qty > 0 and abs(p.stock_qty * p.avg_cost - (select sum(b.stock_qty * b.unit_cost) from batch b where b.product_id = p.id)) > 0.01)""",
                Integer.class)).isZero();
    }

    @Test
    void aScannedBatchGivesItsOwnProfit() {
        buy(90, "10", "500");
        buy(10, "10", "600");
        assertThat(sell(p + "-01", "1").getProfit()).isEqualByComparingTo("300");
        assertThat(sell(p + "-02", "1").getProfit()).isEqualByComparingTo("200");
        assertThat(batch("02").left()).isEqualByComparingTo("9");
        assertThat(batch("02").getProfit()).isEqualByComparingTo("200");
        assertThat(batch("02").supplier()).isEqualTo("Islampur Fabrics");
        assertThatThrownBy(() -> sell(p + "-07", "1")).hasMessageContaining("no batch 07");
        assertThatThrownBy(() -> sell(p + "-02", "10")).hasMessageContaining("batch 02").hasMessageContaining("9 pcs left");
        totalsMatch();
    }

    @Test
    void withoutABatchTheOldestGoesFirstEvenIfEnteredLater() {
        buy(10, "5", "600");
        buy(90, "3", "500"); // entered second, but older
        Sale s = sell(p, "4");
        assertThat(s.getCostTotal()).isEqualByComparingTo("2100"); // 3 x 500 + 1 x 600
        assertThat(batch("02").left()).isZero();
        assertThat(batch("01").left()).isEqualByComparingTo("4");
        sales.cancel(s.getId());
        assertThat(batch("02").left()).isEqualByComparingTo("3");
        assertThat(batch("01").left()).isEqualByComparingTo("5");
        assertThat(batch("01").sold()).isZero();
        totalsMatch();
    }

    @Test
    void oneBillCanMixABatchAndTheProductCode() {
        buy(90, "2", "500");
        buy(10, "2", "600");
        Sale s = sell(p, "2", p + "-01", "1"); // the scanned piece is kept for its own line
        assertThat(s.getCostTotal()).isEqualByComparingTo("1600"); // 500 + 600 and 500
        assertThat(jdbc.queryForList("select balance from stock_movement where type = 'SALE' order by id", BigDecimal.class))
                .usingElementComparator(BigDecimal::compareTo).containsExactly(d("2"), d("1"));
        assertThatThrownBy(() -> sell(p, "1", p + "-02", "1")).hasMessageContaining("Not enough stock");
        totalsMatch();
    }

    @Test
    void purchaseIsCancelledOnlyWhileItsOwnBatchIsUntouched() {
        buy(90, "5", "500");
        Purchase second = buy(1, "5", "600");
        Sale s = sell(p, "1"); // comes from the first batch
        Purchase third = buy(1, "5", "700");
        purchases.cancel(second.getId());
        assertThat(catalog.product(p).getStockQty()).isEqualByComparingTo("9");
        assertThat(batches.ofProduct(catalog.product(p).getId())).extracting(Row::number).containsExactly("03", "01");
        sell(p + "-03", "1");
        stock.adjust(p + "-01", d("1"), false, "Lost");
        stock.adjust(p + "-03", d("1"), true, "Count correction"); // full again, but one piece was sold
        assertThatThrownBy(() -> purchases.cancel(third.getId())).hasMessageContaining("has moved");
        sales.cancel(s.getId());
        totalsMatch();
        buy(0, "1", "1");
        assertThat(batch("04").number()).isEqualTo("04"); // 02 is never used again
    }

    @Test
    void batchPriceIsOptionalAndFollowsTheProduct() {
        purchases.create(today, null, null, List.of(new Line(p, d("1"), d("500"), d("800"))));
        purchases.create(today, null, null, List.of(new Line(p, d("1"), d("600"), d("950"))));
        assertThat(batch("01").ownPrice()).isNull();
        assertThat(batch("02").price()).isEqualByComparingTo("950");
        assertThat(analytics.stock().atSalePrice()).isEqualByComparingTo("1750");
        batches.setPrice(batch("02").id(), null);
        assertThat(batch("02").price()).isEqualByComparingTo("800");
        assertThatThrownBy(() -> batches.setPrice(batch("02").id(), d("-1"))).isInstanceOf(BusinessException.class);
    }

    @Test
    void adjustmentsUseTheCostOfTheirBatch() {
        buy(90, "2", "500");
        buy(10, "2", "600");
        stock.adjust(p + "-02", d("1"), false, "Damaged");
        stock.adjust(p, d("1"), false, "Lost");
        assertThat(analytics.result(Period.of("today", null, null, today)).stockLoss()).isEqualByComparingTo("1100");
        String empty = catalog.addProduct(category, "Islampur Fabrics", input("Silk panjabi", null, null, null)).getCode();
        // Goods that were never bought have no cost, so they may not come in this way.
        assertThatThrownBy(() -> stock.adjust(empty, d("2"), true, "new")).hasMessageContaining("New purchase");
        assertThatThrownBy(() -> stock.adjust(p, d("3"), true, "new")).hasMessageContaining("only 2 pcs");
        assertThat(catalog.product(empty).getStockQty()).isZero();
        stock.adjust(p + "-02", d("1"), true, "Found again");
        assertThat(analytics.result(Period.of("today", null, null, today)).stockLoss()).isEqualByComparingTo("500");
        totalsMatch();
    }

    @Test
    void sizesAndColoursMakeSeparateProductsWithoutCopies() {
        List<Product> added = catalog.addProducts(category, "Islampur Fabrics", input("Kurta", "m, L,xl, M", "white, BLUE", Origin.LOCAL));
        assertThat(added).extracting(Product::getName).containsExactly("Kurta, White, M", "Kurta, White, L", "Kurta, White, XL",
                "Kurta, Blue, M", "Kurta, Blue, L", "Kurta, Blue, XL");
        assertThatThrownBy(() -> catalog.addProducts(category, "Islampur Fabrics", input("kurta", "XXL, L", "White", Origin.LOCAL)))
                .hasMessageContaining("already exists as " + added.get(1).getCode());
        assertThat(catalog.search("kurta")).hasSize(6); // XXL was not added on its own
        assertThat(catalog.addProduct(category, "Islampur Fabrics", input("Kurta", "L", "White", Origin.FOREIGN)).getOrigin()).isEqualTo(Origin.FOREIGN);
        assertThatThrownBy(() -> catalog.updateProduct(added.get(0).getCode(), input("Kurta", "L", "White", Origin.LOCAL)))
                .hasMessageContaining("already exists");
    }

    @Test
    void salesAreGroupedByEachDetail() {
        p = catalog.addProduct(category, "Islampur Fabrics", input("Kurta", "L", "White", Origin.LOCAL)).getCode();
        buy(1, "5", "500");
        sell(p, "2");
        Period period = Period.of("today", null, null, today);
        assertThat(analytics.byDetail(period, Detail.SIZE)).singleElement().satisfies(x -> {
            assertThat(x.name()).isEqualTo("L");
            assertThat(x.getProfit()).isEqualByComparingTo("600");
        });
        assertThat(analytics.byDetail(period, Detail.ORIGIN).getFirst().name()).isEqualTo("Local");
        assertThat(analytics.byDetail(period, Detail.BRAND).getFirst().name()).isEqualTo("Not set");
    }

    @Test
    void salesFromBeforeBatchesCanStillBeCancelled() {
        buy(5, "3", "500");
        Sale s = sell(p, "2");
        jdbc.update("delete from sale_item_batch");
        sales.cancel(s.getId());
        assertThat(catalog.product(p).getStockQty()).isEqualByComparingTo("3");
        totalsMatch();
    }

    @Test
    void twoSalesAtOnceCannotSellTheSamePiece() throws Exception {
        buy(1, "1", "500");
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> sale = () -> {
                try {
                    sell(p + "-01", "1");
                    return true;
                } catch (BusinessException e) {
                    return false;
                }
            };
            List<Future<Boolean>> results = pool.invokeAll(List.of(sale, sale));
            assertThat(List.of(results.get(0).get(), results.get(1).get())).containsExactlyInAnyOrder(true, false);
        }
        totalsMatch();
    }

    @Test
    void everyPurchaseEntryGetsTheCodeShownBeforehand() {
        java.util.Set<String> codes = new java.util.HashSet<>();
        for (int i = 0; i < 3; i++) {
            String promised = catalog.product(p).getNextBatchCode();
            assertThat(buy(0, "1", "500").getItems().getFirst().getBatch().getCode()).isEqualTo(promised);
            assertThat(codes.add(promised)).isTrue();
        }
    }

    @Test
    void purchasesBuildUpTheirSuppliersRecord() {
        // A product from before suppliers were needed: its supplier is first named on the purchase.
        jdbc.update("update product set supplier_id = null");
        jdbc.update("delete from supplier");
        Purchase first = purchases.create(today, "Islampur Fabrics", "+880 1711-000009", null, List.of(new Line(p, d("4"), d("500"))));
        purchases.create(today, " islampur fabrics ", null, List.of(new Line(p, d("2"), d("600"))));
        Purchase wrong = purchases.create(today, "Islampur Fabrics", null, List.of(new Line(p, d("1"), d("9"))));
        purchases.cancel(wrong.getId());
        purchases.create(today, "Opening stock", null, List.of(new Line(p, d("1"), d("1"))));
        purchases.create(today, null, null, List.of(new Line(p, d("1"), d("1"))));
        sell(p + "-01", "1");
        Long id = first.getSupplierId();
        assertThat(suppliers.summaries()).singleElement().satisfies(s -> {
            assertThat(s.phone()).isEqualTo("01711000009");
            assertThat(s.purchases()).isEqualTo(2);
            assertThat(s.bought()).isEqualByComparingTo("3200");
            assertThat(s.inStock()).isEqualByComparingTo("2700");
            assertThat(s.profit()).isEqualByComparingTo("300");
        });
        assertThat(suppliers.bills(id)).hasSize(3);
        assertThat(suppliers.items(id)).singleElement().satisfies(i -> {
            assertThat(i.lowest()).isEqualByComparingTo("500");
            assertThat(i.latest()).isEqualByComparingTo("600");
        });
    }

    @Test
    void renamingASupplierReachesItsPurchases() {
        Long id = buy(0, "1", "500").getSupplierId();
        suppliers.add(new com.aaa.myshop.supplier.SupplierService.Details("Other", null, null, null, null));
        suppliers.update(id, new com.aaa.myshop.supplier.SupplierService.Details("Islampur Textiles", "Mr Rahim", null, "Dhaka", null));
        assertThat(batch("01").supplier()).isEqualTo("Islampur Textiles");
        assertThat(jdbc.queryForObject("select supplier from purchase", String.class)).isEqualTo("Islampur Textiles");
        assertThatThrownBy(() -> suppliers.update(id, new com.aaa.myshop.supplier.SupplierService.Details("OTHER", null, null, null, null)))
                .hasMessageContaining("already a supplier");
    }

    @Test
    void fixedCostIsPartOfTheCostPriceButNotOfTheSuppliersBill() {
        Purchase bill = purchases.create(today, "Islampur Fabrics", null, List.of(new Line(p, d("10"), d("500"), d("676"), d("20"))));
        assertThat(bill.getTotal()).isEqualByComparingTo("5000");
        assertThat(batch("01").cost()).isEqualByComparingTo("520");
        assertThat(batch("01").getBuyingPrice()).isEqualByComparingTo("500");
        assertThat(suppliers.items(bill.getSupplierId()).getFirst().latest()).isEqualByComparingTo("500");
        Sale s = sales.createPaid(today, null, null, null, "staff", List.of(new Line(p, d("1"), d("676"))));
        assertThat(s.getProfit()).isEqualByComparingTo("156");
        sales.cancel(s.getId());
        purchases.cancel(bill.getId());
        assertThat(jdbc.queryForObject("select sum(amount) from stock_movement", BigDecimal.class)).isZero();
        totalsMatch();
    }

    @Test
    void pricingRule() {
        assertThat(Pricing.salePrice(d("500"), d("30"))).isEqualByComparingTo("650");
        assertThat(Pricing.salePrice(d("520.50"), d("30"))).isEqualByComparingTo("677");
        assertThat(pricing.get().getProfitPercent()).isEqualByComparingTo("30");
        assertThatThrownBy(() -> pricing.change(d("-1"), d("30"))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> pricing.change(d("0"), d("1001"))).hasMessageContaining("1000%");
    }

    @Test
    void secretCodeMatchesTheSpreadsheetAndKeepsEveryDigit() {
        java.util.Map.of("5", "KPB", "50", "KPQB", "500", "KPQBQD", "1250", "MPXBKQ", "9876", "YPHBTN", "12509", "MPXZKQY",
                "125034", "MXKBQRA", "544.44", "KPABAD").forEach((cost, code) -> assertThat(SecretCode.of(d(cost))).as(cost).isEqualTo(code));
        assertThat(SecretCode.of(d("0"))).isEmpty();
    }

    /** As the old version left it: stock added by an adjustment without a cost, before anything was bought. */
    @Test
    void enteringAMissingCostCorrectsPastProfit() {
        buy(0, "3", "0");
        jdbc.update("update stock_movement set type = 'ADJUSTMENT', reference = null, note = 'new'");
        buy(0, "3", "870");
        purchases.create(today, "Islampur Fabrics", null, List.of(new Line(p, d("1"), d("100"))));
        Sale first = sell(p, "1");
        sell(p, "3"); // 2 without a cost and 1 at 870
        Sale wrong = sell(p + "-03", "1");
        sales.cancel(wrong.getId());
        Period day = Period.of("today", null, null, today);
        assertThat(analytics.result(day).getNetProfit()).isEqualByComparingTo("2330"); // too high: only 870 of cost
        stock.setMissingCost(batch("01").id(), d("850"));
        AnalyticsService.Result r = analytics.result(day);
        assertThat(r.cost()).isEqualByComparingTo("3420"); // 3 x 850 + 870
        assertThat(r.getNetProfit()).isEqualByComparingTo("-220");
        assertThat(r.stockLoss()).isZero();
        assertThat(batch("01").getProfit()).isEqualByComparingTo("-150");
        assertThat(sales.bill(first.getId()).getProfit()).isEqualByComparingTo("-50");
        assertThat(analytics.trend(day).getFirst().profit()).isEqualByComparingTo("-220");
        // What came in less what went out is what the stock is worth.
        assertThat(jdbc.queryForObject("select sum(amount) from stock_movement", BigDecimal.class))
                .isEqualByComparingTo(jdbc.queryForObject("select sum(stock_qty * unit_cost) from batch", BigDecimal.class));
        assertThatThrownBy(() -> stock.setMissingCost(batch("01").id(), d("1"))).hasMessageContaining("already has a cost");
        assertThatThrownBy(() -> stock.setMissingCost(batch("02").id(), d("0"))).isInstanceOf(BusinessException.class);
        totalsMatch();
    }

    @Test
    void lowMarginLooksAtEachBatchWithItsOwnPrice() {
        purchases.create(today, null, null, List.of(new Line(p, d("5"), d("500"), d("800"))));
        purchases.create(today, null, null, List.of(new Line(p, d("20"), d("900"), d("1170"))));
        assertThat(analytics.decisions().lowMargin()).isEmpty(); // the average cost is 820, above the product's price of 800
        purchases.create(today, null, null, List.of(new Line(p, d("1"), d("780"), d("800"))));
        purchases.create(today, null, null, List.of(new Line(p, d("1"), d("900"), d("850"))));
        assertThat(analytics.decisions().lowMargin()).singleElement().satisfies(m -> {
            assertThat(m.batch()).isEqualTo("04"); // the worst one
            assertThat(m.isLoss()).isTrue();
        });
        sell(p + "-03", "1", p + "-04", "1");
        assertThat(analytics.decisions().lowMargin()).isEmpty();
    }

    @Test
    void anAdjustmentOverTwoBatchesKeepsOneRowForEach() {
        buy(5, "2", "0");
        buy(1, "5", "600");
        stock.adjust(p, d("3"), false, "Lost");
        assertThat(jdbc.queryForList("select balance from stock_movement where type = 'ADJUSTMENT' order by id", BigDecimal.class))
                .usingElementComparator(BigDecimal::compareTo).containsExactly(d("5"), d("4"));
        stock.setMissingCost(batch("01").id(), d("500"));
        assertThat(analytics.result(Period.of("today", null, null, today)).stockLoss()).isEqualByComparingTo("1600");
        totalsMatch();
    }

    /** Older versions wrote one row for all batches. */
    @Test
    void enteringAMissingCostCorrectsOldAdjustmentsOverSeveralBatches() {
        buy(5, "4", "0");
        buy(1, "5", "600");
        sell(p + "-01", "1");
        sales.cancel(sell(p + "-01", "1").getId());
        stock.adjust(p + "-01", d("1"), false, "Damaged");
        stock.adjust(p, d("3"), false, "Lost"); // 2 of batch 01 and 1 of batch 02
        jdbc.update("delete from stock_movement where note = 'Lost' and batches = '01'");
        jdbc.update("update stock_movement set batches = '01, 02', quantity = -3 where note = 'Lost'");
        stock.setMissingCost(batch("01").id(), d("500"));
        assertThat(jdbc.queryForObject("select amount from stock_movement where note = 'Lost'", BigDecimal.class)).isEqualByComparingTo("-1600");
        assertThat(analytics.result(Period.of("today", null, null, today)).stockLoss()).isEqualByComparingTo("2100");
        assertThat(jdbc.queryForObject("select sum(amount) from stock_movement", BigDecimal.class))
                .isEqualByComparingTo(jdbc.queryForObject("select sum(stock_qty * unit_cost) from batch", BigDecimal.class));
    }

    @Test
    void aLimitedSellerCannotGoFarBelowTheUsualPrice() {
        purchases.create(today, null, null, List.of(new Line(p, d("5"), d("500"), d("800"))));
        purchases.create(today, null, null, List.of(new Line(p, d("5"), d("600"), d("1000"))));
        assertThatThrownBy(() -> limited(p, "1", "719.99", null)).hasMessageContaining("৳720.00");
        assertThatThrownBy(() -> limited(p, "1", "800", "80.01")).hasMessageContaining("Ask an admin");
        assertThatThrownBy(() -> limited(p + "-02", "1", "800", null)).hasMessageContaining("৳900.00");
        assertThat(catalog.product(p).getStockQty()).isEqualByComparingTo("10");
        limited(p, "1", "800", "80");
        limited(p, "6", "800", null); // also uses batch 02, but at the price the form suggests
        totalsMatch();
    }
    void limited(String code, String qty, String price, String discount) {
        sales.create(today, new SaleService.Buyer(null, null, null), discount == null ? null : d(discount), null, "staff",
                List.of(new Line(code, d(qty), d(price))), 10);
    }

    @Test
    void quantitiesAreAlwaysWholeNumbers() {
        assertThatThrownBy(() -> buy(1, "2.5", "500")).hasMessageContaining("must be a whole number");
        buy(1, "10.000", "500"); // whole, however it is written
        assertThatThrownBy(() -> sell(p, "0.5")).hasMessageContaining("must be a whole number");
        assertThatThrownBy(() -> stock.adjust(p, d("1.5"), false, "Lost")).hasMessageContaining("must be a whole number");
        assertThatThrownBy(() -> catalog.addProduct(category, "Islampur Fabrics", new ProductInput("Silk", "pcs", d("1"), d("2.5"), true)))
                .hasMessageContaining("Reorder level must be a whole number");
        sell(p, "3");
        assertThat(catalog.product(p).getStockQty()).isEqualTo(d("7"));
        assertThat(jdbc.queryForList("""
                select table_name || '.' || column_name from information_schema.columns where table_schema = 'public' and numeric_scale > 0
                   and (column_name in ('quantity', 'balance', 'reorder_level') or column_name like '%qty')""", String.class)).isEmpty();
    }
}
