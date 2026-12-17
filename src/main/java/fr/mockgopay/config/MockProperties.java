package fr.mockgopay.config;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration du simulateur (préfixe {@code mock}). Les valeurs servent de valeurs initiales :
 * la plupart sont ensuite modifiables à chaud depuis l'interface ou l'API de pilotage.
 */
@ConfigurationProperties(prefix = "mock")
public class MockProperties {

    /** URL publique du mock utilisée pour construire gw_url. Vide = déduite de la requête entrante. */
    private String publicBaseUrl = "";

    /** Boutiques (GoID) et leurs identifiants API. Créées au démarrage si leur GoID n'existe pas encore. */
    private List<Shop> shops = new ArrayList<>(List.of(new Shop()));
    private Auth auth = new Auth();
    private Payment payment = new Payment();
    private Notifications notifications = new Notifications();

    public String getPublicBaseUrl() { return publicBaseUrl; }
    public void setPublicBaseUrl(String publicBaseUrl) { this.publicBaseUrl = publicBaseUrl; }
    public List<Shop> getShops() { return shops; }
    public void setShops(List<Shop> shops) { this.shops = shops; }
    public Auth getAuth() { return auth; }
    public void setAuth(Auth auth) { this.auth = auth; }
    public Payment getPayment() { return payment; }
    public void setPayment(Payment payment) { this.payment = payment; }
    public Notifications getNotifications() { return notifications; }
    public void setNotifications(Notifications notifications) { this.notifications = notifications; }

    public static class Auth {
        /** true : seuls les clients déclarés sont acceptés. false : tout couple client_id/secret est accepté. */
        private boolean strict = true;
        /** Durée de vie des jetons OAuth2 (GoPay : 30 minutes). */
        private Duration tokenTtl = Duration.ofMinutes(30);
        /** Ancienne syntaxe (un client et ses GoID), toujours acceptée : préférer {@code mock.shops}. */
        private List<Client> clients = new ArrayList<>();

        public boolean isStrict() { return strict; }
        public void setStrict(boolean strict) { this.strict = strict; }
        public Duration getTokenTtl() { return tokenTtl; }
        public void setTokenTtl(Duration tokenTtl) { this.tokenTtl = tokenTtl; }
        public List<Client> getClients() { return clients; }
        public void setClients(List<Client> clients) { this.clients = clients; }
    }

    public static class Shop {
        private String name = "Boutique principale";
        private Long goid = 8123456789L;
        private String clientId = "1234567890";
        private String clientSecret = "mock-secret";

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public Long getGoid() { return goid; }
        public void setGoid(Long goid) { this.goid = goid; }
        public String getClientId() { return clientId; }
        public void setClientId(String clientId) { this.clientId = clientId; }
        public String getClientSecret() { return clientSecret; }
        public void setClientSecret(String clientSecret) { this.clientSecret = clientSecret; }
    }

    public static class Client {
        private String clientId;
        private String clientSecret;
        /** GoID (identifiants de boutique) autorisés pour ce client. */
        private List<Long> goids = new ArrayList<>();

        public String getClientId() { return clientId; }
        public void setClientId(String clientId) { this.clientId = clientId; }
        public String getClientSecret() { return clientSecret; }
        public void setClientSecret(String clientSecret) { this.clientSecret = clientSecret; }
        public List<Long> getGoids() { return goids; }
        public void setGoids(List<Long> goids) { this.goids = goids; }
    }

    public static class Payment {
        /** Scénario appliqué quand la requête n'en précise pas (MANUAL, AUTO_PAID...). */
        private String defaultScenario = "MANUAL";
        /** Délai avant exécution d'un scénario automatique. */
        private Duration autoDelay = Duration.ofSeconds(2);
        /** Délai d'expiration (TIMEOUTED) d'un paiement non finalisé. 0 = jamais. */
        private Duration timeout = Duration.ofMinutes(60);
        /** Refuser (erreur 112) un second paiement portant le même order_number. GoPay réel : false. */
        private boolean rejectDuplicateOrderNumber = false;
        /** Fenêtre pendant laquelle deux remboursements identiques sont signalés comme doublons potentiels. */
        private Duration duplicateRefundWindow = Duration.ofMinutes(2);
        /** Comportement des remboursements : FINISHED (synchrone), ACCEPTED (asynchrone) ou FAILED. */
        private String refundMode = "FINISHED";
        /** Délai de finalisation d'un remboursement asynchrone (ACCEPTED -> FINISHED). */
        private Duration asyncRefundDelay = Duration.ofSeconds(5);

        public String getDefaultScenario() { return defaultScenario; }
        public void setDefaultScenario(String defaultScenario) { this.defaultScenario = defaultScenario; }
        public Duration getAutoDelay() { return autoDelay; }
        public void setAutoDelay(Duration autoDelay) { this.autoDelay = autoDelay; }
        public Duration getTimeout() { return timeout; }
        public void setTimeout(Duration timeout) { this.timeout = timeout; }
        public boolean isRejectDuplicateOrderNumber() { return rejectDuplicateOrderNumber; }
        public void setRejectDuplicateOrderNumber(boolean v) { this.rejectDuplicateOrderNumber = v; }
        public Duration getDuplicateRefundWindow() { return duplicateRefundWindow; }
        public void setDuplicateRefundWindow(Duration d) { this.duplicateRefundWindow = d; }
        public String getRefundMode() { return refundMode; }
        public void setRefundMode(String refundMode) { this.refundMode = refundMode; }
        public Duration getAsyncRefundDelay() { return asyncRefundDelay; }
        public void setAsyncRefundDelay(Duration asyncRefundDelay) { this.asyncRefundDelay = asyncRefundDelay; }
    }

    public static class Notifications {
        /** Mode par défaut : NORMAL, NONE (perdue), DUPLICATE, DELAYED. */
        private String defaultMode = "NORMAL";
        /** Si renseignée, remplace la notification_url fournie par le marchand. */
        private String forcedUrl = "";
        /** Nombre d'envois identiques en mode DUPLICATE. */
        private int duplicateCount = 3;
        /** Retard appliqué en mode DELAYED. */
        private Duration delay = Duration.ofSeconds(30);
        /** Délais successifs entre deux tentatives quand le marchand ne répond pas 2xx. */
        private List<Duration> retryDelays = new ArrayList<>(List.of(
                Duration.ofSeconds(10), Duration.ofSeconds(30), Duration.ofMinutes(1),
                Duration.ofMinutes(5), Duration.ofMinutes(15), Duration.ofMinutes(30)));
        /** Nombre maximal de tentatives (première comprise). */
        private int maxAttempts = 7;
        private Duration connectTimeout = Duration.ofSeconds(3);
        private Duration readTimeout = Duration.ofSeconds(10);
        /** Notifier aussi le passage à PAYMENT_METHOD_CHOSEN (sinon seulement les états « métier »). */
        private boolean notifyPaymentMethodChosen = true;

        public String getDefaultMode() { return defaultMode; }
        public void setDefaultMode(String defaultMode) { this.defaultMode = defaultMode; }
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
        public boolean isNotifyPaymentMethodChosen() { return notifyPaymentMethodChosen; }
        public void setNotifyPaymentMethodChosen(boolean v) { this.notifyPaymentMethodChosen = v; }
    }
}
