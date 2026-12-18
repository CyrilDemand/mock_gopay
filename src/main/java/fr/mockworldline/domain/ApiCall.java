package fr.mockworldline.domain;

import java.time.Instant;

/** Appel reçu sur l'API /v2 (journal en mémoire). */
public record ApiCall(long id, Instant at, String method, String path, String merchantId, String apiKeyId,
        Boolean signatureValid, String authProblem, String idempotenceKey, boolean idempotentReplay, int status,
        long durationMs, String requestBody, String responseBody) {
}
