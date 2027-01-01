package com.aaa.myshop.cash;

import com.aaa.myshop.cash.CashService.Count;
import com.aaa.myshop.common.*;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/cash")
class CashController {
    private final CashService service;
    private final Clock clock;

    CashController(CashService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    @GetMapping
    String page(@RequestParam(required = false) LocalDate day, Model model) {
        LocalDate started = service.startedOn();
        model.addAttribute("started", started);
        if (started != null) {
            LocalDate today = LocalDate.now(clock);
            LocalDate shown = day == null || day.isAfter(today) ? today : day.isBefore(started) ? started : day;
            model.addAttribute("day", shown);
            model.addAttribute("balances", service.balances());
            model.addAttribute("rows", service.day(shown));
            model.addAttribute("entries", service.entries(shown));
            model.addAttribute("counts", service.counts(30));
            model.addAttribute("missed", service.missedCount());
        }
        return "cash";
    }

    @PostMapping("/start")
    String start(@RequestParam Map<String, String> sent, RedirectAttributes flash) {
        return act(flash, () -> {
            Map<Wallet, BigDecimal> opening = new EnumMap<>(Wallet.class);
            for (Wallet w : Wallet.values()) {
                String text = sent.getOrDefault(w.name(), "");
                try {
                    opening.put(w, text.isBlank() ? null : new BigDecimal(text.strip()));
                } catch (NumberFormatException e) {
                    throw new BusinessException(w.getLabel() + " must be a number.");
                }
            }
            service.start(LocalDate.now(clock), opening);
            return "Cash book started.";
        });
    }

    /** Staff count here too, so this page never shows what should be there. */
    @GetMapping("/count")
    String countForm(Model model) {
        LocalDate today = LocalDate.now(clock);
        model.addAttribute("started", service.startedOn());
        model.addAttribute("counts", service.counts(30).stream().filter(c -> c.wallet() == Wallet.CASH && c.day().equals(today)).toList());
        return "cash-count";
    }

    @PostMapping("/count")
    String count(@RequestParam(required = false) BigDecimal counted, @RequestParam(required = false) Wallet wallet,
                 @RequestParam(required = false) String note, HttpServletRequest request, RedirectAttributes flash) {
        boolean admin = request.isUserInRole("ADMIN");
        try {
            Count count = service.count(LocalDate.now(clock), admin && wallet != null ? wallet : Wallet.CASH, counted, note);
            // Missing money is shown in red.
            flash.addFlashAttribute(admin && count.getDifference().signum() < 0 ? "error" : "message", admin ? result(count) : "Count saved: " + new Bdt().money(count.counted()) + ".");
            return admin ? "redirect:/cash" : "redirect:/cash/count";
        } catch (BusinessException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/cash/count";
        }
    }

    @PostMapping("/move")
    String move(@RequestParam(required = false) Wallet from, @RequestParam(required = false) Wallet to,
                @RequestParam(required = false) BigDecimal amount, @RequestParam(required = false) String note, RedirectAttributes flash) {
        return act(flash, () -> {
            service.move(from, to, amount, note);
            return "Money moved.";
        });
    }

    @PostMapping("/moves/{ref}/cancel")
    String cancel(@PathVariable Long ref, RedirectAttributes flash) {
        return act(flash, () -> {
            service.cancelMove(ref);
            return "Entry cancelled.";
        });
    }

    private static String result(Count count) {
        BigDecimal off = count.getDifference();
        String name = count.wallet().getLabel();
        return off.signum() == 0 ? name + " is right: " + new Bdt().money(count.counted()) + "."
                : name + (off.signum() < 0 ? " is short by " : " has extra ") + new Bdt().money(off.abs()) + ".";
    }

    private static String act(RedirectAttributes flash, java.util.function.Supplier<String> action) {
        try {
            flash.addFlashAttribute("message", action.get());
        } catch (BusinessException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/cash";
    }
}
