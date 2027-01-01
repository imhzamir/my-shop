package com.aaa.myshop.purchase;

import com.aaa.myshop.cash.*;
import com.aaa.myshop.common.*;
import com.aaa.myshop.product.*;
import com.aaa.myshop.stock.*;
import com.aaa.myshop.stock.StockService.Line;
import com.aaa.myshop.supplier.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class PurchaseService {
    private final PurchaseRepository purchases;
    private final ProductRepository products;
    private final StockService stock;
    private final SupplierService suppliers;
    private final CashService cash;
    private final Clock clock;

    PurchaseService(PurchaseRepository purchases, ProductRepository products, StockService stock,
                    SupplierService suppliers, CashService cash, Clock clock) {
        this.purchases = purchases;
        this.products = products;
        this.stock = stock;
        this.suppliers = suppliers;
        this.cash = cash;
        this.clock = clock;
    }

    public Purchase create(LocalDate date, String supplier, String note, List<Line> entered) {
        return create(date, supplier, null, note, entered);
    }

    public Purchase create(LocalDate date, String supplier, String supplierPhone, String note, List<Line> entered) {
        return create(date, supplier, supplierPhone, note, entered, Wallet.CASH);
    }

    /** Each line becomes a new batch of its product, with its own cost. A new supplier name is added to the suppliers.
     *  The buying price and the fixed cost of a line together are the cost price of each item.
     *  from: what paid the supplier; null if no money was paid, as for opening stock. */
    public Purchase create(LocalDate date, String supplier, String supplierPhone, String note, List<Line> entered, Wallet from) {
        LocalDate day = Check.notFuture(date, LocalDate.now(clock));
        Purchase purchase = new Purchase(day, Check.optional(supplier, "Supplier", 120),
                suppliers.named(supplier, supplierPhone),
                Check.optional(note, "Note", 250), CurrentUser.name(), LocalDateTime.now(clock));
        // Scanning an old label means "the same item again", so only its product matters.
        List<Line> lines = entered.stream().map(l -> new Line(StockService.Ref.of(l.code()).product(), l.quantity(), l.price(), l.salePrice(), l.fixedCost())).toList();
        Map<String, Product> locked = stock.lockForLines(lines);
        for (Line line : lines) {
            Product product = locked.get(line.code());
            rejectOtherSupplier(product, purchase);
            BigDecimal qty = Check.quantity(line.quantity(), "Quantity of " + product.getName());
            BigDecimal cost = Check.notNegative(line.price(), "Unit cost of " + product.getName(), 2);
            BigDecimal fixed = line.fixedCost() == null ? BigDecimal.ZERO : Check.notNegative(line.fixedCost(), "Fixed cost of " + product.getName(), 2);
            if (product.getSalePrice().signum() == 0 && line.salePrice() != null) {
                product.setSalePrice(Check.notNegative(line.salePrice(), "Sale price of " + product.getName(), 2));
            }
            Batch batch = stock.receive(product, qty, cost.add(fixed), BatchService.ownPrice(product, line.salePrice()), day,
                    purchase.getSupplier(), null);
            batch.setFixedCost(fixed);
            purchase.add(new PurchaseItem(purchase, product, qty, cost, batch));
        }
        purchases.save(purchase);
        for (PurchaseItem item : purchase.getItems()) {
            item.getBatch().setPurchase(purchase.getNumber(), purchase.getSupplierId());
            stock.record(item.getProduct(), MovementType.PURCHASE, day, item.getQuantity(),
                    item.getBatch().costOf(item.getQuantity()),
                    item.getProduct().getStockQty(), item.getBatch().getNumber(),
                    purchase.getNumber(), purchase.getSupplier());
        }
        if (from != null && !"Opening stock".equalsIgnoreCase(purchase.getSupplier())) {
            cash.record(MoneyKind.PURCHASE, purchase.getId(), from, day, purchase.getTotal().negate(), purchase.getSupplier());
        }
        return purchase;
    }

    /** The supplier is part of the product code, so the code would be wrong for goods from someone else. */
    private void rejectOtherSupplier(Product product, Purchase purchase) {
        Long usual = product.getSupplierId();
        if (usual != null && purchase.getSupplierId() != null && !usual.equals(purchase.getSupplierId())) {
            throw new BusinessException("%s (%s) is from %s, as its code says. To buy it from %s, first add it as a product of that supplier."
                    .formatted(product.getName(), product.getCode(), suppliers.get(usual).getName(), purchase.getSupplier()));
        }
    }

    /** Cancels a purchase entered by mistake. Not possible once any of its goods have been sold or adjusted. */
    public void cancel(Long id) {
        Purchase purchase = purchases.lockById(id).orElseThrow(() -> new NotFoundException("Purchase"));
        if (purchase.isVoided()) {
            throw new BusinessException(purchase.getNumber() + " is already cancelled.");
        }
        products.lockByIds(purchase.getItems().stream().map(i -> i.getProduct().getId()).toList());
        for (PurchaseItem item : purchase.getItems()) {
            if (item.getBatch() == null) {
                throw new BusinessException("This purchase is from before batches were used, so it cannot be cancelled. Use a stock adjustment instead.");
            }
            stock.cancelBatch(item.getBatch());
            stock.record(item.getProduct(), MovementType.PURCHASE_VOID, LocalDate.now(clock), item.getQuantity().negate(),
                    item.getBatch().costOf(item.getQuantity()).negate(), item.getProduct().getStockQty(), item.getBatch().getNumber(), purchase.getNumber(), null);
        }
        purchase.markVoided(CurrentUser.name());
        cash.reverse(MoneyKind.PURCHASE, id);
    }
}
