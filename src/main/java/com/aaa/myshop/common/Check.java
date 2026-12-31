package com.aaa.myshop.common;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Input rules shared by the services. Limits match the column sizes in the Liquibase changelogs. */
public final class Check {
    private static final BigDecimal MAX = new BigDecimal("999999999");

    private Check() {
    }

    public static String required(String value, String label, int max) {
        String text = optional(value, label, max);
        if (text == null) {
            throw new BusinessException(label + " is required.");
        }
        return text;
    }

    public static String optional(String value, String label, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String text = value.strip();
        if (text.length() > max) {
            throw new BusinessException(label + " can have at most " + max + " characters.");
        }
        return text;
    }

    /** Goods are counted in whole units only. */
    public static BigDecimal quantity(BigDecimal value, String label) {
        return positive(value, label, 0);
    }

    public static BigDecimal positive(BigDecimal value, String label, int decimals) {
        BigDecimal number = notNegative(value, label, decimals);
        if (number.signum() == 0) {
            throw new BusinessException(label + " must be more than zero.");
        }
        return number;
    }

    public static BigDecimal notNegative(BigDecimal value, String label, int decimals) {
        if (value == null) {
            throw new BusinessException(label + " is required.");
        }
        if (value.signum() < 0) {
            throw new BusinessException(label + " cannot be negative.");
        }
        if (value.compareTo(MAX) > 0) {
            throw new BusinessException(label + " is too large.");
        }
        if (value.stripTrailingZeros().scale() > decimals) {
            throw new BusinessException(decimals == 0 ? label + " must be a whole number." : label + " can have at most " + decimals + " decimal places.");
        }
        return value.setScale(decimals);
    }

    public static LocalDate notFuture(LocalDate date, LocalDate today) {
        if (date == null) {
            return today;
        }
        if (date.isAfter(today)) {
            throw new BusinessException("The date cannot be in the future.");
        }
        return date;
    }

    /** 01711-000000, +8801711000000 and ০১৭১১০০০০০০ all become 01711000000. */
    public static String phone(String text) {
        String value = optional(text, "Phone", 30);
        if (value == null) {
            return null;
        }
        StringBuilder digits = new StringBuilder();
        for (char c : value.toCharArray()) {
            if (Character.isDigit(c)) {
                digits.append(Character.digit(c, 10));
            } else if ("+-() .".indexOf(c) < 0) {
                throw new BusinessException("The phone number can have only digits.");
            }
        }
        String number = digits.toString();
        if (number.startsWith("880") && number.length() == 13) {
            number = number.substring(2);
        }
        if (number.length() < 6 || number.length() > 15) {
            throw new BusinessException("The phone number does not look right.");
        }
        return number;
    }
}
