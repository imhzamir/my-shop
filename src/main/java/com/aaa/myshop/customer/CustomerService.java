package com.aaa.myshop.customer;

import com.aaa.myshop.cash.*;
import com.aaa.myshop.common.*;
import com.aaa.myshop.config.ShopProperties;
import com.aaa.myshop.customer.CustomerEntry.Type;
import java.math.BigDecimal;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Customers and their dues. A positive balance is money the customer owes the shop. */
@Service
@Transactional
public class CustomerService {
    /** Everything that changes a balance: what was charged and what was paid. Cancelled rows are left out, and so are
     *  online orders, whose money the courier brings. */
    private static final String LEDGER = """
            select customer_id, sale_date as d, created_at, 'SALE' as kind, id as ref, total as charged,
                   paid_amount as paid, cast(null as varchar(250)) as note, sold_by as by_user
              from sale where customer_id is not null and not voided and channel = 'STORE'
            union all
            select customer_id, entry_date, created_at, type, id, case when type = 'OLD_DUE' then amount else 0 end,
                   case when type = 'PAYMENT' then amount else 0 end, note, entered_by
              from customer_entry where not voided""";

    private final CustomerRepository customers;
    private final CustomerEntryRepository entries;
    private final CashService cash;
    private final JdbcClient jdbc;
    private final ShopProperties shop;
    private final Clock clock;

    CustomerService(CustomerRepository customers, CustomerEntryRepository entries, CashService cash, JdbcClient jdbc,
                    ShopProperties shop, Clock clock) {
        this.customers = customers;
        this.entries = entries;
        this.cash = cash;
        this.jdbc = jdbc;
        this.shop = shop;
        this.clock = clock;
    }

    /** since = date of the oldest charge not yet covered, counting payments against the oldest charges first. */
    public record Account(Long id, String name, String phone, BigDecimal balance, LocalDate lastPayment,
                          LocalDate since, long days, String address) {
        public boolean isOwing() { return balance.signum() > 0; }
        /** What the sale form shows and matches; the phone tells two people with one name apart. */
        public String getLabel() { return phone == null ? name : name + " (" + phone + ")"; }
    }

    public record LedgerRow(LocalDate date, String kind, Long ref, BigDecimal charged, BigDecimal paid, String note,
                            String by, BigDecimal balance) {
        public String getSaleNumber() { return "S-%06d".formatted(ref); }
    }

    public record DueFlow(BigDecimal given, BigDecimal collected) {
    }

    @Transactional(readOnly = true)
    public Customer get(Long id) {
        return customers.findById(id).orElseThrow(() -> new NotFoundException("Customer"));
    }

    public Customer add(String name, String phone, String address) {
        Customer customer = new Customer(LocalDateTime.now(clock));
        describe(customer, name, phone, address);
        return customers.save(customer);
    }

    public void update(Long id, String name, String phone, String address) {
        describe(customers.lockById(id).orElseThrow(() -> new NotFoundException("Customer")), name, phone, address);
    }

    private void describe(Customer customer, String name, String phone, String address) {
        String cleanName = Check.required(name, "Customer name", 120);
        String cleanPhone = Check.phone(phone);
        String cleanAddress = Check.optional(address, "Address", 250);
        if (cleanPhone != null) {
            customers.findByPhone(cleanPhone).filter(c -> !c.getId().equals(customer.getId())).ifPresent(c -> {
                throw new BusinessException("The phone number " + cleanPhone + " already belongs to " + c.getName() + ".");
            });
        } else if (customers.findByNameIgnoreCase(cleanName).stream().anyMatch(c -> !c.getId().equals(customer.getId()))) {
            throw new BusinessException("There is already a customer called " + cleanName
                    + ". Pick them from the list, or add a phone number to tell the two apart.");
        }
        customer.describe(cleanName, cleanPhone, cleanAddress);
    }

    /** Finds the customer of a sale. Someone new gets an account only when they take something on credit. */
    public Customer forSale(Long id, String name, String phone, boolean onCredit) {
        if (id != null) {
            return get(id);
        }
        if (onCredit) {
            if (name == null || name.isBlank()) {
                throw new BusinessException("Choose or enter a customer, because part of this bill is still due.");
            }
            String clean = Check.phone(phone);
            Optional<Customer> known = clean == null ? Optional.empty() : customers.findByPhone(clean);
            if (known.isPresent() && !known.get().getName().equalsIgnoreCase(name.strip())) {
                throw new BusinessException("The phone number " + clean + " belongs to " + known.get().getName()
                        + ". Pick them from the list, or correct the number.");
            }
            return known.orElseGet(() -> add(name, phone, null));
        }
        return null;
    }

    public void pay(Long id, LocalDate date, BigDecimal amount, String note, String by) {
        pay(id, date, amount, note, by, Wallet.CASH);
    }

    public void pay(Long id, LocalDate date, BigDecimal amount, String note, String by, Wallet into) {
        LocalDate day = Check.notFuture(date, LocalDate.now(clock));
        BigDecimal paid = Check.positive(amount, "Amount", 2);
        // The lock stops two people from recording the same payment twice at once.
        Customer customer = customers.lockById(id).orElseThrow(() -> new NotFoundException("Customer"));
        BigDecimal due = balance(id);
        if (paid.compareTo(due) > 0) {
            throw new BusinessException(due.signum() <= 0 ? customer.getName() + " has no due."
                    : customer.getName() + " owes only " + new Bdt().money(due) + ".");
        }
        CustomerEntry entry = save(customer, Type.PAYMENT, day, paid, note, by);
        cash.record(MoneyKind.PAYMENT, entry.getId(), into, day, paid, customer.getName());
    }

    /** A due from the paper khata, from before this app. It is not a sale, so it never counts as income. */
    public void addOldDue(Long id, LocalDate date, BigDecimal amount, String note, String by) {
        LocalDate day = Check.notFuture(date, LocalDate.now(clock));
        save(get(id), Type.OLD_DUE, day, Check.positive(amount, "Amount", 2), note, by);
    }

    private CustomerEntry save(Customer customer, Type type, LocalDate day, BigDecimal amount, String note, String by) {
        return entries.save(new CustomerEntry(customer, type, day, amount, Check.optional(note, "Note", 250), by,
                LocalDateTime.now(clock)));
    }

    public void cancelEntry(Long customerId, Long entryId) {
        customers.lockById(customerId).orElseThrow(() -> new NotFoundException("Customer"));
        CustomerEntry entry = entries.findById(entryId).filter(e -> e.getCustomer().getId().equals(customerId))
                .orElseThrow(() -> new NotFoundException("Entry"));
        if (entry.isVoided()) {
            throw new BusinessException("This entry is already cancelled.");
        }
        entry.markVoided(CurrentUser.name());
        cash.reverse(MoneyKind.PAYMENT, entryId);
    }

    @Transactional(readOnly = true)
    public BigDecimal balance(Long id) {
        return jdbc.sql("select coalesce(sum(charged - paid), 0) from (" + LEDGER + ") l where customer_id = :id")
                .param("id", id).query(BigDecimal.class).single();
    }

    /** Every customer, biggest due first. */
    @Transactional(readOnly = true)
    public List<Account> accounts() {
        LocalDate today = LocalDate.now(clock);
        return jdbc.sql("with l as (" + LEDGER + """
                        ), b as (
                            select customer_id, sum(charged - paid) as balance,
                                   max(case when kind = 'PAYMENT' then d end) as last_payment
                              from l group by customer_id
                        ), c as (
                            select customer_id, d, charged - paid as due,
                                   sum(charged - paid) over (partition by customer_id
                                       order by d desc, created_at desc, ref desc rows unbounded preceding) as running
                              from l where charged > paid
                        ), o as (
                            select c.customer_id, min(c.d) as since from c join b on b.customer_id = c.customer_id
                             where c.running - c.due < b.balance group by c.customer_id
                        )
                        select k.id, k.name, k.phone, k.address, coalesce(b.balance, 0) as balance, b.last_payment, o.since
                          from customer k left join b on b.customer_id = k.id left join o on o.customer_id = k.id
                         order by coalesce(b.balance, 0) desc, k.name, k.id""")
                .query((rs, n) -> {
                    LocalDate since = rs.getObject("since", LocalDate.class);
                    return new Account(rs.getLong("id"), rs.getString("name"), rs.getString("phone"),
                            rs.getBigDecimal("balance"), rs.getObject("last_payment", LocalDate.class), since,
                            since == null ? 0 : ChronoUnit.DAYS.between(since, today), rs.getString("address"));
                }).list();
    }

    public boolean isLate(Account account) {
        return account.isOwing() && account.days() >= shop.lateDueDays();
    }

    /** The customer's khata, oldest first, with the balance after each line. */
    @Transactional(readOnly = true)
    public List<LedgerRow> ledger(Long id) {
        BigDecimal[] running = {BigDecimal.ZERO};
        return jdbc.sql("select * from (" + LEDGER + ") l where customer_id = :id order by d, created_at, ref")
                .param("id", id)
                .query((rs, n) -> {
                    BigDecimal charged = rs.getBigDecimal("charged");
                    BigDecimal paid = rs.getBigDecimal("paid");
                    running[0] = running[0].add(charged).subtract(paid);
                    return new LedgerRow(rs.getObject("d", LocalDate.class), rs.getString("kind"), rs.getLong("ref"),
                            charged, paid, rs.getString("note"), rs.getString("by_user"), running[0]);
                }).list();
    }

    /** New credit given and old credit collected in a period. */
    @Transactional(readOnly = true)
    public DueFlow flow(LocalDate from, LocalDate to) {
        return jdbc.sql("""
                        select (select coalesce(sum(total - paid_amount), 0) from sale
                                 where not voided and channel = 'STORE' and sale_date between :from and :to),
                               (select coalesce(sum(amount), 0) from customer_entry
                                 where type = 'PAYMENT' and not voided and entry_date between :from and :to)""")
                .param("from", from).param("to", to)
                .query((rs, n) -> new DueFlow(rs.getBigDecimal(1), rs.getBigDecimal(2))).single();
    }
}
