package fr.mockworldline.domain;

/** Comportement des webhooks d'un paiement. */
public enum WebhookMode {
    NORMAL("Normal : un webhook par changement d'état"),
    NONE("Perdus : aucun webhook n'est envoyé"),
    DUPLICATE("Doublons : chaque webhook est envoyé plusieurs fois"),
    DELAYED("Retardés : chaque webhook part avec du retard"),
    OUT_OF_ORDER("Désordre : les webhooks d'une même action arrivent dans l'ordre inverse");

    private final String label;

    WebhookMode(String label) { this.label = label; }

    public String getLabel() { return label; }

    public static WebhookMode parse(String s) {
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
