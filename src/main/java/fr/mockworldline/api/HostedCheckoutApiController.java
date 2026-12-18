package fr.mockworldline.api;

import java.net.URI;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import fr.mockworldline.api.dto.WorldlineModels.CreateHostedCheckoutRequest;
import fr.mockworldline.api.dto.WorldlineModels.CreateHostedCheckoutResponse;
import fr.mockworldline.api.dto.WorldlineModels.ErrorResponse;
import fr.mockworldline.api.dto.WorldlineModels.GetHostedCheckoutResponse;
import fr.mockworldline.domain.ApiOperation;
import fr.mockworldline.domain.Payment;
import fr.mockworldline.service.BaseUrlResolver;
import fr.mockworldline.service.FaultService;
import fr.mockworldline.service.PaymentMapper;
import fr.mockworldline.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping(path = "/v2/{merchantId}/hostedcheckouts", produces = "application/json")
@Tag(name = "1. Worldline : hosted checkout")
@SecurityRequirement(name = "gcs")
@ApiResponse(responseCode = "4XX", description = "Erreur au format Worldline", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
public class HostedCheckoutApiController {

    private final PaymentService payments;
    private final PaymentMapper mapper;
    private final FaultService faults;
    private final BaseUrlResolver baseUrl;

    public HostedCheckoutApiController(PaymentService payments, PaymentMapper mapper, FaultService faults, BaseUrlResolver baseUrl) {
        this.payments = payments;
        this.mapper = mapper;
        this.faults = faults;
        this.baseUrl = baseUrl;
    }

    @PostMapping(consumes = "application/json")
    @Operation(summary = "CreateHostedCheckout : crée une session de paiement",
            description = """
                    Renvoie `redirectUrl` (page de paiement DSFR servie par le mock) et `RETURNMAC`.
                    Au retour, le client revient sur `returnUrl?RETURNMAC=...&hostedCheckoutId=...`.

                    Pilotage via `order.references.merchantParameters` : `mock_scenario=AUTO_PAID` (ou MANUAL, AUTO_DECLINED,
                    AUTO_CANCELLED, AUTO_EXPIRED) et `mock_webhooks=DUPLICATE` (ou NORMAL, NONE, DELAYED, OUT_OF_ORDER).""")
    public ResponseEntity<CreateHostedCheckoutResponse> create(@PathVariable String merchantId,
            @RequestBody CreateHostedCheckoutRequest request) {
        String base = baseUrl.baseUrl();
        return faults.execute(ApiOperation.CREATE_HOSTED_CHECKOUT, () -> {
            Payment p = payments.createHostedCheckout(merchantId, request);
            String redirect = base + "/hostedcheckout/" + p.getHostedCheckoutId();
            String partial = URI.create(base).getAuthority() + "/hostedcheckout/" + p.getHostedCheckoutId();
            return ResponseEntity.status(HttpStatus.CREATED).body(new CreateHostedCheckoutResponse(p.getReturnMac(),
                    p.getHostedCheckoutId(), p.getMerchantReference(), partial, redirect));
        });
    }

    @GetMapping("/{hostedCheckoutId}")
    @Operation(summary = "GetHostedCheckout : état de la session et du paiement créé",
            description = "status : IN_PROGRESS, PAYMENT_CREATED (voir createdPaymentOutput.paymentStatusCategory) ou CANCELLED_BY_CONSUMER (abandon ou expiration).")
    public ResponseEntity<GetHostedCheckoutResponse> get(@PathVariable String merchantId, @PathVariable String hostedCheckoutId) {
        return faults.execute(ApiOperation.GET_HOSTED_CHECKOUT,
                () -> ResponseEntity.ok(mapper.hostedCheckout(payments.hostedCheckoutOf(merchantId, hostedCheckoutId))));
    }
}
