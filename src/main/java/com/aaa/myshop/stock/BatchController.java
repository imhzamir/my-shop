package com.aaa.myshop.stock;

import com.aaa.myshop.common.*;
import com.aaa.myshop.product.*;
import com.aaa.myshop.stock.BatchService.Row;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/batches")
class BatchController {
    private final BatchService service;
    private final StockService stock;
    private final CategoryRepository categories;

    BatchController(BatchService service, StockService stock, CategoryRepository categories) {
        this.service = service;
        this.stock = stock;
        this.categories = categories;
    }

    @GetMapping
    String list(@RequestParam(defaultValue = "") String q, @RequestParam(required = false) Long category,
                @RequestParam(required = false) Origin origin, Model model) {
        List<Row> rows = service.inStock(category, origin).stream()
                .filter(r -> CatalogService.matches(q, r.name() + " " + r.getCode() + " " + (r.supplier() == null ? "" : r.supplier()))).toList();
        model.addAttribute("batches", rows);
        model.addAttribute("value", value(rows));
        model.addAttribute("old", rows.stream().filter(Row::old).count());
        model.addAttribute("oldValue", value(rows.stream().filter(Row::old).toList()));
        model.addAttribute("categories", categories.findAllByOrderByName());
        model.addAttribute("origins", Origin.values());
        model.addAttribute("q", q);
        model.addAttribute("category", category);
        model.addAttribute("origin", origin);
        return "batches";
    }

    @PostMapping("/{id}/price")
    String price(@PathVariable Long id, @RequestParam(required = false) BigDecimal price, @RequestParam String product,
                 RedirectAttributes flash) {
        try {
            service.setPrice(id, price);
            flash.addFlashAttribute("message", "Batch price saved.");
        } catch (BusinessException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        flash.addAttribute("code", product);
        return "redirect:/products/{code}";
    }

    @PostMapping("/{id}/cost")
    String cost(@PathVariable Long id, @RequestParam(required = false) BigDecimal cost, @RequestParam String product,
                RedirectAttributes flash) {
        try {
            stock.setMissingCost(id, cost);
            flash.addFlashAttribute("message", "Cost saved. The profit of its sales is corrected.");
        } catch (BusinessException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        flash.addAttribute("code", product);
        return "redirect:/products/{code}";
    }

    private static BigDecimal value(List<Row> rows) {
        return rows.stream().map(Row::getValue).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
