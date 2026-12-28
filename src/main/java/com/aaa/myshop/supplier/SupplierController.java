package com.aaa.myshop.supplier;

import com.aaa.myshop.common.BusinessException;
import com.aaa.myshop.product.CatalogService;
import com.aaa.myshop.supplier.SupplierService.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/suppliers")
class SupplierController {
    private final SupplierService service;

    SupplierController(SupplierService service) {
        this.service = service;
    }

    @GetMapping
    String list(@RequestParam(defaultValue = "") String q, Model model) {
        List<Summary> all = service.summaries();
        model.addAttribute("suppliers", all.stream().filter(s -> CatalogService.matches(q, Stream.of(s.name(), s.contactPerson(), s.phone())
                .filter(Objects::nonNull).collect(Collectors.joining(" ")))).toList());
        model.addAttribute("count", all.size());
        model.addAttribute("bought", all.stream().map(Summary::bought).reduce(BigDecimal.ZERO, BigDecimal::add));
        model.addAttribute("inStock", all.stream().map(Summary::inStock).reduce(BigDecimal.ZERO, BigDecimal::add));
        model.addAttribute("q", q);
        return "suppliers";
    }

    @PostMapping
    String add(Details details, RedirectAttributes flash) {
        try {
            Supplier s = service.add(details);
            flash.addFlashAttribute("message", s.getName() + " added.");
            return "redirect:/suppliers/" + s.getId();
        } catch (BusinessException e) {
            flash.addFlashAttribute("error", e.getMessage());
            flash.addFlashAttribute("input", details);
            return "redirect:/suppliers";
        }
    }

    @GetMapping("/{id}")
    String show(@PathVariable Long id, Model model) {
        model.addAttribute("supplier", service.get(id));
        model.addAttribute("summary", service.summary(id));
        model.addAttribute("items", service.items(id));
        model.addAttribute("bills", service.bills(id));
        return "supplier";
    }

    @PostMapping("/{id}")
    String update(@PathVariable Long id, Details details, RedirectAttributes flash) {
        try {
            service.update(id, details);
            flash.addFlashAttribute("message", "Supplier saved.");
        } catch (BusinessException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/suppliers/" + id;
    }
}
