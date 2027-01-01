package com.aaa.myshop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.aaa.myshop.common.Bdt;
import com.aaa.myshop.label.QrCode;
import com.aaa.myshop.product.*;
import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.regex.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** Renders every page against the demo data. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
@Import(TestDatabase.class)
class PagesTest {
    @Autowired MockMvc mvc;
    @Autowired CatalogService catalog;

    @ParameterizedTest
    @ValueSource(strings = {"/", "/?period=today", "/?period=7d", "/?period=90d", "/?period=year",
            "/?from=2001-01-01&to=2001-02-01", "/?from=1900-01-01&to=2100-01-01", "/reports", "/reports?period=year",
            "/products", "/products?q=DRESS", "/products?category=", "/products/new", "/products/DRESSES-GAUS-001",
            "/products/DRESSES-GAUS-001/edit", "/products/DRESSES-GAUS-001/qr.svg", "/categories", "/sales", "/sales?page=2", "/sales?channel=ONLINE", "/sales?channel=STORE&page=1", "/sales/new?online=true", "/online", "/online?status=NEW", "/reports?by=CHANNEL",
            "/sales/new", "/sales/1", "/purchases", "/purchases/1", "/purchases/new",
            "/purchases/new?code=DRESSES-GAUS-001&code=DRESSES-GAUS-002&qty=5&qty=6", "/adjustments", "/adjustments?code=DRESSES-GAUS-001",
            "/expenses", "/users", "/users/1", "/settings", "/suppliers", "/suppliers?q=islampur", "/suppliers/1", "/suppliers/2", "/suppliers/3", "/purchases/14", "/purchases/new?supplier=1", "/batches", "/batches?q=panjabi&origin=LOCAL&category=1", "/products/PANJ-ISLA-001", "/products/new?like=PANJ-ISLA-001",
            "/products?q=panjabi 42&size=42&color=White&origin=LOCAL&brand=", "/reports?by=SIZE&period=year", "/reports?by=TYPE&period=year", "/products/PANT-ISLA-001", "/products/PANT-ISLA-001/edit", "/reports?by=ORIGIN&from=2020-01-01&to=2100-01-01",
            "/cash", "/cash?day=2001-01-01", "/cash?day=2100-01-01", "/cash/count", "/customers", "/customers?due=true&q=karim", "/customers/1", "/sales/new?customer=1", "/account", "/labels", "/labels?purchase=1", "/labels?code=DRESSES-GAUS-001",
            "/reports/products.csv?from=2020-01-01&to=2100-01-01"})
    void pageRenders(String url) throws Exception {
        mvc.perform(get(url).with(user("admin").roles("ADMIN"))).andExpect(status().isOk());
    }

    @Test
    void aSentCategoryCodeIsIgnored() throws Exception {
        mvc.perform(post("/categories").with(user("admin").roles("ADMIN")).with(csrf()).param("name", "Kurti").param("code", "MINE"))
                .andExpect(redirectedUrl("/categories")).andExpect(flash().attribute("message", "Kurti added with code KURTI."));
        mvc.perform(post("/categories").with(user("admin").roles("ADMIN")).with(csrf()).param("name", "Kurti"))
                .andExpect(flash().attributeExists("error")).andExpect(flash().attribute("name", "Kurti"));
    }

    @Test
    void newProductCanNameItsSupplier() throws Exception {
        var admin = user("admin").roles("ADMIN");
        mvc.perform(get("/products/new").with(admin)).andExpect(content().string(containsString("value=\"Islampur Fabrics\"")));
        mvc.perform(post("/products").with(admin).with(csrf()).param("categoryId", "1").param("supplier", "Mirpur Benarasi").param("name", "Bridal lehenga")
                .param("unit", "pcs").param("salePrice", "-1")).andExpect(content().string(containsString("value=\"Mirpur Benarasi\""))); // kept after an error
        mvc.perform(post("/products").with(admin).with(csrf()).param("categoryId", "1").param("supplier", "Mirpur Benarasi").param("name", "Bridal lehenga")
                .param("unit", "pcs").param("salePrice", "9000")).andExpect(status().is3xxRedirection());
        String code = catalog.search("bridal lehenga").getFirst().getCode();
        assertThat(code).matches("DRESSES-MIRP-\\d{3}");
        mvc.perform(get("/products/" + code).with(admin)).andExpect(content().string(containsString("Mirpur Benarasi")))
                .andExpect(content().string(containsString("/purchases/new?code=" + code + "&amp;supplier=")));
        mvc.perform(get("/products/" + code).with(user("s").roles("STAFF"))).andExpect(content().string(not(containsString("Mirpur Benarasi"))));
        mvc.perform(get("/products/" + code + "/edit").with(admin)).andExpect(status().isOk());
        mvc.perform(get("/products/new?like=" + code).with(admin)).andExpect(content().string(containsString("value=\"Mirpur Benarasi\" placeholder")));
    }

    @Test
    void productsAreFilteredByTypeAndSupplier() throws Exception {
        var admin = user("admin").roles("ADMIN");
        mvc.perform(get("/products?type=Jeans&brand=American Eagle").with(admin)).andExpect(content().string(containsString("PANT-ISLA-002")))
                .andExpect(content().string(containsString("Pant › Jeans"))).andExpect(content().string(not(containsString("DRESSES-GAUS-001"))));
        String supplier = String.valueOf(catalog.product("PANT-ISLA-001").getSupplierId());
        mvc.perform(get("/products?supplier=" + supplier).with(admin)).andExpect(content().string(containsString("PANT-ISLA-001")))
                .andExpect(content().string(not(containsString("DRESSES-GAUS-001"))));
        // Staff neither see suppliers nor filter by them.
        mvc.perform(get("/products?supplier=" + supplier).with(user("s").roles("STAFF"))).andExpect(content().string(containsString("DRESSES-GAUS-001")))
                .andExpect(content().string(not(containsString("Islampur Fabrics"))));
        // Named after its type, so the name field stays empty and follows the type.
        mvc.perform(get("/products/PANT-ISLA-001/edit").with(admin)).andExpect(content().string(containsString("list=\"types\" autocomplete=\"off\" value=\"Jeans\"")))
                .andExpect(content().string(containsString("id=\"item-name\" maxlength=\"120\" value=\"\"")));
    }

    @Test
    void aPurchaseIsSplitBySupplier() throws Exception {
        var admin = user("admin").roles("ADMIN");
        mvc.perform(get("/purchases/new?code=PANT-ISLA-001&code=DRESSES-GAUS-001&qty=5&qty=6").with(admin))
                .andExpect(content().string(containsString("from different suppliers"))).andExpect(content().string(containsString("Islampur Fabrics (1)")))
                .andExpect(content().string(containsString("code=DRESSES-GAUS-001&amp;qty=6&amp;supplier=")));
        mvc.perform(get("/purchases/new?code=PANT-ISLA-001&code=PANT-ISLA-002").with(admin))
                .andExpect(content().string(not(containsString("from different suppliers")))).andExpect(content().string(containsString("autocomplete=\"off\" value=\"Islampur Fabrics\"")));
        mvc.perform(post("/purchases").with(admin).with(csrf()).param("party", "Gausia Wholesale").param("lines[0].code", "PANT-ISLA-001")
                .param("lines[0].quantity", "1").param("lines[0].price", "900")).andExpect(status().isOk())
                .andExpect(content().string(containsString("is from Islampur Fabrics")));
    }

    @Test
    void aBillPaidInTwoWaysAndTheCashBook() throws Exception {
        var admin = user("admin").roles("ADMIN");
        String bill = mvc.perform(post("/sales").with(admin).with(csrf()).param("wallet", "NAGAD").param("otherWallet", "BANK").param("otherAmount", "50").param("received", "3000")
                .param("lines[0].code", "DRESSES-GAUS-003").param("lines[0].quantity", "1").param("lines[0].price", "850")).andReturn().getResponse().getRedirectedUrl();
        mvc.perform(get(bill).with(admin)).andExpect(content().string(containsString("Nagad ৳800.00"))).andExpect(content().string(containsString("Bank ৳50.00")));
        // An error keeps what was chosen.
        mvc.perform(post("/sales").with(admin).with(csrf()).param("wallet", "NAGAD").param("otherWallet", "NAGAD").param("otherAmount", "50")
                        .param("lines[0].code", "DRESSES-GAUS-003").param("lines[0].quantity", "1").param("lines[0].price", "850"))
                .andExpect(content().string(containsString("Choose two different ways to pay."))).andExpect(content().string(containsString("value=\"NAGAD\" selected=\"selected\"")));
        mvc.perform(post("/purchases").with(admin).with(csrf()).param("wallet", "").param("lines[0].code", "DRESSES-GAUS-003")
                .param("lines[0].quantity", "1").param("lines[0].price", "641")).andExpect(status().is3xxRedirection());
        mvc.perform(post("/expenses").with(admin).with(csrf()).param("type", "Rent").param("amount", "77").param("wallet", "NAGAD")).andExpect(flash().attributeExists("message"));
        mvc.perform(post("/cash/move").with(admin).with(csrf()).param("from", "BANK").param("to", "").param("amount", "99")).andExpect(flash().attribute("message", "Money moved."));
        mvc.perform(post("/cash/start").with(admin).with(csrf()).param("CASH", "1")).andExpect(flash().attribute("error", "The cash book is already started."));
        mvc.perform(get("/cash").with(admin)).andExpect(content().string(containsString("Owner took out"))).andExpect(content().string(containsString("৳77.00")))
                .andExpect(content().string(containsString(bill))).andExpect(content().string(not(containsString("৳641.00"))));
    }

    @Test
    void everythingNeedsALogin() throws Exception {
        mvc.perform(get("/")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/login")).andExpect(status().isOk());
        for (String file : new String[]{"/app.css", "/theme.js", "/icons.svg", "/fonts/geist.woff2"}) {
            mvc.perform(get(file)).andExpect(status().isOk());
        }
        mvc.perform(post("/sales").with(user("admin").roles("ADMIN"))).andExpect(status().isForbidden());
    }

    @Test
    void unknownPagesAre404() throws Exception {
        mvc.perform(get("/sales/999999").with(user("admin").roles("ADMIN"))).andExpect(status().isNotFound());
        mvc.perform(get("/products/NOPE").with(user("admin").roles("ADMIN"))).andExpect(status().isNotFound());
    }

    @Test
    void saleFormSavesAndKeepsInputOnError() throws Exception {
        mvc.perform(post("/sales").with(user("admin").roles("ADMIN")).with(csrf()).param("lines[0].code", "DRESSES-GAUS-003")
                        .param("lines[0].quantity", "1").param("lines[0].price", "850"))
                .andExpect(status().is3xxRedirection());
        mvc.perform(post("/sales").with(user("admin").roles("ADMIN")).with(csrf()).param("lines[0].code", "DRESSES-GAUS-003")
                        .param("lines[0].quantity", "99999").param("lines[0].price", "850"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Not enough stock")))
                .andExpect(content().string(containsString("data-qty=\"99999\"")));
    }

    @Test
    void labelsPrintTheRequestedCopies() throws Exception {
        String html = mvc.perform(post("/labels/print").with(user("admin").roles("ADMIN")).with(csrf()).param("copies_DRESSES-GAUS-001", "3"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html.split("class=\"label-tag\"", -1)).hasSize(4);
        assertThat(html).contains("data-font=\"name\"", "data-font=\"price\"", "data-font=\"code\"", "data-font=\"secret\"");
    }

    @Test
    void batchLabelsShowTheirOwnCodeAndPrice() throws Exception {
        String html = mvc.perform(post("/labels/print").with(user("admin").roles("ADMIN")).with(csrf()).param("copies_PANJ-ISLA-001-02", "2"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html.split("class=\"label-tag\"", -1)).hasSize(3);
        assertThat(html).contains("PANJ-ISLA-001-02", "৳950.00", "White", "<span class=\"size\">40</span>", "NPQBQD").doesNotContain("600");
    }

    @Test
    void theBrandHasItsOwnLineOnALabel() throws Exception {
        String html = mvc.perform(post("/labels/print").with(user("admin").roles("ADMIN")).with(csrf()).param("copies_PANT-ISLA-001", "1"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html).contains("<span>Blue</span>", "<span class=\"brand-name\">American Eagle</span>");
    }

    @Test
    void anOnlineOrderGoesFromTheFormToItsMoney() throws Exception {
        var admin = user("admin").roles("ADMIN");
        var staff = user("staff").roles("STAFF");
        // A missing address keeps what was typed.
        mvc.perform(post("/sales").with(staff).with(csrf()).param("online", "true").param("party", "Buyer One").param("phone", "01911222333").param("source", "Facebook")
                        .param("deliveryCharge", "80").param("lines[0].code", "DRESSES-GAUS-001").param("lines[0].quantity", "1").param("lines[0].price", "650"))
                .andExpect(content().string(containsString("Address is required."))).andExpect(content().string(containsString("value=\"01911222333\"")));
        String url = mvc.perform(post("/sales").with(staff).with(csrf()).param("online", "true").param("party", "Buyer One").param("phone", "01911222333").param("source", "Facebook")
                        .param("address", "House 7, Mirpur").param("deliveryCharge", "80").param("received", "100").param("lines[0].code", "DRESSES-GAUS-001").param("lines[0].quantity", "1").param("lines[0].price", "650"))
                .andExpect(status().is3xxRedirection()).andReturn().getResponse().getRedirectedUrl();
        String id = url.substring(url.lastIndexOf('/') + 1);
        mvc.perform(get(url).with(staff)).andExpect(content().string(containsString("House 7, Mirpur"))).andExpect(content().string(containsString("To collect from the customer")))
                .andExpect(content().string(containsString("৳630.00"))).andExpect(content().string(not(containsString("/complete")))).andExpect(content().string(not(containsString("profit"))));
        String list = mvc.perform(get("/online").with(staff)).andExpect(content().string(containsString("Buyer One"))).andReturn().getResponse().getContentAsString();
        assertThat(list).containsPattern("New [1-9]").containsPattern("Packed [1-9]").containsPattern("Sent [1-9]").containsPattern("Delivered [1-9]");
        for (String to : new String[] {"PACKED", "SENT", "DELIVERED"}) {
            mvc.perform(post("/online/" + id + "/move").with(staff).with(csrf()).param("to", to).param("courier", "Pathao")).andExpect(flash().attributeExists("message"));
            mvc.perform(get(url).with(admin)).andExpect(status().isOk());
        }
        mvc.perform(post("/online/" + id + "/complete").with(admin).with(csrf())).andExpect(flash().attribute("error", "Courier cost is required."));
        mvc.perform(post("/online/" + id + "/complete").with(admin).with(csrf()).param("courierCost", "60")).andExpect(flash().attributeExists("message"));
        mvc.perform(get(url).with(admin)).andExpect(content().string(containsString("Paid in full"))).andExpect(content().string(containsString("৳20.00")));
        mvc.perform(get("/online").with(staff)).andExpect(content().string(not(containsString("Buyer One"))));
        mvc.perform(post("/online/" + id + "/return").with(admin).with(csrf()).param("courierCost", "90")).andExpect(flash().attributeExists("message"));
        mvc.perform(get(url).with(admin)).andExpect(content().string(containsString("Returned, entered by admin")));
        mvc.perform(post("/online/1/complete").with(admin).with(csrf()).param("courierCost", "1")).andExpect(status().isNotFound()); // a store sale
    }

    @Test
    void purchaseAddsTheFixedCostAndThirtyPercent() throws Exception {
        mvc.perform(post("/products").with(user("admin").roles("ADMIN")).with(csrf()).param("categoryId", "1").param("supplier", "Gausia Wholesale").param("name", "No price yet")
                .param("unit", "pcs").param("salePrice", "")).andExpect(status().is3xxRedirection());
        Product p = catalog.search("no price yet").getFirst();
        mvc.perform(post("/purchases").with(user("admin").roles("ADMIN")).with(csrf()).param("lines[0].fixedCost", "20.50")
                        .param("lines[0].code", p.getCode()).param("lines[0].quantity", "2").param("lines[0].price", "500"))
                .andExpect(status().is3xxRedirection());
        Product bought = catalog.product(p.getCode());
        assertThat(bought.getAvgCost()).isEqualByComparingTo("520.50");
        assertThat(bought.getSalePrice()).isEqualByComparingTo("677"); // 520.50 + 30% = 676.65
        mvc.perform(get("/purchases/new?code=" + p.getCode()).with(user("admin").roles("ADMIN")))
                .andExpect(content().string(containsString("data-price=\"500.00\""))); // next time starts from the buying price
    }

    @Test
    void aProductsOwnMarginIsUsedUnlessThePurchaseSaysOtherwise() throws Exception {
        var admin = user("admin").roles("ADMIN");
        mvc.perform(post("/products").with(admin).with(csrf()).param("categoryId", "1").param("supplier", "Gausia Wholesale").param("name", "Own margin")
                .param("unit", "pcs").param("profitPercent", "40")).andExpect(status().is3xxRedirection());
        String code = catalog.search("own margin").getFirst().getCode();
        mvc.perform(get("/products/" + code + "/edit").with(admin)).andExpect(content().string(containsString("value=\"40.00\"")));
        // Still without a price, so it can be edited without one.
        mvc.perform(post("/products/" + code + "/edit").with(admin).with(csrf()).param("name", "Own margin").param("unit", "pcs")
                .param("profitPercent", "50").param("active", "true")).andExpect(status().is3xxRedirection());
        mvc.perform(post("/purchases").with(admin).with(csrf()).param("lines[0].fixedCost", "0").param("lines[0].code", code)
                .param("lines[0].quantity", "1").param("lines[0].price", "100")).andExpect(status().is3xxRedirection());
        assertThat(catalog.product(code).getSalePrice()).isEqualByComparingTo("150");
        mvc.perform(post("/purchases").with(admin).with(csrf()).param("lines[0].fixedCost", "0").param("lines[0].code", code)
                .param("lines[0].quantity", "1").param("lines[0].price", "100").param("lines[0].profitPercent", "20"))
                .andExpect(status().is3xxRedirection());
        mvc.perform(get("/products/" + code).with(admin)).andExpect(content().string(containsString("120.00")));
        mvc.perform(get("/products/" + code).with(user("s").roles("STAFF"))).andExpect(content().string(not(containsString("% margin"))));
        mvc.perform(post("/products").with(admin).with(csrf()).param("categoryId", "1").param("supplier", "Gausia Wholesale").param("name", "Too much").param("unit", "pcs")
                .param("profitPercent", "1001")).andExpect(content().string(containsString("at most 1000%")));
    }

    @Test
    void aProductsOwnFixedCostIsUsedUnlessThePurchaseSaysOtherwise() throws Exception {
        var admin = user("admin").roles("ADMIN");
        mvc.perform(post("/products").with(admin).with(csrf()).param("categoryId", "1").param("supplier", "Gausia Wholesale").param("name", "Own fixed cost")
                .param("unit", "pcs").param("fixedCost", "25")).andExpect(status().is3xxRedirection());
        String code = catalog.search("own fixed cost").getFirst().getCode();
        mvc.perform(get("/products/" + code + "/edit").with(admin)).andExpect(content().string(containsString("value=\"25.00\"")));
        mvc.perform(post("/purchases").with(admin).with(csrf()).param("lines[0].code", code)
                .param("lines[0].quantity", "1").param("lines[0].price", "100")).andExpect(status().is3xxRedirection());
        assertThat(catalog.product(code).getAvgCost()).isEqualByComparingTo("125");
        assertThat(catalog.product(code).getSalePrice()).isEqualByComparingTo("163"); // 125 + 30% = 162.50
        mvc.perform(post("/purchases").with(admin).with(csrf()).param("lines[0].code", code).param("lines[0].fixedCost", "5")
                .param("lines[0].quantity", "1").param("lines[0].price", "100")).andExpect(status().is3xxRedirection());
        assertThat(catalog.product(code).getAvgCost()).isEqualByComparingTo("115"); // (125 + 105) / 2
        mvc.perform(post("/products").with(admin).with(csrf()).param("categoryId", "1").param("supplier", "Gausia Wholesale").param("name", "Minus").param("unit", "pcs")
                .param("fixedCost", "-1")).andExpect(status().isOk());
        assertThat(catalog.search("minus")).isEmpty();
    }

    @Test
    void supplierDuesAreGone() throws Exception {
        var admin = user("admin").roles("ADMIN");
        for (String url : new String[] {"/", "/suppliers", "/suppliers/1", "/purchases", "/purchases/1", "/purchases/new", "/reports"}) {
            String html = mvc.perform(get(url).with(admin)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat(html).as(url).doesNotContain("Suppliers and dues", "You owe", "Pay supplier", "/old-dues", "paid suppliers");
        }
        mvc.perform(post("/suppliers/1/payments").with(admin).with(csrf()).param("amount", "1")).andExpect(status().isNotFound());
    }

    @Test
    void severalSizesAndColoursAreAddedTogether() throws Exception {
        mvc.perform(post("/products").with(user("admin").roles("ADMIN")).with(csrf()).param("categoryId", "1").param("supplier", "Gausia Wholesale").param("name", "Test shirt")
                        .param("size", "m, L,xl, M").param("color", "white, blue").param("unit", "pcs").param("salePrice", "500").param("origin", "FOREIGN"))
                .andExpect(status().is3xxRedirection()).andExpect(flash().attribute("message", containsString("6 products added")));
        mvc.perform(get("/products?q=shirt test xl").with(user("admin").roles("ADMIN")))
                .andExpect(content().string(containsString("Test shirt, White, XL"))).andExpect(content().string(containsString("Foreign")));
    }

    @Test
    void qrCodeScansBackToTheProductCode() throws Exception {
        assertThat(scan(new QrCode().svg("RICE-001"))).isEqualTo("RICE-001");
    }

    @Test
    void labelQrCodeHoldsTheProductCodeAndThePriceCode() throws Exception {
        for (String code : new String[] {"PANJ-ISLA-001-02", "PANJ-ISLA-001"}) {
            String html = mvc.perform(post("/labels/print").with(user("admin").roles("ADMIN")).with(csrf()).param("copies_" + code, "1"))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            String svg = html.substring(html.indexOf("<svg"), html.indexOf("</svg>"));
            assertThat(scan(svg)).isEqualTo(code.equals("PANJ-ISLA-001") ? code : code + " NPQBQD"); // a product's own label has no cost
        }
    }

    private static String scan(String svg) throws Exception {
        Matcher box = Pattern.compile("viewBox=\"0 0 (\\d+)").matcher(svg);
        assertThat(box.find()).isTrue();
        int scale = 8;
        int size = Integer.parseInt(box.group(1)) * scale;
        int[] pixels = new int[size * size];
        Arrays.fill(pixels, 0xFFFFFF);
        Matcher m = Pattern.compile("M(\\d+) (\\d+)h1v1h-1z").matcher(svg);
        while (m.find()) {
            for (int i = 0; i < scale * scale; i++) {
                pixels[(Integer.parseInt(m.group(2)) * scale + i / scale) * size + Integer.parseInt(m.group(1)) * scale + i % scale] = 0;
            }
        }
        return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(size, size, pixels)))).getText();
    }

    @Test
    void takaUsesLakhGrouping() {
        Bdt bdt = new Bdt();
        assertThat(bdt.money(new BigDecimal("1234567.5"))).isEqualTo("৳12,34,567.50");
        assertThat(bdt.money(new BigDecimal("-100000"))).isEqualTo("-৳1,00,000.00");
        assertThat(bdt.money(new BigDecimal("999"))).isEqualTo("৳999.00");
        assertThat(bdt.money(new BigDecimal("12345678901"))).isEqualTo("৳12,34,56,78,901.00");
        assertThat(bdt.qty(new BigDecimal("1200.500"))).isEqualTo("1,200.5");
    }
}
