package com.aaa.myshop.supplier;

import com.aaa.myshop.common.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class SupplierService {
    private final SupplierRepository suppliers;
    private final JdbcClient jdbc;
    private final Clock clock;

    SupplierService(SupplierRepository suppliers, JdbcClient jdbc, Clock clock) {
        this.suppliers = suppliers;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public record Details(String name, String contactPerson, String phone, String address, String note) {
    }

    /** What the shop has done with one supplier; cancelled purchases are left out. */
    public record Summary(Long id, String name, String contactPerson, String phone, long purchases, BigDecimal bought,
                          LocalDate lastPurchase, BigDecimal inStock, BigDecimal profit) {
    }

    /** One product bought from a supplier, to compare what it has cost over time. */
    public record Item(String code, String name, String unit, BigDecimal bought, BigDecimal left, BigDecimal lowest,
                       BigDecimal highest, BigDecimal latest) {
    }

    public record Bill(Long id, LocalDate date, String note, BigDecimal total, boolean voided) {
        public String getNumber() { return "P-%06d".formatted(id); }
    }

    @Transactional(readOnly = true)
    public Supplier get(Long id) {
        return suppliers.findById(id).orElseThrow(() -> new NotFoundException("Supplier"));
    }

    public Supplier add(Details details) {
        Supplier supplier = new Supplier(LocalDateTime.now(clock));
        describe(supplier, details);
        codeOf(supplier);
        return suppliers.save(supplier);
    }

    /** The supplier's part of a product code: Islampur Fabrics gets ISLA. It needs a letter, or it would look like a product number. */
    public String codeOf(Supplier supplier) {
        if (supplier.getCode() == null || supplier.getCode().matches("\\d+")) {
            String code = Codes.from(supplier.getName(), 4, "SUP", suppliers::existsByCode);
            supplier.setCode(code.matches("\\d+") ? Codes.from("S" + code, 4, "SUP", suppliers::existsByCode) : code);
        }
        return supplier.getCode();
    }

    public void update(Long id, Details details) {
        Supplier supplier = get(id);
        describe(supplier, details);
        suppliers.flush();
        // Purchases and batches show the supplier by name, so a corrected name has to reach them.
        for (String table : List.of("purchase", "batch")) {
            jdbc.sql("update " + table + " set supplier = :name where supplier_id = :id")
                    .param("name", supplier.getName()).param("id", id).update();
        }
    }

    private void describe(Supplier supplier, Details d) {
        String name = Check.required(d.name(), "Supplier name", 120);
        suppliers.findFirstByNameIgnoreCase(name).filter(s -> !s.getId().equals(supplier.getId())).ifPresent(s -> {
            throw new BusinessException("There is already a supplier called " + s.getName() + ".");
        });
        supplier.describe(name, Check.optional(d.contactPerson(), "Contact person", 120), Check.phone(d.phone()),
                Check.optional(d.address(), "Address", 250), Check.optional(d.note(), "Note", 250));
    }

    /** The supplier of a purchase or product, added if the name is new. Null for no name and for "Opening stock". */
    public Supplier named(String name, String phone) {
        String clean = Check.optional(name, "Supplier", 120);
        if (clean == null || clean.equalsIgnoreCase("Opening stock")) {
            return null;
        }
        return suppliers.findFirstByNameIgnoreCase(clean).orElseGet(() -> add(new Details(clean, null, phone, null, null)));
    }

    /** Every supplier, the one the shop buys most from first. */
    @Transactional(readOnly = true)
    public List<Summary> summaries() {
        return jdbc.sql("""
                        select s.id, s.name, s.contact_person, s.phone, coalesce(p.n, 0) as n, coalesce(p.total, 0) as total, p.last_date,
                               coalesce(b.stock_value, 0) as stock_value, coalesce(g.profit, 0) as profit
                          from supplier s
                          left join (select supplier_id, count(*) as n, sum(total) as total, max(purchase_date) as last_date
                                       from purchase where not voided group by supplier_id) p on p.supplier_id = s.id
                          left join (select supplier_id, sum(stock_qty * unit_cost) as stock_value from batch group by supplier_id) b on b.supplier_id = s.id
                          left join (select b.supplier_id, sum((i.net_amount / i.quantity - b.unit_cost) * u.quantity) as profit
                                       from sale_item_batch u join batch b on b.id = u.batch_id join sale_item i on i.id = u.sale_item_id
                                       join sale s on s.id = i.sale_id where not s.voided group by b.supplier_id) g on g.supplier_id = s.id
                         order by coalesce(p.total, 0) desc, s.name""")
                .query((rs, n) -> new Summary(rs.getLong("id"), rs.getString("name"), rs.getString("contact_person"),
                        rs.getString("phone"), rs.getLong("n"), rs.getBigDecimal("total"), rs.getObject("last_date", LocalDate.class),
                        money(rs.getBigDecimal("stock_value")), money(rs.getBigDecimal("profit")))).list();
    }

    @Transactional(readOnly = true)
    public Summary summary(Long id) {
        return summaries().stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow(() -> new NotFoundException("Supplier"));
    }

    @Transactional(readOnly = true)
    public List<Item> items(Long id) {
        return jdbc.sql("""
                        select p.code, p.name, p.unit, sum(b.received_qty) as bought, sum(b.stock_qty) as in_stock, min(b.unit_cost - b.fixed_cost) as lowest,
                               max(b.unit_cost - b.fixed_cost) as highest, max(case when b.newest = 1 then b.unit_cost - b.fixed_cost end) as latest
                          from (select b.*, row_number() over (partition by product_id order by received_date desc, batch_no desc) as newest
                                  from batch b where supplier_id = :id and not voided) b
                          join product p on p.id = b.product_id
                         group by p.id, p.code, p.name, p.unit order by p.name, p.code""")
                .param("id", id)
                .query((rs, n) -> new Item(rs.getString("code"), rs.getString("name"), rs.getString("unit"), rs.getBigDecimal("bought"),
                        rs.getBigDecimal("in_stock"), rs.getBigDecimal("lowest"), rs.getBigDecimal("highest"), rs.getBigDecimal("latest"))).list();
    }

    /** The latest 100 purchases. */
    @Transactional(readOnly = true)
    public List<Bill> bills(Long id) {
        return jdbc.sql("select id, purchase_date, note, total, voided from purchase where supplier_id = :id order by purchase_date desc, id desc limit 100")
                .param("id", id)
                .query((rs, n) -> new Bill(rs.getLong("id"), rs.getObject("purchase_date", LocalDate.class), rs.getString("note"),
                        rs.getBigDecimal("total"), rs.getBoolean("voided"))).list();
    }

    private static BigDecimal money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }
}
