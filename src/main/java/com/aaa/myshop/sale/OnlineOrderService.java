package com.aaa.myshop.sale;

import com.aaa.myshop.cash.*;
import com.aaa.myshop.common.*;
import com.aaa.myshop.config.ShopProperties;
import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What happens to an online order after it is entered: packed, sent, delivered, and then paid or returned. */
@Service
@Transactional
public class OnlineOrderService {
    private final SaleRepository sales;
    private final SaleService service;
    private final CashService cash;
    private final ShopProperties shop;
    private final Clock clock;

    OnlineOrderService(SaleRepository sales, SaleService service, CashService cash, ShopProperties shop, Clock clock) {
        this.sales = sales;
        this.service = service;
        this.cash = cash;
        this.shop = shop;
        this.clock = clock;
    }

    /** Orders that still need something done, oldest first. */
    @Transactional(readOnly = true)
    public List<Sale> open() {
        return sales.findOpenOrders();
    }

    /** Sent so long ago that someone should ask the courier. */
    public boolean isLate(Sale order) {
        return order.getStatus() == OrderStatus.SENT
                && order.getSentOn().isBefore(LocalDate.now(clock).minusDays(shop.lateParcelDays()));
    }

    /** Moves an order one step forward, or one back after a wrong click. Courier details are kept when it is sent. */
    public void move(Long id, OrderStatus to, String courier, String trackingNumber) {
        Sale order = lock(id);
        OrderStatus now = order.getStatus();
        if (to == null || to != now.getNext() && to != now.getBefore()) {
            throw new BusinessException(order.getNumber() + " is now " + now.getLabel().toLowerCase() + ". Someone may have changed it just before you.");
        }
        if (to == OrderStatus.SENT && now == OrderStatus.PACKED) {
            order.send(Check.optional(courier, "Courier", 60), Check.optional(trackingNumber, "Tracking number", 60), LocalDate.now(clock));
        }
        order.setStatus(to);
    }

    /** The courier has paid, or the order was paid in advance: nothing is left to collect. */
    public void complete(Long id, BigDecimal courierCost) {
        complete(id, courierCost, Wallet.CASH);
    }

    public void complete(Long id, BigDecimal courierCost, Wallet into) {
        Sale order = lock(id);
        if (!order.getStatus().isOut()) {
            throw new BusinessException(order.getNumber() + " is " + order.getStatus().getLabel().toLowerCase()
                    + ". Only an order that was sent can be completed.");
        }
        BigDecimal cost = Check.notNegative(courierCost, "Courier cost", 2);
        cash.record(MoneyKind.COURIER, id, into, LocalDate.now(clock), order.getToCollect(), "Money from the courier");
        cash.record(MoneyKind.COURIER, id, into, LocalDate.now(clock), cost.negate(), "Courier cost");
        order.complete(cost, LocalDate.now(clock), CurrentUser.name());
    }

    /** Takes back a "money received" that was pressed by mistake. */
    public void reopen(Long id) {
        Sale order = lock(id);
        if (order.getStatus() != OrderStatus.COMPLETED) {
            throw new BusinessException(order.getNumber() + " is not completed.");
        }
        order.reopen();
        cash.reverse(MoneyKind.COURIER, id);
    }

    /** The parcel came back: the goods return to their batches and the sale leaves the reports, but the courier's cost stays. */
    public void takeBack(Long id, BigDecimal courierCost) {
        takeBack(id, courierCost, Wallet.CASH);
    }

    public void takeBack(Long id, BigDecimal courierCost, Wallet from) {
        Sale order = lock(id);
        if (!order.getStatus().isOut() && order.getStatus() != OrderStatus.COMPLETED) {
            throw new BusinessException(order.getNumber() + " was not sent yet. Cancel it instead.");
        }
        BigDecimal cost = Check.notNegative(courierCost, "Courier cost", 2);
        service.undo(order);
        cash.reverse(MoneyKind.COURIER, id);
        cash.record(MoneyKind.COURIER, id, from, LocalDate.now(clock), cost.negate(), "Courier cost, parcel returned");
        order.returned(cost);
    }

    private Sale lock(Long id) {
        Sale order = sales.lockById(id).filter(Sale::isOnline).orElseThrow(() -> new NotFoundException("Online order"));
        if (order.isVoided()) {
            throw new BusinessException(order.getNumber() + (order.getStatus() == OrderStatus.RETURNED ? " was already returned." : " is cancelled."));
        }
        return order;
    }
}
