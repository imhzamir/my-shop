package com.aaa.myshop;

import static org.assertj.core.api.Assertions.*;

import com.aaa.myshop.common.BusinessException;
import com.aaa.myshop.dashboard.*;
import com.aaa.myshop.expense.*;
import com.aaa.myshop.product.*;
import com.aaa.myshop.product.CatalogService.ProductInput;
import com.aaa.myshop.purchase.*;
import com.aaa.myshop.sale.*;
import com.aaa.myshop.stock.StockService;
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

/** Runs on the real Liquibase schema, with real transactions so rollbacks are tested too. */
@SpringBootTest
@Import(TestDatabase.class)
class TradingTest {
    @Autowired CatalogService catalog;
    @Autowired PurchaseService purchases;
    @Autowired SaleService sales;
    @Autowired SaleRepository saleRepository;
    @Autowired StockService stock;
    @Autowired ExpenseRepository expenses;
    @Autowired AnalyticsService analytics;
    @Autowired JdbcTemplate jdbc;
    @Autowired Clock clock;
    LocalDate today;
    Category rice;
    String a;
    String b;

    @BeforeEach
    void setUp() {
        for (String t : List.of("cash_entry", "cash_count", "cash_book", "stock_movement", "sale_item_batch", "sale_item", "sale", "customer_entry", "customer", "purchase_item", "purchase", "batch", "expense", "product", "supplier", "category")) {
            jdbc.update("delete from " + t);
        }
        today = LocalDate.now(clock);
        rice = catalog.addCategory("Rice", "rice");
        a = add("Miniket", "80", "5");
        b = add("Lentil", "140", "0");
    }

    String add(String name, String price, String level) {
        return catalog.addProduct(rice.getId(), "Karwan Bazar", new ProductInput(name, "kg", d(price), d(level), true)).getCode();
    }

    static BigDecimal d(String s) { return new BigDecimal(s); }
    static Line line(String code, String qty, String price) { return new Line(code, d(qty), d(price)); }
    void buy(LocalDate day, Line... lines) { purchases.create(day, null, null, List.of(lines)); }
    Sale sell(LocalDate day, String discount, Line... lines) { return sales.createPaid(day, null, null, d(discount), "tester", List.of(lines)); }

    @Test
    void codesAreUniqueAndSequentialPerCategory() {
        assertThat(a).isEqualTo("RICE-KARW-001");
        assertThat(b).isEqualTo("RICE-KARW-002");
        Category tea = catalog.addCategory("Tea", "TEA");
        assertThat(catalog.addProduct(tea.getId(), "Karwan Bazar", new ProductInput("Tea", "pcs", d("1"), d("0"), true)).getCode())
                .isEqualTo("TEA-KARW-001");
        assertThatThrownBy(() -> catalog.addCategory("Other", "TEA")).isInstanceOf(BusinessException.class);
    }

    @Test
    void categoryCodeIsMadeFromTheName() {
        assertThat(catalog.addCategory("Dresses").getCode()).isEqualTo("DRESSES");
        assertThat(catalog.addCategory("batik 3 pc").getCode()).isEqualTo("BATIK3PC");
        assertThat(catalog.addCategory("Batik 3-pc").getCode()).isEqualTo("BATIK3P2");
        assertThat(catalog.addCategory("T-shirts").getCode()).isEqualTo("TSHIRTS");
        assertThat(catalog.addCategory("Embroidered three piece").getCode()).isEqualTo("EMBROIDE");
        assertThat(catalog.addCategory("Embroidered three piece set").getCode()).isEqualTo("EMBROID2");
        assertThat(catalog.addCategory("Rice.").getCode()).isEqualTo("RICE2");
        assertThat(catalog.addCategory("শাড়ি").getCode()).isEqualTo("CAT");
        assertThat(catalog.addCategory("জামা").getCode()).isEqualTo("CAT2");
        assertThatThrownBy(() -> catalog.addCategory("DRESSES")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> catalog.addCategory(" ")).isInstanceOf(BusinessException.class);
    }

    @Test
    void supplierGoesIntoTheProductCode() {
        Long batik = catalog.addCategory("Batik 3 pc").getId();
        ProductInput set = new ProductInput("Batik set", "pcs", d("900"), d("0"), true);
        Product first = catalog.addProducts(batik, "Islampur Fabrics", set).getFirst();
        assertThat(first.getCode()).isEqualTo("BATIK3PC-ISLA-001");
        // The same item from someone else is a product of its own; from the same supplier it is a copy.
        assertThat(catalog.addProducts(batik, "Islam Traders", set).getFirst().getCode()).isEqualTo("BATIK3PC-ISL2-002");
        assertThatThrownBy(() -> catalog.addProducts(batik, "islampur fabrics", set)).hasMessageContaining("BATIK3PC-ISLA-001");
        for (String none : new String[] {null, " ", "Opening stock"}) {
            assertThatThrownBy(() -> catalog.addProducts(batik, none, set)).hasMessageContaining("Enter the supplier");
        }

        // A batch label still leads to its product.
        buy(today, line(first.getCode(), "3", "500"));
        sell(today, "0", line(first.getCode() + "-01", "1", "900"));
        assertThat(catalog.product(first.getCode()).getStockQty()).isEqualByComparingTo("2");
        assertThat(catalog.find(first.getCode() + "-01", 5)).extracting(Product::getCode).containsExactly(first.getCode());
    }

    @Test
    void aProductIsBoughtOnlyFromTheSupplierInItsCode() {
        assertThatThrownBy(() -> purchases.create(today, "Mirpur Traders", null, List.of(line(a, "1", "60"))))
                .hasMessageContaining("is from Karwan Bazar").hasMessageContaining("Mirpur Traders");
        assertThat(jdbc.queryForObject("select count(*) from supplier", Integer.class)).isEqualTo(1); // nothing is left behind
        purchases.create(today, "karwan bazar", null, List.of(line(a, "1", "60")));
        purchases.create(today, "Opening stock", null, List.of(line(a, "1", "60")));
        purchases.create(today, null, null, List.of(line(a, "1", "60")));
        jdbc.update("update product set supplier_id = null where code = ?", b); // from before suppliers were needed
        purchases.create(today, "Mirpur Traders", null, List.of(line(b, "1", "60")));
        assertThat(catalog.product(a).getStockQty()).isEqualByComparingTo("3");
        assertThat(catalog.product(b).getStockQty()).isEqualByComparingTo("1");
    }

    @Test
    void aTypeSitsBetweenCategoryAndBrand() {
        Long pant = catalog.addCategory("Pant").getId();
        ProductInput jeans = new ProductInput("", "pcs", d("1450"), d("0"), true, "30, 32", "Blue", "American Eagle", null);
        List<Product> added = catalog.addProducts(pant, "Islampur Fabrics", jeans.withType("jeans"));
        assertThat(added).extracting(Product::getCode).containsExactly("PANT-ISLA-001", "PANT-ISLA-002");
        assertThat(added).extracting(Product::getName).containsExactly("Jeans, American Eagle, Blue, 30", "Jeans, American Eagle, Blue, 32");
        assertThatThrownBy(() -> catalog.addProducts(pant, "Islampur Fabrics", jeans)).hasMessageContaining("item name or a type");

        // The spelling already used wins, and the same name under another type is another item.
        ProductInput slim = new ProductInput("Slim fit", "pcs", d("1500"), d("0"), true);
        Product slimJeans = catalog.addProduct(pant, "Islampur Fabrics", slim.withType("JEANS"));
        assertThat(slimJeans.getProductType()).isEqualTo("Jeans");
        Product chinos = catalog.addProduct(pant, "Islampur Fabrics", slim.withType("Chinos"));
        assertThatThrownBy(() -> catalog.addProduct(pant, "Islampur Fabrics", slim.withType("chinos"))).hasMessageContaining(chinos.getCode());
        assertThatThrownBy(() -> catalog.updateProduct(chinos.getCode(), slim.withType("jeans"))).hasMessageContaining(slimJeans.getCode());

        assertThat(catalog.find("slim jeans", 5)).extracting(Product::getCode).containsExactly(slimJeans.getCode());
        assertThat(catalog.search("jeans eagle 32")).extracting(Product::getCode).containsExactly("PANT-ISLA-002");
        catalog.updateProduct(chinos.getCode(), new ProductInput("", "pcs", d("1500"), d("0"), true).withType("Cargo"));
        assertThat(catalog.product(chinos.getCode()).getName()).isEqualTo("Cargo");

        buy(today, line("PANT-ISLA-001", "2", "900"), line(a, "1", "60"));
        sell(today, "0", line("PANT-ISLA-001", "1", "1450"), line(a, "1", "80"));
        assertThat(analytics.byDetail(Period.of("today", null, null, today), AnalyticsService.Detail.TYPE))
                .extracting(AnalyticsService.Performance::name).containsExactly("Jeans", "Not set");
    }

    @Test
    void thePriceCodeOfAScannedLabelIsIgnored() {
        buy(today, line(a, "5", "60"));
        buy(today, line(a + "-01 NPQBQD", "5", "70")); // buying by an old label: the same item again
        sell(today, "0", line(a + "-02 KPQBD", "1", "80"));
        stock.adjust(a.toLowerCase() + "-02  npqbqd", d("1"), false, "Damaged");
        assertThat(jdbc.queryForList("select stock_qty from batch order by batch_no", BigDecimal.class))
                .usingElementComparator(BigDecimal::compareTo).containsExactly(d("5"), d("3"));
        assertThat(catalog.find(a + "-02 KPQBD", 5)).extracting(Product::getCode).containsExactly(a);
        assertThat(CatalogService.matches("RICE-001-02 KPQBD", "Miniket RICE-001-02")).isTrue();
        assertThat(CatalogService.matches("miniket pan", "Miniket RICE-001-02")).isFalse(); // ordinary words still count
    }

    @Test
    void codesWithFiveDigitsFromBeforeStillWork() {
        jdbc.update("update product set code = 'RICE-00001' where code = ?", a);
        jdbc.update("update product set code = 'RICE-1971-00002' where code = ?", b);
        buy(today, line("RICE-00001", "3", "60"), line("RICE-1971-00002", "3", "60"));
        sell(today, "0", line("RICE-00001-01", "1", "80"), line("RICE-1971-00002", "1", "140"), line("RICE-1971-00002-01", "1", "140"));
        assertThat(catalog.product("RICE-00001").getStockQty()).isEqualByComparingTo("2");
        assertThat(catalog.product("RICE-1971-00002").getStockQty()).isEqualByComparingTo("1");
        assertThat(catalog.find("rice-00001-01", 5)).extracting(Product::getCode).containsExactly("RICE-00001");
    }

    @Test
    void aSupplierNamedWithDigitsIsNotTakenForAProductNumber() {
        ProductInput saree = new ProductInput("Saree", "pcs", d("900"), d("0"), true);
        String code = catalog.addProducts(rice.getId(), "1971", saree).getFirst().getCode();
        assertThat(code).isEqualTo("RICE-S197-003");
        buy(today, line(code, "2", "500"));
        sell(today, "0", line(code, "1", "900"), line(code + "-01", "1", "900"));
        assertThat(catalog.product(code).getStockQty()).isEqualByComparingTo("0");
    }

    @Test
    void theNumberGrowsAfter999() {
        jdbc.update("update category set next_number = 999");
        assertThat(add("Last with three digits", "10", "0")).isEqualTo("RICE-KARW-999");
        String next = add("First with four", "10", "0");
        assertThat(next).isEqualTo("RICE-KARW-1000");
        buy(today, line(next, "2", "5"));
        sell(today, "0", line(next + "-01", "1", "10"));
        assertThat(catalog.product(next).getStockQty()).isEqualByComparingTo("1");
    }

    @Test
    void aSupplierFromBeforeCodesGetsOneWhenNeeded() {
        jdbc.update("insert into supplier (name, created_at) values ('Gausia Wholesale', current_timestamp)");
        ProductInput saree = new ProductInput("Saree", "pcs", d("900"), d("0"), true);
        assertThat(catalog.addProducts(rice.getId(), "Gausia Wholesale", saree).getFirst().getCode()).isEqualTo("RICE-GAUS-003");
        assertThat(jdbc.queryForObject("select code from supplier where name = 'Gausia Wholesale'", String.class)).isEqualTo("GAUS");
    }

    @Test
    void averageCostIsOfTheBatchesLeftAndPastProfitStaysFixed() {
        buy(today, line(a, "10", "60"));
        Sale first = sell(today, "0", line(a, "4", "80"));
        buy(today, line(a, "6", "70"));
        assertThat(catalog.product(a).getAvgCost()).isEqualByComparingTo("65");
        assertThat(catalog.product(a).getStockQty()).isEqualByComparingTo("12");
        assertThat(saleRepository.findById(first.getId()).orElseThrow().getProfit()).isEqualByComparingTo("80");
    }

    @Test
    void sellingMoreThanStockSavesNothing() {
        buy(today, line(a, "10", "60"), line(b, "1", "100"));
        assertThatThrownBy(() -> sell(today, "0", line(a, "2", "80"), line(b, "2", "140")))
                .isInstanceOf(BusinessException.class).hasMessageContaining("Not enough stock of Lentil");
        assertThat(catalog.product(a).getStockQty()).isEqualByComparingTo("10");
        assertThat(saleRepository.count()).isZero();
    }

    @Test
    void discountIsSharedExactlyAcrossLines() {
        String c = add("Atta", "33.33", "0");
        buy(today, line(a, "5", "1"), line(b, "5", "1"), line(c, "5", "1"));
        Sale s = sell(today, "10", line(a, "1", "33.33"), line(b, "1", "33.33"), line(c, "1", "33.33"));
        assertThat(s.getTotal()).isEqualByComparingTo("89.99");
        assertThat(s.getItems().stream().map(SaleItem::getNetAmount).reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo("89.99");
        assertThatThrownBy(() -> sell(today, "999", line(a, "1", "5"))).hasMessageContaining("discount");
    }

    @Test
    void badInputIsRejected() {
        buy(today, line(a, "10", "60"));
        assertThatThrownBy(() -> sell(today, "0", line(a, "0", "80"))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> sell(today, "0", line(a, "-1", "80"))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> sell(today, "0", line(a, "1", "80"), line(a, "1", "80"))).hasMessageContaining("twice");
        assertThatThrownBy(() -> sell(today, "0", line("NOPE", "1", "80"))).hasMessageContaining("NOPE");
        assertThatThrownBy(() -> sell(today.plusDays(1), "0", line(a, "1", "80"))).hasMessageContaining("future");
        assertThatThrownBy(() -> sell(today, "0")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> sales.createPaid(today, null, null, null, null, List.of(new Line(a, null, null))))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void cancelledSaleReturnsStockAndLeavesReports() {
        buy(today, line(a, "10", "60"));
        Sale s = sell(today, "0", line(a, "4", "80"));
        sales.cancel(s.getId());
        assertThat(catalog.product(a).getStockQty()).isEqualByComparingTo("10");
        assertThat(catalog.product(a).getAvgCost()).isEqualByComparingTo("60");
        Period p = Period.of("today", null, null, today);
        assertThat(analytics.result(p).revenue()).isZero();
        assertThat(analytics.byProduct(p)).isEmpty();
        assertThatThrownBy(() -> sales.cancel(s.getId())).hasMessageContaining("already");
    }

    @Test
    void purchaseCanBeCancelledOnlyBeforeItsGoodsMove() {
        buy(today, line(a, "10", "60"));
        Purchase second = purchases.create(today, null, null, List.of(line(a, "10", "90"), line(b, "1", "9")));
        purchases.cancel(second.getId());
        assertThat(catalog.product(a).getStockQty()).isEqualByComparingTo("10");
        assertThat(catalog.product(a).getAvgCost()).isEqualByComparingTo("60");

        Purchase third = purchases.create(today, null, null, List.of(line(a, "10", "90")));
        sell(today, "0", line(a + "-03", "1", "100"));
        assertThatThrownBy(() -> purchases.cancel(third.getId())).hasMessageContaining("has moved");
        assertThat(catalog.product(a).getStockQty()).isEqualByComparingTo("19");
    }

    @Test
    void netProfitCountsExpensesAndDamage() {
        buy(today, line(a, "10", "60"));
        sell(today, "20", line(a, "5", "80"));
        stock.adjust(a, d("1"), false, "Damaged");
        expenses.save(new Expense(today, "Rent", d("50"), null));
        AnalyticsService.Result r = analytics.result(Period.of("today", null, null, today));
        assertThat(r.revenue()).isEqualByComparingTo("380");
        assertThat(r.getGrossProfit()).isEqualByComparingTo("80");
        assertThat(r.stockLoss()).isEqualByComparingTo("60");
        assertThat(r.getNetProfit()).isEqualByComparingTo("-30");
        for (String key : Period.PRESETS.keySet()) {
            List<AnalyticsService.Point> trend = analytics.trend(Period.of(key, null, null, today));
            assertThat(trend.stream().map(AnalyticsService.Point::profit).reduce(BigDecimal.ZERO, BigDecimal::add))
                    .as(key).isEqualByComparingTo("-30");
        }
    }

    @Test
    void dashboardSuggestsWhatToBuyClearAndReprice() {
        String c = add("Old tin", "100", "0");
        buy(today.minusDays(90), line(a, "33", "60"), line(b, "100", "135"), line(c, "3", "50"));
        for (int i = 29; i >= 0; i--) {
            sell(today.minusDays(i), "0", line(a, "1", "80"), line(b, "1", "140"));
        }
        AnalyticsService.Decisions x = analytics.decisions();
        assertThat(x.reorder()).singleElement().satisfies(r -> {
            assertThat(r.code()).isEqualTo(a);
            assertThat(r.daysLeft()).isEqualTo(3);
            assertThat(r.suggested()).isEqualByComparingTo("32"); // 30 days of sales + level 5 - 3 in stock
        });
        assertThat(x.slow()).singleElement().satisfies(s -> {
            assertThat(s.code()).isEqualTo(c);
            assertThat(s.value()).isEqualByComparingTo("150");
        });
        assertThat(x.lowMargin()).singleElement().satisfies(m -> assertThat(m.code()).isEqualTo(b));
    }
}
