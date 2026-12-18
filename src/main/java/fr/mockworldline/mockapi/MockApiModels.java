package fr.mockworldline.mockapi;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

import fr.mockworldline.domain.Operation;
import fr.mockworldline.domain.Payment;
import fr.mockworldline.domain.PaymentEvent;
import fr.mockworldline.domain.WebhookDelivery;
import fr.mockworldline.domain.WebhookMode;
import fr.mockworldline.service.PaymentService.CustomerAction;
import io.swagger.v3.oas.annotations.media.Schema;

/** Objets de l'API de pilotage /mock/api. */
public final class MockApiModels {

    private MockApiModels() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @Schema(description = "Action du client sur la page de paiement")
    public record CustomerActionRequest(
            @Schema(description = "PAY, DECLINE, CANCEL ou EXPIRE", example = "PAY") CustomerAction action,
            @Schema(description = "Carte de test (défaut 4111 1111 1111 1111 ; …0002 = refus fonds insuffisants)", example = "4111111111111111")
            String cardNumber,
            @Schema(description = "MM/AA", example = "12/30") String expiryDate,
            String holder) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CustomerActionResponse(String hostedCheckoutId, String checkoutStatus, String paymentId, String status,
            Integer statusCode,
            @Schema(description = "Où la page de paiement renvoie le navigateur : returnUrl?RETURNMAC=...&hostedCheckoutId=...")
            String redirectUrl) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GroupInput(
            @Schema(example = "groupe-local") String id,
            @Schema(example = "Groupe de marchands local") String name,
            @Schema(example = "MOCK-API-KEY") String apiKeyId,
            @Schema(example = "mock-api-secret") String apiSecret,
            @Schema(example = "MOCK-WEBHOOK-KEY") String webhookKeyId,
            @Schema(example = "mock-webhook-secret") String webhookSecret,
            @Schema(example = "[\"http://localhost:8080/webhooks/worldline\"]") List<String> webhookUrls) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record MerchantInput(
            @Schema(example = "BoutiqueLocal2") String pspid,
            @Schema(example = "Boutique locale 2") String name,
            @Schema(description = "Groupe de marchands dont il utilise les clés", example = "groupe-local") String groupId,
            @Schema(description = "Clé API propre (optionnelle)") String apiKeyId,
            String apiSecret,
            @Schema(description = "Clé webhook propre (optionnelle)") String webhookKeyId,
            String webhookSecret,
            List<String> webhookUrls) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SendWebhookRequest(
            @Schema(description = "Mode d'envoi (défaut : celui du paiement)") WebhookMode mode,
            @Schema(description = "URL (défaut : celles du paiement)") String url) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ResendRequest(@Schema(description = "Autre URL de destination (optionnel)") String url) {
    }

    public record PaymentDetail(Payment payment, String returnUrlWithMac, List<Operation> operations, List<WebhookDelivery> webhooks,
            List<PaymentEvent> events) {
    }

    public record Message(String message) {
    }
}
