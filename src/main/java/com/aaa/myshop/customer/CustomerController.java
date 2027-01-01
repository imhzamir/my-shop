package com.aaa.myshop.customer;

import com.aaa.myshop.cash.Wallet;
import com.aaa.myshop.common.BusinessException;
import com.aaa.myshop.customer.CustomerService.Account;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/customers")
class CustomerController {
    private final CustomerService service;

    CustomerController(CustomerService service) {
        this.service = service;
    }

    @GetMapping
    String list(@RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "false") boolean due, Model model) {
        List<Account> all = service.accounts();
        String find = q.strip().toLowerCase(Locale.ROOT);
        model.addAttribute("accounts", all.stream().filter(a -> !due || a.isOwing())
                .filter(a -> a.getLabel().toLowerCase(Locale.ROOT).contains(find)).toList());
        model.addAttribute("total", all.stream().filter(Account::isOwing).map(Account::balance).reduce(BigDecimal.ZERO, BigDecimal::add));
        model.addAttribute("owing", all.stream().filter(Account::isOwing).count());
        model.addAttribute("late", all.stream().filter(service::isLate).map(Account::id).toList());
        model.addAttribute("lateTotal", all.stream().filter(service::isLate).map(Account::balance).reduce(BigDecimal.ZERO, BigDecimal::add));
        model.addAttribute("any", !all.isEmpty());
        model.addAttribute("q", q);
        model.addAttribute("due", due);
        return "customers";
    }

    @PostMapping
    String add(@RequestParam String name, @RequestParam(required = false) String phone,
               @RequestParam(required = false) String address, RedirectAttributes flash) {
        try {
            Customer c = service.add(name, phone, address);
            flash.addFlashAttribute("message", c.getName() + " added.");
            return "redirect:/customers/" + c.getId();
        } catch (BusinessException e) {
            flash.addFlashAttribute("error", e.getMessage());
            flash.addFlashAttribute("name", name);
            flash.addFlashAttribute("phone", phone);
            flash.addFlashAttribute("address", address);
            return "redirect:/customers";
        }
    }

    @GetMapping("/{id}")
    String show(@PathVariable Long id, Model model) {
        model.addAttribute("customer", service.get(id));
        model.addAttribute("balance", service.balance(id));
        model.addAttribute("ledger", service.ledger(id));
        return "customer";
    }

    @PostMapping("/{id}")
    String update(@PathVariable Long id, @RequestParam String name, @RequestParam(required = false) String phone,
                  @RequestParam(required = false) String address, RedirectAttributes flash) {
        return act(id, flash, "Customer saved.", () -> service.update(id, name, phone, address));
    }

    @PostMapping("/{id}/payments")
    String pay(@PathVariable Long id, @RequestParam(required = false) LocalDate date,
               @RequestParam(required = false) BigDecimal amount, @RequestParam(required = false) String note,
               @RequestParam(defaultValue = "CASH") Wallet wallet, HttpServletRequest request, RedirectAttributes flash) {
        LocalDate day = request.isUserInRole("ADMIN") ? date : null; // staff payments always count for today
        return act(id, flash, "Payment saved.", () -> service.pay(id, day, amount, note, request.getRemoteUser(), wallet));
    }

    @PostMapping("/{id}/old-dues")
    String oldDue(@PathVariable Long id, @RequestParam(required = false) LocalDate date,
                  @RequestParam(required = false) BigDecimal amount, @RequestParam(required = false) String note,
                  HttpServletRequest request, RedirectAttributes flash) {
        return act(id, flash, "Old due added.", () -> service.addOldDue(id, date, amount, note, request.getRemoteUser()));
    }

    @PostMapping("/{id}/entries/{entryId}/cancel")
    String cancel(@PathVariable Long id, @PathVariable Long entryId, RedirectAttributes flash) {
        return act(id, flash, "Entry cancelled.", () -> service.cancelEntry(id, entryId));
    }

    private static String act(Long id, RedirectAttributes flash, String done, Runnable action) {
        try {
            action.run();
            flash.addFlashAttribute("message", done);
        } catch (BusinessException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/customers/" + id;
    }
}
