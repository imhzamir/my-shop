package com.aaa.myshop.purchase;

import com.aaa.myshop.common.*;
import com.aaa.myshop.stock.*;
import com.aaa.myshop.pricing.*;
import com.aaa.myshop.product.*;
import com.aaa.myshop.supplier.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/purchases")
class PurchaseController {
    private final PurchaseService service;
    private final PurchaseRepository purchases;
    private final ProductRepository products;
    private final SupplierRepository suppliers;
    private final PricingService pricing;

    PurchaseController(PurchaseService service, PurchaseRepository purchases, ProductRepository products,
                       SupplierRepository suppliers, PricingService pricing) {
        this.service = service;
        this.purchases = purchases;
        this.products = products;
        this.suppliers = suppliers;
        this.pricing = pricing;
    }

    @GetMapping
    String list(@RequestParam(defaultValue = "0") int page, Model model) {
        model.addAttribute("purchases", purchases.findAllByOrderByIdDesc(PageRequest.of(Math.max(page, 0), 25)));
        return "purchases";
    }

    /** Codes with matching quantities pre-fill the form, as the dashboard's "Buy" links do. */
    @GetMapping("/new")
    String form(@RequestParam(defaultValue = "") List<String> code,
                @RequestParam(defaultValue = "") List<BigDecimal> qty,
                @RequestParam(required = false) Long supplier, Model model) {
        TradeForm form = new TradeForm();
        if (supplier != null) {
            form.setParty(suppliers.findById(supplier).map(Supplier::getName).orElse(null));
        }
        for (int i = 0; i < code.size(); i++) {
            form.getLines().add(new TradeForm.Row(code.get(i), i < qty.size() ? qty.get(i) : BigDecimal.ONE, null));
        }
        List<Part> parts = bySupplier(form);
        if (parts.size() > 1) {
            model.addAttribute("parts", parts);
        } else if (supplier == null && !parts.isEmpty()) {
            form.setParty(parts.getFirst().name());
        }
        return render(form, null, model);
    }

    @PostMapping
    String create(TradeForm form, BindingResult binding, Model model, RedirectAttributes flash) {
        if (binding.hasErrors()) {
            return render(form, "Check the date, quantities and costs.", model);
        }
        try {
            fillPrices(form);
            Purchase p = service.create(form.getDate(), form.getParty(), form.getPhone(), form.getNote(), form.toLines(), form.getWallet());
            flash.addFlashAttribute("message", p.getNumber() + " saved and stock updated.");
            return "redirect:/purchases/" + p.getId();
        } catch (BusinessException e) {
            return render(form, e.getMessage(), model);
        }
    }

    @GetMapping("/{id}")
    String show(@PathVariable Long id, Model model) {
        model.addAttribute("purchase", purchases.findWithItems(id).orElseThrow(() -> new NotFoundException("Purchase")));
        return "purchase";
    }

    @PostMapping("/{id}/cancel")
    String cancel(@PathVariable Long id, RedirectAttributes flash) {
        try {
            service.cancel(id);
            flash.addFlashAttribute("message", "Purchase cancelled and stock taken back out.");
        } catch (BusinessException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/purchases/" + id;
    }

    /** The lines that one supplier sells, to buy on a purchase of their own. */
    public record Part(Long supplier, String name, List<String> codes, List<BigDecimal> quantities) {
    }

    private List<Part> bySupplier(TradeForm form) {
        Map<Long, Part> parts = new LinkedHashMap<>();
        for (TradeForm.Row row : form.getLines()) {
            Long id = products.findByCode(StockService.Ref.of(row.getCode()).product()).map(Product::getSupplierId).orElse(null);
            if (id != null) {
                Part part = parts.computeIfAbsent(id, x -> new Part(x, suppliers.findById(x).map(Supplier::getName).orElse(""), new ArrayList<>(), new ArrayList<>()));
                part.codes().add(row.getCode());
                part.quantities().add(row.getQuantity());
            }
        }
        return List.copyOf(parts.values());
    }

    /** Fills what was left empty: fixed cost and profit from the product or else the shop's usual ones, then the sale price. */
    private void fillPrices(TradeForm form) {
        Pricing usual = pricing.get();
        for (TradeForm.Row row : form.getLines()) {
            if (row == null || row.getCode() == null || row.getPrice() == null) {
                continue;
            }
            Optional<Product> product = products.findByCode(StockService.Ref.of(row.getCode()).product());
            if (row.getFixedCost() == null) {
                row.setFixedCost(product.map(Product::getFixedCost).orElse(usual.getFixedCost()));
            }
            if (row.getSalePrice() == null) {
                BigDecimal percent = row.getProfitPercent() != null ? row.getProfitPercent()
                        : product.map(Product::getProfitPercent).orElse(usual.getProfitPercent());
                BigDecimal cost = Check.notNegative(row.getPrice(), "Buying price", 2)
                        .add(Check.notNegative(row.getFixedCost(), "Fixed cost", 2));
                row.setSalePrice(Pricing.salePrice(cost, PricingService.percent(percent)));
            }
        }
    }

    private String render(TradeForm form, String error, Model model) {
        model.addAttribute("usualFixedCost", pricing.get().getFixedCost());
        model.addAttribute("usualProfit", pricing.get().getProfitPercent());
        model.addAttribute("latestPrices", purchases.latestPrices().stream().collect(Collectors.toMap(r -> r[0], r -> r[1])));
        model.addAttribute("form", form);
        model.addAttribute("error", error);
        model.addAttribute("products", products.findActive());
        List<Supplier> all = suppliers.findAllByOrderByName();
        model.addAttribute("suppliers", all);
        model.addAttribute("supplierNames", all.stream().collect(Collectors.toMap(Supplier::getId, Supplier::getName)));
        return "purchase-form";
    }
}
