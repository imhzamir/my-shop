package com.aaa.myshop.cash;

import com.aaa.myshop.common.*;
import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The cash book: how much money should be in the drawer, in bKash, in Nagad and in the bank. Sales, purchases and the rest
 * record their money here in their own transaction. Nothing is recorded until the owner starts the book.
 */
@Service
@Transactional
public class CashService {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private final JdbcClient jdbc;
    private final Clock clock;

    CashService(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** One wallet over one day. closing = opening + in - out + difference. */
    public record DayRow(Wallet wallet, BigDecimal opening, BigDecimal in, BigDecimal out, BigDecimal difference) {
        public BigDecimal getClosing() { return opening.add(in).subtract(out).add(difference); }
    }

    /** customerId is set for a customer's payment; open for an owner's entry that can still be cancelled. */
    public record Entry(Long id, LocalDate day, Wallet wallet, MoneyKind kind, Long ref, BigDecimal amount, String note,
                        String by, LocalDateTime at, Long customerId, boolean open) {
        public String getNumber() {
            return switch (kind) {
                case SALE, COURIER -> "S-%06d".formatted(ref);
                case PURCHASE -> "P-%06d".formatted(ref);
                default -> null;
            };
        }
        public String getLink() {
            return switch (kind) {
                case SALE, COURIER -> "/sales/" + ref;
                case PURCHASE -> "/purchases/" + ref;
                case PAYMENT -> customerId == null ? null : "/customers/" + customerId;
                default -> null;
            };
        }
    }

    public record Count(Long id, LocalDate day, Wallet wallet, BigDecimal expected, BigDecimal counted, String note,
                        String by, LocalDateTime at) {
        /** Less than zero when money is missing. */
        public BigDecimal getDifference() { return counted.subtract(expected); }
    }

    public record Part(Wallet wallet, BigDecimal amount) {
    }

    /** The first day of the book, or null while it is not started. */
    @Transactional(readOnly = true)
    public LocalDate startedOn() {
        return jdbc.sql("select started_on from cash_book").query(LocalDate.class).optional().orElse(null);
    }

    /** Starts the book with the money there is now. What was entered before stays out of it. */
    public void start(LocalDate day, Map<Wallet, BigDecimal> opening) {
        if (startedOn() != null) {
            throw new BusinessException("The cash book is already started.");
        }
        // The primary key stops a second start at the same moment.
        jdbc.sql("insert into cash_book (id, started_on, started_by) values (1, ?, ?)").params(day, CurrentUser.name()).update();
        opening.forEach((wallet, amount) -> {
            BigDecimal have = amount == null ? BigDecimal.ZERO : Check.notNegative(amount, wallet.getLabel(), 2);
            insert(day, wallet, MoneyKind.OPENING, null, have, null);
        });
    }

    /**
     * Money in (more than 0) or out (less than 0), from the sale, purchase or other record with the id ref. An entry for a day
     * that was already counted goes on today, so a counted day never changes. One from before the book started is left out,
     * because the opening balance already has it.
     */
    public void record(MoneyKind kind, Long ref, Wallet wallet, LocalDate date, BigDecimal amount, String note) {
        LocalDate started = startedOn();
        if (started == null || date.isBefore(started)) {
            return;
        }
        LocalDate today = LocalDate.now(clock);
        boolean counted = date.isBefore(today) && jdbc.sql("select count(*) from cash_count where wallet = ? and count_date >= ?")
                .params(wallet.name(), date).query(Long.class).single() > 0;
        insert(counted ? today : date, wallet, kind, ref, amount, !counted ? note
                : (note == null ? "" : note + ", ") + "dated " + DAY.format(date));
    }

    /** Takes back, today, whatever is recorded for this. Does nothing the second time. */
    public void reverse(MoneyKind kind, Long ref) {
        jdbc.sql("select wallet, sum(amount) as total from cash_entry where kind = ? and ref_id = ? group by wallet having sum(amount) <> 0")
                .params(kind.name(), ref)
                .query((rs, n) -> new Part(Wallet.valueOf(rs.getString("wallet")), rs.getBigDecimal("total"))).list()
                .forEach(p -> insert(LocalDate.now(clock), p.wallet(), kind, ref, p.amount().negate(), "Cancelled"));
    }

    /** Moves money between two wallets. Null stands for the owner, who takes money out or puts it in. */
    public void move(Wallet from, Wallet to, BigDecimal amount, String note) {
        needStarted();
        BigDecimal moved = Check.positive(amount, "Amount", 2);
        String text = Check.optional(note, "Note", 250);
        if (from == to) {
            throw new BusinessException("Choose two different places to move money between.");
        }
        MoneyKind kind = from == null || to == null ? MoneyKind.OWNER : MoneyKind.TRANSFER;
        LocalDate today = LocalDate.now(clock);
        Long ref = insert(today, from == null ? to : from, kind, null, from == null ? moved : moved.negate(), text);
        jdbc.sql("update cash_entry set ref_id = id where id = ?").param(ref).update();
        if (kind == MoneyKind.TRANSFER) {
            insert(today, to, kind, ref, moved, text);
        }
    }

    public void cancelMove(Long ref) {
        lock();
        reverse(MoneyKind.OWNER, ref);
        reverse(MoneyKind.TRANSFER, ref);
    }

    /**
     * Compares counted money with what should be there at the end of that day. The difference is recorded, so the book goes on
     * from the real amount. Counting again on the same day corrects the first count.
     */
    public Count count(LocalDate day, Wallet wallet, BigDecimal counted, String note) {
        lock();
        BigDecimal real = Check.notNegative(counted, "Counted money", 2);
        BigDecimal expected = jdbc.sql("select coalesce(sum(amount), 0) from cash_entry where wallet = ? and entry_date <= ?")
                .params(wallet.name(), day).query(BigDecimal.class).single();
        Count count = new Count(null, day, wallet, expected, real, Check.optional(note, "Note", 250), CurrentUser.name(), LocalDateTime.now(clock));
        jdbc.sql("insert into cash_count (count_date, wallet, expected, counted, note, counted_by, created_at) values (?, ?, ?, ?, ?, ?, ?)")
                .params(Arrays.asList(day, wallet.name(), expected, real, count.note(), count.by(), count.at())).update();
        insert(day, wallet, MoneyKind.DIFFERENCE, null, count.getDifference(), count.note());
        return count;
    }

    /** What is in each wallet now. */
    @Transactional(readOnly = true)
    public List<Part> balances() {
        return day(LocalDate.now(clock)).stream().map(r -> new Part(r.wallet(), r.getClosing())).toList();
    }

    @Transactional(readOnly = true)
    public List<DayRow> day(LocalDate day) {
        Map<Wallet, DayRow> rows = new EnumMap<>(Wallet.class);
        for (Wallet w : Wallet.values()) {
            rows.put(w, new DayRow(w, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
        }
        jdbc.sql("""
                        select wallet, sum(case when entry_date < :day or kind = 'OPENING' then amount else 0 end) as opening,
                               sum(case when entry_date = :day and kind not in ('OPENING', 'DIFFERENCE') and amount > 0 then amount else 0 end) as money_in,
                               sum(case when entry_date = :day and kind not in ('OPENING', 'DIFFERENCE') and amount < 0 then -amount else 0 end) as money_out,
                               sum(case when entry_date = :day and kind = 'DIFFERENCE' then amount else 0 end) as difference
                          from cash_entry where entry_date <= :day group by wallet""")
                .param("day", day)
                .query((rs, n) -> new DayRow(Wallet.valueOf(rs.getString("wallet")), rs.getBigDecimal("opening"),
                        rs.getBigDecimal("money_in"), rs.getBigDecimal("money_out"), rs.getBigDecimal("difference"))).list()
                .forEach(r -> rows.put(r.wallet(), r));
        return List.copyOf(rows.values());
    }

    @Transactional(readOnly = true)
    public List<Entry> entries(LocalDate day) {
        return jdbc.sql("""
                        select e.*, c.customer_id,
                               case when e.kind in ('OWNER', 'TRANSFER') and (select sum(x.amount) from cash_entry x
                                   where x.kind = e.kind and x.ref_id = e.ref_id and x.wallet = e.wallet) <> 0 then 1 else 0 end as still_open
                          from cash_entry e left join customer_entry c on e.kind = 'PAYMENT' and c.id = e.ref_id
                         where e.entry_date = ? order by e.id""")
                .param(day)
                .query((rs, n) -> new Entry(rs.getLong("id"), day, Wallet.valueOf(rs.getString("wallet")), MoneyKind.valueOf(rs.getString("kind")),
                        rs.getObject("ref_id", Long.class), rs.getBigDecimal("amount"), rs.getString("note"), rs.getString("entered_by"),
                        rs.getObject("created_at", LocalDateTime.class), rs.getObject("customer_id", Long.class), rs.getInt("still_open") == 1)).list();
    }

    /** The latest counts, newest first. */
    @Transactional(readOnly = true)
    public List<Count> counts(int limit) {
        return jdbc.sql("select * from cash_count order by id desc limit ?").param(limit)
                .query((rs, n) -> new Count(rs.getLong("id"), rs.getObject("count_date", LocalDate.class), Wallet.valueOf(rs.getString("wallet")),
                        rs.getBigDecimal("expected"), rs.getBigDecimal("counted"), rs.getString("note"), rs.getString("counted_by"),
                        rs.getObject("created_at", LocalDateTime.class))).list();
    }

    /** How a sale was paid at the counter or in advance. Empty once it is cancelled, or if it is from before the book. */
    @Transactional(readOnly = true)
    public List<Part> paid(Long saleId) {
        return jdbc.sql("select wallet, sum(amount) as total from cash_entry where kind = 'SALE' and ref_id = ? group by wallet having sum(amount) > 0 order by min(id)")
                .param(saleId).query((rs, n) -> new Part(Wallet.valueOf(rs.getString("wallet")), rs.getBigDecimal("total"))).list();
    }

    /** The last day before today that moved cash but ended without a count; null if there is none or cash was counted since. */
    @Transactional(readOnly = true)
    public LocalDate missedCount() {
        return jdbc.sql("""
                        select e.entry_date from cash_entry e where e.wallet = 'CASH' and e.kind <> 'OPENING' and e.entry_date < :today
                           and not exists (select 1 from cash_count c where c.wallet = 'CASH' and c.count_date >= e.entry_date)
                         order by e.entry_date desc limit 1""")
                .param("today", LocalDate.now(clock)).query(LocalDate.class).optional().orElse(null);
    }

    private void needStarted() {
        if (startedOn() == null) {
            throw new BusinessException("Start the cash book first.");
        }
    }

    /** One count or cancellation at a time. */
    private void lock() {
        if (jdbc.sql("select id from cash_book for update").query(Long.class).optional().isEmpty()) {
            throw new BusinessException("Start the cash book first.");
        }
    }

    private Long insert(LocalDate day, Wallet wallet, MoneyKind kind, Long ref, BigDecimal amount, String note) {
        if (amount.signum() == 0) {
            return null;
        }
        var key = new GeneratedKeyHolder();
        jdbc.sql("insert into cash_entry (entry_date, wallet, kind, ref_id, amount, note, entered_by, created_at) values (?, ?, ?, ?, ?, ?, ?, ?)")
                .params(Arrays.asList(day, wallet.name(), kind.name(), ref, amount, note, CurrentUser.name(), LocalDateTime.now(clock)))
                .update(key, "id");
        return key.getKey().longValue();
    }
}
