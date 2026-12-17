package fr.mockgopay.domain;

import java.time.Instant;

/** Notification reçue par le récepteur de test intégré (/mock/echo/notify). Stockée en mémoire. */
public record ReceivedNotification(Instant receivedAt, String id, String parentId, String query, int respondedStatus) {
}
