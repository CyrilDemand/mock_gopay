package fr.mockgopay.mockapi;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import fr.mockgopay.api.dto.GopayModels.PaymentResponse;
import fr.mockgopay.domain.DeliveryStatus;
import fr.mockgopay.domain.NotificationDelivery;
import fr.mockgopay.domain.NotificationMode;
import fr.mockgopay.domain.Payment;
import fr.mockgopay.domain.PaymentEvent;
import fr.mockgopay.domain.PaymentState;
import fr.mockgopay.domain.Refund;
import fr.mockgopay.domain.Scenario;
import io.swagger.v3.oas.annotations.media.Schema;

/** Modèles de l'API de pilotage du mock (/mock/api). */
public final class MockApiModels {

    private MockApiModels() {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaymentSummary(
            Long id,
            @JsonProperty("parent_id") Long parentId,
            @JsonProperty("order_number") String orderNumber,
            Long goid,
            PaymentState state,
            @JsonProperty("sub_state") String subState,
            Long amount,
            @JsonProperty("refunded_amount") Long refundedAmount,
            String currency,
            Scenario scenario,
            @JsonProperty("notification_mode") NotificationMode notificationMode,
            @JsonProperty("created_at") Instant createdAt,
            @JsonProperty("updated_at") Instant updatedAt,
            @Schema(description = "true si d'autres paiements partagent cet order_number") @JsonProperty("duplicate_order_number") boolean duplicateOrderNumber) {

        public static PaymentSummary of(Payment p, boolean duplicate) {
            return new PaymentSummary(p.getId(), p.getParentId(), p.getOrderNumber(), p.getGoid(), p.getState(), p.getSubState(),
                    p.getAmount(), p.getRefundedAmount(), p.getCurrency(), p.getScenario(), p.getNotificationMode(),
                    p.getCreatedAt(), p.getUpdatedAt(), duplicate);
        }
    }

    @Schema(description = "Boutique GoPay : un GoID et les identifiants API qui y donnent accès")
    public record ShopView(
            @Schema(example = "8123456789") Long goid,
            @Schema(example = "Boutique principale") String name,
            @Schema(example = "1234567890") @JsonProperty("client_id") String clientId,
            @Schema(example = "mock-secret") @JsonProperty("client_secret") String clientSecret,
            @JsonProperty("created_at") Instant createdAt) {

        public static ShopView of(fr.mockgopay.domain.Shop s) {
            return new ShopView(s.getGoid(), s.getName(), s.getClientId(), s.getClientSecret(), s.getCreatedAt());
        }
    }

    @Schema(description = "Création ou modification d'une boutique. Un client_id n'a qu'un secret : "
            + "le secret donné est appliqué à toutes les boutiques de ce client_id.")
    public record ShopRequest(
            @Schema(example = "Boutique B", requiredMode = Schema.RequiredMode.REQUIRED) String name,
            @Schema(example = "2222222222", requiredMode = Schema.RequiredMode.REQUIRED) @JsonProperty("client_id") String clientId,
            @Schema(example = "secret-b", requiredMode = Schema.RequiredMode.REQUIRED) @JsonProperty("client_secret") String clientSecret) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RefundView(Long id, Long amount, String result, @JsonProperty("possible_duplicate") boolean possibleDuplicate,
            @JsonProperty("failure_reason") String failureReason, @JsonProperty("created_at") Instant createdAt,
            @JsonProperty("finished_at") Instant finishedAt) {

        public static RefundView of(Refund r) {
            return new RefundView(r.getId(), r.getAmount(), r.getResult().name(), r.isPossibleDuplicate(), r.getFailureReason(),
                    r.getCreatedAt(), r.getFinishedAt());
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record DeliveryView(Long id, @JsonProperty("payment_id") Long paymentId, String url,
            @JsonProperty("state_at_trigger") PaymentState stateAtTrigger, String reason, DeliveryStatus status,
            int attempts, @JsonProperty("max_attempts") int maxAttempts, @JsonProperty("copy_index") int copyIndex,
            @JsonProperty("copy_count") int copyCount, @JsonProperty("created_at") Instant createdAt,
            @JsonProperty("next_attempt_at") Instant nextAttemptAt, @JsonProperty("delivered_at") Instant deliveredAt,
            @JsonProperty("last_http_status") Integer lastHttpStatus, @JsonProperty("last_duration_ms") Long lastDurationMs,
            @JsonProperty("last_error") String lastError) {

        public static DeliveryView of(NotificationDelivery d) {
            return new DeliveryView(d.getId(), d.getPaymentId(), d.getUrl(), d.getStateAtTrigger(), d.getReason(), d.getStatus(),
                    d.getAttempts(), d.getMaxAttempts(), d.getCopyIndex(), d.getCopyCount(), d.getCreatedAt(), d.getNextAttemptAt(),
                    d.getDeliveredAt(), d.getLastHttpStatus(), d.getLastDurationMs(), d.getLastError());
        }
    }

    public record EventView(Instant at, String source, String level, String message) {

        public static EventView of(PaymentEvent e) {
            return new EventView(e.getAt(), e.getSource().name(), e.getLevel().name(), e.getMessage());
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(description = "Vue complète d'un paiement : réponse GoPay + informations internes du mock")
    public record PaymentDetail(
            @Schema(description = "Exactement ce que renvoie GET /api/payments/payment/{id}") PaymentResponse payment,
            Scenario scenario,
            @JsonProperty("notification_mode") NotificationMode notificationMode,
            @JsonProperty("refunded_amount") long refundedAmount,
            @JsonProperty("scheduled_action") String scheduledAction,
            @JsonProperty("scheduled_at") Instant scheduledAt,
            @JsonProperty("expires_at") Instant expiresAt,
            @JsonProperty("same_order_number_ids") List<Long> sameOrderNumberIds,
            @JsonProperty("child_payment_ids") List<Long> childPaymentIds,
            List<RefundView> refunds,
            List<DeliveryView> notifications,
            List<EventView> events) {
    }

    @Schema(description = "Forçage d'état (aucun contrôle de cohérence : permet les transitions « impossibles »)")
    public record ForceStateRequest(
            @Schema(example = "PAID", requiredMode = Schema.RequiredMode.REQUIRED) PaymentState state,
            @Schema(example = "_3001") @JsonProperty("sub_state") String subState,
            @Schema(example = "PAYMENT_CARD") @JsonProperty("payment_instrument") String paymentInstrument,
            @Schema(description = "Envoyer la notification (défaut true)", example = "true") @JsonProperty("notify") Boolean sendNotification) {
    }

    public enum PayerAction { PAY, DECLINE, BANK_TRANSFER_PENDING, CANCEL, TIMEOUT }

    @Schema(description = "Action du payeur, comme sur la passerelle (respecte les règles : seulement si le paiement est en attente)")
    public record PayerActionRequest(
            @Schema(example = "PAY", requiredMode = Schema.RequiredMode.REQUIRED) PayerAction action,
            @Schema(example = "PAYMENT_CARD") @JsonProperty("payment_instrument") String paymentInstrument,
            @Schema(description = "Pour DECLINE : _5006, _5002, _5005, _5007, _5009, _5017, _5003", example = "_5006") @JsonProperty("sub_state") String subState) {
    }

    public record ResendRequest(
            @Schema(description = "Nombre d'exemplaires identiques", example = "1") Integer count,
            @Schema(description = "Retard avant envoi (ms)", example = "0") @JsonProperty("delay_ms") Long delayMs) {
    }

    public record AmountRequest(@Schema(example = "500") Long amount) {
    }

    public record Message(String message) {
    }
}
