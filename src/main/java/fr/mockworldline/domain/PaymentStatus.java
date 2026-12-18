package fr.mockworldline.domain;

/**
 * Statuts Worldline Direct utilisés par le mock, avec leur statusCode et leur statusCategory.
 * Un même statut peut avoir plusieurs codes (ex. CANCELLED : 1 abandon client, 6 autorisation annulée).
 */
public enum PaymentStatus {
    CREATED(0, "CREATED", "Créé", "fr-badge--info"),
    REDIRECTED(46, "PENDING_PAYMENT", "Redirigé vers la page de paiement", "fr-badge--info"),
    PENDING_CAPTURE(5, "PENDING_MERCHANT", "Autorisé, en attente de capture", "fr-badge--new"),
    CAPTURE_REQUESTED(91, "PENDING_CONNECT_OR_3RD_PARTY", "Capture demandée", "fr-badge--new"),
    CAPTURED(9, "COMPLETED", "Capturé (payé)", "fr-badge--success"),
    REJECTED(2, "UNSUCCESSFUL", "Refusé", "fr-badge--error"),
    REJECTED_CAPTURE(93, "UNSUCCESSFUL", "Capture refusée", "fr-badge--error"),
    CANCELLED(6, "UNSUCCESSFUL", "Annulé", "fr-badge--warning"),
    REFUND_REQUESTED(81, "PENDING_CONNECT_OR_3RD_PARTY", "Remboursement demandé", "fr-badge--new"),
    REFUNDED(8, "REFUNDED", "Remboursé", "fr-badge--purple-glycine");

    private final int defaultCode;
    private final String category;
    private final String label;
    private final String badgeClass;

    PaymentStatus(int defaultCode, String category, String label, String badgeClass) {
        this.defaultCode = defaultCode;
        this.category = category;
        this.label = label;
        this.badgeClass = badgeClass;
    }

    public int getDefaultCode() { return defaultCode; }
    public String getCategory() { return category; }
    public String getLabel() { return label; }
    public String getBadgeClass() { return badgeClass; }

    public boolean isFinal() {
        return this == REJECTED || this == CANCELLED || this == REFUNDED || this == REJECTED_CAPTURE;
    }
}
