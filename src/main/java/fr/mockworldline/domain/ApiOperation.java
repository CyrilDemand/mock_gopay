package fr.mockworldline.domain;

/** Opérations de l'API Worldline sur lesquelles une panne peut être injectée. */
public enum ApiOperation {
    CREATE_HOSTED_CHECKOUT("POST /v2/{merchantId}/hostedcheckouts"),
    GET_HOSTED_CHECKOUT("GET /v2/{merchantId}/hostedcheckouts/{id}"),
    GET_PAYMENT("GET /v2/{merchantId}/payments/{id}"),
    GET_PAYMENT_DETAILS("GET /v2/{merchantId}/payments/{id}/details"),
    CAPTURE("POST /v2/{merchantId}/payments/{id}/capture"),
    CANCEL("POST /v2/{merchantId}/payments/{id}/cancel"),
    REFUND("POST /v2/{merchantId}/payments/{id}/refund"),
    LIST_OPERATIONS("GET /v2/{merchantId}/payments/{id}/refunds | captures"),
    WEBHOOKS("POST /v2/{merchantId}/webhooks/...");

    private final String label;

    ApiOperation(String label) { this.label = label; }

    public String getLabel() { return label; }
}
