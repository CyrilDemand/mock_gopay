package fr.mockworldline.mockapi;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import fr.mockworldline.api.WorldlineApiException;
import fr.mockworldline.domain.ApiCall;
import fr.mockworldline.domain.ApiOperation;
import fr.mockworldline.domain.DeliveryStatus;
import fr.mockworldline.domain.EventSource;
import fr.mockworldline.domain.Merchant;
import fr.mockworldline.domain.MerchantGroup;
import fr.mockworldline.domain.Payment;
import fr.mockworldline.domain.ReceivedWebhook;
import fr.mockworldline.domain.WebhookDelivery;
import fr.mockworldline.mockapi.MockApiModels.CustomerActionRequest;
import fr.mockworldline.mockapi.MockApiModels.CustomerActionResponse;
import fr.mockworldline.mockapi.MockApiModels.GroupInput;
import fr.mockworldline.mockapi.MockApiModels.MerchantInput;
import fr.mockworldline.mockapi.MockApiModels.Message;
import fr.mockworldline.mockapi.MockApiModels.PaymentDetail;
import fr.mockworldline.mockapi.MockApiModels.ResendRequest;
import fr.mockworldline.mockapi.MockApiModels.SendWebhookRequest;
import fr.mockworldline.repo.OperationRepository;
import fr.mockworldline.repo.PaymentEventRepository;
import fr.mockworldline.repo.PaymentRepository;
import fr.mockworldline.repo.WebhookDeliveryRepository;
import fr.mockworldline.service.ApiCallJournal;
import fr.mockworldline.service.EchoStore;
import fr.mockworldline.service.FaultService;
import fr.mockworldline.service.MerchantService;
import fr.mockworldline.service.MockDataService;
import fr.mockworldline.service.MockSettings;
import fr.mockworldline.service.PaymentService;
import fr.mockworldline.service.PaymentService.CustomerResult;
import fr.mockworldline.service.SettingsService;
import fr.mockworldline.service.WebhookService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/** API de pilotage du mock, sans authentification : pour les tests automatisés de l'application marchande. */
@RestController
@RequestMapping(path = "/mock/api", produces = "application/json")
public class MockControlController {

    private final PaymentService paymentService;
    private final PaymentRepository payments;
    private final OperationRepository operations;
    private final WebhookDeliveryRepository deliveries;
    private final PaymentEventRepository events;
    private final WebhookService webhooks;
    private final MerchantService merchants;
    private final SettingsService settings;
    private final FaultService faults;
    private final EchoStore echo;
    private final ApiCallJournal journal;
    private final MockDataService data;

    public MockControlController(PaymentService paymentService, PaymentRepository payments, OperationRepository operations,
            WebhookDeliveryRepository deliveries, PaymentEventRepository events, WebhookService webhooks, MerchantService merchants,
            SettingsService settings, FaultService faults, EchoStore echo, ApiCallJournal journal, MockDataService data) {
        this.paymentService = paymentService;
        this.payments = payments;
        this.operations = operations;
        this.deliveries = deliveries;
        this.events = events;
        this.webhooks = webhooks;
        this.merchants = merchants;
        this.settings = settings;
        this.faults = faults;
        this.echo = echo;
        this.journal = journal;
        this.data = data;
    }

    // ------------------------------------------------------------------ remise à zéro

    @PostMapping("/reset")
    @Tag(name = "4. Pilotage : général")
    @Operation(summary = "Tout remettre à zéro", description = "Efface les données, remet réglages, pannes, marchands et groupes de la configuration. À appeler avant chaque test.")
    public Message reset() {
        data.resetAll();
        return new Message("Mock remis à zéro");
    }

    @DeleteMapping("/data")
    @Tag(name = "4. Pilotage : général")
    @Operation(summary = "Effacer les paiements, webhooks et historiques (marchands et réglages conservés)")
    public Message clearData() {
        data.clearData();
        return new Message("Données effacées");
    }

    @GetMapping("/settings")
    @Tag(name = "4. Pilotage : général")
    @Operation(summary = "Réglages courants")
    public MockSettings getSettings() {
        return settings.get();
    }

    @PatchMapping(path = "/settings", consumes = "application/json")
    @Tag(name = "4. Pilotage : général")
    @Operation(summary = "Modifier des réglages (seuls les champs envoyés changent)")
    public ResponseEntity<?> patchSettings(@RequestBody Map<String, Object> patch) {
        try {
            return ResponseEntity.ok(settings.update(patch));
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(new Message("Réglage invalide : " + e.getMessage()));
        }
    }

    @PostMapping("/settings/reset")
    @Tag(name = "4. Pilotage : général")
    @Operation(summary = "Revenir aux réglages de application.yml")
    public MockSettings resetSettings() {
        return settings.reset();
    }

    @GetMapping("/faults")
    @Tag(name = "4. Pilotage : général")
    @Operation(summary = "Pannes injectées par opération")
    public Map<ApiOperation, FaultService.Fault> faults() {
        return faults.all();
    }

    @PutMapping(path = "/faults/{operation}", consumes = "application/json")
    @Tag(name = "4. Pilotage : général")
    @Operation(summary = "Injecter une panne ou de la latence sur une opération /v2")
    public FaultService.Fault setFault(@PathVariable ApiOperation operation, @RequestBody FaultService.Fault fault) {
        faults.set(operation, fault);
        return faults.get(operation);
    }

    @DeleteMapping("/faults")
    @Tag(name = "4. Pilotage : général")
    @Operation(summary = "Supprimer toutes les pannes")
    public Map<ApiOperation, FaultService.Fault> clearFaults() {
        faults.reset();
        return faults.all();
    }

    @GetMapping("/api-calls")
    @Tag(name = "4. Pilotage : général")
    @Operation(summary = "Derniers appels reçus sur /v2 (les plus récents d'abord)")
    public List<ApiCall> apiCalls() {
        return journal.list();
    }

    // ------------------------------------------------------------------ marchands

    @GetMapping("/groups")
    @Tag(name = "7. Pilotage : marchands")
    @Operation(summary = "Groupes de marchands")
    public List<MerchantGroup> groups() {
        return merchants.groups();
    }

    @PostMapping(path = "/groups", consumes = "application/json")
    @Tag(name = "7. Pilotage : marchands")
    @Operation(summary = "Créer un groupe de marchands")
    public ResponseEntity<?> createGroup(@RequestBody GroupInput in) {
        String id = MerchantService.blankToNull(in.id());
        if (id == null) {
            return ResponseEntity.badRequest().body(new Message("id obligatoire"));
        }
        if (merchants.groupExists(id)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(new Message("Le groupe " + id + " existe déjà"));
        }
        MerchantGroup g = new MerchantGroup();
        g.setId(id);
        apply(g, in);
        return ResponseEntity.status(HttpStatus.CREATED).body(merchants.saveGroup(g));
    }

    @PutMapping(path = "/groups/{id}", consumes = "application/json")
    @Tag(name = "7. Pilotage : marchands")
    @Operation(summary = "Modifier (ou créer) un groupe de marchands")
    public MerchantGroup putGroup(@PathVariable String id, @RequestBody GroupInput in) {
        MerchantGroup g = merchants.group(id).orElseGet(() -> {
            MerchantGroup n = new MerchantGroup();
            n.setId(id);
            return n;
        });
        apply(g, in);
        return merchants.saveGroup(g);
    }

    private static void apply(MerchantGroup g, GroupInput in) {
        g.setName(in.name());
        g.setApiKeyId(MerchantService.blankToNull(in.apiKeyId()));
        g.setApiSecret(MerchantService.blankToNull(in.apiSecret()));
        g.setWebhookKeyId(MerchantService.blankToNull(in.webhookKeyId()));
        g.setWebhookSecret(MerchantService.blankToNull(in.webhookSecret()));
        g.setWebhookUrls(MerchantService.joinUrls(in.webhookUrls()));
    }

    @DeleteMapping("/groups/{id}")
    @Tag(name = "7. Pilotage : marchands")
    @Operation(summary = "Supprimer un groupe (ses marchands sont conservés, sans groupe)")
    public ResponseEntity<Void> deleteGroup(@PathVariable String id) {
        return merchants.deleteGroup(id) ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    @GetMapping("/merchants")
    @Tag(name = "7. Pilotage : marchands")
    @Operation(summary = "Marchands (PSPID)")
    public List<Merchant> merchantList() {
        return merchants.merchants();
    }

    @PostMapping(path = "/merchants", consumes = "application/json")
    @Tag(name = "7. Pilotage : marchands")
    @Operation(summary = "Créer un marchand (PSPID)")
    public ResponseEntity<?> createMerchant(@RequestBody MerchantInput in) {
        String pspid = MerchantService.blankToNull(in.pspid());
        if (pspid == null) {
            return ResponseEntity.badRequest().body(new Message("pspid obligatoire"));
        }
        if (merchants.merchantExists(pspid)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(new Message("Le PSPID " + pspid + " existe déjà"));
        }
        Merchant m = new Merchant();
        m.setPspid(pspid);
        return saveMerchant(m, in, HttpStatus.CREATED);
    }

    @PutMapping(path = "/merchants/{pspid}", consumes = "application/json")
    @Tag(name = "7. Pilotage : marchands")
    @Operation(summary = "Modifier (ou créer) un marchand")
    public ResponseEntity<?> putMerchant(@PathVariable String pspid, @RequestBody MerchantInput in) {
        Merchant m = merchants.merchant(pspid).orElseGet(() -> {
            Merchant n = new Merchant();
            n.setPspid(pspid);
            return n;
        });
        return saveMerchant(m, in, HttpStatus.OK);
    }

    private ResponseEntity<?> saveMerchant(Merchant m, MerchantInput in, HttpStatus status) {
        m.setName(in.name());
        m.setGroupId(MerchantService.blankToNull(in.groupId()));
        m.setApiKeyId(MerchantService.blankToNull(in.apiKeyId()));
        m.setApiSecret(MerchantService.blankToNull(in.apiSecret()));
        m.setWebhookKeyId(MerchantService.blankToNull(in.webhookKeyId()));
        m.setWebhookSecret(MerchantService.blankToNull(in.webhookSecret()));
        m.setWebhookUrls(MerchantService.joinUrls(in.webhookUrls()));
        m.setAutoCreated(false);
        try {
            return ResponseEntity.status(status).body(merchants.saveMerchant(m));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(new Message(e.getMessage()));
        }
    }

    @DeleteMapping("/merchants/{pspid}")
    @Tag(name = "7. Pilotage : marchands")
    @Operation(summary = "Supprimer un marchand")
    public ResponseEntity<Void> deleteMerchant(@PathVariable String pspid) {
        return merchants.deleteMerchant(pspid) ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    // ------------------------------------------------------------------ paiements

    @GetMapping("/hostedcheckouts")
    @Tag(name = "5. Pilotage : paiements")
    @Operation(summary = "Sessions hosted checkout (et paiement associé), les plus récentes d'abord")
    public List<Payment> hostedCheckouts(@RequestParam(required = false) String merchantId,
            @RequestParam(required = false) String merchantReference) {
        return payments.search(MerchantService.blankToNull(merchantId), MerchantService.blankToNull(merchantReference), PageRequest.of(0, 500));
    }

    @PostMapping(path = "/hostedcheckouts/{hostedCheckoutId}/customer-action", consumes = "application/json")
    @Tag(name = "5. Pilotage : paiements")
    @Operation(summary = "Simuler le client sur la page de paiement : PAY, DECLINE, CANCEL ou EXPIRE",
            description = "Équivaut à remplir la page de paiement. Renvoie l'URL de retour (returnUrl?RETURNMAC=...&hostedCheckoutId=...).")
    public ResponseEntity<?> customerAction(@PathVariable String hostedCheckoutId, @RequestBody CustomerActionRequest in) {
        if (in == null || in.action() == null) {
            return ResponseEntity.badRequest().body(new Message("action obligatoire : PAY, DECLINE, CANCEL ou EXPIRE"));
        }
        try {
            CustomerResult r = paymentService.customerAction(hostedCheckoutId, in.action(), in.cardNumber(), in.expiryDate(), in.holder(),
                    EventSource.PILOTAGE);
            Payment p = r.payment();
            return ResponseEntity.ok(new CustomerActionResponse(p.getHostedCheckoutId(), p.getCheckoutStatus().name(),
                    p.hasPayment() ? p.getCurrentId() : null, p.hasPayment() ? p.getStatus().name() : null, p.getStatusCode(),
                    r.redirectUrl()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new Message(e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(new Message(e.getMessage()));
        }
    }

    @GetMapping("/payments")
    @Tag(name = "5. Pilotage : paiements")
    @Operation(summary = "Paiements (sessions comprises), filtrables par PSPID et référence marchand")
    public List<Payment> paymentList(@RequestParam(required = false) String merchantId,
            @RequestParam(required = false) String merchantReference) {
        return hostedCheckouts(merchantId, merchantReference);
    }

    @GetMapping("/payments/{id}")
    @Tag(name = "5. Pilotage : paiements")
    @Operation(summary = "Fiche complète : paiement, opérations, webhooks, historique", description = "id : base (3000000001), xxx_n, ou hostedCheckoutId.")
    public ResponseEntity<?> payment(@PathVariable String id) {
        Optional<Payment> p = find(id);
        if (p.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new Message("Paiement inconnu : " + id));
        }
        Long base = p.get().getId();
        return ResponseEntity.ok(new PaymentDetail(p.get(), PaymentService.returnUrl(p.get()), operations.findByPaymentIdOrderBySeqAsc(base),
                deliveries.findByPaymentIdOrderByCreatedAtAscIdAsc(base), events.findByPaymentIdOrderByAtAscIdAsc(base)));
    }

    private Optional<Payment> find(String id) {
        Optional<Payment> byHc = paymentService.byHostedCheckoutId(id);
        if (byHc.isPresent()) {
            return byHc;
        }
        return PaymentService.baseId(id).flatMap(payments::findById);
    }

    @PostMapping("/payments/{id}/settle")
    @Tag(name = "5. Pilotage : paiements")
    @Operation(summary = "Finaliser tout de suite les captures / remboursements en attente")
    public ResponseEntity<Message> settle(@PathVariable String id) {
        Optional<Payment> p = find(id);
        if (p.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new Message("Paiement inconnu : " + id));
        }
        int n = paymentService.settleAll(p.get().getId(), EventSource.PILOTAGE);
        return ResponseEntity.ok(new Message(n + " opération(s) finalisée(s)"));
    }

    @PostMapping("/payments/{id}/webhooks")
    @Tag(name = "6. Pilotage : webhooks")
    @Operation(summary = "Envoyer un webhook reflétant l'état actuel du paiement (mode et URL au choix)")
    public ResponseEntity<Message> sendWebhook(@PathVariable String id, @RequestBody(required = false) SendWebhookRequest in) {
        Optional<Payment> p = find(id);
        if (p.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new Message("Paiement inconnu : " + id));
        }
        try {
            paymentService.emitCurrentState(p.get().getId(), in == null ? null : in.mode(), in == null ? null : in.url());
            return ResponseEntity.ok(new Message("Webhook programmé"));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(new Message(e.getMessage()));
        }
    }

    // ------------------------------------------------------------------ webhooks

    @GetMapping("/webhooks")
    @Tag(name = "6. Pilotage : webhooks")
    @Operation(summary = "Livraisons de webhooks, les plus récentes d'abord")
    public List<WebhookDelivery> webhookList(@RequestParam(required = false) DeliveryStatus status,
            @RequestParam(required = false) String paymentId) {
        Long base = paymentId == null ? null : PaymentService.baseId(paymentId).orElse(-1L);
        return deliveries.search(status, base, PageRequest.of(0, 500));
    }

    @PostMapping("/webhooks/{id}/resend")
    @Tag(name = "6. Pilotage : webhooks")
    @Operation(summary = "Renvoyer une livraison (même évènement, même corps, même id)")
    public ResponseEntity<?> resend(@PathVariable long id, @RequestBody(required = false) ResendRequest in) {
        return webhooks.resend(id, in == null ? null : in.url()).<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElse(ResponseEntity.status(HttpStatus.NOT_FOUND).body(new Message("Livraison inconnue : " + id)));
    }

    @PostMapping("/webhooks/retry-now")
    @Tag(name = "6. Pilotage : webhooks")
    @Operation(summary = "Relancer immédiatement les webhooks en attente de nouvel essai")
    public Message retryNow() {
        return new Message(webhooks.retryAllNow() + " webhook(s) relancé(s)");
    }

    @GetMapping("/echo")
    @Tag(name = "6. Pilotage : webhooks")
    @Operation(summary = "Webhooks reçus par le récepteur de test /mock/echo/webhook")
    public List<ReceivedWebhook> echoList() {
        return echo.list();
    }

    @DeleteMapping("/echo")
    @Tag(name = "6. Pilotage : webhooks")
    @Operation(summary = "Vider le récepteur de test")
    public Message clearEcho() {
        echo.clear();
        return new Message("Récepteur vidé");
    }

    /** Garde-fou : une WorldlineApiException levée par le service hors de /v2 devient une 400 lisible. */
    @org.springframework.web.bind.annotation.ExceptionHandler(WorldlineApiException.class)
    public ResponseEntity<Message> worldline(WorldlineApiException e) {
        return ResponseEntity.status(e.getHttpStatus()).body(new Message(e.getMessage()));
    }
}
