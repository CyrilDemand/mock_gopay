package fr.mockworldline.service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;

/**
 * Clés d'idempotence (en-tête X-GCS-Idempotence-Key) : une requête rejouée avec la même clé renvoie la réponse
 * d'origine, avec l'en-tête X-GCS-Idempotence-Request-Timestamp ; une requête encore en cours donne 409 (30001002).
 * Conservées en mémoire (perdues au redémarrage du mock).
 */
@Service
public class IdempotenceService {

    public record Stored(int status, String body, long requestTimestamp) {
    }

    private static final Stored IN_PROGRESS = new Stored(-1, null, 0);

    private final Map<String, Stored> entries = new ConcurrentHashMap<>();

    public static String key(String merchantId, String method, String path, String idempotenceKey) {
        return merchantId + "|" + method + "|" + path + "|" + idempotenceKey;
    }

    /** @return null si la clé est libre (elle est alors réservée), la réponse stockée, ou IN_PROGRESS. */
    public Stored begin(String key) {
        return entries.putIfAbsent(key, IN_PROGRESS);
    }

    public static boolean inProgress(Stored s) {
        return s != null && s.status() < 0;
    }

    public void complete(String key, int status, String body) {
        entries.put(key, new Stored(status, body, System.currentTimeMillis()));
    }

    public void release(String key) {
        entries.remove(key);
    }

    public void clear() {
        entries.clear();
    }

    public int size() {
        return entries.size();
    }
}
