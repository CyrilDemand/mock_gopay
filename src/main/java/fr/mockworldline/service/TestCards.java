package fr.mockworldline.service;

import java.util.List;

/** Cartes de test du mock (le numéro décide du résultat ; aucune vérification de Luhn). */
public final class TestCards {

    public record TestCard(String number, String brand, String outcome) {
    }

    public record Decline(String errorCode, String errorId, String message) {
    }

    public static final String DEFAULT_CARD = "4111111111111111";

    public static final List<TestCard> CARDS = List.of(
            new TestCard("4111 1111 1111 1111", "Visa", "Accepté"),
            new TestCard("5555 5555 5555 4444", "Mastercard", "Accepté"),
            new TestCard("3714 496353 98431", "American Express", "Accepté"),
            new TestCard("4000 0000 0000 0002", "Visa", "Refusé : fonds insuffisants"),
            new TestCard("4000 0000 0000 0069", "Visa", "Refusé : carte expirée"),
            new TestCard("4000 0000 0000 0119", "Visa", "Refusé : suspicion de fraude"));

    private TestCards() {
    }

    public static String digits(String number) {
        return number == null ? "" : number.replaceAll("\\D", "");
    }

    /** Refus associé au numéro, ou null si la carte est acceptée. */
    public static Decline decline(String number) {
        String d = digits(number);
        if (d.endsWith("0002")) {
            return new Decline("30511001", "AUTHORIZATION_REFUSED_INSUFFICIENT_FUNDS", "Autorisation refusée : fonds insuffisants");
        }
        if (d.endsWith("0069")) {
            return new Decline("30331001", "CARD_EXPIRED", "Autorisation refusée : carte expirée");
        }
        if (d.endsWith("0119")) {
            return new Decline("30591001", "FRAUD_SUSPECTED", "Autorisation refusée : suspicion de fraude");
        }
        return null;
    }

    public static Decline genericDecline() {
        return new Decline("30511001", "AUTHORIZATION_REFUSED", "Autorisation refusée par la banque émettrice (simulé)");
    }

    /** paymentProductId Worldline : 1 Visa, 3 Mastercard, 2 American Express. */
    public static int productId(String number) {
        String d = digits(number);
        if (d.startsWith("34") || d.startsWith("37")) {
            return 2;
        }
        if (d.startsWith("5") || d.startsWith("2")) {
            return 3;
        }
        return 1;
    }

    public static String productLabel(Integer id) {
        if (id == null) {
            return "";
        }
        return switch (id) {
            case 1 -> "Visa";
            case 2 -> "American Express";
            case 3 -> "Mastercard";
            case 130 -> "Carte Bancaire";
            default -> "Produit " + id;
        };
    }

    public static String mask(String number) {
        String d = digits(number);
        if (d.length() < 4) {
            return "************0000";
        }
        return "*".repeat(Math.max(0, d.length() - 4)) + d.substring(d.length() - 4);
    }

    public static String bin(String number) {
        String d = digits(number);
        return d.length() >= 6 ? d.substring(0, 6) : d;
    }
}
