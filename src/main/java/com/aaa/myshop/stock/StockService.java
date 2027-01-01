package com.aaa.myshop.stock;

import com.aaa.myshop.common.*;
import com.aaa.myshop.pricing.SecretCode;
import com.aaa.myshop.product.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.*;
import java.util.function.Function;
import java.util.regex.*;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** All stock is held in batches. A product's quantity and average cost are the totals of its batches. */
@Service
public class StockService {
    /** A batch number has two digits, or more without a zero in front, so X-1971-00001 is a product and not a batch. */
    private static final Pattern BATCH_CODE = Pattern.compile("(.+-\\d{3,})-(\\d{2}|[1-9]\\d{2,8})");
    private final ProductRepository products;
    private final BatchRepository batches;
    private final StockMovementRepository movements;
    private final JdbcClient jdbc;
    private final Clock clock;

    StockService(ProductRepository products, BatchRepository batches, StockMovementRepository movements, JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.products = products;
        this.batches = batches;
        this.movements = movements;
        this.clock = clock;
    }

    /**
     * One entered line of a purchase or a sale; price is the unit cost or the unit sale price. The code is of a
     * product or of one of its batches. The rest is only for purchases: salePrice is the price of this batch, if it has
     * its own, and fixedCost is added to the unit cost of every item (null for nothing).
     */
    public record Line(String code, BigDecimal quantity, BigDecimal price, BigDecimal salePrice, BigDecimal fixedCost) {
        public Line(String code, BigDecimal quantity, BigDecimal price, BigDecimal salePrice) {
            this(code, quantity, price, salePrice, null);
        }

        public Line(String code, BigDecimal quantity, BigDecimal price) {
            this(code, quantity, price, null, null);
        }
    }

    /** A typed or scanned code taken apart: PANJ-001 is a product, PANJ-001-02 is its batch 2. */
    public record Ref(String product, Integer batch) {
        public static Ref of(String code) {
            String text = code == null ? "" : SecretCode.cutFrom(code).toUpperCase(Locale.ROOT);
            Matcher m = BATCH_CODE.matcher(text);
            return m.matches() ? new Ref(m.group(1), Integer.valueOf(m.group(2))) : new Ref(text, null);
        }
    }

    /** Goods taken out of one batch. */
    public record Taken(Batch batch, BigDecimal quantity) {
        public BigDecimal cost() { return batch.costOf(quantity); }
    }

    /** Checks the lines and locks their products, keyed by the code of the line. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<String, Product> lockForLines(List<Line> lines) {
        if (lines.isEmpty()) {
            throw new BusinessException("Add at least one product.");
        }
        Set<String> codes = new HashSet<>();
        for (Line line : lines) {
            if (!codes.add(line.code())) {
                throw new BusinessException(line.code() + " is listed twice. Combine it into one line.");
            }
        }
        Map<String, Product> locked = products.lockByCodes(codes.stream().map(c -> Ref.of(c).product()).distinct().toList())
                .stream().collect(Collectors.toMap(Product::getCode, Function.identity()));
        Map<String, Product> byLine = new HashMap<>();
        for (String code : codes) {
            Product product = locked.get(Ref.of(code).product());
            if (product == null) {
                throw new BusinessException("No product has the code " + code + ".");
            }
            byLine.put(code, product);
        }
        return byLine;
    }

    /** Puts goods in stock as the product's next batch. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Batch receive(Product product, BigDecimal qty, BigDecimal unitCost, BigDecimal salePrice, LocalDate date,
                         String supplier, String source) {
        Batch batch = batches.save(new Batch(product, product.takeBatchNo(), date, supplier, source, unitCost, salePrice,
                qty, LocalDateTime.now(clock)));
        recount(product, batches.findOpen(product.getId()));
        return batch;
    }

    /** Takes goods out: from the batch if the code names one, otherwise from the oldest batches first. */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Taken> take(Product product, String code, BigDecimal qty) {
        Integer batchNo = Ref.of(code).batch();
        List<Batch> open = batches.findOpen(product.getId());
        List<Taken> taken = new ArrayList<>();
        if (batchNo != null) {
            Batch batch = batch(product, batchNo);
            if (batch.getStockQty().compareTo(qty) < 0) {
                throw shortage(product.getName() + ", batch " + batch.getNumber(), batch.getCode(), batch.getStockQty(), qty, product);
            }
            taken.add(new Taken(batch, qty));
        } else {
            if (product.getStockQty().compareTo(qty) < 0) {
                throw shortage(product.getName(), product.getCode(), product.getStockQty(), qty, product);
            }
            BigDecimal left = qty;
            for (Batch batch : open) {
                BigDecimal part = left.min(batch.getStockQty());
                if (part.signum() > 0) {
                    taken.add(new Taken(batch, part));
                    left = left.subtract(part);
                }
            }
        }
        taken.forEach(t -> t.batch().take(t.quantity()));
        recount(product, open);
        return taken;
    }

    /** The usual price of a code, as the sale form suggests it: its batch's, or that of the batch that would sell first. */
    @Transactional(propagation = Propagation.MANDATORY)
    public BigDecimal usualPrice(Product product, String code) {
        Integer batchNo = Ref.of(code).batch();
        return batchNo != null ? batch(product, batchNo).getPrice()
                : batches.findOpen(product.getId()).stream().findFirst().map(Batch::getPrice).orElse(product.getSalePrice());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void putBack(Batch batch, BigDecimal qty) {
        batch.putBack(qty);
        recount(batch.getProduct(), batches.findOpen(batch.getProduct().getId()));
    }

    /** Takes a whole batch back out because its purchase was a mistake. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void cancelBatch(Batch batch) {
        if (batch.getStockQty().compareTo(batch.getReceivedQty()) != 0 || batches.isSold(batch.getId())) {
            throw new BusinessException("Batch %s of %s has moved since this purchase, so it cannot be cancelled. Use a stock adjustment instead."
                    .formatted(batch.getNumber(), batch.getProduct().getName()));
        }
        batch.markVoided();
        recount(batch.getProduct(), batches.findOpen(batch.getProduct().getId()));
    }

    private Batch batch(Product product, int batchNo) {
        return batches.find(product.getCode(), batchNo).orElseThrow(() ->
                new BusinessException("%s has no batch %02d.".formatted(product.getName(), batchNo)));
    }

    private static BusinessException shortage(String name, String code, BigDecimal left, BigDecimal needed, Product product) {
        Bdt f = new Bdt();
        return new BusinessException("Not enough stock of %s (%s): %s %s left, %s needed."
                .formatted(name, code, f.qty(left), product.getUnit(), f.qty(needed)));
    }

    private static void recount(Product product, List<Batch> open) {
        BigDecimal qty = BigDecimal.ZERO;
        BigDecimal value = BigDecimal.ZERO;
        for (Batch b : open) {
            qty = qty.add(b.getStockQty());
            value = value.add(b.getStockQty().multiply(b.getUnitCost()));
        }
        product.restock(qty, qty.signum() == 0 ? product.getAvgCost() : value.divide(qty, 4, RoundingMode.HALF_UP));
    }

    /** balance is the product's stock after this movement. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Product product, MovementType type, LocalDate date, BigDecimal quantity, BigDecimal amount,
                       BigDecimal balance, String batches, String reference, String note) {
        movements.save(new StockMovement(product, type, date, quantity, amount, balance, batches, reference, note,
                CurrentUser.name(), LocalDateTime.now(clock)));
    }

    /** "01, 02", shortened if a sale emptied very many batches. */
    public static String numbers(List<Batch> batches) {
        String text = batches.stream().map(Batch::getNumber).collect(Collectors.joining(", "));
        return text.length() <= 100 ? text : text.substring(0, text.lastIndexOf(',', 96)) + "…";
    }

    /** Damage, loss, own use (negative) or goods found again (positive), valued at the cost of its batch. */
    @Transactional
    public void adjust(String code, BigDecimal quantity, boolean increase, String reason) {
        BigDecimal qty = Check.quantity(quantity, "Quantity");
        String note = Check.required(reason, "Reason", 250);
        Ref ref = Ref.of(code);
        Product product = products.lockByCodes(List.of(ref.product()))
                .stream().findFirst().orElseThrow(() -> new BusinessException("No product has the code " + code + "."));
        LocalDate today = LocalDate.now(clock);
        if (increase) {
            // Goods never recorded as bought would count as pure profit here, so they have to come in as a purchase.
            BigDecimal missing = movements.missing(product.getId()).max(BigDecimal.ZERO);
            if (qty.compareTo(missing) > 0) {
                String limit = missing.signum() == 0 ? "No adjustment has taken any %s out of stock, so none can be put back."
                        .formatted(product.getName()) : "Adjustments have taken out only %s %s of %s, so no more than that can be put back."
                        .formatted(new Bdt().qty(missing), product.getUnit(), product.getName());
                throw new BusinessException(limit + " For new goods, or goods you already had, use New purchase so that their cost is counted.");
            }
            // Without a batch number, found goods most likely belong to the newest batch.
            Batch batch = ref.batch() != null ? batch(product, ref.batch())
                    : batches.findFirstByProductIdAndVoidedFalseOrderByBatchNoDesc(product.getId())
                            .orElseThrow(() -> new BusinessException(product.getName() + " has no batch. Use New purchase."));
            putBack(batch, qty);
            record(product, MovementType.ADJUSTMENT, today, qty, batch.costOf(qty), product.getStockQty(), batch.getNumber(), null, note);
        } else {
            // One history row per batch, so that each keeps the exact value of its own goods.
            BigDecimal balance = product.getStockQty();
            for (Taken t : take(product, code, qty)) {
                balance = balance.subtract(t.quantity());
                record(product, MovementType.ADJUSTMENT, today, t.quantity().negate(), t.cost().negate(), balance,
                        t.batch().getNumber(), null, note);
            }
        }
    }

    /**
     * Gives a batch that came in without a cost its real one, and corrects everything already worked out from it:
     * the profit of its sales and the value of its stock movements. Returns the product's code.
     */
    @Transactional
    public String setMissingCost(Long batchId, BigDecimal cost) {
        BigDecimal unitCost = Check.positive(cost, "Cost price", 2);
        Long productId = batches.productId(batchId).orElseThrow(() -> new NotFoundException("Batch"));
        Product product = products.lockByIds(List.of(productId)).getFirst(); // before reading the batch
        Batch batch = batches.findById(batchId).orElseThrow(() -> new NotFoundException("Batch"));
        if (batch.getUnitCost().signum() != 0) {
            throw new BusinessException("Batch " + batch.getCode() + " already has a cost.");
        }
        batch.setUnitCost(unitCost);
        batches.saveAndFlush(batch);
        recount(product, batches.findOpen(productId));

        String sold = "(select u.sale_item_id from sale_item_batch u where u.batch_id = :batch)";
        update("""
                update sale_item set cost_amount = cost_amount + (select sum(round(u.quantity * cast(:cost as numeric(14, 2)), 2))
                  from sale_item_batch u where u.sale_item_id = sale_item.id and u.batch_id = :batch) where id in\s""" + sold, batchId, unitCost);
        update("update sale_item set unit_cost = round(cost_amount / quantity, 4) where id in " + sold, batchId, null);
        update("""
                update sale set cost_total = (select sum(i.cost_amount) from sale_item i where i.sale_id = sale.id)
                 where id in (select i.sale_id from sale_item i where i.id in\s""" + sold + ")", batchId, null);

        // A sale leaves one movement per line, and a second one if it was cancelled.
        record Line(Long sale, BigDecimal quantity, BigDecimal cost) {
        }
        String number = "%, " + batch.getNumber() + ",%";
        for (Line line : jdbc.sql("select i.sale_id, i.quantity, i.cost_amount from sale_item i where i.id in " + sold)
                .param("batch", batchId).query((rs, n) -> new Line(rs.getLong(1), rs.getBigDecimal(2), rs.getBigDecimal(3))).list()) {
            jdbc.sql("""
                            update stock_movement set amount = case when quantity < 0 then -cast(:cost as numeric(16, 2)) else cast(:cost as numeric(16, 2)) end
                             where product_id = :product and type in ('SALE', 'SALE_VOID') and reference = :reference
                               and abs(quantity) = :quantity and ', ' || batches || ',' like :number""")
                    .param("cost", line.cost()).param("product", productId).param("reference", "S-%06d".formatted(line.sale()))
                    .param("quantity", line.quantity()).param("number", number).update();
        }
        jdbc.sql("""
                        update stock_movement set amount = round(quantity * cast(:cost as numeric(14, 2)), 2)
                         where product_id = :product and batches = :number and type in ('PURCHASE', 'ADJUSTMENT')""")
                .param("cost", unitCost).param("product", productId).param("number", batch.getNumber()).update();
        // Goods first put in stock by an adjustment were opening stock. As an adjustment they would count as a gain.
        jdbc.sql("""
                        update stock_movement set type = 'OPENING' where id = (select min(m.id) from stock_movement m
                          where m.product_id = :product and m.batches = :number)
                           and type = 'ADJUSTMENT' and quantity > 0""")
                .param("product", productId).param("number", batch.getNumber()).update();
        correctSharedAdjustments(batch, productId, unitCost);
        return product.getCode();
    }

    /**
     * Older adjustments have one history row for all the batches they used, without how much came from each. What left
     * this batch without being sold, less its own rows, must be in those rows; the oldest are filled first.
     */
    private void correctSharedAdjustments(Batch batch, Long productId, BigDecimal unitCost) {
        BigDecimal left = jdbc.sql("""
                        select b.received_qty - b.stock_qty
                             - (select coalesce(sum(u.quantity), 0) from sale_item_batch u join sale_item i on i.id = u.sale_item_id
                                  join sale s on s.id = i.sale_id where u.batch_id = b.id and not s.voided)
                             + (select coalesce(sum(m.quantity), 0) from stock_movement m
                                 where m.product_id = b.product_id and m.type = 'ADJUSTMENT' and m.batches = :number)
                          from batch b where b.id = :batch""")
                .param("batch", batch.getId()).param("number", batch.getNumber()).query(BigDecimal.class).single();
        record Shared(Long id, BigDecimal quantity) {
        }
        List<Shared> rows = jdbc.sql("""
                        select id, -quantity from stock_movement where product_id = :product and type = 'ADJUSTMENT' and quantity < 0
                           and batches <> :number and ', ' || batches || ',' like :pattern order by id""")
                .param("product", productId).param("number", batch.getNumber()).param("pattern", "%, " + batch.getNumber() + ",%")
                .query((rs, n) -> new Shared(rs.getLong(1), rs.getBigDecimal(2))).list();
        for (Shared row : rows) {
            BigDecimal part = left.min(row.quantity());
            if (part.signum() <= 0) {
                return;
            }
            jdbc.sql("update stock_movement set amount = amount - :value where id = :id")
                    .param("value", part.multiply(unitCost).setScale(2, RoundingMode.HALF_UP)).param("id", row.id()).update();
            left = left.subtract(part);
        }
    }

    private void update(String sql, Long batchId, BigDecimal cost) {
        var statement = jdbc.sql(sql).param("batch", batchId);
        (cost == null ? statement : statement.param("cost", cost)).update();
    }
}
