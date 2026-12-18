package fr.mockworldline.domain;

/** Comportement du « client » sur la page de paiement d'un hosted checkout. */
public enum Scenario {
    MANUAL("Manuel : le client agit sur la page de paiement"),
    AUTO_PAID("Paiement accepté automatiquement"),
    AUTO_DECLINED("Paiement refusé automatiquement"),
    AUTO_CANCELLED("Abandon automatique du client"),
    AUTO_EXPIRED("Session expirée automatiquement");

    private final String label;

    Scenario(String label) { this.label = label; }

    public String getLabel() { return label; }

    public static Scenario parse(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return valueOf(s.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
