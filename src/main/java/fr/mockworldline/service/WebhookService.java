package fr.mockworldline.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import fr.mockworldline.api.dto.WorldlineModels.PaymentResponse;
import fr.mockworldline.api.dto.WorldlineModels.RefundResponse;
import fr.mockworldline.api.dto.WorldlineModels.WebhooksEvent;
import fr.mockworldline.domain.DeliveryStatus;
import fr.mockworldline.domain.EventSource;
import fr.mockworldline.domain.Payment;
import fr.mockworldline.domain.PaymentStatus;
import fr.mockworldline.domain.WebhookDelivery;
import fr.mockworldline.domain.WebhookMode;
import fr.mockworldline.repo.WebhookDeliveryRepository;
import tools.jackson.databind.ObjectMapper;

/**
 * Création des webhooks : un évènement Worldline (JSON v1) par changement d'état, une livraison par URL
 * (et par exemplaire en mode DUPLICATE). L'envoi lui-même est fait par {@link WebhookDispatcher}.
 */
@Service
public class WebhookService {

    /** Évènement à envoyer : type Worldline et objet concerné (payment ou refund). */
    public record Event(String type, PaymentResponse payment, RefundResponse refund) {

        public static Event payment(String type, PaymentResponse payment) {
            return new Event(type, payment, null);
        }

        public static Event refund(String type, RefundResponse refund) {
            return new Event(type, null, refund);
        }
    }

    /** Intervalle entre deux webhooks d'une même action, pour garder leur ordre (ou l'inverser en OUT_OF_ORDER). */
    private static final long SPACING_MS = 400;

    private final WebhookDeliveryRepository repo;
    private final MerchantService merchants;
    private final SettingsService settings;
    private final EventLog events;
    private final ObjectMapper json;

    public WebhookService(WebhookDeliveryRepository repo, MerchantService merchants, SettingsService settings, EventLog events,
            ObjectMapper json) {
        this.repo = repo;
        this.merchants = merchants;
        this.settings = settings;
        this.events = events;
        this.json = json;
    }

    public static String typeFor(PaymentStatus s) {
        return switch (s) {
            case CREATED -> "payment.created";
            case REDIRECTED -> "payment.redirected";
            case PENDING_CAPTURE -> "payment.pending_capture";
            case CAPTURE_REQUESTED -> "payment.capture_requested";
            case CAPTURED -> "payment.captured";
            case REJECTED -> "payment.rejected";
            case REJECTED_CAPTURE -> "payment.rejected_capture";
            case CANCELLED -> "payment.cancelled";
            case REFUND_REQUESTED -> "refund.refund_requested";
            case REFUNDED -> "payment.refunded";
        };
    }

    public WebhookMode modeOf(Payment p) {
        return p.getWebhookMode() != null ? p.getWebhookMode() : settings.get().getWebhookMode();
    }

    /** URL des webhooks du paiement : URL forcée > feedbacks de la requête > PSPID > groupe de marchands. */
    public List<String> urlsFor(Payment p) {
        String forced = settings.get().getForcedWebhookUrl();
        if (forced != null && !forced.isBlank()) {
            return List.of(forced.trim());
        }
        List<String> fromRequest = MerchantService.splitUrls(p.getRequestWebhookUrls());
        if (!fromRequest.isEmpty()) {
            return fromRequest;
        }
        return merchants.configuredWebhookUrls(p.getMerchantId());
    }

    @Transactional
    public void emit(Payment p, List<Event> evts) {
        emit(p, evts, modeOf(p), urlsFor(p));
    }

    @Transactional
    public void emit(Payment p, List<Event> evts, WebhookMode mode, List<String> urls) {
        if (evts.isEmpty()) {
            return;
        }
        List<Event> ordered = new ArrayList<>(evts);
        if (mode == WebhookMode.OUT_OF_ORDER) {
            Collections.reverse(ordered);
        }
        MockSettings s = settings.get();
        Instant base = Instant.now();
        if (mode == WebhookMode.DELAYED) {
            base = base.plusMillis(s.getWebhookDelayMs());
        }
        Optional<MerchantService.WebhookKey> key = merchants.webhookKey(p.getMerchantId());
        int copies = mode == WebhookMode.DUPLICATE ? s.getDuplicateCount() : 1;
        for (int i = 0; i < ordered.size(); i++) {
            Event e = ordered.get(i);
            String eventId = UUID.randomUUID().toString();
            String body = body(p.getMerchantId(), eventId, e);
            for (String url : new LinkedHashSet<>(urls.isEmpty() ? List.of("") : urls)) {
                for (int c = 1; c <= copies; c++) {
                    WebhookDelivery d = new WebhookDelivery();
                    d.setPaymentId(p.getId());
                    d.setMerchantId(p.getMerchantId());
                    d.setEventId(eventId);
                    d.setEventType(e.type());
                    d.setUrl(url.isEmpty() ? null : url);
                    d.setBody(body);
                    d.setKeyId(key.map(MerchantService.WebhookKey::keyId).orElse(null));
                    d.setCreatedAt(Instant.now());
                    d.setMaxAttempts(s.getWebhookMaxAttempts());
                    d.setCopyIndex(c);
                    d.setCopyCount(copies);
                    d.setReason(mode == WebhookMode.NORMAL ? null : mode.getLabel());
                    if (mode == WebhookMode.NONE) {
                        skip(d, "Webhook perdu volontairement (mode NONE) : l'application doit s'en sortir sans lui");
                    } else if (url.isEmpty()) {
                        skip(d, "Aucune URL de webhook : ni feedbacks.webhooksUrls dans la requête, ni URL configurée pour le PSPID "
                                + p.getMerchantId() + " ou son groupe, ni URL forcée dans les réglages");
                    } else if (key.isEmpty()) {
                        skip(d, "Aucune clé webhook pour le PSPID " + p.getMerchantId() + " ni pour son groupe : impossible de signer");
                    } else {
                        d.setStatus(DeliveryStatus.PENDING);
                        d.setNextAttemptAt(base.plusMillis(i * SPACING_MS));
                    }
                    repo.save(d);
                }
            }
            String where = urls.isEmpty() ? "aucune URL" : String.join(", ", urls);
            events.info(p.getId(), EventSource.WEBHOOK, "Webhook " + e.type() + " programmé vers " + where
                    + (mode == WebhookMode.NORMAL ? "" : " [" + mode.name() + "]"));
        }
    }

    private static void skip(WebhookDelivery d, String why) {
        d.setStatus(DeliveryStatus.SKIPPED);
        d.setLastError(why);
    }

    private String body(String merchantId, String eventId, Event e) {
        WebhooksEvent ev = new WebhooksEvent("v1", eventId, PaymentMapper.iso(Instant.now()), merchantId, e.type(), e.payment(), e.refund());
        return json.writeValueAsString(ev);
    }

    /** Événement de test (SendTestWebhook) vers une URL donnée. */
    @Transactional
    public WebhookDelivery sendTest(String merchantId, String url) {
        Optional<MerchantService.WebhookKey> key = merchants.webhookKey(merchantId);
        String eventId = UUID.randomUUID().toString();
        WebhookDelivery d = new WebhookDelivery();
        d.setMerchantId(merchantId);
        d.setEventId(eventId);
        d.setEventType("payment.test");
        d.setUrl(url);
        d.setBody(body(merchantId, eventId, new Event("payment.test", null, null)));
        d.setKeyId(key.map(MerchantService.WebhookKey::keyId).orElse(null));
        d.setCreatedAt(Instant.now());
        d.setMaxAttempts(1);
        if (key.isEmpty()) {
            skip(d, "Aucune clé webhook pour le PSPID " + merchantId);
        } else {
            d.setNextAttemptAt(Instant.now());
        }
        return repo.save(d);
    }

    /** Renvoie le même évènement (même id, même corps) : ce que fait Worldline quand il rejoue. */
    @Transactional
    public Optional<WebhookDelivery> resend(long deliveryId, String targetUrl) {
        return repo.findById(deliveryId).map(src -> {
            WebhookDelivery d = new WebhookDelivery();
            d.setPaymentId(src.getPaymentId());
            d.setMerchantId(src.getMerchantId());
            d.setEventId(src.getEventId());
            d.setEventType(src.getEventType());
            d.setUrl(targetUrl != null && !targetUrl.isBlank() ? targetUrl.trim() : src.getUrl());
            d.setBody(src.getBody());
            d.setKeyId(merchants.webhookKey(src.getMerchantId()).map(MerchantService.WebhookKey::keyId).orElse(src.getKeyId()));
            d.setCreatedAt(Instant.now());
            d.setMaxAttempts(settings.get().getWebhookMaxAttempts());
            d.setReason("Renvoi manuel de la livraison #" + src.getId());
            if (d.getUrl() == null) {
                skip(d, "Aucune URL de webhook");
            } else {
                d.setNextAttemptAt(Instant.now());
            }
            if (src.getPaymentId() != null) {
                events.info(src.getPaymentId(), EventSource.ADMIN, "Renvoi manuel du webhook " + src.getEventType() + " (évènement " + src.getEventId() + ")");
            }
            return repo.save(d);
        });
    }

    @Transactional
    public int retryAllNow() {
        return repo.retryAllNow(Instant.now());
    }
}
