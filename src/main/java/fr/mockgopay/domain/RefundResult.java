package fr.mockgopay.domain;

/** Résultat d'une opération (remboursement, capture, annulation...) au sens GoPay. */
public enum RefundResult {
    ACCEPTED, FINISHED, FAILED;

    public String getBadgeClass() {
        return switch (this) {
            case ACCEPTED -> "fr-badge--info";
            case FINISHED -> "fr-badge--success";
            case FAILED -> "fr-badge--error";
        };
    }
}
