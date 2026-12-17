package fr.mockgopay.mockapi;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import fr.mockgopay.api.GopayApiException;
import fr.mockgopay.api.GopayErrorCode;
import fr.mockgopay.api.dto.GopayModels.PaymentResponse;
import fr.mockgopay.auth.AuthContext;
import fr.mockgopay.auth.TokenService;
import fr.mockgopay.domain.ApiOperation;
import fr.mockgopay.domain.DeliveryStatus;
import fr.mockgopay.domain.EventSource;
import fr.mockgopay.domain.Payment;
import fr.mockgopay.domain.PaymentState;
import fr.mockgopay.domain.ReceivedNotification;
import fr.mockgopay.mockapi.MockApiModels.AmountRequest;
import fr.mockgopay.mockapi.MockApiModels.DeliveryView;
import fr.mockgopay.mockapi.MockApiModels.ForceStateRequest;
import fr.mockgopay.mockapi.MockApiModels.Message;
import fr.mockgopay.mockapi.MockApiModels.PayerActionRequest;
import fr.mockgopay.mockapi.MockApiModels.PaymentDetail;
import fr.mockgopay.mockapi.MockApiModels.PaymentSummary;
import fr.mockgopay.mockapi.MockApiModels.ResendRequest;
import fr.mockgopay.mockapi.MockApiModels.ShopRequest;
import fr.mockgopay.mockapi.MockApiModels.ShopView;
import fr.mockgopay.repo.NotificationDeliveryRepository;
import fr.mockgopay.repo.PaymentRepository;
import fr.mockgopay.service.BaseUrlResolver;
import fr.mockgopay.service.EchoStore;
import fr.mockgopay.service.FaultService;
import fr.mockgopay.service.FaultService.Fault;
import fr.mockgopay.service.MockQueries;
import fr.mockgopay.service.MockSettings;
import fr.mockgopay.service.PaymentMapper;
import fr.mockgopay.service.PaymentService;
import fr.mockgopay.service.SettingsService;
import fr.mockgopay.service.ShopService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/** API de pilotage du mock : pour les tests automatisés de l'application marchande. Aucune authentification. */
@RestController
@RequestMapping(path = "/mock/api", produces = MediaType.APPLICATION_JSON_VALUE)
public class MockControlController {

    private final PaymentService service;
    private final PaymentRepository payments;
    private final NotificationDeliveryRepository deliveries;
    private final fr.mockgopay.service.NotificationService notifications;
    private final SettingsService settings;
    private final FaultService faults;
    private final TokenService tokens;
    private final EchoStore echo;
    private final PaymentMapper mapper;
    private final BaseUrlResolver baseUrl;
    private final MockQueries queries;
    private final ShopService shopService;

    public MockControlController(PaymentService service, PaymentRepository payments, NotificationDeliveryRepository deliveries,
            fr.mockgopay.service.NotificationService notifications, SettingsService settings, FaultService faults,
            TokenService tokens, EchoStore echo, PaymentMapper mapper, BaseUrlResolver baseUrl, MockQueries queries,
            ShopService shopService) {
        this.shopService = shopService;
        this.service = service;
        this.payments = payments;
        this.deliveries = deliveries;
        this.notifications = notifications;
        this.settings = settings;
        this.faults = faults;
        this.tokens = tokens;
        this.echo = echo;
        this.mapper = mapper;
        this.baseUrl = baseUrl;
        this.queries = queries;
    }

    // ------------------------------------------------------------------ paiements

    @Tag(name = "3. Pilotage : paiements")
    @GetMapping("/payments")
    @Operation(summary = "Lister / rechercher les paiements", description = "`q` cherche dans order_number, id et description.")
    public List<PaymentSummary> list(@RequestParam(required = false) PaymentState state,
            @RequestParam(name = "q", required = false) String q,
            @RequestParam(name = "order_number", required = false) String orderNumber,
            @RequestParam(required = false) Long goid,
            @RequestParam(defaultValue = "100") int limit) {
        Set<String> duplicates = new HashSet<>(payments.findDuplicatedOrderNumbers());
        List<Payment> found = orderNumber != null
                ? payments.findByOrderNumberOrderByCreatedAtAsc(orderNumber)
                : payments.search(state, goid, q == null || q.isBlank() ? null : q.trim(), PageRequest.of(0, Math.max(1, Math.min(limit, 1000))));
        return found.stream().map(p -> PaymentSummary.of(p, duplicates.contains(p.getOrderNumber()))).toList();
    }

    @Tag(name = "3. Pilotage : paiements")
    @GetMapping("/payments/{id}")
    @Operation(summary = "Détail complet d'un paiement", description = "Réponse GoPay + scénario, remboursements, notifications envoyées et historique.")
    public PaymentDetail detail(@PathVariable long id) {
        return queries.detail(id, baseUrl.baseUrl());
    }

    @Tag(name = "3. Pilotage : paiements")
    @PostMapping(path = "/payments/{id}/payer-action", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Simuler une action du payeur (sans navigateur)",
            description = "Équivalent des boutons de la passerelle : PAY, DECLINE, BANK_TRANSFER_PENDING, CANCEL, TIMEOUT. "
                    + "Renvoie 409 (303) si le paiement n'est plus en attente.")
    public PaymentResponse payerAction(@PathVariable long id, @RequestBody PayerActionRequest body) {
        if (body == null || body.action() == null) {
            throw GopayApiException.validation(GopayErrorCode.MANDATORY, "action", "action est obligatoire");
        }
        boolean done = queries.payerAction(id, body);
        if (!done) {
            Payment p = service.get(id, AuthContext.INTERNAL);
            throw GopayApiException.validation(GopayErrorCode.PAYMENT_WRONG_STATE, null,
                    "Le paiement est dans l'état " + p.getState() + " : le payeur ne peut plus agir");
        }
        return mapper.toResponse(service.get(id, AuthContext.INTERNAL), baseUrl.baseUrl());
    }

    @Tag(name = "3. Pilotage : paiements")
    @PostMapping(path = "/payments/{id}/state", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Forcer l'état d'un paiement",
            description = "Aucun contrôle de cohérence : permet par exemple TIMEOUTED → PAID (virement tardif) ou PAID → CANCELED. "
                    + "Pour REFUNDED / PARTIALLY_REFUNDED, utilisez /refund.")
    public PaymentResponse forceState(@PathVariable long id, @RequestBody ForceStateRequest body) {
        if (body == null || body.state() == null) {
            throw GopayApiException.validation(GopayErrorCode.MANDATORY, "state", "state est obligatoire");
        }
        Payment p = service.forceState(id, body.state(), body.subState(), body.paymentInstrument(),
                body.sendNotification() == null || body.sendNotification(), EventSource.PILOTAGE);
        return mapper.toResponse(p, baseUrl.baseUrl());
    }

    @Tag(name = "3. Pilotage : paiements")
    @PostMapping(path = "/payments/{id}/refund", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Rembourser sans jeton ni panne injectée", description = "Mêmes règles que l'API GoPay (état, montant, mode de remboursement).")
    public Map<String, Object> refund(@PathVariable long id, @RequestBody AmountRequest body) {
        var r = service.refund(id, body == null ? null : body.amount(), AuthContext.INTERNAL, EventSource.PILOTAGE);
        return Map.of("id", id, "refund_id", r.getId(), "result", r.getResult().name(), "possible_duplicate", r.isPossibleDuplicate());
    }

    @Tag(name = "4. Pilotage : notifications")
    @PostMapping(path = "/payments/{id}/notifications")
    @Operation(summary = "Renvoyer la notification d'un paiement",
            description = "`count` > 1 pour envoyer des doublons, `delay_ms` pour un envoi différé. Ignore le mode de notification du paiement.")
    public List<DeliveryView> resend(@PathVariable long id, @RequestBody(required = false) ResendRequest body) {
        Payment p = service.get(id, AuthContext.INTERNAL);
        int count = body == null || body.count() == null ? 1 : body.count();
        long delay = body == null || body.delayMs() == null ? 0 : body.delayMs();
        return notifications.resend(p, count, delay, EventSource.PILOTAGE).stream().map(DeliveryView::of).toList();
    }

    @Tag(name = "4. Pilotage : notifications")
    @GetMapping("/notifications")
    @Operation(summary = "Journal des notifications envoyées au marchand")
    public List<DeliveryView> deliveries(@RequestParam(name = "payment_id", required = false) Long paymentId,
            @RequestParam(required = false) DeliveryStatus status, @RequestParam(defaultValue = "200") int limit) {
        return deliveries.search(status, paymentId, PageRequest.of(0, Math.max(1, Math.min(limit, 2000))))
                .stream().map(DeliveryView::of).toList();
    }

    @Tag(name = "4. Pilotage : notifications")
    @PostMapping("/notifications/{deliveryId}/retry")
    @Operation(summary = "Relancer immédiatement une notification en échec ou abandonnée")
    public Message retry(@PathVariable long deliveryId) {
        notifications.retryNow(deliveryId, EventSource.PILOTAGE);
        return new Message("Relance programmée");
    }

    @Tag(name = "4. Pilotage : notifications")
    @GetMapping("/echo")
    @Operation(summary = "Notifications reçues par le récepteur de test intégré (/mock/echo/notify)")
    public List<ReceivedNotification> echo() {
        return echo.list();
    }

    @Tag(name = "4. Pilotage : notifications")
    @DeleteMapping("/echo")
    @Operation(summary = "Vider le récepteur de test")
    public Message clearEcho() {
        echo.clear();
        return new Message("Récepteur vidé");
    }

    // ------------------------------------------------------------------ paramètres et pannes

    @Tag(name = "5. Pilotage : paramètres et pannes")
    @GetMapping("/settings")
    @Operation(summary = "Paramètres courants")
    public MockSettings getSettings() {
        return settings.get();
    }

    @Tag(name = "5. Pilotage : paramètres et pannes")
    @PutMapping(path = "/settings", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Modifier les paramètres", description = "Seuls les champs fournis sont modifiés. Ex. `{\"refund_mode\":\"ACCEPTED\"}`.")
    public MockSettings updateSettings(@RequestBody MockSettings patch) {
        return settings.update(patch);
    }

    @Tag(name = "5. Pilotage : paramètres et pannes")
    @PostMapping("/settings/reset")
    @Operation(summary = "Revenir aux paramètres de application.yml")
    public MockSettings resetSettings() {
        return settings.reset();
    }

    @Tag(name = "5. Pilotage : paramètres et pannes")
    @GetMapping("/faults")
    @Operation(summary = "Pannes injectées par opération")
    public Map<ApiOperation, Fault> getFaults() {
        return faults.all();
    }

    @Tag(name = "5. Pilotage : paramètres et pannes")
    @PutMapping(path = "/faults/{operation}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Injecter une panne / de la latence sur une opération",
            description = """
                    Exemples :
                    * `{"mode":"ERROR_AFTER","remaining":1}` sur CREATE_PAYMENT : le prochain paiement est créé mais le client reçoit une 500 → il réessaie → doublon ;
                    * `{"mode":"NONE","latency_ms":15000}` sur REFUND : remboursement effectué mais réponse après 15 s (timeout côté client) ;
                    * `{"mode":"ERROR_BEFORE","remaining":-1,"http_status":503}` sur PAYMENT_STATUS : GoPay indisponible jusqu'à nouvel ordre.""")
    public Map<ApiOperation, Fault> setFault(@PathVariable ApiOperation operation, @RequestBody Fault fault) {
        faults.set(operation, fault);
        return faults.all();
    }

    @Tag(name = "5. Pilotage : paramètres et pannes")
    @DeleteMapping("/faults")
    @Operation(summary = "Supprimer toutes les pannes injectées")
    public Map<ApiOperation, Fault> resetFaults() {
        faults.reset();
        return faults.all();
    }

    @Tag(name = "5. Pilotage : paramètres et pannes")
    @PostMapping("/tokens/revoke")
    @Operation(summary = "Révoquer tous les jetons OAuth2", description = "Simule un jeton invalidé côté GoPay : le prochain appel reçoit une 403.")
    public Message revokeTokens() {
        return new Message(tokens.revokeAll() + " jeton(s) révoqué(s)");
    }

    @Tag(name = "5. Pilotage : paramètres et pannes")
    @DeleteMapping("/data")
    @Operation(summary = "Tout effacer", description = "Supprime paiements, remboursements, notifications, historique et le contenu du récepteur de test. "
            + "Pratique en début de test d'intégration. Les paramètres et pannes sont conservés.")
    public Message reset() {
        service.deleteAll();
        echo.clear();
        return new Message("Données effacées");
    }

    // ------------------------------------------------------------------ boutiques

    @Tag(name = "6. Pilotage : boutiques")
    @GetMapping("/shops")
    @Operation(summary = "Lister les boutiques", description = "Chaque boutique a un GoID et les identifiants (client_id / client_secret) "
            + "qui permettent d'obtenir un jeton pour ce GoID.")
    public List<ShopView> shops() {
        return shopService.list().stream().map(ShopView::of).toList();
    }

    @Tag(name = "6. Pilotage : boutiques")
    @PutMapping(path = "/shops/{goid}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Créer ou modifier une boutique", description = "Prise en compte immédiatement, sans redémarrage. "
            + "Les jetons déjà émis pour ce client_id accèdent aussitôt au nouveau GoID.")
    public ShopView putShop(@PathVariable long goid, @RequestBody ShopRequest body) {
        return ShopView.of(shopService.save(new ShopService.ShopInput(goid, body.name(), body.clientId(), body.clientSecret())).shop());
    }

    @Tag(name = "6. Pilotage : boutiques")
    @DeleteMapping("/shops/{goid}")
    @Operation(summary = "Supprimer une boutique", description = "Ses paiements sont conservés, mais plus aucun client ne peut y accéder par l'API GoPay.")
    public Message deleteShop(@PathVariable long goid) {
        return new Message("Boutique « " + shopService.delete(goid).getName() + " » supprimée");
    }

    @Tag(name = "6. Pilotage : boutiques")
    @PostMapping("/shops/reset")
    @Operation(summary = "Revenir aux boutiques de la configuration", description = "Supprime toutes les boutiques puis recrée celles de mock.shops.")
    public List<ShopView> resetShops() {
        return shopService.resetToConfiguration().stream().map(ShopView::of).toList();
    }

    static Comparator<Payment> byDate() {
        return Comparator.comparing(Payment::getCreatedAt);
    }
}
