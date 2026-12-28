package com.aaa.myshop.expense;

import com.aaa.myshop.common.*;
import java.math.BigDecimal;
import java.time.*;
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
    private final Clock clock;

    ExpenseController(ExpenseRepository expenses, Clock clock) {
        this.expenses = expenses;
        this.clock = clock;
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
               RedirectAttributes flash) {
        try {
            expenses.save(new Expense(Check.notFuture(date, LocalDate.now(clock)), Check.required(type, "Type", 40),
                    Check.positive(amount, "Amount", 2), Check.optional(note, "Note", 250)));
            flash.addFlashAttribute("message", "Expense saved.");
        } catch (BusinessException e) {
            flash.addFlashAttribute("error", e.getMessage());
            flash.addFlashAttribute("amount", amount);
            flash.addFlashAttribute("note", note);
            flash.addFlashAttribute("type", type);
        }
        return "redirect:/expenses";
    }

    @PostMapping("/{id}/delete")
    String delete(@PathVariable Long id, RedirectAttributes flash) {
        expenses.deleteById(id);
        flash.addFlashAttribute("message", "Expense deleted.");
        return "redirect:/expenses";
    }
}
