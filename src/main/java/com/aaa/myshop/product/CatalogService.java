package com.aaa.myshop.product;

import com.aaa.myshop.common.*;
import com.aaa.myshop.pricing.*;
import com.aaa.myshop.supplier.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Stream;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class CatalogService {
    private static final int MAX_VARIANTS = 200;
    private static final int MAX_CODE = 8;
    private final CategoryRepository categories;
    private final ProductRepository products;
    private final SupplierService suppliers;

    CatalogService(CategoryRepository categories, ProductRepository products, SupplierService suppliers) {
        this.categories = categories;
        this.products = products;
        this.suppliers = suppliers;
    }

    /** name is the item or design and may be empty if there is a type; when adding, size and color may list several, separated by commas. */
    public record ProductInput(String name, String unit, BigDecimal salePrice, BigDecimal reorderLevel,
                               boolean active, String size, String color, String brand, Origin origin,
                               BigDecimal fixedCost, BigDecimal profitPercent, String type) {
        public ProductInput(String name, String unit, BigDecimal salePrice, BigDecimal reorderLevel,
                            boolean active, String size, String color, String brand, Origin origin) {
            this(name, unit, salePrice, reorderLevel, active, size, color, brand, origin, null, null, null);
        }

        public ProductInput(String name, String unit, BigDecimal salePrice, BigDecimal reorderLevel, boolean active) {
            this(name, unit, salePrice, reorderLevel, active, null, null, null, null);
        }

        public ProductInput withType(String type) {
            return new ProductInput(name, unit, salePrice, reorderLevel, active, size, color, brand, origin, fixedCost, profitPercent, type);
        }

        ProductInput with(String size, String color) {
            return new ProductInput(name, unit, salePrice, reorderLevel, active, size, color, brand, origin, fixedCost, profitPercent, type);
        }
    }

    /** The code comes from the name. */
    public Category addCategory(String name) {
        String cleanName = Check.required(name, "Category name", 80);
        return addCategory(cleanName, Codes.from(cleanName, MAX_CODE, "CAT", categories::existsByCode));
    }

    public Category addCategory(String name, String code) {
        String cleanName = Check.required(name, "Category name", 80);
        String cleanCode = Check.required(code, "Category code", MAX_CODE).toUpperCase(Locale.ROOT);
        if (!cleanCode.matches("[A-Z0-9]{2,8}")) {
            throw new BusinessException("Category code must be 2 to 8 English letters or digits, such as BATIK3PC.");
        }
        if (categories.existsByNameIgnoreCase(cleanName)) {
            throw new BusinessException("There is already a category called " + cleanName + ".");
        }
        if (categories.existsByCode(cleanCode)) {
            throw new BusinessException("Category code " + cleanCode + " is already used.");
        }
        return categories.save(new Category(cleanName, cleanCode));
    }

    /** The code never changes, because it is printed on labels. */
    public void renameCategory(Long id, String name) {
        Category category = categories.lockById(id).orElseThrow(() -> new NotFoundException("Category"));
        String cleanName = Check.required(name, "Category name", 80);
        if (categories.existsByNameIgnoreCaseAndIdNot(cleanName, id)) {
            throw new BusinessException("There is already a category called " + cleanName + ".");
        }
        category.rename(cleanName);
    }

    public void deleteCategory(Long id) {
        Category category = categories.lockById(id).orElseThrow(() -> new NotFoundException("Category"));
        if (products.existsByCategoryId(id)) {
            throw new BusinessException(category.getName() + " has products, so it cannot be deleted.");
        }
        categories.delete(category);
    }

    public Product addProduct(Long categoryId, String supplierName, ProductInput input) {
        return addProducts(categoryId, supplierName, input).getFirst();
    }

    /** Adds one product for every colour and size, each with its own code and stock. The supplier is part of the code, so it is needed. A new supplier name is added to the suppliers. */
    public List<Product> addProducts(Long categoryId, String supplierName, ProductInput input) {
        if (categoryId == null) {
            throw new BusinessException("Choose a category.");
        }
        Category category = categories.lockById(categoryId).orElseThrow(() -> new NotFoundException("Category"));
        List<String> sizes = split(input.size()).map(CatalogService::size).distinct().toList();
        List<String> colors = split(input.color()).map(CatalogService::color).distinct().toList();
        int count = Math.max(sizes.size(), 1) * Math.max(colors.size(), 1);
        if (count > MAX_VARIANTS) {
            throw new BusinessException("That makes %d products. Add at most %d at a time.".formatted(count, MAX_VARIANTS));
        }
        Supplier supplier = suppliers.named(supplierName, null);
        if (supplier == null) {
            throw new BusinessException("Enter the supplier. It becomes part of the product code.");
        }
        String supplierCode = suppliers.codeOf(supplier);
        ProductInput typed = input.withType(type(input.type(), categoryId, 0L));
        Map<String, Product> existing = new HashMap<>();
        products.findByCategoryIdOrderById(categoryId).forEach(p -> existing.put(key(p), p));
        List<Product> added = new ArrayList<>();
        for (String color : colors.isEmpty() ? Collections.singletonList((String) null) : colors) {
            for (String size : sizes.isEmpty() ? Collections.singletonList((String) null) : sizes) {
                Product product = new Product(category, category.takeProductCode(supplierCode), supplier.getId());
                apply(product, typed.with(size, color));
                rejectCopy(existing.put(key(product), product));
                added.add(products.save(product));
            }
        }
        return added;
    }

    public void updateProduct(String code, ProductInput input) {
        // Locked so an edit cannot overwrite the stock of a sale happening at the same time.
        Product product = products.lockByCodes(List.of(code)).stream().findFirst()
                .orElseThrow(() -> new NotFoundException("Product"));
        String before = key(product);
        apply(product, input.withType(type(input.type(), product.getCategory().getId(), product.getId())));
        if (!key(product).equals(before)) {
            products.findByCategoryIdOrderById(product.getCategory().getId()).stream()
                    .filter(p -> p != product && key(p).equals(key(product))).findFirst().ifPresent(CatalogService::rejectCopy);
        }
    }

    private static void rejectCopy(Product same) {
        if (same != null) {
            throw new BusinessException(same.getName() + " already exists as " + same.getCode()
                    + ". For new goods of the same item, record a purchase: it becomes a new batch.");
        }
    }

    /** Two products with the same key are the same item. */
    private static String key(Product p) {
        return (p.getName() + "|" + p.getProductType() + "|" + p.getOrigin() + "|" + p.getSupplierId()).toLowerCase(Locale.ROOT);
    }

    private static Stream<String> split(String text) {
        return text == null ? Stream.empty() : Arrays.stream(text.split("[,\n]")).map(String::strip).filter(s -> !s.isEmpty());
    }

    /** jeans and Jeans are one type: the spelling its category already uses wins. */
    private String type(String text, Long categoryId, Long exceptId) {
        String type = Check.optional(text, "Type", 60);
        if (type == null) {
            return null;
        }
        return products.spellings(categoryId, type, exceptId, Limit.of(1)).stream().findFirst()
                .orElse(type.substring(0, 1).toUpperCase(Locale.ROOT) + type.substring(1));
    }

    /** xl and XL are one size. */
    private static String size(String text) {
        String size = Check.optional(text, "Size", 20);
        return size != null && size.matches("[0-9]*[a-zA-Z]{1,3}") ? size.toUpperCase(Locale.ROOT) : size;
    }

    private static String color(String text) {
        String color = Check.optional(text, "Colour", 30);
        return color == null ? null : color.substring(0, 1).toUpperCase(Locale.ROOT) + color.substring(1).toLowerCase(Locale.ROOT);
    }

    private static void apply(Product product, ProductInput in) {
        String design = Check.optional(in.name(), "Item name", 120);
        if (design == null && in.type() == null) {
            throw new BusinessException("Enter an item name or a type.");
        }
        product.describe(design == null ? in.type() : design, in.type(), size(in.size()), color(in.color()),
                Check.optional(in.brand(), "Brand", 60), in.origin(), Check.required(in.unit(), "Unit", 20),
                Check.notNegative(in.salePrice(), "Sale price", 2),
                in.fixedCost() == null ? null : Check.notNegative(in.fixedCost(), "Fixed cost", 2),
                in.profitPercent() == null ? null : PricingService.percent(in.profitPercent()),
                Check.notNegative(in.reorderLevel(), "Reorder level", 0), in.active());
    }

    /** True if every typed word appears somewhere, so "panjabi 42" finds "Cotton panjabi, White, 42". */
    public static boolean matches(String typed, String text) {
        String all = text.toLowerCase(Locale.ROOT);
        return Arrays.stream(SecretCode.cutFrom(typed).toLowerCase(Locale.ROOT).split("\\s+")).allMatch(all::contains);
    }

    @Transactional(readOnly = true)
    public List<Product> search(String typed) {
        return products.filter(null, "", null, "", "", "", null).stream().filter(p -> matches(typed, p.getSearchText())).toList();
    }

    /** Active products for a typed name or a scanned code, also one of a batch. An exact match comes first. */
    @Transactional(readOnly = true)
    public List<Product> find(String typed, int limit) {
        String text = SecretCode.cutFrom(typed).toLowerCase(Locale.ROOT).replaceFirst("^(.+-\\d{3,})-(\\d{2}|[1-9]\\d{2,8})$", "$1");
        if (text.isEmpty()) {
            return List.of();
        }
        String longest = Arrays.stream(text.split("\\s+")).max(Comparator.comparingInt(String::length)).orElseThrow();
        return products.findActiveContaining(longest).stream().filter(p -> matches(text, p.getSearchText()))
                .sorted(Comparator.comparing((Product p) -> !p.getCode().equalsIgnoreCase(text) && !p.getName().equalsIgnoreCase(text)))
                .limit(limit).toList();
    }

    @Transactional(readOnly = true)
    public Product product(String code) {
        return products.findByCode(code).orElseThrow(() -> new NotFoundException("Product"));
    }
}
