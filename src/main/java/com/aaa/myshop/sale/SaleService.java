package com.aaa.myshop.sale;

import com.aaa.myshop.cash.*;
import com.aaa.myshop.common.*;
import com.aaa.myshop.customer.*;
import com.aaa.myshop.product.*;
import com.aaa.myshop.stock.*;
import com.aaa.myshop.stock.StockService.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class SaleService {
    /** Where online orders come from. */
    public static final List<String> SOURCES = List.of("Facebook", "WhatsApp", "Instagram", "Phone", "Other");

    private final SaleRepository sales;
    private final ProductRepository products;
    private final StockService stock;
    private final CustomerService customers;
    private final CashService cash;
    private final Clock clock;

    SaleService(SaleRepository sales, ProductRepository products, StockService stock, CustomerService customers,
                CashService cash, Clock clock) {
        this.sales = sales;
        this.products = products;
        this.stock = stock;
        this.customers = customers;
        this.cash = cash;
        this.clock = clock;
    }

    /** customerId is a customer picked from the list; otherwise name and phone are as typed. */
    public record Buyer(Long customerId, String name, String phone) {
    }

    /** What an online order needs besides a buyer. charge is what the customer pays for delivery; null for free. */
    public record Delivery(String source, String address, BigDecimal charge) {
    }

    /** How the received money was paid. otherAmount is the part paid in a second way; null for none. */
    public record Payment(Wallet by, Wallet other, BigDecimal otherAmount) {
        public static final Payment CASH = new Payment(Wallet.CASH, null, null);
    }

    /** A sale that is paid in full. */
    public Sale createPaid(LocalDate date, String customerName, String customerPhone, BigDecimal discount,
                           String soldBy, List<Line> lines) {
        return create(date, new Buyer(null, customerName, customerPhone), discount, null, soldBy, lines);
    }

    /** received: money handed over, null for the full amount. What is missing goes on the buyer's account. */
    public Sale create(LocalDate date, Buyer buyer, BigDecimal discount, BigDecimal received, String soldBy,
                       List<Line> lines) {
        return create(date, buyer, discount, received, soldBy, lines, null);
    }

    /** maxDiscountPercent: how far the whole bill may go below the usual prices; null for no limit. */
    public Sale create(LocalDate date, Buyer buyer, BigDecimal discount, BigDecimal received, String soldBy,
                       List<Line> lines, Integer maxDiscountPercent) {
        return create(date, buyer, discount, received, soldBy, lines, maxDiscountPercent, null);
    }

    public Sale create(LocalDate date, Buyer buyer, BigDecimal discount, BigDecimal received, String soldBy,
                       List<Line> lines, Integer maxDiscountPercent, Delivery delivery) {
        return create(date, buyer, discount, received, soldBy, lines, maxDiscountPercent, delivery, Payment.CASH);
    }

    /**
     * delivery makes it an online order, null is a sale in the store. Then received is the advance, null for none, and
     * the courier collects the rest, so it is not a due. maxDiscountPercent is about the goods, not the delivery.
     */
    public Sale create(LocalDate date, Buyer buyer, BigDecimal discount, BigDecimal received, String soldBy,
                       List<Line> lines, Integer maxDiscountPercent, Delivery delivery, Payment payment) {
        LocalDate day = Check.notFuture(date, LocalDate.now(clock));
        BigDecimal off = discount == null ? BigDecimal.ZERO.setScale(2) : Check.notNegative(discount, "Discount", 2);
        if (received != null) {
            Check.notNegative(received, delivery == null ? "Cash received" : "Advance paid", 2);
        }
        Customer known = delivery == null || buyer.customerId() == null ? null : customers.get(buyer.customerId());
        Buyer receiver = delivery == null ? buyer : receiver(buyer, known);
        String address = delivery == null ? null : Check.required(
                known != null && isBlank(delivery.address()) ? known.getAddress() : delivery.address(), "Address", 250);
        String source = delivery == null ? null : Check.required(delivery.source(), "Where the order came from", 30);
        if (source != null && !SOURCES.contains(source)) {
            throw new BusinessException("Choose where the order came from.");
        }
        BigDecimal charge = delivery == null || delivery.charge() == null ? BigDecimal.ZERO.setScale(2)
                : Check.notNegative(delivery.charge(), "Delivery charge", 2);
        Map<String, Product> locked = stock.lockForLines(lines);

        BigDecimal subtotal = BigDecimal.ZERO;
        for (Line line : lines) {
            Product product = locked.get(line.code());
            String name = product.getName();
            if (!product.isActive()) {
                throw new BusinessException(name + " is not active, so it cannot be sold.");
            }
            Check.quantity(line.quantity(), "Quantity of " + name);
            Check.notNegative(line.price(), "Price of " + name, 2);
            subtotal = subtotal.add(amount(line));
        }
        if (off.compareTo(subtotal) > 0) {
            throw new BusinessException("The discount is more than the bill.");
        }
        if (delivery != null && received != null && received.compareTo(subtotal.subtract(off).add(charge)) > 0) {
            throw new BusinessException("The advance is more than the bill.");
        }
        if (maxDiscountPercent != null) {
            BigDecimal usual = lines.stream().map(l -> l.quantity().multiply(stock.usualPrice(locked.get(l.code()), l.code())))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal lowest = usual.multiply(BigDecimal.valueOf(100 - maxDiscountPercent))
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.DOWN);
            if (subtotal.subtract(off).compareTo(lowest) < 0) {
                throw new BusinessException("Staff can go at most %d%% below the usual price. The lowest total for this bill is %s. Ask an admin to sell it for less."
                        .formatted(maxDiscountPercent, new Bdt().money(lowest)));
            }
        }

        // Scanned batches first, so that lines without a batch use only what those leave.
        Map<String, List<Taken>> taken = new HashMap<>();
        lines.stream().sorted(Comparator.comparing(l -> StockService.Ref.of(l.code()).batch() == null))
                .forEach(l -> taken.put(l.code(), stock.take(locked.get(l.code()), l.code(), l.quantity())));

        Sale sale = new Sale(day, Check.optional(receiver.name(), "Customer name", 120),
                Check.optional(receiver.phone(), "Phone", 30), off, soldBy, LocalDateTime.now(clock));
        // Share the discount by running total, so the parts always add up to the exact discount.
        BigDecimal running = BigDecimal.ZERO;
        BigDecimal shared = BigDecimal.ZERO;
        for (Line line : lines) {
            Product product = locked.get(line.code());
            BigDecimal amount = amount(line);
            running = running.add(amount);
            BigDecimal upTo = subtotal.signum() == 0 ? BigDecimal.ZERO
                    : off.multiply(running).divide(subtotal, 2, RoundingMode.HALF_UP);
            BigDecimal net = amount.subtract(upTo.subtract(shared));
            shared = upTo;
            sale.add(new SaleItem(sale, product, line.quantity(), line.price(), net, taken.get(line.code())));
        }
        if (delivery != null) {
            sale.deliverTo(source, address, charge);
            sale.settle(known, received == null ? BigDecimal.ZERO.setScale(2) : received.setScale(2));
        } else {
            BigDecimal paid = received == null ? sale.getTotal() : received.min(sale.getTotal()).setScale(2);
            boolean onCredit = paid.compareTo(sale.getTotal()) < 0;
            sale.settle(customers.forSale(buyer.customerId(), buyer.name(), buyer.phone(), onCredit), paid);
        }
        sales.save(sale);
        // One product can be on several lines, one per batch; each history row shows the stock after its own line.
        Map<Long, BigDecimal> balances = new HashMap<>();
        sale.getItems().forEach(i -> balances.merge(i.getProduct().getId(), i.getQuantity(), BigDecimal::add));
        balances.replaceAll((productId, sold) -> sold.add(sale.getItems().stream().map(SaleItem::getProduct)
                .filter(p -> p.getId().equals(productId)).findFirst().orElseThrow().getStockQty()));
        for (SaleItem item : sale.getItems()) {
            BigDecimal balance = balances.merge(item.getProduct().getId(), item.getQuantity().negate(), BigDecimal::add);
            stock.record(item.getProduct(), MovementType.SALE, day, item.getQuantity().negate(),
                    item.getCostAmount().negate(), balance, item.getBatches(), sale.getNumber(), sale.getCustomerName());
        }
        recordMoney(sale, payment);
        return sale;
    }

    /** Puts what was paid into the cash book. Change given back is not in it: only the bill's own money is. */
    private void recordMoney(Sale sale, Payment payment) {
        Wallet by = payment.by() == null ? Wallet.CASH : payment.by();
        BigDecimal other = payment.otherAmount() == null ? BigDecimal.ZERO : Check.notNegative(payment.otherAmount(), "The second part", 2);
        if (other.signum() > 0) {
            if (payment.other() == null || payment.other() == by) {
                throw new BusinessException("Choose two different ways to pay.");
            }
            if (other.compareTo(sale.getPaidAmount()) > 0) {
                throw new BusinessException("The second part is more than the bill.");
            }
            cash.record(MoneyKind.SALE, sale.getId(), payment.other(), sale.getSaleDate(), other, sale.getCustomerName());
        }
        cash.record(MoneyKind.SALE, sale.getId(), by, sale.getSaleDate(), sale.getPaidAmount().subtract(other), sale.getCustomerName());
    }

    /** A bill ready to show, with its products and batch numbers loaded. */
    @Transactional(readOnly = true)
    public Sale bill(Long id) {
        Sale sale = sales.findWithItems(id).orElseThrow(() -> new NotFoundException("Sale"));
        sale.getItems().forEach(SaleItem::getBatches);
        return sale;
    }

    /** Cancels a sale: it leaves every report and the goods go back into the batches they came from. */
    public void cancel(Long id) {
        Sale sale = sales.lockById(id).orElseThrow(() -> new NotFoundException("Sale"));
        if (sale.isVoided()) {
            throw new BusinessException(sale.getNumber() + " is already cancelled.");
        }
        if (sale.isOnline() && sale.getStatus() != OrderStatus.NEW && sale.getStatus() != OrderStatus.PACKED) {
            throw new BusinessException(sale.getNumber() + " was already sent. Use Returned when the parcel is back.");
        }
        undo(sale);
    }

    /** Puts the goods of a locked sale back and takes it out of every report. */
    void undo(Sale sale) {
        products.lockByIds(sale.getItems().stream().map(i -> i.getProduct().getId()).toList());
        LocalDate today = LocalDate.now(clock);
        for (SaleItem item : sale.getItems()) {
            Product product = item.getProduct();
            String numbers = item.getBatches();
            for (SaleItemBatch use : item.getUses()) {
                stock.putBack(use.getBatch(), use.getQuantity());
            }
            if (item.getUses().isEmpty()) { // sold before batches were used
                numbers = stock.receive(product, item.getQuantity(), item.getUnitCost(), null, today, null,
                        "Return " + sale.getNumber()).getNumber();
            }
            stock.record(product, MovementType.SALE_VOID, today, item.getQuantity(), item.getCostAmount(),
                    product.getStockQty(), numbers, sale.getNumber(), null);
        }
        sale.markVoided(CurrentUser.name());
        cash.reverse(MoneyKind.SALE, sale.getId());
    }

    /** A parcel needs a name and a phone number. What is not typed comes from the customer's account. */
    private static Buyer receiver(Buyer buyer, Customer known) {
        String phone = Check.phone(known != null && isBlank(buyer.phone()) ? known.getPhone() : buyer.phone());
        return new Buyer(buyer.customerId(), Check.required(known == null ? buyer.name() : known.getName(), "Customer name", 120),
                Check.required(phone, "Phone", 30));
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    private static BigDecimal amount(Line line) {
        return line.quantity().multiply(line.price()).setScale(2, RoundingMode.HALF_UP);
    }
}
