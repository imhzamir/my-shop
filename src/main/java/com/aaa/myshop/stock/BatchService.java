package com.aaa.myshop.stock;

import com.aaa.myshop.common.*;
import com.aaa.myshop.config.ShopProperties;
import com.aaa.myshop.pricing.SecretCode;
import com.aaa.myshop.product.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What each batch cost, sold for and has left. */
@Service
@Transactional(readOnly = true)
public class BatchService {
    private static final String SELECT = """
            select b.id, p.code, b.batch_no, p.name, p.unit, b.received_date, b.supplier, b.supplier_id, b.source, b.unit_cost, b.fixed_cost,
                   b.sale_price as own_price, p.sale_price, b.received_qty, b.stock_qty,
                   coalesce(s.sold, 0) as sold, coalesce(s.revenue, 0) as revenue
              from batch b join product p on p.id = b.product_id
              left join (select u.batch_id, sum(u.quantity) as sold, sum(i.net_amount * u.quantity / i.quantity) as revenue
                           from sale_item_batch u join sale_item i on i.id = u.sale_item_id join sale s on s.id = i.sale_id
                          where not s.voided group by u.batch_id) s on s.batch_id = b.id
             where not b.voided and\s""";
    private final JdbcClient jdbc;
    private final BatchRepository batches;
    private final ProductRepository products;
    private final ShopProperties shop;
    private final Clock clock;

    BatchService(JdbcClient jdbc, BatchRepository batches, ProductRepository products, ShopProperties shop, Clock clock) {
        this.jdbc = jdbc;
        this.batches = batches;
        this.products = products;
        this.shop = shop;
        this.clock = clock;
    }

    /** ownPrice is null when the batch sells at the product's price. old = in stock past the shop's slow-stock limit. */
    public record Row(Long id, String productCode, String number, String name, String unit, LocalDate received, long days,
                      String supplier, Long supplierId, String source, BigDecimal cost, BigDecimal fixedCost, BigDecimal ownPrice, BigDecimal price,
                      BigDecimal receivedQty, BigDecimal left, BigDecimal sold, BigDecimal revenue, boolean old) {
        public String getCode() { return productCode + "-" + number; }
        public BigDecimal getBuyingPrice() { return cost.subtract(fixedCost); }
        public String getSecretCode() { return SecretCode.of(cost); }
        public BigDecimal getValue() { return left.multiply(cost).setScale(2, RoundingMode.HALF_UP); }
        public BigDecimal getProfit() { return revenue.subtract(sold.multiply(cost)).setScale(2, RoundingMode.HALF_UP); }
    }

    /** Every batch of a product, newest first. */
    public List<Row> ofProduct(Long productId) {
        return jdbc.sql(SELECT + "b.product_id = :product order by b.received_date desc, b.batch_no desc")
                .param("product", productId).query(this::row).list();
    }

    /** Batches with goods left, longest in the shop first. */
    public List<Row> inStock(Long categoryId, Origin origin) {
        return jdbc.sql(SELECT + """
                        b.stock_qty > 0 and (:category = 0 or p.category_id = :category) and (:origin = '' or p.origin = :origin)
                         order by b.received_date, p.name, b.batch_no""")
                .param("category", categoryId == null ? 0L : categoryId).param("origin", origin == null ? "" : origin.name())
                .query(this::row).list();
    }

    private Row row(ResultSet rs, int n) throws SQLException {
        LocalDate received = rs.getObject("received_date", LocalDate.class);
        long days = ChronoUnit.DAYS.between(received, LocalDate.now(clock));
        BigDecimal own = rs.getBigDecimal("own_price");
        BigDecimal left = rs.getBigDecimal("stock_qty");
        return new Row(rs.getLong("id"), rs.getString("code"), "%02d".formatted(rs.getInt("batch_no")), rs.getString("name"),
                rs.getString("unit"), received, days, rs.getString("supplier"), rs.getObject("supplier_id", Long.class), rs.getString("source"),
                rs.getBigDecimal("unit_cost"), rs.getBigDecimal("fixed_cost"), own, own != null ? own : rs.getBigDecimal("sale_price"),
                rs.getBigDecimal("received_qty"), left, rs.getBigDecimal("sold"), rs.getBigDecimal("revenue"),
                left.signum() > 0 && days > shop.deadStockDays());
    }

    /** Gives a batch its own sale price; null makes it follow the product again. Returns the product's code. */
    @Transactional
    public String setPrice(Long id, BigDecimal price) {
        Long productId = batches.productId(id).orElseThrow(() -> new NotFoundException("Batch"));
        Product product = products.lockByIds(List.of(productId)).getFirst(); // before reading the batch, so no sale is overwritten
        Batch batch = batches.findById(id).orElseThrow(() -> new NotFoundException("Batch"));
        batch.setSalePrice(ownPrice(product, price));
        return product.getCode();
    }

    /** Null when it is the product's own price, so the batch follows later price changes. */
    public static BigDecimal ownPrice(Product product, BigDecimal price) {
        if (price == null) {
            return null;
        }
        BigDecimal checked = Check.notNegative(price, "Sale price of " + product.getName(), 2);
        return checked.compareTo(product.getSalePrice()) == 0 ? null : checked;
    }
}
