package fr.mockworldline.domain;

/** Traitement des remboursements. */
public enum RefundMode {
    ASYNC("Asynchrone : REFUND_REQUESTED puis REFUNDED"),
    IMMEDIATE("Immédiat : REFUNDED tout de suite"),
    REJECTED("Refusé par l'acquéreur (DeclinedRefundException)");

    private final String label;

    RefundMode(String label) { this.label = label; }

    public String getLabel() { return label; }
}
