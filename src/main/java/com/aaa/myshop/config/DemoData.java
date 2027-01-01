package com.aaa.myshop.config;

import com.aaa.myshop.cash.*;
import com.aaa.myshop.customer.CustomerService;
import com.aaa.myshop.expense.*;
import com.aaa.myshop.product.*;
import com.aaa.myshop.product.CatalogService.ProductInput;
import com.aaa.myshop.purchase.PurchaseService;
import com.aaa.myshop.sale.*;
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
    private final OnlineOrderService orders;
    private final StockService stock;
    private final ExpenseService expenses;
    private final ProductRepository products;
    private final UserService users;
    private final CustomerService customers;
    private final CashService cash;
    private final Clock clock;

    DemoData(CatalogService catalog, PurchaseService purchases, SaleService sales, OnlineOrderService orders, StockService stock,
             ExpenseService expenses, ProductRepository products, UserService users,
             CustomerService customers, CashService cash, Clock clock) {
        this.catalog = catalog;
        this.purchases = purchases;
        this.sales = sales;
        this.orders = orders;
        this.stock = stock;
        this.expenses = expenses;
        this.products = products;
        this.users = users;
        this.customers = customers;
        this.cash = cash;
        this.clock = clock;
    }

    /** popularity: about how many units sell per day; 0 = never sells. */
    private record Item(String category, String name, String unit, int cost, int price, int level, double popularity) {
    }

    private static final List<Item> ITEMS = List.of(
            new Item("Dresses", "Cotton dress", "pcs", 420, 650, 14, 3),
            new Item("Dresses", "Georgette dress", "pcs", 780, 1150, 6, 1.5),
            new Item("Dresses", "Winter velvet dress", "pcs", 640, 850, 0, 0),
            new Item("Sarees", "Tangail cotton saree", "pcs", 750, 1100, 6, 1.5),
            new Item("Sarees", "Printed silk saree", "pcs", 1250, 1700, 4, 1),
            new Item("Sarees", "Jamdani saree", "pcs", 2800, 3800, 2, 0.5),
            new Item("Three pieces", "Cotton three piece", "pcs", 680, 950, 12, 2.5),
            new Item("Three pieces", "Lawn three piece", "pcs", 900, 1350, 10, 2),
            new Item("Three pieces", "Embroidered three piece", "pcs", 1650, 2250, 3, 0.6),
            new Item("Tops", "Printed top", "pcs", 260, 390, 12, 2.5),
            new Item("Tops", "Denim top", "pcs", 480, 505, 4, 1),
            new Item("Kids dresses", "Kids frock", "pcs", 320, 480, 10, 2),
            new Item("Kids dresses", "Kids party dress", "pcs", 690, 980, 4, 1),
            new Item("Kids dresses", "School dress", "pcs", 450, 620, 5, 1.2));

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
        cash.start(start, Map.of(Wallet.CASH, BigDecimal.valueOf(250_000), Wallet.BKASH, BigDecimal.valueOf(12_000), Wallet.BANK, BigDecimal.valueOf(60_000)));
        Map<String, Long> categoryIds = new HashMap<>();
        for (Item i : ITEMS) {
            categoryIds.computeIfAbsent(i.category(), name -> catalog.addCategory(name).getId());
        }

        Map<String, Item> byCode = new LinkedHashMap<>();
        for (Item i : ITEMS) {
            Product p = catalog.addProduct(categoryIds.get(i.category()), supplierOf(i), new ProductInput(i.name(), i.unit(),
                    BigDecimal.valueOf(i.price()), BigDecimal.valueOf(i.level()), true));
            byCode.put(p.getCode(), i);
        }

        for (LocalDate day = start; !day.isAfter(today); day = day.plusDays(1)) {
            long n = java.time.temporal.ChronoUnit.DAYS.between(start, day);
            // Restock every 10 days, but skip the last run so the dashboard has something to suggest.
            if (n % 10 == 0 && day.isBefore(today.minusDays(6))) {
                Map<String, List<Line>> lines = new LinkedHashMap<>();
                byCode.forEach((code, i) -> {
                    int qty = i.popularity() == 0 ? 12 : (int) Math.ceil(i.popularity() * 11);
                    if (n == 0 || i.popularity() > 0) {
                        BigDecimal cost = BigDecimal.valueOf(i.cost() * (1 + n * 0.0004)).setScale(2, java.math.RoundingMode.HALF_UP);
                        lines.computeIfAbsent(supplierOf(i), name -> new ArrayList<>()).add(new Line(code, BigDecimal.valueOf(qty), cost));
                    }
                });
                for (var bill : lines.entrySet()) {
                    purchases.create(day, bill.getKey(), null, bill.getValue());
                }
            }
            sell(day, random, byCode);
            if (day.getDayOfMonth() == 1) {
                expenses.add(day, "Rent", new BigDecimal("6000"), null, Wallet.BANK);
                expenses.add(day, "Electricity", new BigDecimal("1450"), null, Wallet.BKASH);
            }
            if (n % 14 == 5) {
                expenses.add(day, "Transport", new BigDecimal("350"), "Van fare", Wallet.CASH);
            }
        }
        String dress = catalog.search("cotton dress").getFirst().getCode();
        BigDecimal dressPrice = BigDecimal.valueOf(650);
        Long karim = customers.add("Abdul Karim", "01711000001", "Demo road 1").getId();
        customers.addOldDue(karim, today.minusDays(75), BigDecimal.valueOf(1200), "From the paper khata", "admin");
        customers.pay(karim, today.minusDays(50), BigDecimal.valueOf(500), null, "staff");
        sales.create(today.minusDays(6), new SaleService.Buyer(karim, null, null), null, BigDecimal.ZERO, "staff",
                List.of(new Line(dress, BigDecimal.ONE, dressPrice)));
        sales.create(today.minusDays(3), new SaleService.Buyer(null, "Rahima Begum", "01811000002"), null,
                BigDecimal.valueOf(500), "staff", List.of(new Line(dress, BigDecimal.TWO, dressPrice)));

        String top = catalog.search("printed top").getFirst().getCode();
        stock.adjust(top, BigDecimal.valueOf(3), false, "Stained in delivery");
        variants(today, categoryIds.get("Dresses"));
        online(today);

        // Counted last night, with 50 taka missing.
        LocalDate yesterday = today.minusDays(1);
        BigDecimal drawer = cash.day(yesterday).getFirst().getClosing();
        cash.count(yesterday, Wallet.CASH, drawer.subtract(BigDecimal.valueOf(50)), null);
    }

    /** One online order for each step. */
    private void online(LocalDate today) {
        String saree = catalog.search("tangail").getFirst().getCode();
        String frock = catalog.search("kids frock").getFirst().getCode();
        Object[][] made = {{"Nusrat Jahan", "01911000001", "Facebook", 12, OrderStatus.COMPLETED}, {"Farhana Akter", "01911000002", "Facebook", 10, OrderStatus.SENT},
                {"Sadia Islam", "01911000003", "WhatsApp", 8, OrderStatus.RETURNED}, {"Tanvir Hasan", "01911000004", "Phone", 4, OrderStatus.DELIVERED},
                {"Mitu Rahman", "01911000005", "Facebook", 1, OrderStatus.PACKED}, {"Rafiq Ahmed", "01911000006", "Instagram", 0, OrderStatus.NEW}};
        for (Object[] m : made) {
            OrderStatus goal = (OrderStatus) m[4];
            boolean first = goal == OrderStatus.COMPLETED;
            Sale sale = sales.create(today.minusDays((int) m[3]), new SaleService.Buyer(null, (String) m[0], (String) m[1]), null,
                    first ? BigDecimal.valueOf(100) : null, "staff", List.of(first || goal == OrderStatus.SENT
                            ? new Line(saree, BigDecimal.ONE, BigDecimal.valueOf(1100)) : new Line(frock, BigDecimal.ONE, BigDecimal.valueOf(480))),
                    null, new SaleService.Delivery((String) m[2], "Demo road 2, Dhaka", BigDecimal.valueOf(80)));
            for (OrderStatus next = OrderStatus.NEW.getNext(); next != null && sale.getStatus() != goal; next = next.getNext()) {
                orders.move(sale.getId(), next, "Pathao", "DEMO-" + sale.getId());
            }
            if (sale.getSentOn() != null) {
                sale.send(sale.getCourier(), sale.getTrackingNumber(), sale.getSaleDate());
            }
            if (first) {
                orders.complete(sale.getId(), BigDecimal.valueOf(70));
            } else if (goal == OrderStatus.RETURNED) {
                orders.takeBack(sale.getId(), BigDecimal.valueOf(90));
            }
        }
    }

    private static String supplierOf(Item item) {
        return item.category().equals("Dresses") || item.category().equals("Tops") ? "Gausia Wholesale" : "Chawkbazar Wholesale";
    }

    /** The same items bought twice at different costs, to show sizes, colours and batches. */
    private void variants(LocalDate today, Long dresses) {
        Long panjabi = catalog.addCategory("Panjabi", "PANJ").getId();
        List<Product> cotton = catalog.addProducts(panjabi, "Islampur Fabrics", new ProductInput("Cotton panjabi", "pcs", BigDecimal.valueOf(850),
                BigDecimal.valueOf(2), true, "40, 42, 44", "White, Navy", null, Origin.LOCAL));
        Product silk = catalog.addProduct(panjabi, "Islampur Fabrics", new ProductInput("Silk panjabi", "pcs", BigDecimal.valueOf(2400),
                BigDecimal.ONE, true, "42", "Maroon", null, Origin.FOREIGN));
        Product gown = catalog.addProduct(dresses, "Islampur Fabrics", new ProductInput("Party gown", "pcs", BigDecimal.valueOf(1250),
                BigDecimal.valueOf(2), true, null, "Black", null, Origin.FOREIGN));
        // Named after its type: "Jeans, American Eagle, Blue, 32".
        List<Product> jeans = catalog.addProducts(catalog.addCategory("Pant").getId(), "Islampur Fabrics", new ProductInput("", "pcs",
                BigDecimal.valueOf(1450), BigDecimal.valueOf(2), true, "30, 32, 34", "Blue", "American Eagle", Origin.FOREIGN).withType("Jeans"));
        List<Line> first = new ArrayList<>();
        List<Line> second = new ArrayList<>();
        for (Product p : cotton) {
            first.add(new Line(p.getCode(), BigDecimal.valueOf(8), BigDecimal.valueOf(500)));
            second.add(new Line(p.getCode(), BigDecimal.valueOf(6), BigDecimal.valueOf(600), BigDecimal.valueOf(950)));
        }
        for (Product p : jeans) {
            first.add(new Line(p.getCode(), BigDecimal.valueOf(6), BigDecimal.valueOf(950)));
        }
        first.add(new Line(silk.getCode(), BigDecimal.valueOf(5), BigDecimal.valueOf(1700)));
        first.add(new Line(gown.getCode(), BigDecimal.TEN, BigDecimal.valueOf(800)));
        second.add(new Line(gown.getCode(), BigDecimal.valueOf(6), BigDecimal.valueOf(890)));
        purchases.create(today.minusDays(95), "Islampur Fabrics", null, first);
        purchases.create(today.minusDays(30), "Islampur Fabrics", null, second);
        String white40 = cotton.getFirst().getCode();
        sales.createPaid(today.minusDays(20), null, null, null, "staff", List.of(
                new Line(white40, BigDecimal.valueOf(3), BigDecimal.valueOf(850)),
                new Line(gown.getCode(), BigDecimal.valueOf(2), BigDecimal.valueOf(1250)),
                new Line(jeans.get(1).getCode(), BigDecimal.TWO, BigDecimal.valueOf(1450))));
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
