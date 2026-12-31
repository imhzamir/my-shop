package com.aaa.myshop.common;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Component;

/** Formats taka with South Asian grouping: ৳12,34,567.50. Templates use it as {@code @bdt}. */
@Component("bdt")
public class Bdt {

    public String money(BigDecimal value) {
        BigDecimal v = value == null ? BigDecimal.ZERO : value;
        v = v.setScale(2, RoundingMode.HALF_UP);
        String plain = v.abs().toPlainString();
        int dot = plain.indexOf('.');
        return (v.signum() < 0 ? "-৳" : "৳") + group(plain.substring(0, dot)) + plain.substring(dot);
    }

    /** Quantity or percentage without trailing zeros: 5, 1,200, 12.5. */
    public String qty(BigDecimal value) {
        if (value == null || value.signum() == 0) {
            return "0";
        }
        String plain = value.abs().stripTrailingZeros().toPlainString();
        int dot = plain.indexOf('.');
        String whole = dot < 0 ? plain : plain.substring(0, dot);
        return (value.signum() < 0 ? "-" : "") + group(whole) + (dot < 0 ? "" : plain.substring(dot));
    }

    private static String group(String digits) {
        if (digits.length() <= 3) {
            return digits;
        }
        String head = digits.substring(0, digits.length() - 3);
        return head.replaceAll("(?<=\\d)(?=(\\d\\d)+$)", ",") + "," + digits.substring(digits.length() - 3);
    }
}
