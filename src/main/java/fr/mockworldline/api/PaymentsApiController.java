package fr.mockworldline.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import fr.mockworldline.api.dto.WorldlineModels.CancelPaymentRequest;
import fr.mockworldline.api.dto.WorldlineModels.CancelPaymentResponse;
import fr.mockworldline.api.dto.WorldlineModels.CapturePaymentRequest;
import fr.mockworldline.api.dto.WorldlineModels.CaptureResponse;
import fr.mockworldline.api.dto.WorldlineModels.CapturesResponse;
import fr.mockworldline.api.dto.WorldlineModels.ErrorResponse;
import fr.mockworldline.api.dto.WorldlineModels.PaymentDetailsResponse;
import fr.mockworldline.api.dto.WorldlineModels.PaymentResponse;
import fr.mockworldline.api.dto.WorldlineModels.RefundRequest;
import fr.mockworldline.api.dto.WorldlineModels.RefundResponse;
import fr.mockworldline.api.dto.WorldlineModels.RefundsResponse;
import fr.mockworldline.domain.ApiOperation;
import fr.mockworldline.domain.EventSource;
import fr.mockworldline.domain.OperationType;
import fr.mockworldline.domain.Payment;
import fr.mockworldline.service.FaultService;
import fr.mockworldline.service.PaymentMapper;
import fr.mockworldline.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping(path = "/v2/{merchantId}/payments/{paymentId}", produces = "application/json")
@Tag(name = "2. Worldline : paiements")
@SecurityRequirement(name = "gcs")
@ApiResponse(responseCode = "4XX", description = "Erreur au format Worldline", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
public class PaymentsApiController {

    private static final String IDEM = "X-GCS-Idempotence-Key";

    private final PaymentService payments;
    private final PaymentMapper mapper;
    private final FaultService faults;

    public PaymentsApiController(PaymentService payments, PaymentMapper mapper, FaultService faults) {
        this.payments = payments;
        this.mapper = mapper;
        this.faults = faults;
    }

    @GetMapping
    @Operation(summary = "GetPayment : état courant du paiement",
            description = "Accepte l'id de base, celui du paiement (_0) ou celui de n'importe quelle opération (_1, _2...) ; `id` renvoyé = dernière opération.")
    public ResponseEntity<PaymentResponse> get(@PathVariable String merchantId, @PathVariable String paymentId) {
        return faults.execute(ApiOperation.GET_PAYMENT, () -> ResponseEntity.ok(mapper.payment(payments.paymentOf(merchantId, paymentId))));
    }

    @GetMapping("/details")
    @Operation(summary = "GetPaymentDetails : état courant et liste des opérations")
    public ResponseEntity<PaymentDetailsResponse> details(@PathVariable String merchantId, @PathVariable String paymentId) {
        return faults.execute(ApiOperation.GET_PAYMENT_DETAILS,
                () -> ResponseEntity.ok(mapper.details(payments.paymentOf(merchantId, paymentId))));
    }

    @PostMapping(path = "/capture", consumes = "application/json")
    @Operation(summary = "CapturePayment : capture totale ou partielle d'une autorisation (PENDING_CAPTURE)")
    public ResponseEntity<CaptureResponse> capture(@PathVariable String merchantId, @PathVariable String paymentId,
            @RequestBody(required = false) CapturePaymentRequest body,
            @Parameter(description = "Clé d'idempotence") @RequestHeader(name = IDEM, required = false) String key) {
        return faults.execute(ApiOperation.CAPTURE, () -> {
            var op = payments.capture(merchantId, paymentId, body == null ? null : body.amount(), body == null ? null : body.isFinal(),
                    key, EventSource.API);
            Payment p = payments.paymentOf(merchantId, paymentId);
            return ResponseEntity.ok(mapper.capture(p, op));
        });
    }

    @PostMapping(path = "/cancel")
    @Operation(summary = "CancelPayment : annule une autorisation non capturée")
    public ResponseEntity<CancelPaymentResponse> cancel(@PathVariable String merchantId, @PathVariable String paymentId,
            @RequestBody(required = false) CancelPaymentRequest body,
            @Parameter(description = "Clé d'idempotence") @RequestHeader(name = IDEM, required = false) String key) {
        return faults.execute(ApiOperation.CANCEL, () -> {
            Payment p = payments.cancel(merchantId, paymentId, key, EventSource.API);
            return ResponseEntity.ok(new CancelPaymentResponse(mapper.payment(p)));
        });
    }

    @PostMapping(path = "/refund", consumes = "application/json")
    @Operation(summary = "RefundPayment : remboursement total ou partiel d'un paiement capturé",
            description = "Sans X-GCS-Idempotence-Key, un rejeu crée un second remboursement (signalé « doublon probable » dans l'historique).")
    public ResponseEntity<RefundResponse> refund(@PathVariable String merchantId, @PathVariable String paymentId,
            @RequestBody(required = false) RefundRequest body,
            @Parameter(description = "Clé d'idempotence") @RequestHeader(name = IDEM, required = false) String key) {
        return faults.execute(ApiOperation.REFUND, () -> {
            Long amount = body == null || body.amountOfMoney() == null ? null : body.amountOfMoney().amount();
            String currency = body == null || body.amountOfMoney() == null ? null : body.amountOfMoney().currencyCode();
            var op = payments.refund(merchantId, paymentId, amount, currency, key, EventSource.API);
            Payment p = payments.paymentOf(merchantId, paymentId);
            return ResponseEntity.status(HttpStatus.CREATED).body(mapper.refund(p, op));
        });
    }

    @GetMapping("/refunds")
    @Operation(summary = "GetRefunds : remboursements du paiement")
    public ResponseEntity<RefundsResponse> refunds(@PathVariable String merchantId, @PathVariable String paymentId) {
        return faults.execute(ApiOperation.LIST_OPERATIONS, () -> {
            Payment p = payments.paymentOf(merchantId, paymentId);
            return ResponseEntity.ok(new RefundsResponse(payments.operations(p, OperationType.REFUND).stream()
                    .map(o -> mapper.refund(p, o)).toList()));
        });
    }

    @GetMapping("/captures")
    @Operation(summary = "GetCaptures : captures du paiement")
    public ResponseEntity<CapturesResponse> captures(@PathVariable String merchantId, @PathVariable String paymentId) {
        return faults.execute(ApiOperation.LIST_OPERATIONS, () -> {
            Payment p = payments.paymentOf(merchantId, paymentId);
            return ResponseEntity.ok(new CapturesResponse(payments.captures(p).stream().map(o -> mapper.capture(p, o)).toList()));
        });
    }
}
