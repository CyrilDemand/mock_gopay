package fr.mockworldline.domain;

public enum HostedCheckoutStatus {
    IN_PROGRESS("En cours", "fr-badge--info"),
    PAYMENT_CREATED("Paiement créé", "fr-badge--success"),
    CANCELLED_BY_CONSUMER("Abandonné / expiré", "fr-badge--warning");

    private final String label;
    private final String badgeClass;

    HostedCheckoutStatus(String label, String badgeClass) {
        this.label = label;
        this.badgeClass = badgeClass;
    }

    public String getLabel() { return label; }
    public String getBadgeClass() { return badgeClass; }
}
