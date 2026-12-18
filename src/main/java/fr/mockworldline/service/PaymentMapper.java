package fr.mockworldline.service;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.stereotype.Component;

import fr.mockworldline.api.Errors;
import fr.mockworldline.api.dto.WorldlineModels.APIError;
import fr.mockworldline.api.dto.WorldlineModels.AmountOfMoney;
import fr.mockworldline.api.dto.WorldlineModels.CaptureOutput;
import fr.mockworldline.api.dto.WorldlineModels.CaptureResponse;
import fr.mockworldline.api.dto.WorldlineModels.CaptureStatusOutput;
import fr.mockworldline.api.dto.WorldlineModels.CardEssentials;
import fr.mockworldline.api.dto.WorldlineModels.CardPaymentMethodSpecificOutput;
import fr.mockworldline.api.dto.WorldlineModels.CreatedPaymentOutput;
import fr.mockworldline.api.dto.WorldlineModels.FraudResults;
import fr.mockworldline.api.dto.WorldlineModels.GetHostedCheckoutResponse;
import fr.mockworldline.api.dto.WorldlineModels.HostedCheckoutSpecificOutput;
import fr.mockworldline.api.dto.WorldlineModels.OperationOutput;
import fr.mockworldline.api.dto.WorldlineModels.OrderStatusOutput;
import fr.mockworldline.api.dto.WorldlineModels.PaymentDetailsResponse;
import fr.mockworldline.api.dto.WorldlineModels.PaymentOutput;
import fr.mockworldline.api.dto.WorldlineModels.PaymentReferences;
import fr.mockworldline.api.dto.WorldlineModels.PaymentResponse;
import fr.mockworldline.api.dto.WorldlineModels.PaymentStatusOutput;
import fr.mockworldline.api.dto.WorldlineModels.RefundCardMethodSpecificOutput;
import fr.mockworldline.api.dto.WorldlineModels.RefundOutput;
import fr.mockworldline.api.dto.WorldlineModels.RefundResponse;
import fr.mockworldline.api.dto.WorldlineModels.ThreeDSecureResults;
import fr.mockworldline.domain.Operation;
import fr.mockworldline.domain.OperationType;
import fr.mockworldline.domain.Payment;
import fr.mockworldline.domain.PaymentStatus;
import fr.mockworldline.repo.OperationRepository;

/** Conversion des entités du mock vers les objets JSON Worldline. */
@Component
public class PaymentMapper {

    private static final DateTimeFormatter STATUS_DATE = DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_OFFSET_DATE_TIME.withZone(ZoneOffset.UTC);

    private final OperationRepository operations;

    public PaymentMapper(OperationRepository operations) {
        this.operations = operations;
    }

    public static String iso(Instant i) {
        return i == null ? null : ISO.format(i.truncatedTo(java.time.temporal.ChronoUnit.MILLIS));
    }

    public static String statusDate(Instant i) {
        return i == null ? null : STATUS_DATE.format(i);
    }

    public GetHostedCheckoutResponse hostedCheckout(Payment p) {
        CreatedPaymentOutput created = p.hasPayment() ? new CreatedPaymentOutput(payment(p), paymentStatusCategory(p)) : null;
        return new GetHostedCheckoutResponse(p.getCheckoutStatus().name(), created);
    }

    public static String paymentStatusCategory(Payment p) {
        PaymentStatus s = p.getStatus();
        if (s == null) {
            return "STATUS_UNKNOWN";
        }
        return switch (s) {
            case PENDING_CAPTURE, CAPTURE_REQUESTED, CAPTURED, REFUND_REQUESTED, REFUNDED -> "SUCCESSFUL";
            case REJECTED, REJECTED_CAPTURE, CANCELLED -> "REJECTED";
            default -> "STATUS_UNKNOWN";
        };
    }

    public PaymentResponse payment(Payment p) {
        return new PaymentResponse(p.getCurrentId(), p.getStatus().name(), statusOutput(p), paymentOutput(p), hcOutput(p));
    }

    /** Instantané du paiement avec un statut imposé (ex. payment.created envoyé alors que le paiement est déjà capturé). */
    public PaymentResponse paymentAs(Payment p, PaymentStatus status, int code) {
        PaymentStatusOutput so = new PaymentStatusOutput(null, status != PaymentStatus.CREATED && p.isAuthorized(), false, false,
                status.getCategory(), code, statusDate(p.getStatusChangedAt()));
        return new PaymentResponse(p.paymentId(0), status.name(), so, paymentOutput(p), hcOutput(p));
    }

    public PaymentDetailsResponse details(Payment p) {
        List<OperationOutput> ops = operations.findByPaymentIdOrderBySeqAsc(p.getId()).stream().map(o -> operation(p, o)).toList();
        return new PaymentDetailsResponse(p.getCurrentId(), p.getStatus().name(), statusOutput(p), paymentOutput(p), hcOutput(p), ops);
    }

    private PaymentStatusOutput statusOutput(Payment p) {
        List<APIError> errors = p.getErrorId() == null ? null
                : List.of(Errors.declined(p.getErrorCode(), p.getErrorId(), p.getErrorMessage()));
        return new PaymentStatusOutput(errors, p.isAuthorized(), p.isCancellable(), p.isRefundable(), p.getStatusCategory(),
                p.getStatusCode(), statusDate(p.getStatusChangedAt()));
    }

    private static HostedCheckoutSpecificOutput hcOutput(Payment p) {
        return new HostedCheckoutSpecificOutput(p.getHostedCheckoutId(), p.getVariant());
    }

    private static PaymentReferences refs(Payment p) {
        return new PaymentReferences(p.getMerchantReference(), p.getMerchantParameters());
    }

    private PaymentOutput paymentOutput(Payment p) {
        AmountOfMoney amount = new AmountOfMoney(p.getAmount(), p.getCurrency());
        AmountOfMoney acquired = new AmountOfMoney(p.getCapturedAmount(), p.getCurrency());
        CardPaymentMethodSpecificOutput card = p.getCardNumber() == null ? null : new CardPaymentMethodSpecificOutput(
                p.getPaymentProductId(), p.getAuthorisationCode(),
                new CardEssentials(p.getCardNumber(), p.getCardExpiry(), p.getCardBin(), "FR"),
                new FraudResults("accepted"),
                new ThreeDSecureResults("05", "issuer", "Y", "2.2.0"));
        return new PaymentOutput(amount, acquired, p.getCapturedAmount(), refs(p), p.getMerchantParameters(), "card",
                iso(p.getPaymentCreatedAt()), iso(p.getStatusChangedAt()), card);
    }

    public OperationOutput operation(Payment p, Operation o) {
        PaymentStatusOutput so = new PaymentStatusOutput(null, null, null, null, o.getStatus().getCategory(), o.getStatusCode(),
                statusDate(o.getStatusChangedAt()));
        return new OperationOutput(o.getId(), new AmountOfMoney(o.getAmount(), o.getCurrency()), "card", refs(p),
                o.getStatus().name(), so, iso(o.getStatusChangedAt()));
    }

    public CaptureResponse capture(Payment p, Operation o) {
        return new CaptureResponse(o.getId(), o.getStatus().name(),
                new CaptureStatusOutput(o.getStatusCode(), o.getStatus().getCategory()),
                new CaptureOutput(new AmountOfMoney(o.getAmount(), o.getCurrency()), refs(p), "card"));
    }

    public RefundResponse refund(Payment p, Operation o) {
        List<APIError> errors = o.getStatus() == PaymentStatus.REJECTED
                ? List.of(Errors.declined("30171001", "REFUND_REFUSED", "Remboursement refusé par l'acquéreur (simulé)"))
                : null;
        String category = switch (o.getStatus()) {
            case REFUND_REQUESTED -> "PENDING_CONNECT_OR_3RD_PARTY";
            case REFUNDED -> "REFUNDED";
            default -> "UNSUCCESSFUL";
        };
        long totalRefunded = operations.findByPaymentIdAndTypeOrderBySeqAsc(p.getId(), OperationType.REFUND).stream()
                .filter(r -> r.getStatus() == PaymentStatus.REFUNDED || r.getStatus() == PaymentStatus.REFUND_REQUESTED)
                .mapToLong(Operation::getAmount).sum();
        return new RefundResponse(o.getId(), o.getStatus().name(),
                new OrderStatusOutput(errors, o.getStatus() == PaymentStatus.REFUND_REQUESTED, category, o.getStatusCode(),
                        statusDate(o.getStatusChangedAt())),
                new RefundOutput(new AmountOfMoney(o.getAmount(), o.getCurrency()), refs(p), "card",
                        new RefundCardMethodSpecificOutput(p.getCapturedAmount(), totalRefunded)));
    }
}
