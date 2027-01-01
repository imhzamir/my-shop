package com.aaa.myshop.sale;

import com.aaa.myshop.cash.CashService;
import com.aaa.myshop.common.*;
import com.aaa.myshop.config.ShopProperties;
import com.aaa.myshop.customer.CustomerService;
import com.aaa.myshop.product.*;
import com.aaa.myshop.stock.*;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/sales")
class SaleController {
    private static final int MAX_FOUND = 30;
    private final SaleService service;
    private final SaleRepository sales;
    private final ProductRepository products;
    private final CustomerService customers;
    private final BatchRepository batches;
    private final CatalogService catalog;
    private final CashService cash;
    private final ShopProperties shop;

    SaleController(SaleService service, SaleRepository sales, ProductRepository products,
                   CustomerService customers, BatchRepository batches, CatalogService catalog, CashService cash, ShopProperties shop) {
        this.service = service;
        this.sales = sales;
        this.products = products;
        this.customers = customers;
        this.batches = batches;
        this.catalog = catalog;
        this.cash = cash;
        this.shop = shop;
    }

    @GetMapping
    String list(@RequestParam(defaultValue = "0") int page, @RequestParam(required = false) Channel channel, Model model) {
        PageRequest wanted = PageRequest.of(Math.max(page, 0), 25);
        model.addAttribute("sales", channel == null ? sales.findAllByOrderByIdDesc(wanted) : sales.findByChannelOrderByIdDesc(channel, wanted));
        model.addAttribute("channel", channel);
        model.addAttribute("channels", Channel.values());
        return "sales";
    }

    @GetMapping("/new")
    String form(@RequestParam(required = false) Long customer, @RequestParam(defaultValue = "false") boolean online, Model model) {
        TradeForm form = new TradeForm();
        form.setOnline(online);
        form.setCustomerId(customer);
        return render(form, null, model);
    }

    /** The sale form asks for products as someone types or scans, so it never has to hold the whole shop. */
    @GetMapping("/products")
    String products(@RequestParam(defaultValue = "") String q, Model model) {
        addProducts(catalog.find(q, MAX_FOUND), model);
        return "parts :: found-products";
    }

    @GetMapping("/customers")
    String customers(@RequestParam(defaultValue = "") String q, Model model) {
        String find = q.strip().toLowerCase(Locale.ROOT);
        model.addAttribute("customers", find.isEmpty() ? List.of() : customers.accounts().stream()
                .filter(a -> a.getLabel().toLowerCase(Locale.ROOT).contains(find)).limit(MAX_FOUND).toList());
        return "parts :: customers";
    }

    @PostMapping
    String create(TradeForm form, BindingResult binding, HttpServletRequest request,
                  Model model, RedirectAttributes flash) {
        boolean admin = request.isUserInRole("ADMIN");
        if (!admin) {
            form.setDate(null); // staff sales always count for today
        }
        if (binding.hasErrors()) {
            return render(form, "Check the date, quantities, prices and discount.", model);
        }
        try {
            Sale s = service.create(form.getDate(),
                    new SaleService.Buyer(form.getCustomerId(), form.getParty(), form.getPhone()),
                    form.getDiscount(), form.totalReceived(), request.getRemoteUser(), form.toLines(),
                    admin ? null : shop.staffMaxDiscountPercent(),
                    form.isOnline() ? new SaleService.Delivery(form.getSource(), form.getAddress(), form.getDeliveryCharge()) : null,
                    new SaleService.Payment(form.getWallet(), form.getOtherWallet(), form.isOnline() ? null : form.getOtherAmount()));
            flash.addFlashAttribute("message", s.getNumber() + " saved and stock updated.");
            return "redirect:/sales/" + s.getId();
        } catch (BusinessException e) {
            return render(form, e.getMessage(), model);
        }
    }

    @GetMapping("/{id}")
    String show(@PathVariable Long id, Model model) {
        Sale sale = service.bill(id);
        model.addAttribute("sale", sale);
        model.addAttribute("paid", cash.paid(id));
        model.addAttribute("steps", List.of(OrderStatus.NEW, OrderStatus.PACKED, OrderStatus.SENT, OrderStatus.DELIVERED, OrderStatus.COMPLETED));
        if (sale.getCustomer() != null) {
            model.addAttribute("balance", customers.balance(sale.getCustomer().getId()));
        }
        return "sale";
    }

    @PostMapping("/{id}/cancel")
    String cancel(@PathVariable Long id, RedirectAttributes flash) {
        try {
            service.cancel(id);
            flash.addFlashAttribute("message", "Sale cancelled and goods returned to stock.");
        } catch (BusinessException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/sales/" + id;
    }

    private String render(TradeForm form, String error, Model model) {
        model.addAttribute("form", form);
        model.addAttribute("error", error);
        model.addAttribute("sources", SaleService.SOURCES);
        // Only what the form already has on it; the rest is looked up.
        List<String> codes = form.toLines().stream().map(l -> StockService.Ref.of(l.code()).product()).toList();
        addProducts(codes.isEmpty() ? List.of() : products.findActiveByCodes(codes), model);
        model.addAttribute("customers", form.getCustomerId() == null ? List.of()
                : customers.accounts().stream().filter(a -> a.id().equals(form.getCustomerId())).toList());
        return "sale-form";
    }

    private void addProducts(List<Product> found, Model model) {
        model.addAttribute("products", found);
        model.addAttribute("batches", found.isEmpty() ? List.of() : batches.findOpenOf(found.stream().map(Product::getId).toList()));
    }
}
