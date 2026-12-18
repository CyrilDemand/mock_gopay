package fr.mockworldline.domain;

/** État d'une notification à destination du marchand. */
public enum DeliveryStatus {
    PENDING("En attente", "fr-badge--info"),
    IN_PROGRESS("En cours", "fr-badge--new"),
    RETRYING("Nouvel essai prévu", "fr-badge--warning"),
    DELIVERED("Délivrée", "fr-badge--success"),
    ABANDONED("Abandonnée", "fr-badge--error"),
    SKIPPED("Non envoyée", "fr-badge--purple-glycine");

    private final String label;
    private final String badgeClass;

    DeliveryStatus(String label, String badgeClass) {
        this.label = label;
        this.badgeClass = badgeClass;
    }

    public String getLabel() { return label; }
    public String getBadgeClass() { return badgeClass; }
    public boolean isActive() { return this == PENDING || this == IN_PROGRESS || this == RETRYING; }
}
