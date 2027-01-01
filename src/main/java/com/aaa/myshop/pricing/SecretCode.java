package com.aaa.myshop.pricing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Pattern;

/**
 * Writes a cost price in letters for the label. Each digit has its letter; P, B, D and Z are fillers without meaning.
 * Up to 9,999 taka it gives the same code as the owner's spreadsheet, which drops the later digits of larger prices.
 */
public final class SecretCode {
    public static final String LETTERS = "QMXRAKNTHY"; // for 0 to 9

    /** What the QR code of a batch label holds: the batch code, a space and the price code. app.js has the same pattern. */
    private static final Pattern SCANNED = Pattern.compile("(\\S+-\\d{3,}-\\d{2,9})\\s+[" + LETTERS + "PBDZ]+", Pattern.CASE_INSENSITIVE);

    private SecretCode() {
    }

    /** Scanned text without the price code; any other text comes back as it is, only stripped. */
    public static String cutFrom(String scanned) {
        String text = scanned.strip();
        var m = SCANNED.matcher(text);
        return m.matches() ? m.group(1) : text;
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
