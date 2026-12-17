package fr.mockgopay.domain;

/** États de paiement GoPay. */
public enum PaymentState {
    CREATED("Créé", "fr-badge--info", false),
    PAYMENT_METHOD_CHOSEN("Moyen de paiement choisi", "fr-badge--new", false),
    PAID("Payé", "fr-badge--success", true),
    AUTHORIZED("Préautorisé", "fr-badge--purple-glycine", false),
    CANCELED("Annulé", "fr-badge--error", true),
    TIMEOUTED("Expiré", "fr-badge--warning", true),
    REFUNDED("Remboursé", "fr-badge--blue-ecume", true),
    PARTIALLY_REFUNDED("Partiellement remboursé", "fr-badge--blue-cumulus", true);

    private final String label;
    private final String badgeClass;
    private final boolean finalForPayer;

    PaymentState(String label, String badgeClass, boolean finalForPayer) {
        this.label = label;
        this.badgeClass = badgeClass;
        this.finalForPayer = finalForPayer;
    }

    public String getLabel() { return label; }
    public String getBadgeClass() { return badgeClass; }

    /** Plus aucune action possible côté payeur sur la passerelle. AUTHORIZED est terminal pour le payeur aussi. */
    public boolean isFinalForPayer() { return finalForPayer || this == AUTHORIZED; }

    /** Le payeur peut encore agir sur la passerelle. */
    public boolean isPending() { return this == CREATED || this == PAYMENT_METHOD_CHOSEN; }
}
