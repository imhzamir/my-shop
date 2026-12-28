package com.aaa.myshop.stock;

import com.aaa.myshop.common.BusinessException;
import com.aaa.myshop.product.ProductRepository;
import java.math.BigDecimal;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/adjustments")
class StockController {
    private final StockService stock;
    private final StockMovementRepository movements;
    private final ProductRepository products;

    StockController(StockService stock, StockMovementRepository movements, ProductRepository products) {
        this.stock = stock;
        this.movements = movements;
        this.products = products;
    }

    @GetMapping
    String page(@RequestParam(required = false) String code, Model model) {
        if (!model.containsAttribute("code")) {
            model.addAttribute("code", code);
        }
        model.addAttribute("products", products.findActive());
        model.addAttribute("adjustments", movements.findByTypeOrderByIdDesc(MovementType.ADJUSTMENT, Limit.of(50)));
        return "adjustments";
    }

    @PostMapping
    String adjust(@RequestParam String code, @RequestParam(required = false) BigDecimal quantity,
                  @RequestParam boolean increase, @RequestParam String reason, RedirectAttributes flash) {
        try {
            stock.adjust(code, quantity, increase, reason);
            flash.addFlashAttribute("message", "Stock adjusted.");
        } catch (BusinessException e) {
            flash.addFlashAttribute("error", e.getMessage());
            flash.addFlashAttribute("code", code);
            flash.addFlashAttribute("quantity", quantity);
            flash.addFlashAttribute("increase", increase);
            flash.addFlashAttribute("reason", reason);
        }
        return "redirect:/adjustments";
    }
}
