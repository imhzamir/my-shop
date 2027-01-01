package com.aaa.myshop.expense;

import com.aaa.myshop.cash.Wallet;
import com.aaa.myshop.common.BusinessException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/expenses")
class ExpenseController {
    private static final List<String> TYPES =
            List.of("Rent", "Salary", "Electricity", "Transport", "Internet and phone", "Packaging", "Repair", "Other");
    private final ExpenseRepository expenses;
    private final ExpenseService service;

    ExpenseController(ExpenseRepository expenses, ExpenseService service) {
        this.expenses = expenses;
        this.service = service;
    }

    @GetMapping
    String page(@RequestParam(defaultValue = "0") int page, Model model) {
        model.addAttribute("types", TYPES);
        model.addAttribute("expenses", expenses.findAllByOrderByExpenseDateDescIdDesc(PageRequest.of(Math.max(page, 0), 25)));
        return "expenses";
    }

    @PostMapping
    String add(@RequestParam(required = false) LocalDate date, @RequestParam String type,
               @RequestParam(required = false) BigDecimal amount, @RequestParam(required = false) String note,
               @RequestParam(required = false) Wallet wallet, RedirectAttributes flash) {
        try {
            service.add(date, type, amount, note, wallet);
            flash.addFlashAttribute("message", "Expense saved.");
        } catch (BusinessException e) {
            flash.addFlashAttribute("error", e.getMessage());
            flash.addFlashAttribute("amount", amount);
            flash.addFlashAttribute("note", note);
            flash.addFlashAttribute("type", type);
            flash.addFlashAttribute("wallet", wallet);
        }
        return "redirect:/expenses";
    }

    @PostMapping("/{id}/cancel")
    String cancel(@PathVariable Long id, RedirectAttributes flash) {
        service.cancel(id);
        flash.addFlashAttribute("message", "Expense cancelled.");
        return "redirect:/expenses";
    }
}
