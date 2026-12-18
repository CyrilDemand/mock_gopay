package fr.mockworldline.web;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Saisie des montants dans l'interface : « 12,50 » ou « 12.50 » -> 1250 centimes. */
final class Amounts {

    private Amounts() {
    }

    static Long toCents(String input) {
        if (input == null || input.isBlank()) {
            return null;
        }
        String s = input.trim().replace(" ", "").replace("\u00a0", "").replace(',', '.');
        return new BigDecimal(s).multiply(BigDecimal.valueOf(100)).setScale(0, RoundingMode.HALF_UP).longValueExact();
    }
}
