package com.aaa.myshop.sale;

import com.aaa.myshop.common.*;
import com.aaa.myshop.stock.*;
import com.aaa.myshop.customer.CustomerService;
import com.aaa.myshop.product.ProductRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/sales")
class SaleController {
    private final SaleService service;
    private final SaleRepository sales;
    private final ProductRepository products;
    private final CustomerService customers;
    private final BatchRepository batches;

    SaleController(SaleService service, SaleRepository sales, ProductRepository products,
                   CustomerService customers, BatchRepository batches) {
        this.service = service;
        this.sales = sales;
        this.products = products;
        this.customers = customers;
        this.batches = batches;
    }

    @GetMapping
    String list(@RequestParam(defaultValue = "0") int page, Model model) {
        model.addAttribute("sales", sales.findAllByOrderByIdDesc(PageRequest.of(Math.max(page, 0), 25)));
        return "sales";
    }

    @GetMapping("/new")
    String form(@RequestParam(required = false) Long customer, Model model) {
        TradeForm form = new TradeForm();
        form.setCustomerId(customer);
        return render(form, null, model);
    }

    @PostMapping
    String create(TradeForm form, BindingResult binding, HttpServletRequest request,
                  Model model, RedirectAttributes flash) {
        if (!request.isUserInRole("ADMIN")) {
            form.setDate(null); // staff sales always count for today
        }
        if (binding.hasErrors()) {
            return render(form, "Check the date, quantities, prices and discount.", model);
        }
        try {
            Sale s = service.create(form.getDate(),
                    new SaleService.Buyer(form.getCustomerId(), form.getParty(), form.getPhone()),
                    form.getDiscount(), form.getReceived(), request.getRemoteUser(), form.toLines());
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
        model.addAttribute("products", products.findActive());
        model.addAttribute("batches", batches.findAllOpen());
        model.addAttribute("customers", customers.accounts());
        return "sale-form";
    }
}
