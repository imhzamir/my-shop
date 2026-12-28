package com.aaa.myshop.pricing;

import com.aaa.myshop.common.BusinessException;
import java.math.BigDecimal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/settings")
class PricingController {
    private final PricingService service;

    PricingController(PricingService service) {
        this.service = service;
    }

    @GetMapping
    String page(Model model) {
        Pricing p = service.get();
        BigDecimal bought = BigDecimal.valueOf(500);
        BigDecimal cost = bought.add(p.getFixedCost());
        model.addAttribute("pricing", p);
        model.addAttribute("bought", bought);
        model.addAttribute("cost", cost);
        model.addAttribute("sale", Pricing.salePrice(cost, p.getProfitPercent()));
        model.addAttribute("secret", SecretCode.of(cost));
        model.addAttribute("letters", SecretCode.LETTERS.split(""));
        return "settings";
    }

    @PostMapping
    String change(@RequestParam(required = false) BigDecimal fixedCost, @RequestParam(required = false) BigDecimal profitPercent,
                  RedirectAttributes flash) {
        try {
            service.change(fixedCost, profitPercent);
            flash.addFlashAttribute("message", "Price settings saved. They apply to purchases from now on.");
        } catch (BusinessException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/settings";
    }
}
