package fr.mockworldline.service;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

import fr.mockworldline.domain.AuthMode;
import fr.mockworldline.domain.CaptureMode;
import fr.mockworldline.domain.RefundMode;
import fr.mockworldline.domain.Scenario;
import fr.mockworldline.domain.WebhookMode;
import io.swagger.v3.oas.annotations.media.Schema;

/** Paramètres modifiables à chaud. En PATCH sur l'API de pilotage, seuls les champs fournis sont modifiés. */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "Paramètres du simulateur (PATCH : seuls les champs fournis sont modifiés)")
public class MockSettings {

    @Schema(description = "PERMISSIVE : toute clé API acceptée, PSPID inconnus créés à la volée. STRICT : vérification comme Worldline")
    private AuthMode authMode;
    @Schema(description = "Scénario appliqué si merchantParameters ne contient pas mock_scenario")
    private Scenario defaultScenario;
    @Schema(description = "Délai (ms) avant l'action d'un scénario AUTO_*", example = "2000")
    private Long autoDelayMs;
    @Schema(description = "Durée (min) d'une session hosted checkout si la requête n'envoie pas sessionTimeout", example = "180")
    private Long sessionTimeoutMinutes;
    @Schema(description = "ASYNC : CAPTURE_REQUESTED puis CAPTURED ; IMMEDIATE : CAPTURED tout de suite")
    private CaptureMode captureMode;
    @Schema(description = "Délai (ms) entre CAPTURE_REQUESTED et CAPTURED en mode ASYNC", example = "5000")
    private Long captureDelayMs;
    @Schema(description = "ASYNC : REFUND_REQUESTED puis REFUNDED ; IMMEDIATE ; REJECTED (DeclinedRefundException)")
    private RefundMode refundMode;
    @Schema(description = "Délai (ms) entre REFUND_REQUESTED et REFUNDED en mode ASYNC", example = "5000")
    private Long refundDelayMs;
    @Schema(description = "Fenêtre (s) de détection des remboursements identiques sans clé d'idempotence", example = "120")
    private Long duplicateRefundWindowSeconds;
    @Schema(description = "Mode des webhooks si merchantParameters ne contient pas mock_webhooks")
    private WebhookMode webhookMode;
    @Schema(description = "Si renseignée, remplace l'URL de tous les webhooks (vide = désactivé)")
    private String forcedWebhookUrl;
    @Schema(description = "Nombre d'exemplaires envoyés en mode DUPLICATE", example = "3")
    private Integer duplicateCount;
    @Schema(description = "Retard (ms) en mode DELAYED", example = "30000")
    private Long webhookDelayMs;
    @Schema(description = "Délais (s) entre deux tentatives si le marchand ne répond pas 2xx", example = "[10,60,120,480,1440]")
    private List<Long> webhookRetryDelaysSeconds;
    @Schema(description = "Nombre maximal de tentatives par webhook (première comprise)", example = "6")
    private Integer webhookMaxAttempts;
    @Schema(description = "Code HTTP renvoyé par le récepteur de test /mock/echo/webhook", example = "200")
    private Integer echoResponseStatus;
    @Schema(description = "Temps de réponse (ms) du récepteur de test", example = "0")
    private Long echoResponseDelayMs;

    public AuthMode getAuthMode() { return authMode; }
    public void setAuthMode(AuthMode authMode) { this.authMode = authMode; }
    public Scenario getDefaultScenario() { return defaultScenario; }
    public void setDefaultScenario(Scenario defaultScenario) { this.defaultScenario = defaultScenario; }
    public Long getAutoDelayMs() { return autoDelayMs; }
    public void setAutoDelayMs(Long autoDelayMs) { this.autoDelayMs = autoDelayMs; }
    public Long getSessionTimeoutMinutes() { return sessionTimeoutMinutes; }
    public void setSessionTimeoutMinutes(Long sessionTimeoutMinutes) { this.sessionTimeoutMinutes = sessionTimeoutMinutes; }
    public CaptureMode getCaptureMode() { return captureMode; }
    public void setCaptureMode(CaptureMode captureMode) { this.captureMode = captureMode; }
    public Long getCaptureDelayMs() { return captureDelayMs; }
    public void setCaptureDelayMs(Long captureDelayMs) { this.captureDelayMs = captureDelayMs; }
    public RefundMode getRefundMode() { return refundMode; }
    public void setRefundMode(RefundMode refundMode) { this.refundMode = refundMode; }
    public Long getRefundDelayMs() { return refundDelayMs; }
    public void setRefundDelayMs(Long refundDelayMs) { this.refundDelayMs = refundDelayMs; }
    public Long getDuplicateRefundWindowSeconds() { return duplicateRefundWindowSeconds; }
    public void setDuplicateRefundWindowSeconds(Long v) { this.duplicateRefundWindowSeconds = v; }
    public WebhookMode getWebhookMode() { return webhookMode; }
    public void setWebhookMode(WebhookMode webhookMode) { this.webhookMode = webhookMode; }
    public String getForcedWebhookUrl() { return forcedWebhookUrl; }
    public void setForcedWebhookUrl(String forcedWebhookUrl) { this.forcedWebhookUrl = forcedWebhookUrl; }
    public Integer getDuplicateCount() { return duplicateCount; }
    public void setDuplicateCount(Integer duplicateCount) { this.duplicateCount = duplicateCount; }
    public Long getWebhookDelayMs() { return webhookDelayMs; }
    public void setWebhookDelayMs(Long webhookDelayMs) { this.webhookDelayMs = webhookDelayMs; }
    public List<Long> getWebhookRetryDelaysSeconds() { return webhookRetryDelaysSeconds; }
    public void setWebhookRetryDelaysSeconds(List<Long> v) { this.webhookRetryDelaysSeconds = v; }
    public Integer getWebhookMaxAttempts() { return webhookMaxAttempts; }
    public void setWebhookMaxAttempts(Integer webhookMaxAttempts) { this.webhookMaxAttempts = webhookMaxAttempts; }
    public Integer getEchoResponseStatus() { return echoResponseStatus; }
    public void setEchoResponseStatus(Integer echoResponseStatus) { this.echoResponseStatus = echoResponseStatus; }
    public Long getEchoResponseDelayMs() { return echoResponseDelayMs; }
    public void setEchoResponseDelayMs(Long echoResponseDelayMs) { this.echoResponseDelayMs = echoResponseDelayMs; }
}
