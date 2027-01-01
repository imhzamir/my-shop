package com.aaa.myshop.label;

import com.aaa.myshop.common.*;
import com.aaa.myshop.product.*;
import com.aaa.myshop.purchase.*;
import com.aaa.myshop.stock.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import org.springframework.http.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
class LabelController {
    private static final int MAX_LABELS = 1000;
    private final ProductRepository products;
    private final PurchaseRepository purchases;
    private final BatchRepository batches;
    private final CatalogService catalog;
    private final QrCode qr;

    LabelController(ProductRepository products, PurchaseRepository purchases, BatchRepository batches,
                    CatalogService catalog, QrCode qr) {
        this.products = products;
        this.purchases = purchases;
        this.batches = batches;
        this.catalog = catalog;
        this.qr = qr;
    }

    record Label(Product product, String code, BigDecimal price, String secret, String svg) {
    }

    /** One line of the form. batch is null for a product with nothing in stock, whose label has only the product code. */
    public record Choice(Product product, Batch batch, Integer copies) {
        public String getCode() { return batch == null ? product.getCode() : batch.getCode(); }
        public BigDecimal getPrice() { return batch == null ? product.getSalePrice() : batch.getPrice(); }
    }

    /** Pick batches and copies; a purchase or a single product shows only its own batches with the copies filled in. */
    @GetMapping("/labels")
    String choose(@RequestParam(required = false) Long purchase, @RequestParam(required = false) String code,
                  Model model) {
        List<Choice> choices = new ArrayList<>();
        if (purchase != null) {
            purchases.findWithItems(purchase).filter(p -> !p.isVoided()).ifPresent(p -> p.getItems().forEach(i ->
                    choices.add(new Choice(i.getProduct(), i.getBatch(), i.getQuantity().setScale(0, RoundingMode.CEILING)
                            .min(BigDecimal.valueOf(MAX_LABELS)).intValue()))));
        } else if (code != null) {
            Product product = catalog.product(code);
            batches.findOpen(product.getId()).forEach(b -> choices.add(new Choice(product, b, null)));
            Batch newest = choices.isEmpty() ? null : choices.removeLast().batch();
            choices.add(new Choice(product, newest, 1));
        } else {
            Map<Long, List<Batch>> open = new HashMap<>();
            batches.findAllOpen().forEach(b -> open.computeIfAbsent(b.getProduct().getId(), id -> new ArrayList<>()).add(b));
            for (Product product : products.findActive()) {
                List<Batch> own = open.getOrDefault(product.getId(), List.of());
                own.forEach(b -> choices.add(new Choice(product, b, null)));
                if (own.isEmpty()) {
                    choices.add(new Choice(product, null, null));
                }
            }
        }
        model.addAttribute("choices", choices);
        model.addAttribute("partial", purchase != null || code != null);
        return "labels";
    }

    @PostMapping("/labels/print")
    String print(@RequestParam Map<String, String> params, @RequestParam(defaultValue = "sheet") String size,
                 Model model) {
        List<Label> labels = new ArrayList<>();
        try {
            for (Map.Entry<String, String> entry : params.entrySet()) {
                int copies = entry.getKey().startsWith("copies_") ? parse(entry.getValue()) : 0;
                if (labels.size() + copies > MAX_LABELS) {
                    throw new BusinessException("Print at most " + MAX_LABELS + " labels at a time.");
                }
                if (copies > 0) {
                    labels.addAll(Collections.nCopies(copies, label(entry.getKey().substring("copies_".length()))));
                }
            }
            if (labels.isEmpty()) {
                throw new BusinessException("Enter the number of copies for at least one product.");
            }
        } catch (BusinessException e) {
            model.addAttribute("error", e.getMessage());
            return choose(null, null, model);
        }
        model.addAttribute("labels", labels);
        model.addAttribute("roll", "roll".equals(size));
        return "labels-print";
    }

    private Label label(String code) {
        StockService.Ref ref = StockService.Ref.of(code);
        if (ref.batch() == null) {
            Product product = catalog.product(ref.product());
            return new Label(product, product.getCode(), product.getSalePrice(), "", qr.svg(product.getCode()));
        }
        Batch batch = batches.find(ref.product(), ref.batch()).orElseThrow(() -> new NotFoundException("Batch"));
        String secret = batch.getSecretCode();
        return new Label(batch.getProduct(), batch.getCode(), batch.getPrice(), secret,
                qr.svg(secret.isEmpty() ? batch.getCode() : batch.getCode() + " " + secret));
    }

    @GetMapping("/products/{code}/qr.svg")
    ResponseEntity<String> svg(@PathVariable String code) {
        return ResponseEntity.ok().contentType(MediaType.valueOf("image/svg+xml"))
                .body(qr.svg(catalog.product(code).getCode()));
    }

    private static int parse(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        if (!value.strip().matches("\\d{1,4}")) {
            throw new BusinessException("Copies must be a whole number.");
        }
        return Integer.parseInt(value.strip());
    }
}
