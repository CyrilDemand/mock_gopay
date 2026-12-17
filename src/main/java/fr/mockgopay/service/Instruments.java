package fr.mockgopay.service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Moyens de paiement GoPay reconnus par le mock. */
public final class Instruments {

    public static final Map<String, String> ALL = new LinkedHashMap<>();
    public static final Set<String> CURRENCIES = Set.of("CZK", "EUR", "PLN", "HUF", "GBP", "USD", "RON", "BGN", "CHF");
    public static final Set<String> RECURRENCE_CYCLES = Set.of("DAY", "WEEK", "MONTH", "ON_DEMAND");

    static {
        ALL.put("PAYMENT_CARD", "Carte bancaire");
        ALL.put("BANK_ACCOUNT", "Virement bancaire");
        ALL.put("GPAY", "Google Pay");
        ALL.put("APPLE_PAY", "Apple Pay");
        ALL.put("PAYPAL", "PayPal");
        ALL.put("CLICK_TO_PAY", "Click to Pay");
        ALL.put("MPAYMENT", "mPlatba");
        ALL.put("PRSMS", "SMS premium");
        ALL.put("PAYSAFECARD", "paysafecard");
        ALL.put("BITCOIN", "Bitcoin");
        ALL.put("TWISTO", "Twisto");
        ALL.put("SKIPPAY", "Skip Pay");
    }

    private Instruments() {
    }

    public static String label(String code) {
        return code == null ? "" : ALL.getOrDefault(code, code);
    }
}
