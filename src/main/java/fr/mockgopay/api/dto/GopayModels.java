package fr.mockgopay.api.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Modèles JSON de l'API REST GoPay (noms de champs en snake_case, comme l'API réelle).
 */
public final class GopayModels {

    private GopayModels() {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(description = "Requête de création de paiement (POST /api/payments/payment)")
    public record CreatePaymentRequest(
            Payer payer,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Target target,
            @Schema(description = "Montant en plus petite unité monétaire (centimes)", example = "1990", requiredMode = Schema.RequiredMode.REQUIRED) Long amount,
            @Schema(example = "EUR", requiredMode = Schema.RequiredMode.REQUIRED) String currency,
            @Schema(description = "Référence de commande du marchand. GoPay NE garantit PAS son unicité.", example = "CMD-2026-0001", requiredMode = Schema.RequiredMode.REQUIRED)
            @JsonProperty("order_number") String orderNumber,
            @Schema(example = "Adhésion annuelle") @JsonProperty("order_description") String orderDescription,
            List<Item> items,
            @Schema(description = "true = paiement préautorisé (AUTHORIZED puis capture ou annulation)") Boolean preauthorization,
            Recurrence recurrence,
            @Schema(description = "Paramètres libres. Le mock lit « mock_scenario » et « mock_notification ».")
            @JsonProperty("additional_params") List<AdditionalParam> additionalParams,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Callback callback,
            @Schema(example = "FR") String lang) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Payer(
            @Schema(example = "[\"PAYMENT_CARD\",\"BANK_ACCOUNT\"]") @JsonProperty("allowed_payment_instruments") List<String> allowedPaymentInstruments,
            @Schema(example = "PAYMENT_CARD") @JsonProperty("default_payment_instrument") String defaultPaymentInstrument,
            @JsonProperty("allowed_swifts") List<String> allowedSwifts,
            @JsonProperty("default_swift") String defaultSwift,
            Contact contact,
            @JsonProperty("payment_card") PaymentCard paymentCard,
            @JsonProperty("bank_account") BankAccount bankAccount) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Contact(
            @Schema(example = "Marianne") @JsonProperty("first_name") String firstName,
            @Schema(example = "Dupont") @JsonProperty("last_name") String lastName,
            @Schema(example = "marianne.dupont@example.org") String email,
            @JsonProperty("phone_number") String phoneNumber,
            String city,
            String street,
            @JsonProperty("postal_code") String postalCode,
            @Schema(example = "FRA") @JsonProperty("country_code") String countryCode) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaymentCard(
            @JsonProperty("card_number") String cardNumber,
            @JsonProperty("card_expiration") String cardExpiration,
            @JsonProperty("card_brand") String cardBrand,
            @JsonProperty("card_issuer_country") String cardIssuerCountry,
            @JsonProperty("card_issuer_bank") String cardIssuerBank) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record BankAccount(
            String iban,
            String bic,
            @JsonProperty("account_name") String accountName) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Target(
            @Schema(example = "ACCOUNT") String type,
            @Schema(example = "8123456789") Long goid) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Item(
            @Schema(example = "ITEM") String type,
            @Schema(example = "Adhésion") String name,
            @Schema(example = "1990") Long amount,
            @Schema(example = "1") Integer count,
            @Schema(example = "20") @JsonProperty("vat_rate") String vatRate,
            String ean,
            @JsonProperty("product_url") String productUrl) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Recurrence(
            @Schema(example = "ON_DEMAND", description = "DAY, WEEK, MONTH ou ON_DEMAND") @JsonProperty("recurrence_cycle") String recurrenceCycle,
            @JsonProperty("recurrence_period") Integer recurrencePeriod,
            @Schema(example = "2030-12-31") @JsonProperty("recurrence_date_to") String recurrenceDateTo,
            @Schema(accessMode = Schema.AccessMode.READ_ONLY, example = "STARTED") @JsonProperty("recurrence_state") String recurrenceState) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AdditionalParam(
            @Schema(example = "mock_scenario") String name,
            @Schema(example = "AUTO_PAID") String value) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Callback(
            @Schema(example = "http://localhost:8080/paiement/retour") @JsonProperty("return_url") String returnUrl,
            @Schema(example = "http://localhost:8080/api/gopay/notification") @JsonProperty("notification_url") String notificationUrl) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Preauthorization(Boolean requested, String state) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(description = "Paiement tel que renvoyé par GoPay (création et consultation d'état)")
    public record PaymentResponse(
            @Schema(example = "3000000001") Long id,
            @JsonProperty("parent_id") Long parentId,
            @JsonProperty("order_number") String orderNumber,
            @Schema(example = "CREATED") String state,
            @Schema(example = "_101") @JsonProperty("sub_state") String subState,
            Long amount,
            String currency,
            @JsonProperty("payment_instrument") String paymentInstrument,
            Payer payer,
            Target target,
            Recurrence recurrence,
            Preauthorization preauthorization,
            @JsonProperty("additional_params") List<AdditionalParam> additionalParams,
            String lang,
            @Schema(example = "http://localhost:8089/gw/v3/3f1c...") @JsonProperty("gw_url") String gwUrl) {
    }

    @Schema(description = "Jeton OAuth2")
    public record TokenResponse(
            @Schema(example = "bearer") @JsonProperty("token_type") String tokenType,
            @JsonProperty("access_token") String accessToken,
            @Schema(example = "1800") @JsonProperty("expires_in") long expiresIn) {
    }

    @Schema(description = "Résultat d'une opération (remboursement, capture, annulation...)")
    public record OperationResult(
            @Schema(example = "3000000001") Long id,
            @Schema(example = "FINISHED", description = "ACCEPTED, FINISHED ou FAILED") String result) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(description = "Capture (totale ou partielle) d'un paiement préautorisé. Corps optionnel.")
    public record CaptureRequest(Long amount, List<Item> items) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(description = "Création d'un paiement récurrent « à la demande » à partir du paiement parent")
    public record CreateRecurrenceRequest(
            Long amount,
            String currency,
            @JsonProperty("order_number") String orderNumber,
            @JsonProperty("order_description") String orderDescription,
            List<Item> items,
            @JsonProperty("additional_params") List<AdditionalParam> additionalParams) {
    }

    @Schema(description = "Ligne de l'historique des remboursements")
    public record RefundHistoryItem(
            Long id,
            Long amount,
            @Schema(example = "FINISHED") String state,
            @Schema(example = "2026-12-17T10:15:30Z") String date) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(description = "Erreur au format GoPay")
    public record GopayError(
            @Schema(description = "G = globale, F = liée à un champ", example = "F") String scope,
            @Schema(example = "amount") String field,
            @Schema(example = "110") @JsonProperty("error_code") int errorCode,
            @Schema(example = "MANDATORY") @JsonProperty("error_name") String errorName,
            String message,
            String description) {
    }

    @Schema(description = "Corps d'erreur au format GoPay")
    public record GopayErrorResponse(
            @Schema(example = "2026-12-17T10:15:30.000+0100") @JsonProperty("date_issued") String dateIssued,
            List<GopayError> errors) {
    }
}
