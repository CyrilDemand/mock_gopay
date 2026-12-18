package fr.mockworldline.service;

import java.time.Duration;
import java.util.Map;

import org.springframework.stereotype.Service;

import fr.mockworldline.config.MockProperties;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** Paramètres courants du simulateur, initialisés depuis application.yml puis modifiables à chaud. */
@Service
public class SettingsService {

    private final MockProperties properties;
    private final ObjectMapper json;
    private volatile MockSettings current;

    public SettingsService(MockProperties properties, ObjectMapper json) {
        this.properties = properties;
        this.json = json;
        this.current = fromProperties();
    }

    public MockSettings get() {
        return current;
    }

    /** Applique les champs non nuls de {@code patch}. */
    public synchronized MockSettings update(MockSettings patch) {
        return update(json.convertValue(patch, new TypeReference<Map<String, Object>>() { }));
    }

    /** Applique les champs présents dans {@code patch} (noms des propriétés de MockSettings). */
    public synchronized MockSettings update(Map<String, Object> patch) {
        MockSettings next = json.convertValue(current, MockSettings.class);
        next = json.updateValue(next, patch);
        sanitize(next);
        current = next;
        return next;
    }

    public synchronized MockSettings reset() {
        current = fromProperties();
        return current;
    }

    public Duration autoDelay() {
        return Duration.ofMillis(current.getAutoDelayMs());
    }

    private static void sanitize(MockSettings s) {
        if (s.getForcedWebhookUrl() != null) {
            s.setForcedWebhookUrl(s.getForcedWebhookUrl().trim());
        }
        if (s.getWebhookMaxAttempts() == null || s.getWebhookMaxAttempts() < 1) {
            s.setWebhookMaxAttempts(1);
        }
        if (s.getDuplicateCount() == null || s.getDuplicateCount() < 2) {
            s.setDuplicateCount(2);
        }
        if (s.getEchoResponseStatus() == null || s.getEchoResponseStatus() < 100 || s.getEchoResponseStatus() > 599) {
            s.setEchoResponseStatus(200);
        }
    }

    private MockSettings fromProperties() {
        MockProperties.Payment p = properties.getPayment();
        MockProperties.Webhooks w = properties.getWebhooks();
        MockSettings s = new MockSettings();
        s.setAuthMode(properties.getAuth().getMode());
        s.setDefaultScenario(p.getDefaultScenario());
        s.setAutoDelayMs(p.getAutoDelay().toMillis());
        s.setSessionTimeoutMinutes(p.getSessionTimeout().toMinutes());
        s.setCaptureMode(p.getCaptureMode());
        s.setCaptureDelayMs(p.getCaptureDelay().toMillis());
        s.setRefundMode(p.getRefundMode());
        s.setRefundDelayMs(p.getRefundDelay().toMillis());
        s.setDuplicateRefundWindowSeconds(p.getDuplicateRefundWindow().toSeconds());
        s.setWebhookMode(w.getDefaultMode());
        s.setForcedWebhookUrl(w.getForcedUrl() == null ? "" : w.getForcedUrl().trim());
        s.setDuplicateCount(w.getDuplicateCount());
        s.setWebhookDelayMs(w.getDelay().toMillis());
        s.setWebhookRetryDelaysSeconds(w.getRetryDelays().stream().map(Duration::toSeconds).toList());
        s.setWebhookMaxAttempts(w.getMaxAttempts());
        s.setEchoResponseStatus(200);
        s.setEchoResponseDelayMs(0L);
        sanitize(s);
        return s;
    }
}
