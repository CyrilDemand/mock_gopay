package fr.mockgopay.service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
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

import fr.mockgopay.config.MockProperties;
import fr.mockgopay.domain.DeliveryStatus;
import fr.mockgopay.domain.EventSource;
import fr.mockgopay.domain.NotificationDelivery;
import fr.mockgopay.repo.NotificationDeliveryRepository;
import jakarta.annotation.PreDestroy;

/**
 * Répartiteur des notifications : envoie les notifications dues, rejoue celles en échec selon
 * la politique de rejeu, abandonne après le nombre maximal de tentatives.
 * Succès = réponse HTTP 2xx. Une redirection (3xx) est un échec, comme chez GoPay.
 */
@Component
public class NotificationDispatcher {

    private static final Logger log = LoggerFactory.getLogger(NotificationDispatcher.class);
    private static final List<DeliveryStatus> DUE = List.of(DeliveryStatus.PENDING, DeliveryStatus.RETRYING);

    private final NotificationDeliveryRepository repo;
    private final SettingsService settings;
    private final EventLog events;
    private final TransactionTemplate tx;
    private final HttpClient http;
    private final Duration readTimeout;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public NotificationDispatcher(NotificationDeliveryRepository repo, SettingsService settings, EventLog events,
            TransactionTemplate tx, MockProperties properties) {
        this.repo = repo;
        this.settings = settings;
        this.events = events;
        this.tx = tx;
        this.readTimeout = properties.getNotifications().getReadTimeout();
        this.http = HttpClient.newBuilder()
                .connectTimeout(properties.getNotifications().getConnectTimeout())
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
            log.info("{} notification(s) interrompue(s) reprogrammée(s)", n);
        }
    }

    @Scheduled(fixedDelay = 300, initialDelay = 1000)
    public void tick() {
        List<NotificationDelivery> due = repo.findDue(DUE, Instant.now(), PageRequest.of(0, 100));
        for (NotificationDelivery d : due) {
            Integer claimed = tx.execute(s -> repo.claim(d.getId(), DUE));
            if (claimed != null && claimed == 1) {
                executor.submit(() -> deliver(d.getId()));
            }
        }
    }

    void deliver(long deliveryId) {
        NotificationDelivery d = repo.findById(deliveryId).orElse(null);
        if (d == null) {
            return;
        }
        Integer status = null;
        String error = null;
        long start = System.nanoTime();
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(d.getUrl()))
                    .timeout(readTimeout)
                    .header("User-Agent", "mock-gopay-notifier/1.0")
                    .header("Accept", "*/*")
                    .GET()
                    .build();
            HttpResponse<Void> response = http.send(request, HttpResponse.BodyHandlers.discarding());
            status = response.statusCode();
            if (status >= 300 && status < 400) {
                error = "Redirection " + status + " vers " + response.headers().firstValue("Location").orElse("?")
                        + " : les redirections ne sont pas suivies (endpoint protégé par une authentification ?)";
            } else if (status >= 400) {
                error = "Réponse HTTP " + status;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            error = "Interrompu";
        } catch (Exception e) {
            error = e.getClass().getSimpleName() + (e.getMessage() != null ? " : " + e.getMessage() : "")
                    + " (le marchand est-il démarré et joignable ?)";
        }
        long durationMs = (System.nanoTime() - start) / 1_000_000;
        Integer finalStatus = status;
        String finalError = error;
        tx.executeWithoutResult(s -> record(deliveryId, finalStatus, finalError, durationMs));
    }

    private void record(long deliveryId, Integer status, String error, long durationMs) {
        NotificationDelivery d = repo.findById(deliveryId).orElse(null);
        if (d == null) {
            return;
        }
        Instant now = Instant.now();
        d.setAttempts(d.getAttempts() + 1);
        d.setLastAttemptAt(now);
        d.setLastHttpStatus(status);
        d.setLastDurationMs(durationMs);
        String copy = d.getCopyCount() > 1 ? " (exemplaire " + d.getCopyIndex() + "/" + d.getCopyCount() + ")" : "";
        if (error == null) {
            d.setStatus(DeliveryStatus.DELIVERED);
            d.setDeliveredAt(now);
            d.setLastError(null);
            d.setNextAttemptAt(null);
            events.success(d.getPaymentId(), EventSource.NOTIFICATION,
                    "Notification délivrée" + copy + " : HTTP " + status + " en " + durationMs + " ms (tentative " + d.getAttempts() + ")");
        } else {
            d.setLastError(error.length() > 990 ? error.substring(0, 990) : error);
            if (d.getAttempts() >= d.getMaxAttempts()) {
                d.setStatus(DeliveryStatus.ABANDONED);
                d.setNextAttemptAt(null);
                events.error(d.getPaymentId(), EventSource.NOTIFICATION,
                        "Notification abandonnée" + copy + " après " + d.getAttempts() + " tentative(s) : " + error);
            } else {
                List<Long> delays = settings.get().getRetryDelaysSeconds();
                long delay = delays.isEmpty() ? 60 : delays.get(Math.min(d.getAttempts() - 1, delays.size() - 1));
                d.setStatus(DeliveryStatus.RETRYING);
                d.setNextAttemptAt(now.plusSeconds(delay));
                events.warning(d.getPaymentId(), EventSource.NOTIFICATION,
                        "Échec de la notification" + copy + " (tentative " + d.getAttempts() + "/" + d.getMaxAttempts() + ") : "
                                + error + ". Nouvel essai dans " + delay + " s");
            }
        }
        repo.save(d);
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }
}
