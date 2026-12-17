package fr.mockgopay.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import fr.mockgopay.api.GopayApiException;
import fr.mockgopay.api.GopayErrorCode;
import fr.mockgopay.api.dto.GopayModels.AdditionalParam;
import fr.mockgopay.api.dto.GopayModels.CaptureRequest;
import fr.mockgopay.api.dto.GopayModels.Contact;
import fr.mockgopay.api.dto.GopayModels.CreatePaymentRequest;
import fr.mockgopay.api.dto.GopayModels.CreateRecurrenceRequest;
import fr.mockgopay.api.dto.GopayModels.Item;
import fr.mockgopay.api.dto.GopayModels.OperationResult;
import fr.mockgopay.api.dto.GopayModels.Payer;
import fr.mockgopay.api.dto.GopayModels.Recurrence;
import fr.mockgopay.auth.AuthContext;
import fr.mockgopay.domain.EventSource;
import fr.mockgopay.domain.NotificationMode;
import fr.mockgopay.domain.Payment;
import fr.mockgopay.domain.PaymentState;
import fr.mockgopay.domain.Refund;
import fr.mockgopay.domain.RefundResult;
import fr.mockgopay.domain.Scenario;
import fr.mockgopay.domain.SubStates;
import fr.mockgopay.repo.NotificationDeliveryRepository;
import fr.mockgopay.repo.PaymentEventRepository;
import fr.mockgopay.repo.PaymentRepository;
import fr.mockgopay.repo.RefundRepository;

/** Cœur du simulateur : cycle de vie des paiements GoPay. */
@Service
@Transactional
public class PaymentService {

    public static final String PARAM_SCENARIO = "mock_scenario";
    public static final String PARAM_NOTIFICATION = "mock_notification";

    /** Actions programmées (scénarios automatiques). */
    public static final String ACTION_PAY = "PAY";
    public static final String ACTION_DECLINE = "DECLINE";
    public static final String ACTION_CANCEL = "CANCEL";
    public static final String ACTION_TIMEOUT = "TIMEOUT";
    public static final String ACTION_BANK_PENDING = "BANK_PENDING";
    public static final String ACTION_TIMEOUT_THEN_PAY = "TIMEOUT_THEN_PAY";
    public static final String ACTION_PAY_LATE = "PAY_LATE";

    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final PaymentEventRepository eventRepo;
    private final NotificationDeliveryRepository deliveries;
    private final NotificationService notifications;
    private final SettingsService settings;
    private final IdGenerator ids;
    private final EventLog events;
    private final PaymentMapper mapper;

    public PaymentService(PaymentRepository payments, RefundRepository refunds, PaymentEventRepository eventRepo,
            NotificationDeliveryRepository deliveries, NotificationService notifications, SettingsService settings,
            IdGenerator ids, EventLog events, PaymentMapper mapper) {
        this.payments = payments;
        this.refunds = refunds;
        this.eventRepo = eventRepo;
        this.deliveries = deliveries;
        this.notifications = notifications;
        this.settings = settings;
        this.ids = ids;
        this.events = events;
        this.mapper = mapper;
    }

    // ------------------------------------------------------------------ création

    public Payment create(CreatePaymentRequest r, AuthContext auth, EventSource source) {
        List<GopayApiException.Item> errors = new ArrayList<>();
        if (r == null) {
            throw GopayApiException.validation(GopayErrorCode.INVALID_REQUEST, null, "Corps de requête absent");
        }
        if (r.target() == null) {
            errors.add(err(GopayErrorCode.MANDATORY, "target", "target est obligatoire ({\"type\":\"ACCOUNT\",\"goid\":...})"));
        } else {
            if (r.target().goid() == null) {
                errors.add(err(GopayErrorCode.MANDATORY, "target.goid", "goid est obligatoire"));
            }
            if (r.target().type() != null && !"ACCOUNT".equals(r.target().type())) {
                errors.add(err(GopayErrorCode.WRONG_FORMAT, "target.type", "Seul ACCOUNT est supporté"));
            }
        }
        if (r.amount() == null) {
            errors.add(err(GopayErrorCode.MANDATORY, "amount", "amount est obligatoire (en centimes)"));
        } else if (r.amount() <= 0) {
            errors.add(err(GopayErrorCode.WRONG_FORMAT, "amount", "amount doit être un entier strictement positif (en centimes)"));
        }
        if (r.currency() == null || r.currency().isBlank()) {
            errors.add(err(GopayErrorCode.MANDATORY, "currency", "currency est obligatoire"));
        } else if (!Instruments.CURRENCIES.contains(r.currency())) {
            errors.add(err(GopayErrorCode.WRONG_FORMAT, "currency", "Devise non supportée : " + r.currency() + " (attendu : " + String.join(", ", Instruments.CURRENCIES) + ")"));
        }
        if (r.orderNumber() == null || r.orderNumber().isBlank()) {
            errors.add(err(GopayErrorCode.MANDATORY, "order_number", "order_number est obligatoire"));
        } else if (r.orderNumber().length() > 128) {
            errors.add(err(GopayErrorCode.WRONG_FORMAT, "order_number", "128 caractères maximum"));
        }
        if (r.callback() == null || r.callback().returnUrl() == null || r.callback().returnUrl().isBlank()) {
            errors.add(err(GopayErrorCode.MANDATORY, "callback.return_url", "callback.return_url est obligatoire"));
        } else if (!isHttpUrl(r.callback().returnUrl())) {
            errors.add(err(GopayErrorCode.WRONG_FORMAT, "callback.return_url", "URL http(s) absolue attendue"));
        }
        if (r.callback() != null && r.callback().notificationUrl() != null && !r.callback().notificationUrl().isBlank()
                && !isHttpUrl(r.callback().notificationUrl())) {
            errors.add(err(GopayErrorCode.WRONG_FORMAT, "callback.notification_url", "URL http(s) absolue attendue"));
        }
        Payer payer = r.payer();
        if (payer != null && payer.allowedPaymentInstruments() != null) {
            for (String i : payer.allowedPaymentInstruments()) {
                if (!Instruments.ALL.containsKey(i)) {
                    errors.add(err(GopayErrorCode.WRONG_FORMAT, "payer.allowed_payment_instruments", "Moyen de paiement inconnu : " + i));
                }
            }
        }
        if (payer != null && payer.defaultPaymentInstrument() != null) {
            if (!Instruments.ALL.containsKey(payer.defaultPaymentInstrument())) {
                errors.add(err(GopayErrorCode.WRONG_FORMAT, "payer.default_payment_instrument", "Moyen de paiement inconnu : " + payer.defaultPaymentInstrument()));
            } else if (payer.allowedPaymentInstruments() != null && !payer.allowedPaymentInstruments().isEmpty()
                    && !payer.allowedPaymentInstruments().contains(payer.defaultPaymentInstrument())) {
                errors.add(err(GopayErrorCode.WRONG_FORMAT, "payer.default_payment_instrument", "Doit faire partie de allowed_payment_instruments"));
            }
        }
        if (r.items() != null) {
            for (int i = 0; i < r.items().size(); i++) {
                Item it = r.items().get(i);
                if (it.name() == null || it.name().isBlank()) {
                    errors.add(err(GopayErrorCode.MANDATORY, "items[" + i + "].name", "name est obligatoire"));
                }
                if (it.amount() == null) {
                    errors.add(err(GopayErrorCode.MANDATORY, "items[" + i + "].amount", "amount est obligatoire"));
                }
            }
        }
        Recurrence rec = r.recurrence();
        if (rec != null) {
            if (rec.recurrenceCycle() == null || !Instruments.RECURRENCE_CYCLES.contains(rec.recurrenceCycle())) {
                errors.add(err(GopayErrorCode.WRONG_FORMAT, "recurrence.recurrence_cycle", "Attendu : DAY, WEEK, MONTH ou ON_DEMAND"));
            } else if (!"ON_DEMAND".equals(rec.recurrenceCycle()) && rec.recurrencePeriod() == null) {
                errors.add(err(GopayErrorCode.MANDATORY, "recurrence.recurrence_period", "Obligatoire pour un cycle " + rec.recurrenceCycle()));
            }
            if (rec.recurrenceDateTo() == null) {
                errors.add(err(GopayErrorCode.MANDATORY, "recurrence.recurrence_date_to", "Date de fin obligatoire (yyyy-MM-dd)"));
            } else {
                try {
                    LocalDate.parse(rec.recurrenceDateTo());
                } catch (DateTimeParseException e) {
                    errors.add(err(GopayErrorCode.WRONG_FORMAT, "recurrence.recurrence_date_to", "Format yyyy-MM-dd attendu"));
                }
            }
            if (Boolean.TRUE.equals(r.preauthorization())) {
                errors.add(err(GopayErrorCode.AMBIGUOUS, "preauthorization", "Un paiement ne peut pas être à la fois préautorisé et récurrent"));
            }
        }
        Scenario scenario = parseScenario(r.additionalParams(), errors);
        NotificationMode mode = parseNotificationMode(r.additionalParams(), errors);
        if (!errors.isEmpty()) {
            throw new GopayApiException(HttpStatus.CONFLICT, errors);
        }
        if (!auth.canAccessGoid(r.target().goid())) {
            throw GopayApiException.unauthorized(GopayErrorCode.UNAUTHORIZED_ACCESS,
                    "Le client " + auth.clientId() + " n'est pas autorisé à utiliser le GoID " + r.target().goid());
        }

        List<Payment> sameOrder = payments.findByOrderNumberOrderByCreatedAtAsc(r.orderNumber());
        if (!sameOrder.isEmpty() && Boolean.TRUE.equals(settings.get().getRejectDuplicateOrderNumber())) {
            throw GopayApiException.validation(GopayErrorCode.ALREADY_EXISTS, "order_number",
                    "Un paiement existe déjà pour order_number=" + r.orderNumber() + " (id " + sameOrder.getFirst().getId() + ")");
        }

        Instant now = Instant.now();
        Payment p = new Payment();
        p.setId(ids.nextPaymentId());
        p.setGwToken(UUID.randomUUID().toString().replace("-", ""));
        p.setClientId(auth.clientId());
        p.setTargetType("ACCOUNT");
        p.setGoid(r.target().goid());
        p.setOrderNumber(r.orderNumber());
        p.setOrderDescription(r.orderDescription());
        p.setAmount(r.amount());
        p.setOriginalAmount(r.amount());
        p.setCurrency(r.currency());
        p.setLang(r.lang() == null ? "FR" : r.lang().toUpperCase());
        p.setState(PaymentState.CREATED);
        if (payer != null) {
            p.setAllowedInstruments(join(payer.allowedPaymentInstruments()));
            p.setDefaultInstrument(payer.defaultPaymentInstrument());
            p.setAllowedSwifts(join(payer.allowedSwifts()));
            p.setDefaultSwift(payer.defaultSwift());
            Contact c = payer.contact();
            if (c != null) {
                p.setContactFirstName(c.firstName());
                p.setContactLastName(c.lastName());
                p.setContactEmail(c.email());
                p.setContactPhone(c.phoneNumber());
                p.setContactCity(c.city());
                p.setContactStreet(c.street());
                p.setContactPostalCode(c.postalCode());
                p.setContactCountryCode(c.countryCode());
            }
        }
        p.setReturnUrl(r.callback().returnUrl());
        p.setNotificationUrl(blankToNull(r.callback().notificationUrl()));
        if (Boolean.TRUE.equals(r.preauthorization())) {
            p.setPreauthorization(true);
            p.setPreauthorizationState("REQUESTED");
        }
        if (rec != null) {
            p.setRecurrenceCycle(rec.recurrenceCycle());
            p.setRecurrencePeriod(rec.recurrencePeriod());
            p.setRecurrenceDateTo(rec.recurrenceDateTo());
            p.setRecurrenceState("REQUESTED");
        }
        p.setItemsJson(r.items() == null ? null : mapper.toJson(r.items()));
        p.setAdditionalParamsJson(r.additionalParams() == null ? null : mapper.toJson(r.additionalParams()));
        p.setScenario(scenario != null ? scenario : settings.get().getDefaultScenario());
        p.setNotificationMode(mode != null ? mode : settings.get().getDefaultNotificationMode());
        p.setCreatedAt(now);
        p.setUpdatedAt(now);
        long timeout = settings.get().getPaymentTimeoutMinutes();
        p.setExpiresAt(timeout > 0 ? now.plus(Duration.ofMinutes(timeout)) : null);
        scheduleScenario(p);
        payments.save(p);

        events.info(p.getId(), source, "Paiement créé : " + p.getAmount() + " " + p.getCurrency() + ", order_number="
                + p.getOrderNumber() + ", scénario " + p.getScenario() + ", notifications " + p.getNotificationMode()
                + (p.isPreauthorization() ? ", préautorisation" : "") + (p.getRecurrenceCycle() != null ? ", récurrence " + p.getRecurrenceCycle() : ""));
        if (p.getNotificationUrl() == null) {
            events.warning(p.getId(), source, "Aucune notification_url : le marchand ne sera jamais notifié (hors URL forcée)");
        }
        if (!sameOrder.isEmpty()) {
            Payment last = sameOrder.getLast();
            boolean replay = last.getAmount() == p.getAmount()
                    && Duration.between(last.getCreatedAt(), now).toSeconds() < 120;
            events.warning(p.getId(), source, "DOUBLON : " + sameOrder.size() + " autre(s) paiement(s) avec order_number="
                    + p.getOrderNumber() + " (ids " + sameOrder.stream().map(x -> String.valueOf(x.getId())).collect(Collectors.joining(", ")) + ")"
                    + (replay ? ". Même montant moins de 2 min après : probable re-tentative du client après un timeout." : ""));
            for (Payment other : sameOrder) {
                events.warning(other.getId(), source, "DOUBLON : un nouveau paiement " + p.getId() + " a été créé avec le même order_number");
            }
        }
        return p;
    }

    private void scheduleScenario(Payment p) {
        String action = switch (p.getScenario()) {
            case MANUAL -> null;
            case AUTO_PAID -> ACTION_PAY;
            case AUTO_DECLINED -> ACTION_DECLINE;
            case AUTO_CANCELED -> ACTION_CANCEL;
            case AUTO_TIMEOUTED -> ACTION_TIMEOUT;
            case AUTO_BANK_TRANSFER -> ACTION_BANK_PENDING;
            case AUTO_PAID_AFTER_TIMEOUT -> ACTION_TIMEOUT_THEN_PAY;
        };
        schedule(p, action);
    }

    private void schedule(Payment p, String action) {
        p.setScheduledAction(action);
        p.setScheduledAt(action == null ? null : Instant.now().plus(settings.autoDelay()));
    }

    // ------------------------------------------------------------------ lecture

    @Transactional(readOnly = true)
    public Payment get(long id, AuthContext auth) {
        Payment p = payments.findById(id).orElseThrow(() -> GopayApiException.notFound(id));
        if (!auth.canAccessGoid(p.getGoid())) {
            throw GopayApiException.unauthorized(GopayErrorCode.UNAUTHORIZED_ACCESS,
                    "Le paiement " + id + " appartient à un autre GoID");
        }
        return p;
    }

    @Transactional(readOnly = true)
    public Optional<Payment> findByToken(String token) {
        return payments.findByGwToken(token);
    }

    @Transactional(readOnly = true)
    public List<Refund> refundsOf(long paymentId) {
        return refunds.findByPaymentIdOrderByCreatedAtAsc(paymentId);
    }

    // ------------------------------------------------------------------ remboursement

    public Refund refund(long id, Long amount, AuthContext auth, EventSource source) {
        Payment p = get(id, auth);
        if (amount == null) {
            throw GopayApiException.validation(GopayErrorCode.MANDATORY, "amount", "amount est obligatoire (en centimes)");
        }
        if (amount <= 0) {
            throw GopayApiException.validation(GopayErrorCode.WRONG_AMOUNT, "amount", "Le montant doit être strictement positif");
        }
        if (p.getState() == PaymentState.AUTHORIZED) {
            throw GopayApiException.validation(GopayErrorCode.REFUND_FAILED, null,
                    "Un paiement préautorisé (AUTHORIZED) ne se rembourse pas : utilisez void-authorization");
        }
        if (p.getState() != PaymentState.PAID && p.getState() != PaymentState.PARTIALLY_REFUNDED) {
            events.warning(id, source, "Remboursement de " + amount + " refusé : paiement dans l'état " + p.getState());
            throw GopayApiException.validation(GopayErrorCode.REFUND_FAILED, null,
                    "Le paiement est dans l'état " + p.getState() + " : seul un paiement PAID ou PARTIALLY_REFUNDED est remboursable");
        }
        List<Refund> previous = refunds.findByPaymentIdOrderByCreatedAtAsc(id);
        long pending = previous.stream().filter(x -> x.getResult() == RefundResult.ACCEPTED).mapToLong(Refund::getAmount).sum();
        long remaining = p.getAmount() - p.getRefundedAmount() - pending;
        if (amount > remaining) {
            events.warning(id, source, "Remboursement de " + amount + " refusé : reste remboursable " + remaining
                    + (pending > 0 ? " (dont " + pending + " en cours de traitement)" : ""));
            throw GopayApiException.validation(GopayErrorCode.WRONG_AMOUNT, "amount",
                    "Montant supérieur au reste remboursable (" + remaining + ")");
        }
        Instant now = Instant.now();
        long window = settings.get().getDuplicateRefundWindowSeconds();
        Optional<Refund> twin = previous.stream()
                .filter(x -> x.getAmount() == amount && x.getResult() != RefundResult.FAILED)
                .filter(x -> Duration.between(x.getCreatedAt(), now).toSeconds() <= window)
                .reduce((a, b) -> b);

        Refund refund = new Refund();
        refund.setId(ids.nextRefundId());
        refund.setPaymentId(id);
        refund.setAmount(amount);
        refund.setCreatedAt(now);
        refund.setPossibleDuplicate(twin.isPresent());
        if (twin.isPresent()) {
            events.warning(id, source, "DOUBLON PROBABLE : remboursement de " + amount + " identique au remboursement "
                    + twin.get().getId() + " d'il y a " + Duration.between(twin.get().getCreatedAt(), now).toSeconds()
                    + " s. GoPay l'accepte quand même s'il reste de quoi rembourser !");
        }
        RefundResult mode = settings.get().getRefundMode();
        switch (mode) {
            case FAILED -> {
                refund.setResult(RefundResult.FAILED);
                refund.setFailureReason("Échec simulé (paramètre refund_mode=FAILED)");
                refund.setFinishedAt(now);
                events.error(id, source, "Remboursement " + refund.getId() + " de " + amount + " : FAILED (simulé)");
            }
            case ACCEPTED -> {
                refund.setResult(RefundResult.ACCEPTED);
                refund.setFinishAt(now.plusMillis(settings.get().getAsyncRefundDelayMs()));
                events.info(id, source, "Remboursement " + refund.getId() + " de " + amount
                        + " : ACCEPTED, finalisation asynchrone dans " + settings.get().getAsyncRefundDelayMs() + " ms");
            }
            case FINISHED -> {
                refund.setResult(RefundResult.FINISHED);
                refund.setFinishedAt(now);
                applyRefund(p, refund, source);
            }
        }
        refunds.save(refund);
        payments.save(p);
        return refund;
    }

    private void applyRefund(Payment p, Refund refund, EventSource source) {
        p.setRefundedAmount(p.getRefundedAmount() + refund.getAmount());
        PaymentState target = p.getRefundedAmount() >= p.getAmount() ? PaymentState.REFUNDED : PaymentState.PARTIALLY_REFUNDED;
        PaymentState from = p.getState();
        p.setState(target);
        p.setSubState(null);
        p.setUpdatedAt(Instant.now());
        events.success(p.getId(), source, "Remboursement " + refund.getId() + " de " + refund.getAmount() + " effectué ("
                + from + " → " + target + ", total remboursé " + p.getRefundedAmount() + "/" + p.getAmount() + ")");
        notifications.enqueue(p, "Remboursement " + refund.getId() + " (" + from + " → " + target + ")");
    }

    /** Finalise un remboursement asynchrone (ACCEPTED -> FINISHED). */
    public void finishAsyncRefund(long refundId) {
        Refund refund = refunds.findById(refundId).orElse(null);
        if (refund == null || refund.getResult() != RefundResult.ACCEPTED) {
            return;
        }
        Payment p = payments.findById(refund.getPaymentId()).orElseThrow();
        refund.setResult(RefundResult.FINISHED);
        refund.setFinishedAt(Instant.now());
        applyRefund(p, refund, EventSource.SCHEDULER);
        refunds.save(refund);
        payments.save(p);
    }

    // ------------------------------------------------------------------ préautorisation

    public OperationResult capture(long id, CaptureRequest body, AuthContext auth, EventSource source) {
        Payment p = get(id, auth);
        if (!p.isPreauthorization()) {
            throw GopayApiException.validation(GopayErrorCode.PREAUTH_NOT_SUPPORTED, null, "Le paiement n'est pas préautorisé");
        }
        if (p.getState() != PaymentState.AUTHORIZED) {
            throw GopayApiException.validation(GopayErrorCode.PAYMENT_WRONG_STATE, null,
                    "Capture impossible dans l'état " + p.getState() + " (AUTHORIZED attendu)");
        }
        Long amount = body == null ? null : body.amount();
        if (amount != null) {
            if (amount <= 0 || amount > p.getAmount()) {
                throw GopayApiException.validation(GopayErrorCode.WRONG_AMOUNT, "amount",
                        "Le montant capturé doit être compris entre 1 et " + p.getAmount());
            }
            if (amount < p.getAmount()) {
                events.info(id, source, "Capture partielle : " + amount + " sur " + p.getAmount() + " préautorisés");
                p.setAmount(amount);
            }
        }
        p.setPreauthorizationState("CAPTURED");
        transition(p, PaymentState.PAID, null, source, "Capture de la préautorisation");
        return new OperationResult(id, RefundResult.FINISHED.name());
    }

    public OperationResult voidAuthorization(long id, AuthContext auth, EventSource source) {
        Payment p = get(id, auth);
        if (!p.isPreauthorization()) {
            throw GopayApiException.validation(GopayErrorCode.PREAUTH_NOT_SUPPORTED, null, "Le paiement n'est pas préautorisé");
        }
        if ("CANCELED".equals(p.getPreauthorizationState())) {
            throw GopayApiException.validation(GopayErrorCode.PREAUTH_VOIDED, null, "Préautorisation déjà annulée");
        }
        if (p.getState() != PaymentState.AUTHORIZED) {
            throw GopayApiException.validation(GopayErrorCode.PAYMENT_WRONG_STATE, null,
                    "Annulation impossible dans l'état " + p.getState() + " (AUTHORIZED attendu)");
        }
        p.setPreauthorizationState("CANCELED");
        transition(p, PaymentState.CANCELED, null, source, "Annulation de la préautorisation");
        return new OperationResult(id, RefundResult.FINISHED.name());
    }

    // ------------------------------------------------------------------ récurrence

    public Payment createRecurrence(long parentId, CreateRecurrenceRequest r, AuthContext auth, EventSource source) {
        Payment parent = get(parentId, auth);
        if (parent.getRecurrenceCycle() == null) {
            throw GopayApiException.validation(GopayErrorCode.RECURRENCE_NOT_SUPPORTED, null, "Le paiement " + parentId + " n'est pas récurrent");
        }
        if (!"ON_DEMAND".equals(parent.getRecurrenceCycle())) {
            throw GopayApiException.validation(GopayErrorCode.RECURRENCE_NOT_SUPPORTED, null,
                    "Seules les récurrences ON_DEMAND se déclenchent via create-recurrence (cycle : " + parent.getRecurrenceCycle() + ")");
        }
        if ("STOPPED".equals(parent.getRecurrenceState())) {
            throw GopayApiException.validation(GopayErrorCode.RECURRENCE_STOPPED, null, "La récurrence a été arrêtée");
        }
        if (!"STARTED".equals(parent.getRecurrenceState())) {
            throw GopayApiException.validation(GopayErrorCode.RECURRENCE_FAILED, null,
                    "La récurrence n'est pas active : le paiement initial doit être PAID (état : " + parent.getState() + ")");
        }
        if (parent.getRecurrenceDateTo() != null && LocalDate.parse(parent.getRecurrenceDateTo()).isBefore(LocalDate.now())) {
            throw GopayApiException.validation(GopayErrorCode.RECURRENCE_EXPIRED, null, "Récurrence échue le " + parent.getRecurrenceDateTo());
        }
        if (r == null || r.amount() == null) {
            throw GopayApiException.validation(GopayErrorCode.MANDATORY, "amount", "amount est obligatoire");
        }
        if (r.amount() <= 0) {
            throw GopayApiException.validation(GopayErrorCode.WRONG_FORMAT, "amount", "amount doit être strictement positif");
        }
        if (r.orderNumber() == null || r.orderNumber().isBlank()) {
            throw GopayApiException.validation(GopayErrorCode.MANDATORY, "order_number", "order_number est obligatoire");
        }
        if (r.currency() != null && !r.currency().equals(parent.getCurrency())) {
            throw GopayApiException.validation(GopayErrorCode.WRONG_FORMAT, "currency", "La devise doit être celle du paiement parent (" + parent.getCurrency() + ")");
        }
        List<GopayApiException.Item> errors = new ArrayList<>();
        Scenario scenario = parseScenario(r.additionalParams(), errors);
        NotificationMode mode = parseNotificationMode(r.additionalParams(), errors);
        if (!errors.isEmpty()) {
            throw new GopayApiException(HttpStatus.CONFLICT, errors);
        }
        Instant now = Instant.now();
        Payment c = new Payment();
        c.setId(ids.nextPaymentId());
        c.setParentId(parentId);
        c.setGwToken(UUID.randomUUID().toString().replace("-", ""));
        c.setClientId(auth.clientId());
        c.setGoid(parent.getGoid());
        c.setOrderNumber(r.orderNumber());
        c.setOrderDescription(r.orderDescription());
        c.setAmount(r.amount());
        c.setOriginalAmount(r.amount());
        c.setCurrency(parent.getCurrency());
        c.setLang(parent.getLang());
        c.setAllowedInstruments(parent.getAllowedInstruments());
        c.setDefaultInstrument(parent.getDefaultInstrument());
        c.setContactFirstName(parent.getContactFirstName());
        c.setContactLastName(parent.getContactLastName());
        c.setContactEmail(parent.getContactEmail());
        c.setContactPhone(parent.getContactPhone());
        c.setContactCity(parent.getContactCity());
        c.setContactStreet(parent.getContactStreet());
        c.setContactPostalCode(parent.getContactPostalCode());
        c.setContactCountryCode(parent.getContactCountryCode());
        c.setReturnUrl(parent.getReturnUrl());
        c.setNotificationUrl(parent.getNotificationUrl());
        c.setItemsJson(r.items() == null ? null : mapper.toJson(r.items()));
        c.setAdditionalParamsJson(r.additionalParams() == null ? null : mapper.toJson(r.additionalParams()));
        c.setScenario(scenario != null ? scenario : Scenario.AUTO_PAID);
        c.setNotificationMode(mode != null ? mode : parent.getNotificationMode());
        c.setCreatedAt(now);
        c.setUpdatedAt(now);
        scheduleScenario(c);
        payments.save(c);
        events.info(c.getId(), source, "Paiement récurrent créé depuis le parent " + parentId + " : " + c.getAmount() + " " + c.getCurrency()
                + ", scénario " + c.getScenario());
        events.info(parentId, source, "Paiement récurrent " + c.getId() + " créé (" + c.getAmount() + " " + c.getCurrency() + ")");
        return c;
    }

    public OperationResult voidRecurrence(long id, AuthContext auth, EventSource source) {
        Payment p = get(id, auth);
        if (p.getRecurrenceCycle() == null) {
            throw GopayApiException.validation(GopayErrorCode.RECURRENCE_NOT_SUPPORTED, null, "Le paiement " + id + " n'est pas récurrent");
        }
        if ("STOPPED".equals(p.getRecurrenceState())) {
            throw GopayApiException.validation(GopayErrorCode.RECURRENCE_STOPPED, null, "La récurrence est déjà arrêtée");
        }
        p.setRecurrenceState("STOPPED");
        p.setUpdatedAt(Instant.now());
        events.info(id, source, "Récurrence arrêtée (void-recurrence)");
        return new OperationResult(id, RefundResult.FINISHED.name());
    }

    // ------------------------------------------------------------------ transitions

    /** Change l'état, trace l'évènement et programme la notification. */
    public void transition(Payment p, PaymentState to, String subState, EventSource source, String message) {
        transition(p, to, subState, source, message, true);
    }

    public void transition(Payment p, PaymentState to, String subState, EventSource source, String message, boolean notify) {
        PaymentState from = p.getState();
        String fromSub = p.getSubState();
        p.setState(to);
        p.setSubState(subState);
        p.setUpdatedAt(Instant.now());
        if (to == PaymentState.PAID) {
            if (p.getPaidAt() == null) {
                p.setPaidAt(Instant.now());
            }
            if ("REQUESTED".equals(p.getRecurrenceState())) {
                p.setRecurrenceState("STARTED");
            }
        }
        if (to == PaymentState.AUTHORIZED) {
            p.setPreauthorizationState("AUTHORIZED");
        }
        if (!to.isPending()) {
            p.setExpiresAt(null);
        }
        payments.save(p);
        String desc = message + " : " + from + (fromSub != null ? "/" + fromSub : "") + " → " + to
                + (subState != null ? "/" + subState + " (" + SubStates.label(subState) + ")" : "");
        if (to == PaymentState.PAID || to == PaymentState.AUTHORIZED) {
            events.success(p.getId(), source, desc);
        } else if (to == PaymentState.CANCELED || to == PaymentState.TIMEOUTED || (subState != null && subState.startsWith("_5"))) {
            events.warning(p.getId(), source, desc);
        } else {
            events.info(p.getId(), source, desc);
        }
        boolean changed = from != to || (subState != null && !subState.equals(fromSub));
        if (!changed || !notify) {
            return;
        }
        if (to == PaymentState.PAYMENT_METHOD_CHOSEN && !Boolean.TRUE.equals(settings.get().getNotifyPaymentMethodChosen())) {
            return;
        }
        notifications.enqueue(p, "Changement d'état " + from + " → " + to + (subState != null ? " (" + subState + ")" : ""));
    }

    // ------------------------------------------------------------------ actions du payeur (passerelle)

    public record CardData(String number, String expiration, String cvv) {
    }

    /** Paiement réussi par le payeur. Retourne false si le paiement n'est plus modifiable (double clic, autre onglet...). */
    public boolean payerPays(Payment p, String instrument, CardData card, String swift, EventSource source) {
        if (!p.getState().isPending()) {
            events.warning(p.getId(), source, "Tentative de paiement sur un paiement déjà dans l'état " + p.getState()
                    + " (double clic, second onglet ou retour arrière du navigateur) : ignorée");
            return false;
        }
        String inst = instrument != null && !instrument.isBlank() ? instrument
                : p.getPaymentInstrument() != null ? p.getPaymentInstrument() : defaultInstrument(p);
        p.setPaymentInstrument(inst);
        if ("PAYMENT_CARD".equals(inst)) {
            String number = card == null || card.number() == null ? "4111111111111111" : card.number().replaceAll("\\D", "");
            if (number.length() < 12) {
                number = "4111111111111111";
            }
            p.setCardNumber(number.substring(0, 6) + "*".repeat(number.length() - 10) + number.substring(number.length() - 4));
            p.setCardBrand(number.startsWith("4") ? "VISA" : number.startsWith("5") ? "MASTERCARD" : number.startsWith("3") ? "AMEX" : "CB");
            String exp = card == null || card.expiration() == null ? "" : card.expiration().replaceAll("\\D", "");
            p.setCardExpiration(exp.length() == 4 ? exp.substring(2) + exp.substring(0, 2) : "3012");
            p.setCardIssuerCountry("FRA");
            p.setCardIssuerBank("BANQUE SIMULEE");
        } else if ("BANK_ACCOUNT".equals(inst)) {
            p.setBankSwift(swift == null || swift.isBlank() ? "MOCKFRPPXXX" : swift);
        }
        p.setScheduledAction(null);
        p.setScheduledAt(null);
        if (p.isPreauthorization()) {
            transition(p, PaymentState.AUTHORIZED, null, source, "Préautorisation acceptée");
        } else {
            transition(p, PaymentState.PAID, null, source, "Paiement accepté");
        }
        return true;
    }

    public boolean payerDeclined(Payment p, String instrument, String subState, EventSource source) {
        if (!p.getState().isPending()) {
            return false;
        }
        p.setPaymentInstrument(instrument == null || instrument.isBlank() ? defaultInstrument(p) : instrument);
        String code = subState == null || !SubStates.DECLINES.containsKey(subState) ? SubStates.INSUFFICIENT_FUNDS : subState;
        transition(p, PaymentState.PAYMENT_METHOD_CHOSEN, code, source, "Refus bancaire (le payeur peut réessayer)");
        return true;
    }

    public boolean payerBankTransferPending(Payment p, String swift, EventSource source) {
        if (!p.getState().isPending()) {
            return false;
        }
        p.setPaymentInstrument("BANK_ACCOUNT");
        p.setBankSwift(swift == null || swift.isBlank() ? "MOCKFRPPXXX" : swift);
        transition(p, PaymentState.PAYMENT_METHOD_CHOSEN, SubStates.PENDING_PAYMENT, source, "Virement initié, en attente de réception des fonds");
        return true;
    }

    public boolean payerCancels(Payment p, EventSource source) {
        if (!p.getState().isPending()) {
            return false;
        }
        p.setScheduledAction(null);
        p.setScheduledAt(null);
        transition(p, PaymentState.CANCELED, null, source, "Paiement annulé par le payeur");
        return true;
    }

    public boolean expire(Payment p, EventSource source, String why) {
        if (!p.getState().isPending()) {
            return false;
        }
        transition(p, PaymentState.TIMEOUTED, null, source, why);
        return true;
    }

    private static String defaultInstrument(Payment p) {
        if (p.getDefaultInstrument() != null) {
            return p.getDefaultInstrument();
        }
        if (p.getAllowedInstruments() != null && !p.getAllowedInstruments().isBlank()) {
            return p.getAllowedInstruments().split(",")[0];
        }
        return "PAYMENT_CARD";
    }

    // ------------------------------------------------------------------ administration / pilotage

    /** Forçage d'état sans contrôle de cohérence (simulation de cas que la passerelle ne produit pas). */
    public Payment forceState(long id, PaymentState state, String subState, String instrument, boolean notify, EventSource source) {
        Payment p = payments.findById(id).orElseThrow(() -> GopayApiException.notFound(id));
        if (state == PaymentState.REFUNDED || state == PaymentState.PARTIALLY_REFUNDED) {
            throw GopayApiException.validation(GopayErrorCode.INVALID_REQUEST, "state",
                    "Utilisez l'action de remboursement pour passer en " + state);
        }
        if (instrument != null && !instrument.isBlank()) {
            p.setPaymentInstrument(instrument);
        } else if ((state == PaymentState.PAID || state == PaymentState.AUTHORIZED) && p.getPaymentInstrument() == null) {
            p.setPaymentInstrument(defaultInstrument(p));
        }
        if (state == PaymentState.PAID && p.getState() == PaymentState.AUTHORIZED) {
            p.setPreauthorizationState("CAPTURED");
        }
        if (!p.getState().isPending() && state != p.getState()) {
            events.warning(id, source, "Forçage d'un paiement déjà finalisé (" + p.getState() + " → " + state
                    + ") : transition que le marchand doit savoir encaisser");
        }
        p.setScheduledAction(null);
        p.setScheduledAt(null);
        transition(p, state, blankToNull(subState), source, notify ? "État forcé" : "État forcé sans notification", notify);
        return p;
    }

    /** Exécute l'action programmée d'un paiement (scénarios automatiques). */
    public void runScheduledAction(long id) {
        Payment p = payments.findById(id).orElse(null);
        if (p == null || p.getScheduledAction() == null || p.getScheduledAt() == null || p.getScheduledAt().isAfter(Instant.now())) {
            return;
        }
        String action = p.getScheduledAction();
        p.setScheduledAction(null);
        p.setScheduledAt(null);
        EventSource s = EventSource.SCHEDULER;
        switch (action) {
            case ACTION_PAY -> payerPays(p, null, null, null, s);
            case ACTION_DECLINE -> payerDeclined(p, "PAYMENT_CARD", SubStates.INSUFFICIENT_FUNDS, s);
            case ACTION_CANCEL -> payerCancels(p, s);
            case ACTION_TIMEOUT -> expire(p, s, "Expiration (scénario)");
            case ACTION_BANK_PENDING -> {
                if (payerBankTransferPending(p, null, s)) {
                    schedule(p, ACTION_PAY);
                }
            }
            case ACTION_TIMEOUT_THEN_PAY -> {
                if (expire(p, s, "Expiration (scénario)")) {
                    schedule(p, ACTION_PAY_LATE);
                }
            }
            case ACTION_PAY_LATE -> {
                if (p.getState() == PaymentState.TIMEOUTED) {
                    p.setPaymentInstrument("BANK_ACCOUNT");
                    p.setBankSwift("MOCKFRPPXXX");
                    events.warning(id, s, "Virement reçu APRÈS expiration : le paiement repasse en PAID");
                    transition(p, PaymentState.PAID, SubStates.BANK_CONFIRMED, s, "Paiement tardif");
                }
            }
            default -> events.warning(id, s, "Action programmée inconnue : " + action);
        }
        payments.save(p);
    }

    public void expireIfDue(long id) {
        payments.findById(id).ifPresent(p -> {
            if (p.getExpiresAt() != null && !p.getExpiresAt().isAfter(Instant.now())) {
                expire(p, EventSource.SCHEDULER, "Délai de paiement dépassé");
            }
        });
    }

    public void deleteAll() {
        deliveries.deleteAllInBatch();
        eventRepo.deleteAllInBatch();
        refunds.deleteAllInBatch();
        payments.deleteAllInBatch();
        ids.reset();
    }

    // ------------------------------------------------------------------ utilitaires

    private static Scenario parseScenario(List<AdditionalParam> params, List<GopayApiException.Item> errors) {
        String v = param(params, PARAM_SCENARIO);
        if (v == null) {
            return null;
        }
        try {
            return Scenario.valueOf(v.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            errors.add(err(GopayErrorCode.WRONG_FORMAT, "additional_params." + PARAM_SCENARIO,
                    "Scénario inconnu « " + v + " ». Valeurs : " + java.util.Arrays.toString(Scenario.values())));
            return null;
        }
    }

    private static NotificationMode parseNotificationMode(List<AdditionalParam> params, List<GopayApiException.Item> errors) {
        String v = param(params, PARAM_NOTIFICATION);
        if (v == null) {
            return null;
        }
        try {
            return NotificationMode.valueOf(v.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            errors.add(err(GopayErrorCode.WRONG_FORMAT, "additional_params." + PARAM_NOTIFICATION,
                    "Mode inconnu « " + v + " ». Valeurs : " + java.util.Arrays.toString(NotificationMode.values())));
            return null;
        }
    }

    private static String param(List<AdditionalParam> params, String name) {
        if (params == null) {
            return null;
        }
        return params.stream().filter(a -> name.equalsIgnoreCase(a.name()) && a.value() != null && !a.value().isBlank())
                .map(AdditionalParam::value).findFirst().orElse(null);
    }

    private static GopayApiException.Item err(GopayErrorCode code, String field, String description) {
        return new GopayApiException.Item(code, field, description);
    }

    private static boolean isHttpUrl(String s) {
        try {
            java.net.URI u = java.net.URI.create(s.trim());
            return u.getHost() != null && ("http".equalsIgnoreCase(u.getScheme()) || "https".equalsIgnoreCase(u.getScheme()));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static String join(List<String> l) {
        return l == null || l.isEmpty() ? null : String.join(",", l);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
