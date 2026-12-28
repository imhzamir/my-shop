package com.aaa.myshop.pricing;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Writes a cost price in letters for the label. Each digit has its letter; P, B, D and Z are fillers without meaning.
 * Up to 9,999 taka it gives the same code as the owner's spreadsheet, which drops the later digits of larger prices.
 */
public final class SecretCode {
    public static final String LETTERS = "QMXRAKNTHY"; // for 0 to 9

    private SecretCode() {
    }

    /** Empty when there is no cost to show. Paisa are rounded to the nearest taka. */
    public static String of(BigDecimal cost) {
        String digits = cost.setScale(0, RoundingMode.HALF_UP).toPlainString();
        if (cost.signum() <= 0 || digits.equals("0")) {
            return "";
        }
        int n = digits.length();
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < Math.max(n, 3); i++) {
            if (i < n) {
                code.append(LETTERS.charAt(digits.charAt(i) - '0'));
            }
            switch (i) {
                case 0 -> code.append(n < 6 ? "P" : "");
                case 1 -> code.append(n < 5 ? "B" : n < 6 ? "Z" : "");
                case 2 -> code.append(n == 3 ? "D" : n >= 6 ? "B" : "");
                default -> { }
            }
        }
        return code.toString();
    }
}
