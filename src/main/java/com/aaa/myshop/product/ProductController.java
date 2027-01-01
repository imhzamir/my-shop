package com.aaa.myshop.product;

import com.aaa.myshop.common.BusinessException;
import com.aaa.myshop.label.QrCode;
import com.aaa.myshop.pricing.PricingService;
import com.aaa.myshop.product.CatalogService.ProductInput;
import com.aaa.myshop.product.ProductRepository.TypeOption;
import com.aaa.myshop.stock.*;
import com.aaa.myshop.supplier.*;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
class ProductController {
    private final CatalogService catalog;
    private final ProductRepository products;
    private final CategoryRepository categories;
    private final StockMovementRepository movements;
    private final BatchService batches;
    private final QrCode qr;
    private final PricingService pricing;
    private final SupplierRepository suppliers;

    ProductController(CatalogService catalog, ProductRepository products, CategoryRepository categories,
                      StockMovementRepository movements, BatchService batches, QrCode qr, PricingService pricing,
                      SupplierRepository suppliers) {
        this.catalog = catalog;
        this.products = products;
        this.categories = categories;
        this.movements = movements;
        this.batches = batches;
        this.qr = qr;
        this.pricing = pricing;
        this.suppliers = suppliers;
    }

    @GetMapping("/products")
    String list(@RequestParam(defaultValue = "") String q, @RequestParam(required = false) Long category,
                @RequestParam(defaultValue = "") String type, @RequestParam(required = false) Long supplier,
                @RequestParam(defaultValue = "") String size, @RequestParam(defaultValue = "") String color,
                @RequestParam(defaultValue = "") String brand, @RequestParam(required = false) Origin origin,
                HttpServletRequest request, Model model) {
        // Staff do not see suppliers, so they cannot filter by one either.
        List<Supplier> known = request.isUserInRole("ADMIN") ? suppliers.findAllByOrderByName() : List.of();
        Long from = known.isEmpty() ? null : supplier;
        model.addAttribute("suppliers", known);
        model.addAttribute("supplierNames", known.stream().collect(Collectors.toMap(Supplier::getId, Supplier::getName)));
        model.addAttribute("supplier", from);
        model.addAttribute("types", products.types().stream().map(TypeOption::name).distinct().toList());
        model.addAttribute("type", type);
        model.addAttribute("products", products.filter(category, type, from, size, color, brand, origin).stream()
                .filter(p -> CatalogService.matches(q, p.getSearchText())).toList());
        model.addAttribute("sizes", products.sizes());
        model.addAttribute("colors", products.colors());
        model.addAttribute("brands", products.brands());
        model.addAttribute("origins", Origin.values());
        model.addAttribute("size", size);
        model.addAttribute("color", color);
        model.addAttribute("brand", brand);
        model.addAttribute("origin", origin);
        model.addAttribute("filtered", !(q + type + size + color + brand).isBlank() || from != null || category != null || origin != null);
        model.addAttribute("categories", categories.findAllByOrderByName());
        model.addAttribute("q", q);
        model.addAttribute("category", category);
        return "products";
    }

    @GetMapping("/products/new")
    String createForm(@RequestParam(required = false) Long category, @RequestParam(required = false) String like,
                      Model model) {
        if (like != null) { // another size or colour of a design the shop already has
            Product p = catalog.product(like);
            supplierOf(p).ifPresent(s -> model.addAttribute("supplier", s.getName()));
            return form(model, null, p.getCategory().getId(), new ProductInput(ownName(p), p.getUnit(), p.getSalePrice(),
                    p.getReorderLevel(), true, null, null, p.getBrand(), p.getOrigin(), p.getFixedCost(), p.getProfitPercent(), p.getProductType()));
        }
        return form(model, null, category, new ProductInput("", "pcs", null, BigDecimal.ZERO, true));
    }

    @PostMapping("/products")
    String create(@RequestParam(required = false) Long categoryId, @RequestParam(required = false) String supplier, ProductParams params, Model model,
                  RedirectAttributes flash) {
        try {
            List<Product> added = catalog.addProducts(categoryId, supplier, params.asNew());
            Product product = added.getFirst();
            if (added.size() > 1) {
                flash.addFlashAttribute("message", "%d products added, %s to %s. Record a purchase to put them in stock."
                        .formatted(added.size(), product.getCode(), added.getLast().getCode()));
                flash.addAttribute("category", categoryId).addAttribute("q", product.getDesign());
                return "redirect:/products";
            }
            flash.addFlashAttribute("message", product.getCode() + " added. Record a purchase to put it in stock.");
            return "redirect:/products/" + product.getCode();
        } catch (BusinessException e) {
            model.addAttribute("error", e.getMessage());
            model.addAttribute("supplier", supplier);
            return form(model, null, categoryId, params.asNew());
        }
    }

    @GetMapping("/products/{code}")
    String show(@PathVariable String code, Model model) {
        Product product = catalog.product(code);
        model.addAttribute("product", product);
        model.addAttribute("supplier", supplierOf(product).orElse(null));
        model.addAttribute("qrSvg", qr.svg(product.getCode()));
        model.addAttribute("batches", batches.ofProduct(product.getId()));
        model.addAttribute("sameDesign", products.findByCategoryIdOrderById(product.getCategory().getId()).stream()
                .filter(p -> p.getDesign().equalsIgnoreCase(product.getDesign()) && Objects.equals(p.getProductType(), product.getProductType())
                        && Objects.equals(p.getBrand(), product.getBrand()) && !p.getId().equals(product.getId())).toList());
        model.addAttribute("movements", movements.findByProductIdOrderByIdDesc(product.getId(), Limit.of(50)));
        return "product";
    }

    @GetMapping("/products/{code}/edit")
    String editForm(@PathVariable String code, Model model) {
        Product p = catalog.product(code);
        return form(model, p, p.getCategory().getId(),
                new ProductInput(ownName(p), p.getUnit(), p.getSalePrice(), p.getReorderLevel(), p.isActive(),
                        p.getSize(), p.getColor(), p.getBrand(), p.getOrigin(), p.getFixedCost(), p.getProfitPercent(), p.getProductType()));
    }

    @PostMapping("/products/{code}/edit")
    String edit(@PathVariable String code, ProductParams params, @RequestParam(defaultValue = "false") boolean active,
                Model model, RedirectAttributes flash) {
        try {
            // Without a price yet, it may stay without one until the first purchase.
            boolean unpriced = params.salePrice() == null && catalog.product(code).getSalePrice().signum() == 0;
            catalog.updateProduct(code, unpriced ? params.input(active, BigDecimal.ZERO) : params.input(active));
            flash.addFlashAttribute("message", "Product saved.");
            return "redirect:/products/" + code;
        } catch (BusinessException e) {
            Product p = catalog.product(code);
            model.addAttribute("error", e.getMessage());
            return form(model, p, p.getCategory().getId(), params.input(active));
        }
    }

    @GetMapping("/categories")
    String categories(Model model) {
        model.addAttribute("categories", categories.findAllByOrderByName());
        return "categories";
    }

    @PostMapping("/categories")
    String addCategory(@RequestParam String name, RedirectAttributes flash) {
        try {
            Category added = catalog.addCategory(name);
            flash.addFlashAttribute("message", added.getName() + " added with code " + added.getCode() + ".");
        } catch (BusinessException e) {
            flash.addFlashAttribute("error", e.getMessage());
            flash.addFlashAttribute("name", name);
        }
        return "redirect:/categories";
    }

    @PostMapping("/categories/{id}")
    String renameCategory(@PathVariable Long id, @RequestParam String name, RedirectAttributes flash) {
        try {
            catalog.renameCategory(id, name);
            flash.addFlashAttribute("message", "Category renamed.");
        } catch (BusinessException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/categories";
    }

    @PostMapping("/categories/{id}/delete")
    String deleteCategory(@PathVariable Long id, RedirectAttributes flash) {
        try {
            catalog.deleteCategory(id);
            flash.addFlashAttribute("message", "Category deleted.");
        } catch (BusinessException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/categories";
    }

    /** Empty when the item is named after its type, so the name follows if the type is changed. */
    private static String ownName(Product p) {
        return p.getDesign().equals(p.getProductType()) ? "" : p.getDesign();
    }

    private Optional<Supplier> supplierOf(Product product) {
        return Optional.ofNullable(product.getSupplierId()).flatMap(suppliers::findById);
    }

    private String form(Model model, Product product, Long categoryId, ProductInput input) {
        model.addAttribute("product", product);
        model.addAttribute("categoryId", categoryId);
        model.addAttribute("input", input);
        model.addAttribute("usualFixedCost", pricing.get().getFixedCost());
        model.addAttribute("usualProfit", pricing.get().getProfitPercent());
        model.addAttribute("origins", Origin.values());
        model.addAttribute("suppliers", suppliers.findAllByOrderByName());
        model.addAttribute("types", products.types().stream().filter(t -> product == null || t.categoryId().equals(categoryId)).toList());
        model.addAttribute("brands", products.brands());
        model.addAttribute("colors", products.colors());
        model.addAttribute("sizes", products.sizes());
        model.addAttribute("categories", categories.findAllByOrderByName());
        return "product-form";
    }

    record ProductParams(String name, String unit, BigDecimal salePrice, BigDecimal reorderLevel, String size,
                         String color, String brand, Origin origin, BigDecimal fixedCost,
                         BigDecimal profitPercent, String type) {
        ProductInput input(boolean active) {
            return input(active, salePrice);
        }

        /** A new product may be added without a price; its first purchase works one out. */
        ProductInput asNew() {
            return input(true, salePrice == null ? BigDecimal.ZERO : salePrice);
        }

        private ProductInput input(boolean active, BigDecimal price) {
            return new ProductInput(name, unit, price, reorderLevel == null ? BigDecimal.ZERO : reorderLevel, active,
                    size, color, brand, origin, fixedCost, profitPercent, type);
        }
    }
}
