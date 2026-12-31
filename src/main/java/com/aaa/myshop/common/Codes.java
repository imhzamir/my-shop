package com.aaa.myshop.common;

import java.text.Normalizer;
import java.util.Locale;
import java.util.function.Predicate;

/** Makes the short codes of categories and suppliers, which start their products' codes. */
public final class Codes {
    private Codes() {
    }

    /**
     * The letters and digits of a name: Batik 3 pc gets BATIK3PC, or BATIK3P2 if that is taken.
     * A name without English letters gets the fallback. app.js shows the same code for a category while typing.
     */
    public static String from(String name, int max, String fallback, Predicate<String> taken) {
        String plain = Normalizer.normalize(name, Normalizer.Form.NFD).toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        String base = plain.length() < 2 ? fallback : plain.substring(0, Math.min(plain.length(), max));
        String code = base;
        for (int n = 2; taken.test(code); n++) {
            String number = String.valueOf(n);
            code = base.substring(0, Math.min(base.length(), max - number.length())) + number;
        }
        return code;
    }
}
