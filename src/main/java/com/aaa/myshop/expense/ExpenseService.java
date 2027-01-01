package com.aaa.myshop.expense;

import com.aaa.myshop.cash.*;
import com.aaa.myshop.common.*;
import java.math.BigDecimal;
import java.time.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ExpenseService {
    private final ExpenseRepository expenses;
    private final CashService cash;
    private final Clock clock;

    ExpenseService(ExpenseRepository expenses, CashService cash, Clock clock) {
        this.expenses = expenses;
        this.cash = cash;
        this.clock = clock;
    }

    public void add(LocalDate date, String type, BigDecimal amount, String note, Wallet from) {
        Expense expense = expenses.save(new Expense(Check.notFuture(date, LocalDate.now(clock)), Check.required(type, "Type", 40),
                Check.positive(amount, "Amount", 2), Check.optional(note, "Note", 250), CurrentUser.name()));
        cash.record(MoneyKind.EXPENSE, expense.getId(), from == null ? Wallet.CASH : from, expense.getExpenseDate(), expense.getAmount().negate(),
                expense.getNote() == null ? expense.getType() : expense.getType() + ": " + expense.getNote());
    }

    public void cancel(Long id) {
        Expense expense = expenses.lockById(id).orElseThrow(() -> new NotFoundException("Expense"));
        if (!expense.isVoided()) { // a second click must not replace the name of who cancelled it
            expense.markVoided(CurrentUser.name());
            cash.reverse(MoneyKind.EXPENSE, id);
        }
    }
}
