package com.aaa.myshop.dashboard;

import com.aaa.myshop.config.ShopProperties;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read-only numbers for the dashboard and reports. Cancelled sales are always left out. */
@Service
@Transactional(readOnly = true)
public class AnalyticsService {
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    /** Delivery result of one online order. The courier's cost of a returned parcel counts, although its sale does not. */
    private static final String DELIVERY = "case when status = 'COMPLETED' and not voided then delivery_charge else 0 end - coalesce(courier_cost, 0)";
    private final JdbcClient jdbc;
    private final ShopProperties shop;
    private final Clock clock;

    AnalyticsService(JdbcClient jdbc, ShopProperties shop, Clock clock) {
        this.jdbc = jdbc;
        this.shop = shop;
        this.clock = clock;
    }

    /** Profit and loss for a period. stockLoss is damage and loss at cost, less any extra stock found. delivery is what
     *  customers paid for it less what couriers took; an online order adds to it once it is completed or returned. */
    public record Result(long sales, BigDecimal revenue, BigDecimal cost, BigDecimal expenses, BigDecimal stockLoss,
                         BigDecimal delivery) {
        public BigDecimal getGrossProfit() { return revenue.subtract(cost); }
        public BigDecimal getNetProfit() { return getGrossProfit().subtract(expenses).subtract(stockLoss).add(delivery); }
        public BigDecimal getMargin() { return percent(getGrossProfit(), revenue); }
        public BigDecimal getAverageSale() {
            return sales == 0 ? BigDecimal.ZERO : revenue.divide(BigDecimal.valueOf(sales), 2, RoundingMode.HALF_UP);
        }
    }

    public record Point(String label, BigDecimal revenue, BigDecimal profit) {
    }

    /** Sales of one product, or of one category (then code and unit are null). */
    public record Performance(String code, String name, String unit, BigDecimal quantity, BigDecimal revenue,
                              BigDecimal cost) {
        public BigDecimal getProfit() { return revenue.subtract(cost); }
        public BigDecimal getMargin() { return percent(getProfit(), revenue); }
    }

    public record StockTotals(long active, long inactive, BigDecimal atCost, BigDecimal atSalePrice) {
    }

    public record Reorder(String code, String name, String unit, BigDecimal stock, BigDecimal perDay,
                          Integer daysLeft, BigDecimal suggested, BigDecimal estimatedCost) {
    }

    public record SlowStock(String code, String name, String unit, BigDecimal stock, BigDecimal value,
                            LocalDate lastSale) {
    }

    /** The batch in stock with the lowest margin of one product; code is the product's. */
    public record LowMargin(String code, String batch, String name, BigDecimal cost, BigDecimal price, BigDecimal margin) {
        public boolean isLoss() { return price.compareTo(cost) < 0; }
    }

    /** Every active product in exactly one group, worst first: out of stock, running low, not selling, healthy. */
    public record StockHealth(int healthy, int low, int slow, int out) {
        public int getTotal() { return healthy + low + slow + out; }
    }

    public record Decisions(List<Reorder> reorder, List<SlowStock> slow, List<LowMargin> lowMargin, StockHealth health) {
        public BigDecimal getReorderCost() {
            return reorder.stream().map(Reorder::estimatedCost).reduce(BigDecimal.ZERO, BigDecimal::add);
        }
        public BigDecimal getSlowValue() {
            return slow.stream().map(SlowStock::value).reduce(BigDecimal.ZERO, BigDecimal::add);
        }
    }

    public Result result(Period p) {
        return jdbc.sql("""
                        select (select count(*) from sale where not voided and sale_date between :from and :to),
                               (select coalesce(sum(total), 0) from sale where not voided and sale_date between :from and :to),
                               (select coalesce(sum(cost_total), 0) from sale where not voided and sale_date between :from and :to),
                               (select coalesce(sum(amount), 0) from expense where not voided and expense_date between :from and :to),
                               (select coalesce(-sum(amount), 0) from stock_movement
                                 where type = 'ADJUSTMENT' and movement_date between :from and :to),
                               (select coalesce(sum(%s), 0) from sale where channel = 'ONLINE' and sale_date between :from and :to)""".formatted(DELIVERY))
                .param("from", p.from()).param("to", p.to())
                .query((rs, n) -> new Result(rs.getLong(1), rs.getBigDecimal(2), rs.getBigDecimal(3),
                        rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6)))
                .single();
    }

    /** Revenue and net profit by day, week (Saturday start) or month, depending on the length of the period. */
    public List<Point> trend(Period p) {
        record Day(LocalDate date, BigDecimal revenue, BigDecimal profit) {
        }
        List<Day> days = jdbc.sql("""
                        select d, sum(revenue), sum(profit) from (
                            select sale_date as d, total as revenue, total - cost_total as profit from sale
                             where not voided and sale_date between :from and :to
                            union all
                            select expense_date, 0, -amount from expense where not voided and expense_date between :from and :to
                            union all
                            select movement_date, 0, amount from stock_movement
                             where type = 'ADJUSTMENT' and movement_date between :from and :to
                            union all
                            select sale_date, 0, %s from sale where channel = 'ONLINE' and sale_date between :from and :to
                        ) t group by d""".formatted(DELIVERY))
                .param("from", p.from()).param("to", p.to())
                .query((rs, n) -> new Day(rs.getObject(1, LocalDate.class), rs.getBigDecimal(2), rs.getBigDecimal(3)))
                .list();

        boolean byDay = p.days() <= 31;
        boolean byWeek = !byDay && p.days() <= 183;
        DateTimeFormatter format = DateTimeFormatter.ofPattern(byDay || byWeek ? "d MMM" : "MMM yyyy", Locale.ENGLISH);
        Map<LocalDate, BigDecimal[]> buckets = new TreeMap<>();
        // A custom range can be any length, so start at the first activity rather than at an empty decade.
        LocalDate start = p.from();
        if (!byDay && !byWeek) {
            start = days.stream().map(Day::date).min(Comparator.naturalOrder()).orElse(p.to());
        }
        for (LocalDate d = bucket(start, byDay, byWeek); !d.isAfter(p.to());
             d = byDay ? d.plusDays(1) : byWeek ? d.plusWeeks(1) : d.plusMonths(1)) {
            buckets.put(d, new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
        }
        for (Day day : days) {
            BigDecimal[] sums = buckets.get(bucket(day.date(), byDay, byWeek));
            sums[0] = sums[0].add(day.revenue());
            sums[1] = sums[1].add(day.profit());
        }
        return buckets.entrySet().stream().map(e -> new Point(
                (byWeek ? "Week of " : "") + format.format(e.getKey()), e.getValue()[0], e.getValue()[1])).toList();
    }

    private static LocalDate bucket(LocalDate date, boolean byDay, boolean byWeek) {
        return byDay ? date : byWeek ? date.with(TemporalAdjusters.previousOrSame(DayOfWeek.SATURDAY))
                : date.withDayOfMonth(1);
    }

    public List<Performance> byProduct(Period p) {
        return jdbc.sql("""
                        select p.code, p.name, p.unit, sum(i.quantity), sum(i.net_amount), sum(i.cost_amount)
                          from sale_item i join sale s on s.id = i.sale_id join product p on p.id = i.product_id
                         where not s.voided and s.sale_date between :from and :to
                         group by p.id, p.code, p.name, p.unit
                         order by sum(i.net_amount - i.cost_amount) desc, p.code""")
                .param("from", p.from()).param("to", p.to())
                .query((rs, n) -> new Performance(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6)))
                .list();
    }

    /** What sales can be grouped by. */
    public enum Detail {
        CATEGORY("Category", "c.name"), TYPE("Type", "p.product_type"), DESIGN("Item", "p.design"), BRAND("Brand", "p.brand"), SIZE("Size", "p.size"),
        COLOR("Colour", "p.color"),
        ORIGIN("Local or foreign", "case p.origin when 'LOCAL' then 'Local' when 'FOREIGN' then 'Foreign' end"),
        CHANNEL("Store or online", "case s.channel when 'ONLINE' then 'Online' else 'Store' end");

        private final String label;
        private final String sql;

        Detail(String label, String sql) {
            this.label = label;
            this.sql = sql;
        }

        public String getLabel() { return label; }
    }

    public List<Performance> byCategory(Period p) {
        return byDetail(p, Detail.CATEGORY);
    }

    public List<Performance> byDetail(Period p, Detail detail) {
        return jdbc.sql("""
                        select g, sum(quantity), sum(net_amount), sum(cost_amount) from (
                            select coalesce(%s, 'Not set') as g, i.quantity, i.net_amount, i.cost_amount
                              from sale_item i join sale s on s.id = i.sale_id join product p on p.id = i.product_id
                              join category c on c.id = p.category_id
                             where not s.voided and s.sale_date between :from and :to
                        ) t group by g order by sum(net_amount - cost_amount) desc, g""".formatted(detail.sql))
                .param("from", p.from()).param("to", p.to())
                .query((rs, n) -> new Performance(null, rs.getString(1), null, rs.getBigDecimal(2),
                        rs.getBigDecimal(3), rs.getBigDecimal(4)))
                .list();
    }

    public StockTotals stock() {
        return jdbc.sql("""
                        select coalesce(sum(case when active then 1 else 0 end), 0),
                               coalesce(sum(case when active then 0 else 1 end), 0),
                               coalesce(sum(stock_qty * avg_cost), 0),
                               (select coalesce(sum(b.stock_qty * coalesce(b.sale_price, p.sale_price)), 0)
                                  from batch b join product p on p.id = b.product_id)
                          from product""")
                .query((rs, n) -> new StockTotals(rs.getLong(1), rs.getLong(2), rs.getBigDecimal(3),
                        rs.getBigDecimal(4)))
                .single();
    }

    /** What to buy, what to clear and what to re-price. Always based on today, not on the chosen period. */
    public Decisions decisions() {
        LocalDate today = LocalDate.now(clock);
        List<Reorder> reorder = new ArrayList<>();
        List<SlowStock> slow = new ArrayList<>();
        int[] health = new int[4]; // healthy, low, slow, out
        jdbc.sql("""
                        select p.code, p.name, p.unit, p.stock_qty, p.reorder_level, p.avg_cost,
                               coalesce(s.recent, 0) as recent, s.first_sale, s.last_sale, m.first_in
                          from product p
                          left join (select i.product_id, min(s.sale_date) as first_sale, max(s.sale_date) as last_sale,
                                            sum(case when s.sale_date > :since then i.quantity else 0 end) as recent
                                       from sale_item i join sale s on s.id = i.sale_id
                                      where not s.voided group by i.product_id) s on s.product_id = p.id
                          left join (select product_id, min(movement_date) as first_in from stock_movement
                                      where quantity > 0 group by product_id) m on m.product_id = p.id
                         where p.active order by p.name, p.id""")
                .param("since", today.minusDays(shop.restockDays()))
                .query(rs -> {
                    String code = rs.getString("code");
                    String name = rs.getString("name");
                    String unit = rs.getString("unit");
                    BigDecimal stock = rs.getBigDecimal("stock_qty");
                    BigDecimal level = rs.getBigDecimal("reorder_level");
                    BigDecimal cost = rs.getBigDecimal("avg_cost");
                    BigDecimal recent = rs.getBigDecimal("recent");
                    LocalDate firstSale = rs.getObject("first_sale", LocalDate.class);
                    LocalDate lastSale = rs.getObject("last_sale", LocalDate.class);
                    LocalDate firstIn = rs.getObject("first_in", LocalDate.class);

                    // A product new to the shop is averaged over the days it has been selling, at least a week.
                    long sellingDays = firstSale == null ? shop.restockDays()
                            : Math.clamp(ChronoUnit.DAYS.between(firstSale, today) + 1, 7L, Math.max(7L, shop.restockDays()));
                    BigDecimal perDay = recent.divide(BigDecimal.valueOf(sellingDays), 4, RoundingMode.HALF_UP);
                    Integer daysLeft = perDay.signum() == 0 ? null
                            : stock.divide(perDay, 0, RoundingMode.DOWN).min(BigDecimal.valueOf(9999)).intValue();
                    boolean atLevel = stock.compareTo(level) <= 0 && (level.signum() > 0 || recent.signum() > 0);
                    boolean low = atLevel || (daysLeft != null && daysLeft < shop.urgentCoverDays());
                    if (low) {
                        BigDecimal suggested = perDay.multiply(BigDecimal.valueOf(shop.restockDays())).add(level)
                                .subtract(stock).setScale(0, RoundingMode.CEILING).max(BigDecimal.ONE);
                        reorder.add(new Reorder(code, name, unit, stock, perDay.setScale(1, RoundingMode.HALF_UP),
                                daysLeft, suggested, suggested.multiply(cost).setScale(2, RoundingMode.HALF_UP)));
                    }

                    LocalDate idleSince = lastSale != null ? lastSale : firstIn;
                    boolean idle = stock.signum() > 0 && idleSince != null
                            && idleSince.isBefore(today.minusDays(shop.deadStockDays()));
                    health[stock.signum() == 0 ? 3 : low ? 1 : idle ? 2 : 0]++;
                    if (idle) {
                        slow.add(new SlowStock(code, name, unit, stock,
                                stock.multiply(cost).setScale(2, RoundingMode.HALF_UP), lastSale));
                    }
                });
        reorder.sort(Comparator.comparing(Reorder::daysLeft, Comparator.nullsLast(Comparator.naturalOrder())));
        slow.sort(Comparator.comparing(SlowStock::value).reversed());
        return new Decisions(reorder, slow, lowMargin(),
                new StockHealth(health[0], health[1], health[2], health[3]));
    }

    /** Batches have their own costs and prices, so each is compared with its own. */
    private List<LowMargin> lowMargin() {
        Map<String, LowMargin> worst = new LinkedHashMap<>();
        jdbc.sql("""
                        select p.code, p.name, b.batch_no, b.unit_cost, coalesce(b.sale_price, p.sale_price) as price
                          from batch b join product p on p.id = b.product_id
                         where p.active and b.stock_qty > 0 and b.unit_cost > 0 order by p.name, p.id, b.batch_no""")
                .query(rs -> {
                    BigDecimal cost = rs.getBigDecimal("unit_cost");
                    BigDecimal price = rs.getBigDecimal("price");
                    BigDecimal margin = percent(price.subtract(cost), price);
                    if (price.signum() == 0 || margin.compareTo(BigDecimal.valueOf(shop.lowMarginPercent())) < 0) {
                        worst.merge(rs.getString("code"), new LowMargin(rs.getString("code"), "%02d".formatted(rs.getInt("batch_no")),
                                rs.getString("name"), cost, price, margin), (a, b) -> b.margin().compareTo(a.margin()) < 0 ? b : a);
                    }
                });
        return worst.values().stream().sorted(Comparator.comparing(LowMargin::margin)).toList();
    }

    static BigDecimal percent(BigDecimal part, BigDecimal whole) {
        return whole.signum() == 0 ? BigDecimal.ZERO : part.multiply(HUNDRED).divide(whole, 1, RoundingMode.HALF_UP);
    }
}
