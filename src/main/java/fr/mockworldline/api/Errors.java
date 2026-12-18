package fr.mockworldline.api;

import fr.mockworldline.api.dto.WorldlineModels.APIError;

/**
 * Catalogue des erreurs renvoyées par le mock. Les {@code id} reprennent ceux de Worldline Direct ;
 * les {@code errorCode} numériques sont indicatifs, sauf 30001002 (requête idempotente en cours) que le SDK interprète.
 */
public final class Errors {

    private static final String PLATFORM = "DIRECT_PLATFORM_ERROR";
    private static final String PAYMENT = "PAYMENT_PLATFORM_ERROR";
    private static final String IO = "IO_ERROR";

    private Errors() {
    }

    private static APIError error(String errorCode, String category, int status, String id, String message, String property,
            boolean retriable) {
        return new APIError(errorCode, category, errorCode, status, id, message, property, retriable);
    }

    public static WorldlineApiException invalidAuthorization(String message) {
        return new WorldlineApiException(401, error("9002", PLATFORM, 401, "MISSING_OR_INVALID_AUTHORIZATION", message, null, false));
    }

    public static WorldlineApiException merchantNotAllowed(String message) {
        return new WorldlineApiException(403, error("9007", PLATFORM, 403, "ACCESS_TO_MERCHANT_NOT_ALLOWED", message, null, false));
    }

    public static WorldlineApiException missing(String property) {
        return new WorldlineApiException(400, error("50001111", PAYMENT, 400, "PARAMETER_NOT_FOUND_IN_REQUEST",
                "Paramètre obligatoire absent : " + property, property, false));
    }

    public static WorldlineApiException invalid(String property, String message) {
        return new WorldlineApiException(400, error("50001110", PAYMENT, 400, "INVALID_VALUE", message, property, false));
    }

    public static WorldlineApiException actionNotAllowed(String message) {
        return new WorldlineApiException(400, error("50001128", PAYMENT, 400, "ACTION_NOT_ALLOWED_ON_TRANSACTION", message, null, false));
    }

    public static WorldlineApiException unknownPayment(String id) {
        return new WorldlineApiException(404, error("50001130", PAYMENT, 404, "UNKNOWN_PAYMENT_ID",
                "Paiement inconnu pour ce PSPID : " + id, null, false));
    }

    public static WorldlineApiException unknownHostedCheckout(String id) {
        return new WorldlineApiException(404, error("50001131", PAYMENT, 404, "UNKNOWN_HOSTED_CHECKOUT_ID",
                "Hosted checkout inconnu pour ce PSPID : " + id, null, false));
    }

    public static WorldlineApiException notSimulated(String method, String path) {
        return new WorldlineApiException(404, error("1002", PLATFORM, 404, "RESOURCE_NOT_FOUND",
                method + " " + path + " n'est pas simulé par le mock (routes simulées : hostedcheckouts, payments/{id}, "
                        + "details, capture, cancel, refund, refunds, captures, webhooks/sendtest, webhooks/validateCredentials)",
                null, false));
    }

    public static WorldlineApiException idempotenceInProgress(String key) {
        return new WorldlineApiException(409, error("30001002", PLATFORM, 409, "DUPLICATE_REQUEST_IN_PROGRESS",
                "Une requête avec la clé d'idempotence " + key + " est encore en cours de traitement", null, true));
    }

    public static WorldlineApiException simulatedFault(int status, String operation, boolean done) {
        return new WorldlineApiException(status, error("30001001", IO, status, "INTERNAL_SERVER_ERROR",
                "Panne simulée par le mock sur " + operation + (done ? " (l'opération a pourtant été effectuée)" : " (rien n'a été fait)"),
                null, true));
    }

    public static APIError declined(String errorCode, String id, String message) {
        return error(errorCode, PAYMENT, 402, id, message, null, false);
    }

    public static WorldlineApiException badJson(String message) {
        return new WorldlineApiException(400, error("50001112", PAYMENT, 400, "INVALID_REQUEST_BODY",
                "Corps de requête JSON illisible : " + message, null, false));
    }
}
