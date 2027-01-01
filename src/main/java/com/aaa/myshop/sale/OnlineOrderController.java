package com.aaa.myshop.sale;

import com.aaa.myshop.cash.Wallet;
import com.aaa.myshop.common.BusinessException;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/online")
class OnlineOrderController {
    private static final List<OrderStatus> OPEN = List.of(OrderStatus.NEW, OrderStatus.PACKED, OrderStatus.SENT, OrderStatus.DELIVERED);
    private final OnlineOrderService service;

    OnlineOrderController(OnlineOrderService service) {
        this.service = service;
    }

    @GetMapping
    String list(@RequestParam(required = false) OrderStatus status, Model model) {
        List<Sale> open = service.open();
        model.addAttribute("orders", open.stream().filter(o -> status == null || o.getStatus() == status).toList());
        model.addAttribute("all", open.size());
        model.addAttribute("counts", open.stream().collect(Collectors.groupingBy(Sale::getStatus, Collectors.counting())));
        model.addAttribute("statuses", OPEN);
        model.addAttribute("status", status);
        model.addAttribute("late", open.stream().filter(service::isLate).map(Sale::getId).toList());
        model.addAttribute("withCourier", open.stream().filter(o -> o.getStatus().isOut()).map(Sale::getToCollect).reduce(BigDecimal.ZERO, BigDecimal::add));
        model.addAttribute("toCollect", open.stream().map(Sale::getToCollect).reduce(BigDecimal.ZERO, BigDecimal::add));
        return "online";
    }

    @PostMapping("/{id}/move")
    String move(@PathVariable Long id, @RequestParam OrderStatus to, @RequestParam(required = false) String courier,
                @RequestParam(required = false) String trackingNumber, RedirectAttributes flash) {
        return act(id, flash, "Order is now " + to.getLabel().toLowerCase() + ".", () -> service.move(id, to, courier, trackingNumber));
    }

    @PostMapping("/{id}/complete")
    String complete(@PathVariable Long id, @RequestParam(required = false) BigDecimal courierCost,
                    @RequestParam(defaultValue = "CASH") Wallet wallet, RedirectAttributes flash) {
        return act(id, flash, "Order completed.", () -> service.complete(id, courierCost, wallet));
    }

    @PostMapping("/{id}/reopen")
    String reopen(@PathVariable Long id, RedirectAttributes flash) {
        return act(id, flash, "Order is open again.", () -> service.reopen(id));
    }

    @PostMapping("/{id}/return")
    String takeBack(@PathVariable Long id, @RequestParam(required = false) BigDecimal courierCost,
                    @RequestParam(defaultValue = "CASH") Wallet wallet, RedirectAttributes flash) {
        return act(id, flash, "Parcel returned and goods put back in stock.", () -> service.takeBack(id, courierCost, wallet));
    }

    private static String act(Long id, RedirectAttributes flash, String done, Runnable action) {
        try {
            action.run();
            flash.addFlashAttribute("message", done);
        } catch (BusinessException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/sales/" + id;
    }
}
