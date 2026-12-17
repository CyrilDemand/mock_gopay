package fr.mockgopay.service;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import fr.mockgopay.domain.NotificationMode;
import fr.mockgopay.domain.RefundResult;
import fr.mockgopay.domain.Scenario;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Paramètres modifiables à chaud. En PUT sur l'API de pilotage, seuls les champs non nuls sont appliqués.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "Paramètres du simulateur (PUT : seuls les champs fournis sont modifiés)")
public class MockSettings {

    @Schema(description = "Scénario appliqué si la requête n'a pas de mock_scenario")
    @JsonProperty("default_scenario")
    private Scenario defaultScenario;
    @Schema(description = "Délai (ms) avant exécution d'un scénario AUTO_*", example = "2000")
    @JsonProperty("auto_delay_ms")
    private Long autoDelayMs;
    @Schema(description = "Expiration (TIMEOUTED) d'un paiement non finalisé, en minutes. 0 = jamais", example = "60")
    @JsonProperty("payment_timeout_minutes")
    private Long paymentTimeoutMinutes;
    @Schema(description = "Rejeter (erreur 112) un paiement dont l'order_number existe déjà. GoPay réel : false")
    @JsonProperty("reject_duplicate_order_number")
    private Boolean rejectDuplicateOrderNumber;
    @Schema(description = "Fenêtre (s) de détection des remboursements en double", example = "120")
    @JsonProperty("duplicate_refund_window_seconds")
    private Long duplicateRefundWindowSeconds;
    @Schema(description = "Résultat des remboursements : FINISHED (synchrone), ACCEPTED (asynchrone), FAILED")
    @JsonProperty("refund_mode")
    private RefundResult refundMode;
    @Schema(description = "Délai (ms) de finalisation d'un remboursement ACCEPTED", example = "5000")
    @JsonProperty("async_refund_delay_ms")
    private Long asyncRefundDelayMs;
    @Schema(description = "Mode de notification si la requête n'a pas de mock_notification")
    @JsonProperty("default_notification_mode")
    private NotificationMode defaultNotificationMode;
    @Schema(description = "Remplace la notification_url de tous les paiements (vide = désactivé)")
    @JsonProperty("forced_notification_url")
    private String forcedNotificationUrl;
    @Schema(description = "Nombre d'exemplaires envoyés en mode DUPLICATE", example = "3")
    @JsonProperty("duplicate_count")
    private Integer duplicateCount;
    @Schema(description = "Retard (ms) en mode DELAYED", example = "30000")
    @JsonProperty("notification_delay_ms")
    private Long notificationDelayMs;
    @Schema(description = "Délais (s) entre tentatives si le marchand ne répond pas 2xx", example = "[10,30,60,300,900,1800]")
    @JsonProperty("retry_delays_seconds")
    private List<Long> retryDelaysSeconds;
    @Schema(description = "Nombre maximal de tentatives par notification", example = "7")
    @JsonProperty("max_attempts")
    private Integer maxAttempts;
    @Schema(description = "Notifier aussi le passage à PAYMENT_METHOD_CHOSEN")
    @JsonProperty("notify_payment_method_chosen")
    private Boolean notifyPaymentMethodChosen;
    @Schema(description = "N'accepter que les clients OAuth2 déclarés dans la configuration")
    @JsonProperty("strict_auth")
    private Boolean strictAuth;
    @Schema(description = "Code HTTP renvoyé par le récepteur de test /mock/echo/notify", example = "200")
    @JsonProperty("echo_response_status")
    private Integer echoResponseStatus;
    @Schema(description = "Temps de réponse (ms) du récepteur de test", example = "0")
    @JsonProperty("echo_response_delay_ms")
    private Long echoResponseDelayMs;

    public MockSettings copy() {
        MockSettings c = new MockSettings();
        c.merge(this);
        return c;
    }

    /** Applique les champs non nuls de {@code patch}. */
    public void merge(MockSettings patch) {
        if (patch.defaultScenario != null) defaultScenario = patch.defaultScenario;
        if (patch.autoDelayMs != null) autoDelayMs = Math.max(0, patch.autoDelayMs);
        if (patch.paymentTimeoutMinutes != null) paymentTimeoutMinutes = Math.max(0, patch.paymentTimeoutMinutes);
        if (patch.rejectDuplicateOrderNumber != null) rejectDuplicateOrderNumber = patch.rejectDuplicateOrderNumber;
        if (patch.duplicateRefundWindowSeconds != null) duplicateRefundWindowSeconds = Math.max(0, patch.duplicateRefundWindowSeconds);
        if (patch.refundMode != null) refundMode = patch.refundMode;
        if (patch.asyncRefundDelayMs != null) asyncRefundDelayMs = Math.max(0, patch.asyncRefundDelayMs);
        if (patch.defaultNotificationMode != null) defaultNotificationMode = patch.defaultNotificationMode;
        if (patch.forcedNotificationUrl != null) forcedNotificationUrl = patch.forcedNotificationUrl.trim();
        if (patch.duplicateCount != null) duplicateCount = Math.max(1, Math.min(50, patch.duplicateCount));
        if (patch.notificationDelayMs != null) notificationDelayMs = Math.max(0, patch.notificationDelayMs);
        if (patch.retryDelaysSeconds != null && !patch.retryDelaysSeconds.isEmpty()) retryDelaysSeconds = new ArrayList<>(patch.retryDelaysSeconds);
        if (patch.maxAttempts != null) maxAttempts = Math.max(1, Math.min(100, patch.maxAttempts));
        if (patch.notifyPaymentMethodChosen != null) notifyPaymentMethodChosen = patch.notifyPaymentMethodChosen;
        if (patch.strictAuth != null) strictAuth = patch.strictAuth;
        if (patch.echoResponseStatus != null) echoResponseStatus = patch.echoResponseStatus;
        if (patch.echoResponseDelayMs != null) echoResponseDelayMs = Math.max(0, patch.echoResponseDelayMs);
    }

    /** Pour les formulaires : délais de rejeu sous forme « 10,30,60 ». */
    public String getRetryDelaysText() {
        return retryDelaysSeconds == null ? "" : String.join(",", retryDelaysSeconds.stream().map(String::valueOf).toList());
    }

    public void setRetryDelaysText(String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        List<Long> list = new ArrayList<>();
        for (String s : text.split("[,;\\s]+")) {
            if (!s.isBlank()) {
                list.add(Math.max(0, Long.parseLong(s.trim())));
            }
        }
        retryDelaysSeconds = list;
    }

    public Scenario getDefaultScenario() { return defaultScenario; }
    public void setDefaultScenario(Scenario v) { this.defaultScenario = v; }
    public Long getAutoDelayMs() { return autoDelayMs; }
    public void setAutoDelayMs(Long v) { this.autoDelayMs = v; }
    public Long getPaymentTimeoutMinutes() { return paymentTimeoutMinutes; }
    public void setPaymentTimeoutMinutes(Long v) { this.paymentTimeoutMinutes = v; }
    public Boolean getRejectDuplicateOrderNumber() { return rejectDuplicateOrderNumber; }
    public void setRejectDuplicateOrderNumber(Boolean v) { this.rejectDuplicateOrderNumber = v; }
    public Long getDuplicateRefundWindowSeconds() { return duplicateRefundWindowSeconds; }
    public void setDuplicateRefundWindowSeconds(Long v) { this.duplicateRefundWindowSeconds = v; }
    public RefundResult getRefundMode() { return refundMode; }
    public void setRefundMode(RefundResult v) { this.refundMode = v; }
    public Long getAsyncRefundDelayMs() { return asyncRefundDelayMs; }
    public void setAsyncRefundDelayMs(Long v) { this.asyncRefundDelayMs = v; }
    public NotificationMode getDefaultNotificationMode() { return defaultNotificationMode; }
    public void setDefaultNotificationMode(NotificationMode v) { this.defaultNotificationMode = v; }
    public String getForcedNotificationUrl() { return forcedNotificationUrl; }
    public void setForcedNotificationUrl(String v) { this.forcedNotificationUrl = v; }
    public Integer getDuplicateCount() { return duplicateCount; }
    public void setDuplicateCount(Integer v) { this.duplicateCount = v; }
    public Long getNotificationDelayMs() { return notificationDelayMs; }
    public void setNotificationDelayMs(Long v) { this.notificationDelayMs = v; }
    public List<Long> getRetryDelaysSeconds() { return retryDelaysSeconds; }
    public void setRetryDelaysSeconds(List<Long> v) { this.retryDelaysSeconds = v; }
    public Integer getMaxAttempts() { return maxAttempts; }
    public void setMaxAttempts(Integer v) { this.maxAttempts = v; }
    public Boolean getNotifyPaymentMethodChosen() { return notifyPaymentMethodChosen; }
    public void setNotifyPaymentMethodChosen(Boolean v) { this.notifyPaymentMethodChosen = v; }
    public Boolean getStrictAuth() { return strictAuth; }
    public void setStrictAuth(Boolean v) { this.strictAuth = v; }
    public Integer getEchoResponseStatus() { return echoResponseStatus; }
    public void setEchoResponseStatus(Integer v) { this.echoResponseStatus = v; }
    public Long getEchoResponseDelayMs() { return echoResponseDelayMs; }
    public void setEchoResponseDelayMs(Long v) { this.echoResponseDelayMs = v; }
}
