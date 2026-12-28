package com.aaa.myshop.config;

import com.aaa.myshop.customer.CustomerService;
import com.aaa.myshop.expense.*;
import com.aaa.myshop.product.*;
import com.aaa.myshop.product.CatalogService.ProductInput;
import com.aaa.myshop.purchase.PurchaseService;
import com.aaa.myshop.sale.SaleService;
import com.aaa.myshop.stock.StockService;
import com.aaa.myshop.stock.StockService.Line;
import com.aaa.myshop.user.Role;
import com.aaa.myshop.user.UserService;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Four months of made-up trading for the demo and dev profiles. Added once, only to an empty shop. */
@Component
@Profile({"demo", "dev"})
@Order(2)
class DemoData implements ApplicationRunner {
    private final CatalogService catalog;
    private final PurchaseService purchases;
    private final SaleService sales;
    private final StockService stock;
    private final ExpenseRepository expenses;
    private final ProductRepository products;
    private final UserService users;
    private final CustomerService customers;
    private final Clock clock;

    DemoData(CatalogService catalog, PurchaseService purchases, SaleService sales, StockService stock,
             ExpenseRepository expenses, ProductRepository products, UserService users,
             CustomerService customers, Clock clock) {
        this.catalog = catalog;
        this.purchases = purchases;
        this.sales = sales;
        this.stock = stock;
        this.expenses = expenses;
        this.products = products;
        this.users = users;
        this.customers = customers;
        this.clock = clock;
    }

    /** popularity: about how many units sell per day; 0 = never sells. */
    private record Item(String category, String name, String unit, int cost, int price, int level, double popularity) {
    }

    private static final List<Item> ITEMS = List.of(
            new Item("Rice and grains", "Miniket rice", "kg", 68, 78, 60, 14),
            new Item("Rice and grains", "Red lentil", "kg", 122, 140, 20, 4),
            new Item("Rice and grains", "Atta flour 2kg", "pcs", 105, 120, 15, 2.5),
            new Item("Beverages", "Tea leaf 400g", "pcs", 195, 230, 10, 2),
            new Item("Beverages", "Mineral water 1L", "pcs", 17, 25, 48, 11),
            new Item("Beverages", "Mango juice 250ml", "pcs", 21, 30, 24, 5),
            new Item("Snacks", "Butter biscuit", "pcs", 38, 50, 24, 5),
            new Item("Snacks", "Potato crackers", "pcs", 12, 15, 40, 9),
            new Item("Snacks", "Imported chocolate box", "pcs", 640, 850, 0, 0),
            new Item("Toiletries", "Bath soap 100g", "pcs", 46, 58, 24, 4),
            new Item("Toiletries", "Shampoo 180ml", "pcs", 182, 235, 8, 1),
            new Item("Toiletries", "Detergent 1kg", "pcs", 128, 135, 12, 2),
            new Item("Stationery", "Exercise book", "pcs", 32, 45, 20, 2.5),
            new Item("Stationery", "Ball pen", "pcs", 4, 5, 50, 7));

    @Override
    @Transactional // all or nothing, so a stopped start does not leave half the data
    public void run(ApplicationArguments args) {
        if (products.count() > 0) {
            return;
        }
        users.add("staff", "Demo staff", "staff-demo", Role.STAFF);
        Random random = new Random(7);
        LocalDate today = LocalDate.now(clock);
        LocalDate start = today.minusDays(120);
        Map<String, Long> categoryIds = new HashMap<>();
        Map.of("Rice and grains", "RICE", "Beverages", "BEV", "Snacks", "SNK", "Toiletries", "TLT", "Stationery", "STN")
                .forEach((name, code) -> categoryIds.put(name, catalog.addCategory(name, code).getId()));

        Map<String, Item> byCode = new LinkedHashMap<>();
        for (Item i : ITEMS) {
            Product p = catalog.addProduct(categoryIds.get(i.category()), new ProductInput(i.name(), i.unit(),
                    BigDecimal.valueOf(i.price()), BigDecimal.valueOf(i.level()), true));
            byCode.put(p.getCode(), i);
        }

        for (LocalDate day = start; !day.isAfter(today); day = day.plusDays(1)) {
            long n = java.time.temporal.ChronoUnit.DAYS.between(start, day);
            // Restock every 10 days, but skip the last run so the dashboard has something to suggest.
            if (n % 10 == 0 && day.isBefore(today.minusDays(6))) {
                List<Line> lines = new ArrayList<>();
                byCode.forEach((code, i) -> {
                    int qty = i.popularity() == 0 ? 12 : (int) Math.ceil(i.popularity() * 11);
                    if (n == 0 || i.popularity() > 0) {
                        BigDecimal cost = BigDecimal.valueOf(i.cost() * (1 + n * 0.0004)).setScale(2, java.math.RoundingMode.HALF_UP);
                        lines.add(new Line(code, BigDecimal.valueOf(qty), cost));
                    }
                });
                purchases.create(day, n % 20 == 0 ? "Karwan Bazar Traders" : "Chawkbazar Wholesale", null, lines);
            }
            sell(day, random, byCode);
            if (day.getDayOfMonth() == 1) {
                expenses.save(new Expense(day, "Rent", new BigDecimal("6000"), null));
                expenses.save(new Expense(day, "Electricity", new BigDecimal("1450"), null));
            }
            if (n % 14 == 5) {
                expenses.save(new Expense(day, "Transport", new BigDecimal("350"), "Van fare"));
            }
        }
        String rice = catalog.search("miniket").getFirst().getCode();
        BigDecimal ricePrice = BigDecimal.valueOf(78);
        Long karim = customers.add("Abdul Karim", "01711000001", "Demo road 1").getId();
        customers.addOldDue(karim, today.minusDays(75), BigDecimal.valueOf(1200), "From the paper khata", "admin");
        customers.pay(karim, today.minusDays(50), BigDecimal.valueOf(500), null, "staff");
        sales.create(today.minusDays(6), new SaleService.Buyer(karim, null, null), null, BigDecimal.ZERO, "staff",
                List.of(new Line(rice, BigDecimal.valueOf(5), ricePrice)));
        sales.create(today.minusDays(3), new SaleService.Buyer(null, "Rahima Begum", "01811000002"), null,
                BigDecimal.valueOf(500), "staff", List.of(new Line(rice, BigDecimal.TEN, ricePrice)));

        String water = catalog.search("mineral water").getFirst().getCode();
        stock.adjust(water, BigDecimal.valueOf(3), false, "Bottles damaged in delivery");
        clothes(today);
    }

    /** The same items bought twice at different costs, to show sizes, colours and batches. */
    private void clothes(LocalDate today) {
        Long panjabi = catalog.addCategory("Panjabi", "PANJ").getId();
        Long bags = catalog.addCategory("Bags", "BAG").getId();
        List<Product> cotton = catalog.addProducts(panjabi, new ProductInput("Cotton panjabi", "pcs", BigDecimal.valueOf(850),
                BigDecimal.valueOf(2), true, "40, 42, 44", "White, Navy", null, Origin.LOCAL));
        Product silk = catalog.addProduct(panjabi, new ProductInput("Silk panjabi", "pcs", BigDecimal.valueOf(2400),
                BigDecimal.ONE, true, "42", "Maroon", null, Origin.FOREIGN));
        Product bag = catalog.addProduct(bags, new ProductInput("Ladies hand bag", "pcs", BigDecimal.valueOf(1250),
                BigDecimal.valueOf(2), true, null, "Black", null, Origin.FOREIGN));
        List<Line> first = new ArrayList<>();
        List<Line> second = new ArrayList<>();
        for (Product p : cotton) {
            first.add(new Line(p.getCode(), BigDecimal.valueOf(8), BigDecimal.valueOf(500)));
            second.add(new Line(p.getCode(), BigDecimal.valueOf(6), BigDecimal.valueOf(600), BigDecimal.valueOf(950)));
        }
        first.add(new Line(silk.getCode(), BigDecimal.valueOf(5), BigDecimal.valueOf(1700)));
        first.add(new Line(bag.getCode(), BigDecimal.TEN, BigDecimal.valueOf(800)));
        second.add(new Line(bag.getCode(), BigDecimal.valueOf(6), BigDecimal.valueOf(890)));
        purchases.create(today.minusDays(95), "Islampur Fabrics", null, first);
        purchases.create(today.minusDays(30), "Islampur Fabrics", null, second);
        String white40 = cotton.getFirst().getCode();
        sales.createPaid(today.minusDays(20), null, null, null, "staff", List.of(
                new Line(white40, BigDecimal.valueOf(3), BigDecimal.valueOf(850)),
                new Line(bag.getCode(), BigDecimal.valueOf(2), BigDecimal.valueOf(1250))));
        sales.createPaid(today.minusDays(4), null, null, null, "staff", List.of(
                new Line(white40 + "-02", BigDecimal.TWO, BigDecimal.valueOf(950)),
                new Line(cotton.get(1).getCode(), BigDecimal.valueOf(4), BigDecimal.valueOf(850))));
    }

    private void sell(LocalDate day, Random random, Map<String, Item> byCode) {
        double busy = day.getDayOfWeek() == DayOfWeek.FRIDAY ? 1.4 : 0.9;
        Map<String, BigDecimal> left = new HashMap<>();
        products.findActive().forEach(p -> left.put(p.getCode(), p.getStockQty()));
        List<List<Line>> baskets = new ArrayList<>();
        for (int b = 0; b < 5; b++) {
            baskets.add(new ArrayList<>());
        }
        byCode.forEach((code, i) -> {
            int want = (int) Math.round(i.popularity() * busy * (0.5 + random.nextDouble()));
            int qty = Math.min(want, left.get(code).intValue());
            if (qty > 0) {
                baskets.get(random.nextInt(baskets.size()))
                        .add(new Line(code, BigDecimal.valueOf(qty), BigDecimal.valueOf(i.price())));
            }
        });
        for (List<Line> basket : baskets) {
            if (!basket.isEmpty()) {
                BigDecimal discount = random.nextInt(6) == 0 && basket.size() > 1 ? BigDecimal.TEN : BigDecimal.ZERO;
                sales.createPaid(day, null, null, discount, "staff", basket);
            }
        }
    }
}
