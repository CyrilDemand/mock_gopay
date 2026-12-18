package fr.mockworldline.service;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import fr.mockworldline.api.Errors;
import fr.mockworldline.api.WorldlineApiException;
import fr.mockworldline.api.dto.WorldlineModels.APIError;
import fr.mockworldline.api.dto.WorldlineModels.CreateHostedCheckoutRequest;
import fr.mockworldline.api.dto.WorldlineModels.Customer;
import fr.mockworldline.api.dto.WorldlineModels.HostedCheckoutSpecificInput;
import fr.mockworldline.api.dto.WorldlineModels.Order;
import fr.mockworldline.domain.CaptureMode;
import fr.mockworldline.domain.EventSource;
import fr.mockworldline.domain.HostedCheckoutStatus;
import fr.mockworldline.domain.Operation;
import fr.mockworldline.domain.OperationType;
import fr.mockworldline.domain.Payment;
import fr.mockworldline.domain.PaymentStatus;
import fr.mockworldline.domain.RefundMode;
import fr.mockworldline.domain.Scenario;
import fr.mockworldline.domain.WebhookMode;
import fr.mockworldline.repo.OperationRepository;
import fr.mockworldline.repo.PaymentRepository;
import fr.mockworldline.service.WebhookService.Event;

/** Cycle de vie des hosted checkouts et des paiements (machine à états Worldline Direct simplifiée). */
@Service
public class PaymentService {

    public static final List<String> AUTHORIZATION_MODES = List.of("SALE", "FINAL_AUTHORIZATION", "PRE_AUTHORIZATION");

    /** Action du client sur la page de paiement. */
    public enum CustomerAction { PAY, DECLINE, CANCEL, EXPIRE }

    public record CustomerResult(Payment payment, String redirectUrl) {
    }

    private final PaymentRepository payments;
    private final OperationRepository operations;
    private final IdGenerator ids;
    private final SettingsService settings;
    private final WebhookService webhooks;
    private final PaymentMapper mapper;
    private final EventLog events;

    public PaymentService(PaymentRepository payments, OperationRepository operations, IdGenerator ids, SettingsService settings,
            WebhookService webhooks, PaymentMapper mapper, EventLog events) {
        this.payments = payments;
        this.operations = operations;
        this.ids = ids;
        this.settings = settings;
        this.webhooks = webhooks;
        this.mapper = mapper;
        this.events = events;
    }

    // =====================================================================  hosted checkout

    @Transactional
    public Payment createHostedCheckout(String merchantId, CreateHostedCheckoutRequest req) {
        validate(req);
        Order order = req.order();
        HostedCheckoutSpecificInput hc = req.hostedCheckoutSpecificInput();
        Map<String, String> params = mockParameters(order.references() == null ? null : order.references().merchantParameters());

        long id = ids.nextPaymentId();
        Payment p = new Payment();
        p.setId(id);
        p.setHostedCheckoutId(IdGenerator.hostedCheckoutId(id));
        p.setMerchantId(merchantId);
        Instant now = Instant.now();
        p.setCreatedAt(now);
        p.setUpdatedAt(now);
        p.setReturnMac(UUID.randomUUID().toString());
        p.setReturnUrl(hc == null ? null : hc.returnUrl());
        p.setLocale(hc != null && hc.locale() != null ? hc.locale()
                : order.customer() != null ? order.customer().locale() : null);
        p.setVariant(hc == null ? null : hc.variant());
        long timeoutMinutes = hc != null && hc.sessionTimeout() != null ? hc.sessionTimeout() : settings.get().getSessionTimeoutMinutes();
        p.setExpiresAt(timeoutMinutes > 0 ? now.plus(Duration.ofMinutes(timeoutMinutes)) : null);
        p.setAmount(order.amountOfMoney().amount());
        p.setCurrency(order.amountOfMoney().currencyCode().toUpperCase(Locale.ROOT));
        if (order.references() != null) {
            p.setMerchantReference(order.references().merchantReference());
            p.setMerchantParameters(order.references().merchantParameters());
        }
        Customer c = order.customer();
        if (c != null) {
            if (c.contactDetails() != null) {
                p.setCustomerEmail(c.contactDetails().emailAddress());
            }
            if (c.personalInformation() != null && c.personalInformation().name() != null) {
                var n = c.personalInformation().name();
                p.setCustomerName(((n.firstName() == null ? "" : n.firstName()) + " " + (n.surname() == null ? "" : n.surname())).trim());
            }
        }
        String mode = req.cardPaymentMethodSpecificInput() == null || req.cardPaymentMethodSpecificInput().authorizationMode() == null
                ? "SALE" : req.cardPaymentMethodSpecificInput().authorizationMode().toUpperCase(Locale.ROOT);
        p.setAuthorizationMode(mode);
        if (req.feedbacks() != null) {
            List<String> urls = new ArrayList<>();
            if (req.feedbacks().webhooksUrls() != null) {
                urls.addAll(req.feedbacks().webhooksUrls());
            }
            if (req.feedbacks().webhookUrl() != null) {
                urls.add(req.feedbacks().webhookUrl());
            }
            p.setRequestWebhookUrls(MerchantService.joinUrls(urls));
        }
        Scenario scenario = Optional.ofNullable(Scenario.parse(params.get("mock_scenario"))).orElse(settings.get().getDefaultScenario());
        p.setScenario(scenario);
        p.setWebhookMode(WebhookMode.parse(params.get("mock_webhooks")));
        if (scenario != Scenario.MANUAL) {
            p.setAutoActionAt(now.plus(settings.autoDelay()));
        }
        payments.save(p);
        events.info(id, EventSource.API, "Hosted checkout " + p.getHostedCheckoutId() + " créé pour " + p.getMerchantId()
                + " (" + mode + ", scénario " + scenario.name() + (p.getWebhookMode() == null ? "" : ", webhooks " + p.getWebhookMode().name()) + ")");
        return p;
    }

    private static void validate(CreateHostedCheckoutRequest req) {
        if (req == null || req.order() == null) {
            throw Errors.missing("order");
        }
        if (req.order().amountOfMoney() == null) {
            throw Errors.missing("order.amountOfMoney");
        }
        if (req.order().amountOfMoney().amount() == null) {
            throw Errors.missing("order.amountOfMoney.amount");
        }
        if (req.order().amountOfMoney().amount() < 0) {
            throw Errors.invalid("order.amountOfMoney.amount", "Le montant doit être positif (en centimes)");
        }
        String cur = req.order().amountOfMoney().currencyCode();
        if (cur == null) {
            throw Errors.missing("order.amountOfMoney.currencyCode");
        }
        if (!cur.matches("[A-Za-z]{3}")) {
            throw Errors.invalid("order.amountOfMoney.currencyCode", "Devise ISO 4217 attendue (ex. EUR)");
        }
        if (req.order().references() != null && req.order().references().merchantReference() != null
                && req.order().references().merchantReference().length() > 40) {
            throw Errors.invalid("order.references.merchantReference", "merchantReference : 40 caractères maximum");
        }
        HostedCheckoutSpecificInput hc = req.hostedCheckoutSpecificInput();
        if (hc != null && hc.returnUrl() != null) {
            try {
                URI u = URI.create(hc.returnUrl());
                if (u.getScheme() == null || !(u.getScheme().equals("http") || u.getScheme().equals("https"))) {
                    throw Errors.invalid("hostedCheckoutSpecificInput.returnUrl", "URL absolue http(s) attendue");
                }
            } catch (IllegalArgumentException e) {
                throw Errors.invalid("hostedCheckoutSpecificInput.returnUrl", "URL invalide : " + e.getMessage());
            }
        }
        if (hc != null && hc.sessionTimeout() != null && (hc.sessionTimeout() < 1 || hc.sessionTimeout() > 1440)) {
            throw Errors.invalid("hostedCheckoutSpecificInput.sessionTimeout", "sessionTimeout : de 1 à 1440 minutes");
        }
        if (req.cardPaymentMethodSpecificInput() != null && req.cardPaymentMethodSpecificInput().authorizationMode() != null
                && !AUTHORIZATION_MODES.contains(req.cardPaymentMethodSpecificInput().authorizationMode().toUpperCase(Locale.ROOT))) {
            throw Errors.invalid("cardPaymentMethodSpecificInput.authorizationMode", "authorizationMode : SALE, FINAL_AUTHORIZATION ou PRE_AUTHORIZATION");
        }
        if (req.feedbacks() != null && req.feedbacks().webhooksUrls() != null && req.feedbacks().webhooksUrls().size() > 5) {
            throw Errors.invalid("feedbacks.webhooksUrls", "5 URL de webhook au maximum");
        }
    }

    /** Lit les paramètres du mock dans merchantParameters : « mock_scenario=AUTO_PAID;mock_webhooks=DUPLICATE ». */
    public static Map<String, String> mockParameters(String merchantParameters) {
        Map<String, String> out = new TreeMap<>();
        if (merchantParameters == null) {
            return out;
        }
        for (String part : merchantParameters.split("[;&,\\s]+")) {
            int eq = part.indexOf('=');
            if (eq <= 0) {
                eq = part.indexOf(':');
            }
            if (eq > 0) {
                String k = part.substring(0, eq).trim().replace("\"", "").toLowerCase(Locale.ROOT);
                String v = part.substring(eq + 1).trim().replace("\"", "").replace("}", "");
                if (k.startsWith("mock_")) {
                    out.put(k, v);
                }
            }
        }
        return out;
    }

    public Optional<Payment> byHostedCheckoutId(String hostedCheckoutId) {
        return payments.findByHostedCheckoutId(hostedCheckoutId);
    }

    public Payment hostedCheckoutOf(String merchantId, String hostedCheckoutId) {
        return payments.findByHostedCheckoutId(hostedCheckoutId).filter(p -> p.getMerchantId().equals(merchantId))
                .orElseThrow(() -> Errors.unknownHostedCheckout(hostedCheckoutId));
    }

    /** Base numérique d'un id de paiement Worldline (« 3000000001_2 » ou « 3000000001 »). */
    public static Optional<Long> baseId(String paymentId) {
        if (paymentId == null) {
            return Optional.empty();
        }
        String base = paymentId.contains("_") ? paymentId.substring(0, paymentId.indexOf('_')) : paymentId;
        try {
            return Optional.of(Long.parseLong(base));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    public Payment paymentOf(String merchantId, String paymentId) {
        return baseId(paymentId).flatMap(payments::findById)
                .filter(p -> p.getMerchantId().equals(merchantId) && p.hasPayment())
                .orElseThrow(() -> Errors.unknownPayment(paymentId));
    }

    // =====================================================================  client sur la page de paiement

    @Transactional
    public CustomerResult customerAction(String hostedCheckoutId, CustomerAction action, String cardNumber, String expiry,
            String holder, EventSource source) {
        Payment p = payments.findByHostedCheckoutId(hostedCheckoutId)
                .orElseThrow(() -> new IllegalArgumentException("Hosted checkout inconnu : " + hostedCheckoutId));
        if (p.getCheckoutStatus() != HostedCheckoutStatus.IN_PROGRESS) {
            throw new IllegalStateException("La session " + hostedCheckoutId + " est terminée (" + p.getCheckoutStatus().getLabel() + ")");
        }
        p.setAutoActionAt(null);
        Instant now = Instant.now();
        p.setUpdatedAt(now);
        switch (action) {
            case PAY, DECLINE -> {
                String card = cardNumber == null || TestCards.digits(cardNumber).length() < 12 ? TestCards.DEFAULT_CARD : cardNumber;
                TestCards.Decline decline = action == CustomerAction.DECLINE
                        ? Optional.ofNullable(TestCards.decline(card)).orElse(TestCards.genericDecline())
                        : TestCards.decline(card);
                fillCard(p, card, expiry, holder);
                p.setPaymentCreatedAt(now);
                p.setCheckoutStatus(HostedCheckoutStatus.PAYMENT_CREATED);
                p.setLastSeq(0);
                if (decline != null) {
                    setStatus(p, PaymentStatus.REJECTED, 2);
                    p.setErrorCode(decline.errorCode());
                    p.setErrorId(decline.errorId());
                    p.setErrorMessage(decline.message());
                    p.setCaptureClosed(true);
                    newOperation(p, 0, OperationType.AUTHORIZATION, p.getAmount(), PaymentStatus.REJECTED, 2, null);
                    events.error(p.getId(), source, "Paiement refusé : " + decline.message() + " (carte " + p.getCardNumber() + ")");
                    webhooks.emit(p, List.of(Event.payment("payment.created", mapper.paymentAs(p, PaymentStatus.CREATED, 0)),
                            Event.payment("payment.rejected", mapper.payment(p))));
                } else {
                    p.setAuthorisationCode(String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000)));
                    authorize(p, source);
                }
            }
            case CANCEL -> {
                p.setCheckoutStatus(HostedCheckoutStatus.CANCELLED_BY_CONSUMER);
                events.warning(p.getId(), source, "Le client a abandonné le paiement (CANCELLED_BY_CONSUMER). Aucun webhook : "
                        + "aucun paiement n'a été créé, seul GetHostedCheckout le signale");
            }
            case EXPIRE -> expireNow(p, source);
        }
        payments.save(p);
        return new CustomerResult(p, returnUrl(p));
    }

    private void authorize(Payment p, EventSource source) {
        List<Event> evts = new ArrayList<>();
        evts.add(Event.payment("payment.created", mapper.paymentAs(p, PaymentStatus.CREATED, 0)));
        if ("SALE".equals(p.getAuthorizationMode())) {
            if (settings.get().getCaptureMode() == CaptureMode.IMMEDIATE) {
                p.setCapturedAmount(p.getAmount());
                p.setCaptureClosed(true);
                setStatus(p, PaymentStatus.CAPTURED, 9);
                newOperation(p, 0, OperationType.AUTHORIZATION, p.getAmount(), PaymentStatus.CAPTURED, 9, null);
            } else {
                p.setPendingCaptureAmount(p.getAmount());
                p.setCaptureClosed(true);
                setStatus(p, PaymentStatus.CAPTURE_REQUESTED, 91);
                Operation op = newOperation(p, 0, OperationType.AUTHORIZATION, p.getAmount(), PaymentStatus.CAPTURE_REQUESTED, 91, null);
                op.setSettleAt(Instant.now().plusMillis(settings.get().getCaptureDelayMs()));
                op.setFinalCapture(true);
            }
        } else {
            setStatus(p, PaymentStatus.PENDING_CAPTURE, 5);
            newOperation(p, 0, OperationType.AUTHORIZATION, p.getAmount(), PaymentStatus.PENDING_CAPTURE, 5, null);
        }
        events.success(p.getId(), source, "Paiement " + p.paymentId(0) + " autorisé (" + p.getAuthorizationMode() + ") : statut "
                + p.getStatus().name() + " (" + p.getStatusCode() + "), carte " + p.getCardNumber());
        evts.add(Event.payment(WebhookService.typeFor(p.getStatus()), mapper.payment(p)));
        webhooks.emit(p, evts);
    }

    private static void fillCard(Payment p, String card, String expiry, String holder) {
        p.setCardNumber(TestCards.mask(card));
        p.setCardBin(TestCards.bin(card));
        p.setPaymentProductId(TestCards.productId(card));
        String e = expiry == null ? "" : expiry.replaceAll("\\D", "");
        if (e.length() == 6) {
            e = e.substring(0, 2) + e.substring(4);
        }
        p.setCardExpiry(e.length() == 4 ? e : "1230");
        p.setCardHolder(holder == null || holder.isBlank() ? null : holder.trim());
    }

    private void expireNow(Payment p, EventSource source) {
        p.setCheckoutStatus(HostedCheckoutStatus.CANCELLED_BY_CONSUMER);
        p.setExpired(true);
        p.setAutoActionAt(null);
        events.warning(p.getId(), source, "Session hosted checkout expirée sans paiement (CANCELLED_BY_CONSUMER). Aucun webhook");
    }

    /** returnUrl?RETURNMAC=...&hostedCheckoutId=... (null si la requête n'avait pas de returnUrl). */
    public static String returnUrl(Payment p) {
        if (p.getReturnUrl() == null || p.getReturnUrl().isBlank()) {
            return null;
        }
        String sep = p.getReturnUrl().contains("?") ? "&" : "?";
        return p.getReturnUrl() + sep + "RETURNMAC=" + p.getReturnMac() + "&hostedCheckoutId=" + p.getHostedCheckoutId();
    }

    // =====================================================================  opérations de maintenance

    @Transactional
    public Operation capture(String merchantId, String paymentId, Long amount, Boolean isFinal, String idempotenceKey, EventSource source) {
        Payment p = paymentOf(merchantId, paymentId);
        if (!p.isCapturable()) {
            throw Errors.actionNotAllowed("Capture impossible : le paiement est " + p.getStatus().name()
                    + (p.getStatus() == PaymentStatus.PENDING_CAPTURE ? " et plus rien n'est capturable" : " (seul PENDING_CAPTURE se capture)"));
        }
        long remaining = p.getAuthorizedRemaining();
        long amt = amount == null ? remaining : amount;
        if (amt <= 0) {
            throw Errors.invalid("amount", "Le montant à capturer doit être positif");
        }
        if (amt > remaining) {
            throw Errors.invalid("amount", "Montant à capturer (" + amt + ") supérieur au montant autorisé restant (" + remaining + ")");
        }
        boolean fin = Boolean.TRUE.equals(isFinal) || amt == remaining
                || (isFinal == null && "FINAL_AUTHORIZATION".equals(p.getAuthorizationMode()));
        int seq = p.getLastSeq() + 1;
        p.setLastSeq(seq);
        p.setUpdatedAt(Instant.now());
        if (fin) {
            p.setCaptureClosed(true);
        }
        Operation op;
        if (settings.get().getCaptureMode() == CaptureMode.IMMEDIATE) {
            p.setCapturedAmount(p.getCapturedAmount() + amt);
            op = newOperation(p, seq, OperationType.CAPTURE, amt, PaymentStatus.CAPTURED, 9, idempotenceKey);
            if (p.getAuthorizedRemaining() == 0) {
                setStatus(p, PaymentStatus.CAPTURED, 9);
            }
        } else {
            p.setPendingCaptureAmount(p.getPendingCaptureAmount() + amt);
            op = newOperation(p, seq, OperationType.CAPTURE, amt, PaymentStatus.CAPTURE_REQUESTED, 91, idempotenceKey);
            op.setSettleAt(Instant.now().plusMillis(settings.get().getCaptureDelayMs()));
            op.setFinalCapture(fin);
            if (p.getAuthorizedRemaining() == 0) {
                setStatus(p, PaymentStatus.CAPTURE_REQUESTED, 91);
            }
        }
        payments.save(p);
        events.info(p.getId(), source, "Capture " + op.getId() + " de " + amt + " " + p.getCurrency() + " : " + op.getStatus().name()
                + (fin ? " (finale)" : " (partielle, le reste reste capturable)"));
        webhooks.emit(p, List.of(Event.payment(WebhookService.typeFor(op.getStatus()), mapper.payment(p))));
        return op;
    }

    @Transactional
    public Payment cancel(String merchantId, String paymentId, String idempotenceKey, EventSource source) {
        Payment p = paymentOf(merchantId, paymentId);
        if (!p.isCancellable()) {
            throw Errors.actionNotAllowed("Annulation impossible : le paiement est " + p.getStatus().name()
                    + " (seule une autorisation non entièrement capturée s'annule ; un paiement capturé se rembourse)");
        }
        long released = p.getAuthorizedRemaining();
        int seq = p.getLastSeq() + 1;
        p.setLastSeq(seq);
        p.setCaptureClosed(true);
        p.setUpdatedAt(Instant.now());
        newOperation(p, seq, OperationType.CANCEL, released, PaymentStatus.CANCELLED, 6, idempotenceKey);
        if (p.getCapturedAmount() > 0 || p.getPendingCaptureAmount() > 0) {
            if (p.getPendingCaptureAmount() > 0) {
                setStatus(p, PaymentStatus.CAPTURE_REQUESTED, 91);
            } else {
                setStatus(p, PaymentStatus.CAPTURED, 9);
            }
        } else {
            setStatus(p, PaymentStatus.CANCELLED, 6);
        }
        payments.save(p);
        events.info(p.getId(), source, "Autorisation annulée : " + released + " " + p.getCurrency() + " libérés, statut " + p.getStatus().name());
        webhooks.emit(p, List.of(Event.payment("payment.cancelled", mapper.payment(p))));
        return p;
    }

    @Transactional(noRollbackFor = WorldlineApiException.class)
    public Operation refund(String merchantId, String paymentId, Long amount, String currency, String idempotenceKey, EventSource source) {
        Payment p = paymentOf(merchantId, paymentId);
        if (!p.isRefundable()) {
            throw Errors.actionNotAllowed("Remboursement impossible : le paiement est " + p.getStatus().name()
                    + (p.getStatus() == PaymentStatus.CAPTURE_REQUESTED ? " (attendez CAPTURED)" : "")
                    + (p.getStatus() == PaymentStatus.PENDING_CAPTURE ? " sans montant capturé (annulez l'autorisation)" : ""));
        }
        if (currency != null && !currency.equalsIgnoreCase(p.getCurrency())) {
            throw Errors.invalid("amountOfMoney.currencyCode", "Devise différente de celle du paiement (" + p.getCurrency() + ")");
        }
        long refundable = p.getRefundableAmount();
        long amt = amount == null ? refundable : amount;
        if (amt <= 0) {
            throw Errors.invalid("amountOfMoney.amount", "Le montant à rembourser doit être positif");
        }
        if (amt > refundable) {
            throw Errors.invalid("amountOfMoney.amount", "Montant à rembourser (" + amt + ") supérieur au remboursable (" + refundable + ")");
        }
        int seq = p.getLastSeq() + 1;
        p.setLastSeq(seq);
        p.setUpdatedAt(Instant.now());
        boolean duplicate = idempotenceKey == null && isProbableDuplicate(p, amt);
        RefundMode mode = settings.get().getRefundMode();
        Operation op;
        switch (mode) {
            case REJECTED -> {
                op = newOperation(p, seq, OperationType.REFUND, amt, PaymentStatus.REJECTED, 83, idempotenceKey);
                payments.save(p);
                events.error(p.getId(), source, "Remboursement " + op.getId() + " de " + amt + " " + p.getCurrency()
                        + " refusé par l'acquéreur (mode REJECTED) : le SDK lève DeclinedRefundException");
                APIError err = Errors.declined("30171001", "REFUND_REFUSED", "Remboursement refusé par l'acquéreur (simulé)");
                throw new WorldlineApiException(402, List.of(err), mapper.refund(p, op));
            }
            case IMMEDIATE -> {
                op = newOperation(p, seq, OperationType.REFUND, amt, PaymentStatus.REFUNDED, 8, idempotenceKey);
                p.setRefundedAmount(p.getRefundedAmount() + amt);
                updateRefundedStatus(p);
            }
            default -> {
                op = newOperation(p, seq, OperationType.REFUND, amt, PaymentStatus.REFUND_REQUESTED, 81, idempotenceKey);
                op.setSettleAt(Instant.now().plusMillis(settings.get().getRefundDelayMs()));
                p.setPendingRefundAmount(p.getPendingRefundAmount() + amt);
            }
        }
        op.setPossibleDuplicate(duplicate);
        payments.save(p);
        events.info(p.getId(), source, "Remboursement " + op.getId() + " de " + amt + " " + p.getCurrency() + " : " + op.getStatus().name());
        if (duplicate) {
            events.warning(p.getId(), source, "Remboursement " + op.getId() + " : doublon probable (même montant qu'un remboursement récent, "
                    + "sans clé d'idempotence). Worldline l'exécute quand même : envoyez X-GCS-Idempotence-Key (CallContext.withIdempotenceKey)");
        }
        if (op.getStatus() == PaymentStatus.REFUND_REQUESTED) {
            webhooks.emit(p, List.of(Event.refund("refund.refund_requested", mapper.refund(p, op))));
        } else {
            webhooks.emit(p, List.of(Event.payment("payment.refunded", mapper.payment(p))));
        }
        return op;
    }

    private boolean isProbableDuplicate(Payment p, long amount) {
        Instant limit = Instant.now().minusSeconds(settings.get().getDuplicateRefundWindowSeconds());
        return operations.findByPaymentIdAndTypeOrderBySeqAsc(p.getId(), OperationType.REFUND).stream()
                .anyMatch(o -> o.getAmount() == amount && o.getCreatedAt().isAfter(limit) && o.getStatus() != PaymentStatus.REJECTED);
    }

    private static void updateRefundedStatus(Payment p) {
        boolean nothingLeft = p.getRefundedAmount() >= p.getCapturedAmount() && p.getPendingRefundAmount() == 0
                && p.getAuthorizedRemaining() == 0 && p.getPendingCaptureAmount() == 0;
        if (nothingLeft) {
            setStatus(p, PaymentStatus.REFUNDED, 8);
        }
    }

    public List<Operation> operations(Payment p, OperationType type) {
        return operations.findByPaymentIdAndTypeOrderBySeqAsc(p.getId(), type);
    }

    public List<Operation> captures(Payment p) {
        List<Operation> out = new ArrayList<>();
        for (Operation o : operations.findByPaymentIdOrderBySeqAsc(p.getId())) {
            if (o.getType() == OperationType.CAPTURE
                    || (o.getType() == OperationType.AUTHORIZATION && "SALE".equals(p.getAuthorizationMode())
                            && (o.getStatus() == PaymentStatus.CAPTURED || o.getStatus() == PaymentStatus.CAPTURE_REQUESTED))) {
                out.add(o);
            }
        }
        return out;
    }

    // =====================================================================  tâches différées

    /** Finalise une capture ou un remboursement demandé (CAPTURE_REQUESTED -> CAPTURED, REFUND_REQUESTED -> REFUNDED). */
    @Transactional
    public void settle(String operationId, EventSource source) {
        Operation op = operations.findById(operationId).orElse(null);
        if (op == null || op.getSettleAt() == null) {
            return;
        }
        Payment p = payments.findById(op.getPaymentId()).orElseThrow();
        op.setSettleAt(null);
        op.setStatusChangedAt(Instant.now());
        p.setUpdatedAt(Instant.now());
        if (op.getStatus() == PaymentStatus.CAPTURE_REQUESTED) {
            op.setStatus(PaymentStatus.CAPTURED);
            op.setStatusCode(9);
            p.setPendingCaptureAmount(Math.max(0, p.getPendingCaptureAmount() - op.getAmount()));
            p.setCapturedAmount(p.getCapturedAmount() + op.getAmount());
            if (p.getPendingCaptureAmount() == 0 && p.getAuthorizedRemaining() == 0
                    && (p.getStatus() == PaymentStatus.CAPTURE_REQUESTED || p.getStatus() == PaymentStatus.PENDING_CAPTURE)) {
                setStatus(p, PaymentStatus.CAPTURED, 9);
            }
            payments.save(p);
            events.success(p.getId(), source, "Capture " + op.getId() + " finalisée : CAPTURED (9)");
            webhooks.emit(p, List.of(Event.payment("payment.captured", mapper.payment(p))));
        } else if (op.getStatus() == PaymentStatus.REFUND_REQUESTED) {
            op.setStatus(PaymentStatus.REFUNDED);
            op.setStatusCode(8);
            p.setPendingRefundAmount(Math.max(0, p.getPendingRefundAmount() - op.getAmount()));
            p.setRefundedAmount(p.getRefundedAmount() + op.getAmount());
            updateRefundedStatus(p);
            payments.save(p);
            events.success(p.getId(), source, "Remboursement " + op.getId() + " finalisé : REFUNDED (8)");
            webhooks.emit(p, List.of(Event.payment("payment.refunded", mapper.payment(p))));
        }
    }

    /** Finalise immédiatement toutes les opérations en attente d'un paiement. */
    @Transactional
    public int settleAll(long paymentId, EventSource source) {
        int n = 0;
        for (Operation o : operations.findByPaymentIdOrderBySeqAsc(paymentId)) {
            if (o.getSettleAt() != null) {
                settle(o.getId(), source);
                n++;
            }
        }
        return n;
    }

    @Transactional
    public void runAutoAction(long paymentId) {
        Payment p = payments.findById(paymentId).orElse(null);
        if (p == null || p.getAutoActionAt() == null) {
            return;
        }
        if (p.getCheckoutStatus() != HostedCheckoutStatus.IN_PROGRESS) {
            p.setAutoActionAt(null);
            return;
        }
        CustomerAction action = switch (p.getScenario()) {
            case AUTO_PAID -> CustomerAction.PAY;
            case AUTO_DECLINED -> CustomerAction.DECLINE;
            case AUTO_CANCELLED -> CustomerAction.CANCEL;
            case AUTO_EXPIRED -> CustomerAction.EXPIRE;
            default -> null;
        };
        if (action == null) {
            p.setAutoActionAt(null);
            return;
        }
        events.info(p.getId(), EventSource.SCHEDULER, "Scénario " + p.getScenario().name() + " : action automatique " + action.name());
        customerAction(p.getHostedCheckoutId(), action, null, null, null, EventSource.SCHEDULER);
    }

    @Transactional
    public void expire(long paymentId) {
        payments.findById(paymentId).filter(p -> p.getCheckoutStatus() == HostedCheckoutStatus.IN_PROGRESS)
                .ifPresent(p -> {
                    expireNow(p, EventSource.SCHEDULER);
                    payments.save(p);
                });
    }

    /** Renvoie un webhook reflétant l'état actuel du paiement (pilotage). */
    @Transactional
    public void emitCurrentState(long paymentId, WebhookMode mode, String url) {
        Payment p = payments.findById(paymentId).orElseThrow(() -> new IllegalArgumentException("Paiement inconnu : " + paymentId));
        if (!p.hasPayment()) {
            throw new IllegalStateException("Aucun paiement n'a encore été créé pour cette session");
        }
        List<String> urls = url == null || url.isBlank() ? webhooks.urlsFor(p) : List.of(url.trim());
        webhooks.emit(p, List.of(Event.payment(WebhookService.typeFor(p.getStatus()), mapper.payment(p))),
                mode == null ? webhooks.modeOf(p) : mode, urls);
    }

    // =====================================================================  utilitaires

    private static void setStatus(Payment p, PaymentStatus s, int code) {
        p.setStatus(s);
        p.setStatusCode(code);
        p.setStatusChangedAt(Instant.now());
    }

    private Operation newOperation(Payment p, int seq, OperationType type, long amount, PaymentStatus status, int code, String key) {
        Operation o = new Operation();
        o.setId(p.paymentId(seq));
        o.setPaymentId(p.getId());
        o.setSeq(seq);
        o.setType(type);
        o.setAmount(amount);
        o.setCurrency(p.getCurrency());
        o.setStatus(status);
        o.setStatusCode(code);
        o.setCreatedAt(Instant.now());
        o.setStatusChangedAt(Instant.now());
        o.setIdempotenceKey(key);
        return operations.save(o);
    }

    public Optional<Payment> find(long id) {
        return payments.findById(id);
    }
}
