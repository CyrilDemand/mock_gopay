package fr.mockworldline.domain;

import java.time.Instant;

/** Webhook reçu par le récepteur de test intégré (/mock/echo/webhook). */
public record ReceivedWebhook(Instant receivedAt, String eventId, String eventType, String merchantId, String paymentId,
        String keyId, boolean signatureValid, String signatureProblem, String retryCount, int responseStatus, String body) {
}
