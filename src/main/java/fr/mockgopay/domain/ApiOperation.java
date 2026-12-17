package fr.mockgopay.domain;

/** Opérations de l'API GoPay sur lesquelles on peut injecter latence et pannes. */
public enum ApiOperation {
    TOKEN("Jeton OAuth2", "POST /api/oauth2/token"),
    CREATE_PAYMENT("Création de paiement", "POST /api/payments/payment"),
    PAYMENT_STATUS("État d'un paiement", "GET /api/payments/payment/{id}"),
    REFUND("Remboursement", "POST /api/payments/payment/{id}/refund"),
    CAPTURE("Capture", "POST /api/payments/payment/{id}/capture"),
    VOID_AUTHORIZATION("Annulation de préautorisation", "POST /api/payments/payment/{id}/void-authorization"),
    CREATE_RECURRENCE("Paiement récurrent", "POST /api/payments/payment/{id}/create-recurrence"),
    VOID_RECURRENCE("Arrêt de récurrence", "POST /api/payments/payment/{id}/void-recurrence");

    private final String label;
    private final String endpoint;

    ApiOperation(String label, String endpoint) {
        this.label = label;
        this.endpoint = endpoint;
    }

    public String getLabel() { return label; }
    public String getEndpoint() { return endpoint; }
}
