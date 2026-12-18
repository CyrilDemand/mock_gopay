package fr.mockworldline.service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import fr.mockworldline.api.GcsSignature;
import fr.mockworldline.config.MockProperties;
import fr.mockworldline.domain.DeliveryStatus;
import fr.mockworldline.domain.EventSource;
import fr.mockworldline.domain.WebhookDelivery;
import fr.mockworldline.repo.WebhookDeliveryRepository;
import jakarta.annotation.PreDestroy;

/**
 * Envoi des webhooks : POST du corps JSON signé (X-GCS-Signature = base64(HMAC-SHA256(secret webhook, corps))),
 * avec X-GCS-KeyId et retry-count. Succès = réponse 2xx ; sinon nouvel essai selon les délais configurés,
 * puis abandon après le nombre maximal de tentatives. Les redirections ne sont pas suivies.
 * Les webhooks d'un même paiement partent l'un après l'autre, dans l'ordre programmé.
 */
@Component
public class WebhookDispatcher {

    private static final Logger log = LoggerFactory.getLogger(WebhookDispatcher.class);
    private static final List<DeliveryStatus> DUE = List.of(DeliveryStatus.PENDING, DeliveryStatus.RETRYING);

    private final WebhookDeliveryRepository repo;
    private final SettingsService settings;
    private final MerchantService merchants;
    private final EventLog events;
    private final TransactionTemplate tx;
    private final HttpClient http;
    private final Duration readTimeout;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public WebhookDispatcher(WebhookDeliveryRepository repo, SettingsService settings, MerchantService merchants, EventLog events,
            TransactionTemplate tx, MockProperties properties) {
        this.repo = repo;
        this.settings = settings;
        this.merchants = merchants;
        this.events = events;
        this.tx = tx;
        this.readTimeout = properties.getWebhooks().getReadTimeout();
        this.http = HttpClient.newBuilder()
                .connectTimeout(properties.getWebhooks().getConnectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .proxy(HttpClient.Builder.NO_PROXY)
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    /** Au démarrage, les envois interrompus par un arrêt brutal sont reprogrammés. */
    @EventListener(ApplicationReadyEvent.class)
    public void recoverInterrupted() {
        Integer n = tx.execute(s -> repo.releaseInProgress());
        if (n != null && n > 0) {
            log.info("{} webhook(s) interrompu(s) reprogrammé(s)", n);
        }
    }

    @Scheduled(fixedDelay = 200, initialDelay = 1000)
    public void tick() {
        List<WebhookDelivery> due = repo.findDue(DUE, Instant.now(), PageRequest.of(0, 100));
        Map<Object, List<Long>> byPayment = new LinkedHashMap<>();
        for (WebhookDelivery d : due) {
            Integer claimed = tx.execute(s -> repo.claim(d.getId(), DUE));
            if (claimed != null && claimed == 1) {
                Object group = d.getPaymentId() != null ? d.getPaymentId() : "delivery-" + d.getId();
                byPayment.computeIfAbsent(group, k -> new java.util.ArrayList<>()).add(d.getId());
            }
        }
        for (List<Long> ids : byPayment.values()) {
            executor.submit(() -> ids.forEach(this::deliver));
        }
    }

    void deliver(long deliveryId) {
        WebhookDelivery d = repo.findById(deliveryId).orElse(null);
        if (d == null) {
            return;
        }
        Integer status = null;
        String error = null;
        long start = System.nanoTime();
        try {
            String secret = d.getKeyId() == null ? null : merchants.webhookSecret(d.getKeyId()).orElse(null);
            String keyId = d.getKeyId();
            if (secret == null) {
                var key = merchants.webhookKey(d.getMerchantId());
                keyId = key.map(MerchantService.WebhookKey::keyId).orElse(null);
                secret = key.map(MerchantService.WebhookKey::secret).orElse(null);
            }
            if (secret == null) {
                throw new IllegalStateException("Aucune clé webhook pour le PSPID " + d.getMerchantId());
            }
            byte[] body = d.getBody().getBytes(StandardCharsets.UTF_8);
            HttpRequest request = HttpRequest.newBuilder(URI.create(d.getUrl()))
                    .timeout(readTimeout)
                    .header("Content-Type", "application/json; charset=utf-8")
                    .header("User-Agent", "mock-worldline-webhooks/1.0")
                    .header("X-GCS-Signature", GcsSignature.hmacBase64(secret, body))
                    .header("X-GCS-KeyId", keyId)
                    .header("retry-count", String.valueOf(d.getAttempts()))
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                    .build();
            HttpResponse<Void> response = http.send(request, HttpResponse.BodyHandlers.discarding());
            status = response.statusCode();
            if (status >= 300 && status < 400) {
                error = "Redirection " + status + " vers " + response.headers().firstValue("Location").orElse("?")
                        + " : les redirections ne sont pas suivies (endpoint protégé par une authentification ?)";
            } else if (status >= 400) {
                error = "Réponse HTTP " + status + (status == 401 || status == 403
                        ? " (signature refusée ? vérifiez que la clé webhook de l'application est " + keyId + ")" : "");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            error = "Interrompu";
        } catch (Exception e) {
            error = e.getClass().getSimpleName() + (e.getMessage() != null ? " : " + e.getMessage() : "")
                    + " (l'application marchande est-elle démarrée et joignable ?)";
        }
        long durationMs = (System.nanoTime() - start) / 1_000_000;
        Integer finalStatus = status;
        String finalError = error;
        tx.executeWithoutResult(s -> record(deliveryId, finalStatus, finalError, durationMs));
    }

    private void record(long deliveryId, Integer status, String error, long durationMs) {
        WebhookDelivery d = repo.findById(deliveryId).orElse(null);
        if (d == null) {
            return;
        }
        Instant now = Instant.now();
        d.setAttempts(d.getAttempts() + 1);
        d.setLastAttemptAt(now);
        d.setLastHttpStatus(status);
        d.setLastDurationMs(durationMs);
        String copy = d.getCopyCount() > 1 ? " (exemplaire " + d.getCopyIndex() + "/" + d.getCopyCount() + ")" : "";
        String what = "Webhook " + d.getEventType() + copy;
        if (error == null) {
            d.setStatus(DeliveryStatus.DELIVERED);
            d.setDeliveredAt(now);
            d.setLastError(null);
            d.setNextAttemptAt(null);
            log(d, true, what + " délivré : HTTP " + status + " en " + durationMs + " ms (tentative " + d.getAttempts() + ")");
        } else {
            d.setLastError(error.length() > 990 ? error.substring(0, 990) : error);
            if (d.getAttempts() >= d.getMaxAttempts()) {
                d.setStatus(DeliveryStatus.ABANDONED);
                d.setNextAttemptAt(null);
                log(d, false, what + " abandonné après " + d.getAttempts() + " tentative(s) : " + error);
            } else {
                List<Long> delays = settings.get().getWebhookRetryDelaysSeconds();
                long delay = delays == null || delays.isEmpty() ? 60 : delays.get(Math.min(d.getAttempts() - 1, delays.size() - 1));
                d.setStatus(DeliveryStatus.RETRYING);
                d.setNextAttemptAt(now.plusSeconds(delay));
                if (d.getPaymentId() != null) {
                    events.warning(d.getPaymentId(), EventSource.WEBHOOK, "Échec du " + what.toLowerCase().replace("webhook", "webhook")
                            + " (tentative " + d.getAttempts() + "/" + d.getMaxAttempts() + ") : " + error + ". Nouvel essai dans " + delay + " s");
                }
            }
        }
        repo.save(d);
    }

    private void log(WebhookDelivery d, boolean ok, String message) {
        if (d.getPaymentId() == null) {
            log.info("{}", message);
            return;
        }
        if (ok) {
            events.success(d.getPaymentId(), EventSource.WEBHOOK, message);
        } else {
            events.error(d.getPaymentId(), EventSource.WEBHOOK, message);
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }
}
