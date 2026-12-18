package fr.mockworldline.api.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Objets JSON de l'API Worldline Direct v2, limités aux champs que le mock lit ou renvoie.
 * Les champs inconnus des requêtes sont ignorés (comme le ferait la plateforme pour des champs optionnels).
 */
public final class WorldlineModels {

    private WorldlineModels() {
    }

    // =====================================================================  requêtes

    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(name = "CreateHostedCheckoutRequest")
    public record CreateHostedCheckoutRequest(
            Order order,
            HostedCheckoutSpecificInput hostedCheckoutSpecificInput,
            CardPaymentMethodSpecificInput cardPaymentMethodSpecificInput,
            Feedbacks feedbacks) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Order(AmountOfMoney amountOfMoney, OrderReferences references, Customer customer) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AmountOfMoney(
            @Schema(description = "Montant en centimes", example = "1990") Long amount,
            @Schema(description = "Devise ISO 4217", example = "EUR") String currencyCode) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OrderReferences(
            @Schema(description = "Votre référence de commande (40 caractères max)", example = "CMD-2026-0001") String merchantReference,
            @Schema(description = "Données libres renvoyées telles quelles. Le mock y lit mock_scenario=... et mock_webhooks=...",
                    example = "mock_scenario=AUTO_PAID;mock_webhooks=DUPLICATE") String merchantParameters,
            String descriptor) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Customer(ContactDetails contactDetails, PersonalInformation personalInformation, String locale) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ContactDetails(String emailAddress) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PersonalInformation(PersonalName name) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PersonalName(String firstName, String surname) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record HostedCheckoutSpecificInput(
            @Schema(description = "URL de retour vers la boutique", example = "http://localhost:8080/commande/retour") String returnUrl,
            String locale,
            String variant,
            @Schema(description = "Durée de la session en minutes (1 à 1440, 180 par défaut)", example = "180") Integer sessionTimeout,
            Boolean showResultPage,
            Integer allowedNumberOfPaymentAttempts) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CardPaymentMethodSpecificInput(
            @Schema(description = "SALE (défaut), FINAL_AUTHORIZATION ou PRE_AUTHORIZATION", example = "SALE") String authorizationMode) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Feedbacks(
            @Schema(description = "Jusqu'à 5 URL de webhook pour ce paiement") List<String> webhooksUrls,
            @Schema(description = "Ancienne forme (une URL), dépréciée") String webhookUrl) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CapturePaymentRequest(
            @Schema(description = "Montant à capturer en centimes (défaut : tout le reste)", example = "1990") Long amount,
            @Schema(description = "Dernière capture : le reste de l'autorisation est libéré") Boolean isFinal) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CancelPaymentRequest(AmountOfMoney amountOfMoney, Boolean isFinal) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RefundRequest(
            @Schema(description = "Montant à rembourser (défaut : tout le remboursable)") AmountOfMoney amountOfMoney,
            String reason,
            String captureId) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SendTestRequest(@Schema(example = "http://localhost:8080/webhooks/worldline") String url) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ValidateCredentialsRequest(@Schema(example = "MOCK-WEBHOOK-KEY") String key,
            @Schema(example = "mock-webhook-secret") String secret) {
    }

    // =====================================================================  réponses

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CreateHostedCheckoutResponse(
            @JsonProperty("RETURNMAC") @Schema(description = "Ajouté à returnUrl au retour du client : comparez-le à celui stocké")
            String returnMac,
            String hostedCheckoutId,
            String merchantReference,
            String partialRedirectUrl,
            @Schema(description = "Page de paiement (servie par le mock) où rediriger le client") String redirectUrl) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record GetHostedCheckoutResponse(
            @Schema(description = "IN_PROGRESS, PAYMENT_CREATED ou CANCELLED_BY_CONSUMER") String status,
            CreatedPaymentOutput createdPaymentOutput) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CreatedPaymentOutput(PaymentResponse payment,
            @Schema(description = "SUCCESSFUL, REJECTED ou STATUS_UNKNOWN") String paymentStatusCategory) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaymentResponse(String id, String status, PaymentStatusOutput statusOutput, PaymentOutput paymentOutput,
            HostedCheckoutSpecificOutput hostedCheckoutSpecificOutput) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaymentDetailsResponse(String id, String status, PaymentStatusOutput statusOutput, PaymentOutput paymentOutput,
            HostedCheckoutSpecificOutput hostedCheckoutSpecificOutput, List<OperationOutput> operations) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaymentStatusOutput(List<APIError> errors, Boolean isAuthorized, Boolean isCancellable, Boolean isRefundable,
            String statusCategory, Integer statusCode,
            @Schema(description = "yyyyMMddHHmmss", example = "20261218143005") String statusCodeChangeDateTime) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaymentOutput(AmountOfMoney amountOfMoney, AmountOfMoney acquiredAmount, Long amountPaid,
            PaymentReferences references, String merchantParameters, String paymentMethod, String paymentCreationDate,
            String transactionDate, CardPaymentMethodSpecificOutput cardPaymentMethodSpecificOutput) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaymentReferences(String merchantReference, String merchantParameters) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CardPaymentMethodSpecificOutput(Integer paymentProductId, String authorisationCode, CardEssentials card,
            FraudResults fraudResults, ThreeDSecureResults threeDSecureResults) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CardEssentials(String cardNumber, String expiryDate, String bin, String countryCode) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record FraudResults(String fraudServiceResult) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ThreeDSecureResults(String eci, String liability, String authenticationStatus, String version) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record HostedCheckoutSpecificOutput(String hostedCheckoutId, String variant) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record OperationOutput(String id, AmountOfMoney amountOfMoney, String paymentMethod, PaymentReferences references,
            String status, PaymentStatusOutput statusOutput, String transactionDate) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CaptureResponse(String id, String status, CaptureStatusOutput statusOutput, CaptureOutput captureOutput) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CaptureStatusOutput(Integer statusCode, String statusCategory) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CaptureOutput(AmountOfMoney amountOfMoney, PaymentReferences references, String paymentMethod) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CapturesResponse(List<CaptureResponse> captures) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CancelPaymentResponse(PaymentResponse payment) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RefundResponse(String id, String status, OrderStatusOutput statusOutput, RefundOutput refundOutput) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record OrderStatusOutput(List<APIError> errors, Boolean isCancellable, String statusCategory, Integer statusCode,
            String statusCodeChangeDateTime) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RefundOutput(AmountOfMoney amountOfMoney, PaymentReferences references, String paymentMethod,
            RefundCardMethodSpecificOutput cardRefundMethodSpecificOutput) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RefundCardMethodSpecificOutput(Long totalAmountPaid, Long totalAmountRefunded) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RefundsResponse(List<RefundResponse> refunds) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ValidateCredentialsResponse(@Schema(description = "Valid ou Invalid") String result) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(description = "Erreur au format Worldline")
    public record APIError(String errorCode, String category, String code, Integer httpStatusCode, String id, String message,
            String propertyName, Boolean retriable) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(name = "ErrorResponse", description = "Corps de toutes les réponses d'erreur de /v2")
    public record ErrorResponse(String errorId, List<APIError> errors, Object refundResult) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(description = "Corps d'un webhook (POST JSON signé)")
    public record WebhooksEvent(String apiVersion, String id, String created, String merchantId, String type,
            PaymentResponse payment, RefundResponse refund) {
    }
}
