package fr.mockworldline.config;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

import fr.mockworldline.domain.AuthMode;
import fr.mockworldline.domain.CaptureMode;
import fr.mockworldline.domain.RefundMode;
import fr.mockworldline.domain.Scenario;
import fr.mockworldline.domain.WebhookMode;

/**
 * Configuration du simulateur (préfixe {@code mock}). Les valeurs servent de valeurs initiales :
 * la plupart sont ensuite modifiables à chaud depuis l'interface ou l'API de pilotage.
 */
@ConfigurationProperties(prefix = "mock")
public class MockProperties {

    /** URL publique du mock utilisée pour construire redirectUrl. Vide = déduite de la requête entrante. */
    private String publicBaseUrl = "";
    private Auth auth = new Auth();
    /** Groupes de marchands : clés API et webhook partagées par leurs PSPID. */
    private List<Group> groups = new ArrayList<>(List.of(new Group()));
    /** Marchands (PSPID). Créés au démarrage s'ils n'existent pas encore, puis modifiables à chaud. */
    private List<MerchantConfig> merchants = new ArrayList<>(List.of(new MerchantConfig()));
    private Payment payment = new Payment();
    private Webhooks webhooks = new Webhooks();

    public String getPublicBaseUrl() { return publicBaseUrl; }
    public void setPublicBaseUrl(String publicBaseUrl) { this.publicBaseUrl = publicBaseUrl; }
    public Auth getAuth() { return auth; }
    public void setAuth(Auth auth) { this.auth = auth; }
    public List<Group> getGroups() { return groups; }
    public void setGroups(List<Group> groups) { this.groups = groups; }
    public List<MerchantConfig> getMerchants() { return merchants; }
    public void setMerchants(List<MerchantConfig> merchants) { this.merchants = merchants; }
    public Payment getPayment() { return payment; }
    public void setPayment(Payment payment) { this.payment = payment; }
    public Webhooks getWebhooks() { return webhooks; }
    public void setWebhooks(Webhooks webhooks) { this.webhooks = webhooks; }

    public static class Auth {
        /** PERMISSIVE : toute clé acceptée. STRICT : clé, signature et PSPID vérifiés comme chez Worldline. */
        private AuthMode mode = AuthMode.PERMISSIVE;
        /** Écart toléré entre l'en-tête Date de la requête et l'horloge du mock (mode strict). */
        private Duration maxClockSkew = Duration.ofMinutes(15);

        public AuthMode getMode() { return mode; }
        public void setMode(AuthMode mode) { this.mode = mode; }
        public Duration getMaxClockSkew() { return maxClockSkew; }
        public void setMaxClockSkew(Duration maxClockSkew) { this.maxClockSkew = maxClockSkew; }
    }

    public static class Group {
        private String id = "groupe-local";
        private String name = "Groupe de marchands local";
        private String apiKeyId = "MOCK-API-KEY";
        private String apiSecret = "mock-api-secret";
        private String webhookKeyId = "MOCK-WEBHOOK-KEY";
        private String webhookSecret = "mock-webhook-secret";
        private List<String> webhookUrls = new ArrayList<>();

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getApiKeyId() { return apiKeyId; }
        public void setApiKeyId(String apiKeyId) { this.apiKeyId = apiKeyId; }
        public String getApiSecret() { return apiSecret; }
        public void setApiSecret(String apiSecret) { this.apiSecret = apiSecret; }
        public String getWebhookKeyId() { return webhookKeyId; }
        public void setWebhookKeyId(String webhookKeyId) { this.webhookKeyId = webhookKeyId; }
        public String getWebhookSecret() { return webhookSecret; }
        public void setWebhookSecret(String webhookSecret) { this.webhookSecret = webhookSecret; }
        public List<String> getWebhookUrls() { return webhookUrls; }
        public void setWebhookUrls(List<String> webhookUrls) { this.webhookUrls = webhookUrls; }
    }

    public static class MerchantConfig {
        private String pspid = "BoutiqueLocal1";
        private String name = "Boutique locale 1";
        /** Groupe de marchands dont le PSPID utilise les clés (si le PSPID n'a pas les siennes). */
        private String group;
        private String apiKeyId;
        private String apiSecret;
        private String webhookKeyId;
        private String webhookSecret;
        private List<String> webhookUrls = new ArrayList<>();

        public String getPspid() { return pspid; }
        public void setPspid(String pspid) { this.pspid = pspid; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getGroup() { return group; }
        public void setGroup(String group) { this.group = group; }
        public String getApiKeyId() { return apiKeyId; }
        public void setApiKeyId(String apiKeyId) { this.apiKeyId = apiKeyId; }
        public String getApiSecret() { return apiSecret; }
        public void setApiSecret(String apiSecret) { this.apiSecret = apiSecret; }
        public String getWebhookKeyId() { return webhookKeyId; }
        public void setWebhookKeyId(String webhookKeyId) { this.webhookKeyId = webhookKeyId; }
        public String getWebhookSecret() { return webhookSecret; }
        public void setWebhookSecret(String webhookSecret) { this.webhookSecret = webhookSecret; }
        public List<String> getWebhookUrls() { return webhookUrls; }
        public void setWebhookUrls(List<String> webhookUrls) { this.webhookUrls = webhookUrls; }
    }

    public static class Payment {
        private Scenario defaultScenario = Scenario.MANUAL;
        /** Délai avant l'action automatique d'un scénario AUTO_*. */
        private Duration autoDelay = Duration.ofSeconds(2);
        /** Durée de session hosted checkout si la requête n'envoie pas sessionTimeout (Worldline : 180 min). */
        private Duration sessionTimeout = Duration.ofMinutes(180);
        private CaptureMode captureMode = CaptureMode.ASYNC;
        private Duration captureDelay = Duration.ofSeconds(5);
        private RefundMode refundMode = RefundMode.ASYNC;
        private Duration refundDelay = Duration.ofSeconds(5);
        /** Deux remboursements identiques sans clé d'idempotence dans cette fenêtre sont signalés comme doublons probables. */
        private Duration duplicateRefundWindow = Duration.ofMinutes(2);

        public Scenario getDefaultScenario() { return defaultScenario; }
        public void setDefaultScenario(Scenario defaultScenario) { this.defaultScenario = defaultScenario; }
        public Duration getAutoDelay() { return autoDelay; }
        public void setAutoDelay(Duration autoDelay) { this.autoDelay = autoDelay; }
        public Duration getSessionTimeout() { return sessionTimeout; }
        public void setSessionTimeout(Duration sessionTimeout) { this.sessionTimeout = sessionTimeout; }
        public CaptureMode getCaptureMode() { return captureMode; }
        public void setCaptureMode(CaptureMode captureMode) { this.captureMode = captureMode; }
        public Duration getCaptureDelay() { return captureDelay; }
        public void setCaptureDelay(Duration captureDelay) { this.captureDelay = captureDelay; }
        public RefundMode getRefundMode() { return refundMode; }
        public void setRefundMode(RefundMode refundMode) { this.refundMode = refundMode; }
        public Duration getRefundDelay() { return refundDelay; }
        public void setRefundDelay(Duration refundDelay) { this.refundDelay = refundDelay; }
        public Duration getDuplicateRefundWindow() { return duplicateRefundWindow; }
        public void setDuplicateRefundWindow(Duration d) { this.duplicateRefundWindow = d; }
    }

    public static class Webhooks {
        private WebhookMode defaultMode = WebhookMode.NORMAL;
        /** Si renseignée, tous les webhooks partent vers cette URL (ex. l'URL locale de l'application marchande). */
        private String forcedUrl = "";
        private int duplicateCount = 3;
        private Duration delay = Duration.ofSeconds(30);
        /** Délais entre deux tentatives (Worldline : 10 min, 1 h, 2 h, 8 h, 24 h ; raccourcis pour le local). */
        private List<Duration> retryDelays = new ArrayList<>(List.of(
                Duration.ofSeconds(10), Duration.ofMinutes(1), Duration.ofMinutes(2), Duration.ofMinutes(8), Duration.ofMinutes(24)));
        /** Nombre maximal de tentatives (première comprise). */
        private int maxAttempts = 6;
        private Duration connectTimeout = Duration.ofSeconds(3);
        private Duration readTimeout = Duration.ofSeconds(10);

        public WebhookMode getDefaultMode() { return defaultMode; }
        public void setDefaultMode(WebhookMode defaultMode) { this.defaultMode = defaultMode; }
        public String getForcedUrl() { return forcedUrl; }
        public void setForcedUrl(String forcedUrl) { this.forcedUrl = forcedUrl; }
        public int getDuplicateCount() { return duplicateCount; }
        public void setDuplicateCount(int duplicateCount) { this.duplicateCount = duplicateCount; }
        public Duration getDelay() { return delay; }
        public void setDelay(Duration delay) { this.delay = delay; }
        public List<Duration> getRetryDelays() { return retryDelays; }
        public void setRetryDelays(List<Duration> retryDelays) { this.retryDelays = retryDelays; }
        public int getMaxAttempts() { return maxAttempts; }
        public void setMaxAttempts(int maxAttempts) { this.maxAttempts = maxAttempts; }
        public Duration getConnectTimeout() { return connectTimeout; }
        public void setConnectTimeout(Duration connectTimeout) { this.connectTimeout = connectTimeout; }
        public Duration getReadTimeout() { return readTimeout; }
        public void setReadTimeout(Duration readTimeout) { this.readTimeout = readTimeout; }
    }
}
