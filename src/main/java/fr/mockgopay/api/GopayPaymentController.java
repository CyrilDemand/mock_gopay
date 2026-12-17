package fr.mockgopay.api;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import fr.mockgopay.api.dto.GopayModels.CaptureRequest;
import fr.mockgopay.api.dto.GopayModels.CreatePaymentRequest;
import fr.mockgopay.api.dto.GopayModels.CreateRecurrenceRequest;
import fr.mockgopay.api.dto.GopayModels.GopayErrorResponse;
import fr.mockgopay.api.dto.GopayModels.OperationResult;
import fr.mockgopay.api.dto.GopayModels.PaymentResponse;
import fr.mockgopay.api.dto.GopayModels.RefundHistoryItem;
import fr.mockgopay.auth.AuthContext;
import fr.mockgopay.auth.TokenService;
import fr.mockgopay.domain.ApiOperation;
import fr.mockgopay.domain.EventSource;
import fr.mockgopay.domain.Refund;
import fr.mockgopay.service.BaseUrlResolver;
import fr.mockgopay.service.FaultService;
import fr.mockgopay.service.PaymentMapper;
import fr.mockgopay.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping(path = "/api/payments", produces = MediaType.APPLICATION_JSON_VALUE)
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "2. Paiements (API GoPay)", description = "Endpoints compatibles avec l'API REST GoPay v3. Pointez simplement l'URL de base de votre client GoPay sur ce mock.")
@ApiResponse(responseCode = "403", description = "Jeton absent, expiré, révoqué, ou scope insuffisant (erreur 200)",
        content = @Content(schema = @Schema(implementation = GopayErrorResponse.class), examples = @ExampleObject(value = """
                {"date_issued":"2026-12-17T10:15:30.000+0100","errors":[{"scope":"G","error_code":200,"error_name":"UNAUTHORIZED_ACCESS","message":"Accès non autorisé","description":"Jeton expiré : redemandez un jeton"}]}""")))
@ApiResponse(responseCode = "500", description = "Panne simulée (paramètres > pannes) ou erreur inattendue (erreur 100)",
        content = @Content(schema = @Schema(implementation = GopayErrorResponse.class)))
public class GopayPaymentController {

    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_OFFSET_DATE_TIME.withZone(ZoneOffset.UTC);

    private final PaymentService service;
    private final TokenService tokens;
    private final FaultService faults;
    private final PaymentMapper mapper;
    private final BaseUrlResolver baseUrl;
    private final tools.jackson.databind.ObjectMapper json;

    public GopayPaymentController(PaymentService service, TokenService tokens, FaultService faults, PaymentMapper mapper,
            BaseUrlResolver baseUrl, tools.jackson.databind.ObjectMapper json) {
        this.json = json;
        this.service = service;
        this.tokens = tokens;
        this.faults = faults;
        this.mapper = mapper;
        this.baseUrl = baseUrl;
    }

    @PostMapping(path = "/payment", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Créer un paiement",
            description = """
                    Crée un paiement en état `CREATED` et renvoie `gw_url`, l'adresse de la passerelle simulée où
                    rediriger le navigateur du payeur.

                    **Spécifique au mock** (via `additional_params`, transmis tels quels par les SDK GoPay) :
                    * `mock_scenario` : `MANUAL` (défaut), `AUTO_PAID`, `AUTO_DECLINED`, `AUTO_CANCELED`, `AUTO_TIMEOUTED`,
                      `AUTO_BANK_TRANSFER`, `AUTO_PAID_AFTER_TIMEOUT` ;
                    * `mock_notification` : `NORMAL` (défaut), `NONE`, `DUPLICATE`, `DELAYED`.

                    ⚠️ Comme GoPay, le mock **accepte deux paiements avec le même `order_number`** (pas d'idempotence) :
                    une re-tentative après timeout crée un doublon. Voir la doc « Doublons et pièges ».""")
    @ApiResponse(responseCode = "200", description = "Paiement créé")
    @ApiResponse(responseCode = "409", description = "Erreurs de validation (110 obligatoire, 111 format, 112 doublon si activé, 115 ambigu)",
            content = @Content(schema = @Schema(implementation = GopayErrorResponse.class), examples = @ExampleObject(value = """
                    {"date_issued":"2026-12-17T10:15:30.000+0100","errors":[
                      {"scope":"F","field":"amount","error_code":110,"error_name":"MANDATORY","message":"Champ obligatoire manquant","description":"amount est obligatoire (en centimes)"},
                      {"scope":"F","field":"callback.return_url","error_code":110,"error_name":"MANDATORY","message":"Champ obligatoire manquant","description":"callback.return_url est obligatoire"}]}""")))
    @ApiResponse(responseCode = "400", description = "JSON illisible (111)", content = @Content(schema = @Schema(implementation = GopayErrorResponse.class)))
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(examples = @ExampleObject(name = "Paiement carte payé automatiquement", value = """
            {
              "payer": {
                "allowed_payment_instruments": ["PAYMENT_CARD", "BANK_ACCOUNT"],
                "default_payment_instrument": "PAYMENT_CARD",
                "contact": {"first_name": "Marianne", "last_name": "Dupont", "email": "marianne.dupont@example.org", "country_code": "FRA"}
              },
              "target": {"type": "ACCOUNT", "goid": 8123456789},
              "amount": 1990,
              "currency": "EUR",
              "order_number": "CMD-2026-0001",
              "order_description": "Adhésion annuelle",
              "items": [{"type": "ITEM", "name": "Adhésion", "amount": 1990, "count": 1, "vat_rate": "20"}],
              "additional_params": [{"name": "mock_scenario", "value": "AUTO_PAID"}],
              "callback": {
                "return_url": "http://localhost:8080/paiement/retour",
                "notification_url": "http://localhost:8089/mock/echo/notify"
              },
              "lang": "FR"
            }""")))
    public PaymentResponse create(@Parameter(hidden = true) @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestBody CreatePaymentRequest request) {
        AuthContext auth = tokens.authenticate(authorization, false);
        String base = baseUrl.baseUrl();
        return faults.execute(ApiOperation.CREATE_PAYMENT,
                () -> mapper.toResponse(service.create(request, auth, EventSource.API), base));
    }

    @GetMapping("/payment/{id}")
    @Operation(summary = "Consulter l'état d'un paiement",
            description = """
                    À appeler **à chaque notification** (qui ne contient que l'id) et au retour du payeur sur `return_url`.
                    C'est la seule source de vérité : ne déduisez jamais l'état d'une notification ou d'un retour navigateur.""")
    @ApiResponse(responseCode = "200", description = "État courant")
    @ApiResponse(responseCode = "404", description = "Paiement inconnu (304)", content = @Content(schema = @Schema(implementation = GopayErrorResponse.class)))
    public PaymentResponse status(@Parameter(hidden = true) @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long id) {
        AuthContext auth = tokens.authenticate(authorization, true);
        String base = baseUrl.baseUrl();
        return faults.execute(ApiOperation.PAYMENT_STATUS, () -> mapper.toResponse(service.get(id, auth), base));
    }

    @PostMapping(path = "/payment/{id}/refund")
    @Operation(summary = "Rembourser (totalement ou partiellement)",
            description = """
                    Corps `application/x-www-form-urlencoded` : `amount=1990` (en centimes), comme GoPay.
                    Le mock accepte aussi un corps JSON `{"amount":1990}` (GoPay réel : formulaire uniquement).

                    * remboursement total → `REFUNDED`, partiel → `PARTIALLY_REFUNDED`, et une notification est envoyée ;
                    * `result` vaut `FINISHED`, `ACCEPTED` (traitement asynchrone, l'état change plus tard) ou `FAILED`
                      selon le paramètre `refund_mode` ;
                    * ⚠️ **aucune idempotence** : rejouer la requête après un timeout rembourse une seconde fois
                      tant qu'il reste un montant remboursable (le mock le signale comme doublon probable).""")
    @ApiResponse(responseCode = "200", description = "Résultat du remboursement", content = @Content(schema = @Schema(implementation = OperationResult.class),
            examples = @ExampleObject(value = "{\"id\":3000000001,\"result\":\"FINISHED\"}")))
    @ApiResponse(responseCode = "409", description = "Mauvais état (330), montant invalide ou supérieur au reste remboursable (332), amount manquant (110)",
            content = @Content(schema = @Schema(implementation = GopayErrorResponse.class), examples = @ExampleObject(value = """
                    {"date_issued":"2026-12-17T10:15:30.000+0100","errors":[{"scope":"F","field":"amount","error_code":332,"error_name":"WRONG_AMOUNT","message":"Montant incorrect","description":"Montant supérieur au reste remboursable (0)"}]}""")))
    @ApiResponse(responseCode = "404", description = "Paiement inconnu (304)", content = @Content(schema = @Schema(implementation = GopayErrorResponse.class)))
    public OperationResult refund(@Parameter(hidden = true) @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long id,
            @Parameter(description = "Montant en centimes (champ de formulaire)", example = "1990") @RequestParam(name = "amount", required = false) String amount,
            @Parameter(hidden = true) jakarta.servlet.http.HttpServletRequest request) throws java.io.IOException {
        String raw = amount;
        String contentType = request.getContentType();
        if (raw == null && contentType != null && contentType.toLowerCase().startsWith(MediaType.APPLICATION_JSON_VALUE)) {
            String body = new String(request.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            if (!body.isBlank()) {
                try {
                    tools.jackson.databind.JsonNode node = json.readTree(body).get("amount");
                    raw = node == null || node.isNull() ? null : node.asString();
                } catch (tools.jackson.core.JacksonException e) {
                    throw GopayApiException.validation(GopayErrorCode.WRONG_FORMAT, null, "Corps JSON illisible");
                }
            }
        }
        Long parsed;
        try {
            parsed = raw == null || raw.isBlank() ? null : Long.valueOf(raw.trim());
        } catch (NumberFormatException e) {
            throw GopayApiException.validation(GopayErrorCode.WRONG_FORMAT, "amount", "Entier attendu (centimes) : " + raw);
        }
        return doRefund(authorization, id, parsed);
    }

    private OperationResult doRefund(String authorization, long id, Long amount) {
        AuthContext auth = tokens.authenticate(authorization, true);
        return faults.execute(ApiOperation.REFUND, () -> {
            Refund r = service.refund(id, amount, auth, EventSource.API);
            return new OperationResult(id, r.getResult().name());
        });
    }

    @GetMapping("/payment/{id}/refunds")
    @Operation(summary = "Historique des remboursements d'un paiement")
    public List<RefundHistoryItem> refunds(@Parameter(hidden = true) @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long id) {
        AuthContext auth = tokens.authenticate(authorization, true);
        return faults.execute(ApiOperation.PAYMENT_STATUS, () -> {
            service.get(id, auth);
            return service.refundsOf(id).stream()
                    .map(r -> new RefundHistoryItem(r.getId(), r.getAmount(), r.getResult().name(), ISO.format(r.getCreatedAt())))
                    .toList();
        });
    }

    @PostMapping("/payment/{id}/capture")
    @Operation(summary = "Capturer un paiement préautorisé",
            description = "Sans corps : capture totale. Avec `{\"amount\": 1000}` : capture partielle (le montant du paiement devient le montant capturé). AUTHORIZED → PAID.")
    @ApiResponse(responseCode = "200", description = "Capturé", content = @Content(schema = @Schema(implementation = OperationResult.class)))
    @ApiResponse(responseCode = "409", description = "Paiement non préautorisé (353), pas en AUTHORIZED (303), montant invalide (332)",
            content = @Content(schema = @Schema(implementation = GopayErrorResponse.class)))
    public OperationResult capture(@Parameter(hidden = true) @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long id, @RequestBody(required = false) CaptureRequest body) {
        AuthContext auth = tokens.authenticate(authorization, true);
        return faults.execute(ApiOperation.CAPTURE, () -> service.capture(id, body, auth, EventSource.API));
    }

    @PostMapping("/payment/{id}/void-authorization")
    @Operation(summary = "Annuler une préautorisation", description = "AUTHORIZED → CANCELED. Les fonds bloqués sont libérés.")
    @ApiResponse(responseCode = "200", description = "Annulée", content = @Content(schema = @Schema(implementation = OperationResult.class)))
    @ApiResponse(responseCode = "409", description = "Déjà annulée (351), mauvais état (303), non préautorisé (353)",
            content = @Content(schema = @Schema(implementation = GopayErrorResponse.class)))
    public OperationResult voidAuthorization(@Parameter(hidden = true) @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long id) {
        AuthContext auth = tokens.authenticate(authorization, true);
        return faults.execute(ApiOperation.VOID_AUTHORIZATION, () -> service.voidAuthorization(id, auth, EventSource.API));
    }

    @PostMapping(path = "/payment/{id}/create-recurrence", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Déclencher un paiement récurrent « à la demande »",
            description = """
                    Le paiement parent doit avoir `recurrence.recurrence_cycle = ON_DEMAND` et être `PAID`.
                    Le paiement enfant est créé en `CREATED` puis passe en `PAID` après le délai automatique
                    (scénario `AUTO_PAID` par défaut, modifiable via `mock_scenario`). La notification porte `parent_id`.""")
    @ApiResponse(responseCode = "200", description = "Paiement enfant créé")
    @ApiResponse(responseCode = "409", description = "Non récurrent (341), récurrence arrêtée (342) ou échue (343), parent non payé (340)",
            content = @Content(schema = @Schema(implementation = GopayErrorResponse.class)))
    public PaymentResponse createRecurrence(@Parameter(hidden = true) @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long id, @RequestBody CreateRecurrenceRequest body) {
        AuthContext auth = tokens.authenticate(authorization, true);
        String base = baseUrl.baseUrl();
        return faults.execute(ApiOperation.CREATE_RECURRENCE,
                () -> mapper.toResponse(service.createRecurrence(id, body, auth, EventSource.API), base));
    }

    @PostMapping("/payment/{id}/void-recurrence")
    @Operation(summary = "Arrêter une récurrence")
    @ApiResponse(responseCode = "200", description = "Récurrence arrêtée", content = @Content(schema = @Schema(implementation = OperationResult.class)))
    @ApiResponse(responseCode = "409", description = "Non récurrent (341) ou déjà arrêtée (342)",
            content = @Content(schema = @Schema(implementation = GopayErrorResponse.class)))
    public OperationResult voidRecurrence(@Parameter(hidden = true) @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long id) {
        AuthContext auth = tokens.authenticate(authorization, true);
        return faults.execute(ApiOperation.VOID_RECURRENCE, () -> service.voidRecurrence(id, auth, EventSource.API));
    }
}
