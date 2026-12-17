package fr.mockgopay.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import fr.mockgopay.domain.DeliveryStatus;
import fr.mockgopay.domain.EventSource;
import fr.mockgopay.domain.NotificationDelivery;
import fr.mockgopay.domain.NotificationMode;
import fr.mockgopay.domain.Payment;
import fr.mockgopay.repo.NotificationDeliveryRepository;

/**
 * Programme les notifications (webhooks) GoPay : GET notification_url?id={id}[&parent_id={parent}].
 * Les notifications ne partent qu'après la validation de la transaction (le répartiteur lit la base),
 * le marchand qui rappelle GET /payment/{id} voit donc toujours l'état à jour.
 */
@Service
public class NotificationService {

    private final NotificationDeliveryRepository repo;
    private final SettingsService settings;
    private final EventLog events;

    public NotificationService(NotificationDeliveryRepository repo, SettingsService settings, EventLog events) {
        this.repo = repo;
        this.settings = settings;
        this.events = events;
    }

    /** Programme la notification d'un changement d'état selon le mode de notification du paiement. */
    @Transactional
    public List<NotificationDelivery> enqueue(Payment p, String reason) {
        MockSettings s = settings.get();
        NotificationMode mode = p.getNotificationMode() == null ? NotificationMode.NORMAL : p.getNotificationMode();
        return switch (mode) {
            case NONE -> List.of(skipped(p, reason, "Mode « notification perdue » : rien n'est envoyé, le marchand doit interroger l'état"));
            case DUPLICATE -> schedule(p, reason, s.getDuplicateCount(), 0);
            case DELAYED -> schedule(p, reason, 1, s.getNotificationDelayMs());
            case NORMAL -> schedule(p, reason, 1, 0);
        };
    }

    /** Envoi manuel (interface ou API de pilotage), quel que soit le mode du paiement. */
    @Transactional
    public List<NotificationDelivery> resend(Payment p, int count, long delayMs, EventSource source) {
        int n = Math.max(1, Math.min(50, count));
        events.info(p.getId(), source, "Renvoi manuel de " + n + " notification(s)" + (delayMs > 0 ? " dans " + delayMs + " ms" : ""));
        return schedule(p, "Renvoi manuel (" + source.getLabel() + ")", n, delayMs);
    }

    /** Relance immédiate d'une notification en attente de rejeu ou abandonnée. */
    @Transactional
    public void retryNow(long deliveryId, EventSource source) {
        repo.findById(deliveryId).ifPresent(d -> {
            if (d.getStatus() == DeliveryStatus.DELIVERED || d.getStatus() == DeliveryStatus.IN_PROGRESS) {
                return;
            }
            if (d.getUrl() == null) {
                return;
            }
            d.setStatus(DeliveryStatus.PENDING);
            d.setNextAttemptAt(Instant.now());
            d.setMaxAttempts(Math.max(d.getMaxAttempts(), d.getAttempts() + 1));
            repo.save(d);
            events.info(d.getPaymentId(), source, "Relance immédiate de la notification n°" + d.getId());
        });
    }

    private List<NotificationDelivery> schedule(Payment p, String reason, int copies, long delayMs) {
        String url = targetUrl(p);
        if (url == null) {
            return List.of(skipped(p, reason, "Aucune notification_url sur ce paiement (et pas d'URL forcée)"));
        }
        Instant now = Instant.now();
        List<NotificationDelivery> created = new ArrayList<>();
        for (int i = 1; i <= copies; i++) {
            NotificationDelivery d = base(p, reason, url);
            d.setCopyIndex(i);
            d.setCopyCount(copies);
            d.setNextAttemptAt(now.plusMillis(delayMs));
            created.add(repo.save(d));
        }
        if (copies > 1) {
            events.warning(p.getId(), EventSource.NOTIFICATION, copies + " exemplaires identiques de la notification programmés (doublons volontaires)");
        }
        if (delayMs > 0) {
            events.info(p.getId(), EventSource.NOTIFICATION, "Notification retardée de " + delayMs + " ms");
        }
        return created;
    }

    private NotificationDelivery skipped(Payment p, String reason, String why) {
        NotificationDelivery d = base(p, reason, targetUrl(p));
        d.setStatus(DeliveryStatus.SKIPPED);
        d.setLastError(why);
        d.setNextAttemptAt(null);
        events.warning(p.getId(), EventSource.NOTIFICATION, "Notification non envoyée : " + why);
        return repo.save(d);
    }

    private NotificationDelivery base(Payment p, String reason, String url) {
        NotificationDelivery d = new NotificationDelivery();
        d.setPaymentId(p.getId());
        d.setUrl(url);
        d.setReason(reason);
        d.setStateAtTrigger(p.getState());
        d.setCreatedAt(Instant.now());
        d.setMaxAttempts(settings.get().getMaxAttempts());
        return d;
    }

    /** URL réellement appelée : notification_url (ou URL forcée) + ?id=...&parent_id=... */
    public String targetUrl(Payment p) {
        String forced = settings.get().getForcedNotificationUrl();
        String base = forced != null && !forced.isBlank() ? forced : p.getNotificationUrl();
        if (base == null || base.isBlank()) {
            return null;
        }
        UriComponentsBuilder b = UriComponentsBuilder.fromUriString(base.trim()).queryParam("id", p.getId());
        if (p.getParentId() != null) {
            b.queryParam("parent_id", p.getParentId());
        }
        return b.build().toUriString();
    }
}
