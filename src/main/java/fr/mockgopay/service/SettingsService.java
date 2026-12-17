package fr.mockgopay.service;

import java.time.Duration;

import org.springframework.stereotype.Service;

import fr.mockgopay.config.MockProperties;
import fr.mockgopay.domain.NotificationMode;
import fr.mockgopay.domain.RefundResult;
import fr.mockgopay.domain.Scenario;

/** Paramètres courants du simulateur, initialisés depuis application.yml puis modifiables à chaud. */
@Service
public class SettingsService {

    private final MockProperties properties;
    private volatile MockSettings current;

    public SettingsService(MockProperties properties) {
        this.properties = properties;
        this.current = fromProperties();
    }

    public MockSettings get() {
        return current;
    }

    public synchronized MockSettings update(MockSettings patch) {
        MockSettings next = current.copy();
        next.merge(patch);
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

    private MockSettings fromProperties() {
        MockProperties.Payment p = properties.getPayment();
        MockProperties.Notifications n = properties.getNotifications();
        MockSettings s = new MockSettings();
        s.setDefaultScenario(Scenario.valueOf(p.getDefaultScenario().trim().toUpperCase()));
        s.setAutoDelayMs(p.getAutoDelay().toMillis());
        s.setPaymentTimeoutMinutes(p.getTimeout().toMinutes());
        s.setRejectDuplicateOrderNumber(p.isRejectDuplicateOrderNumber());
        s.setDuplicateRefundWindowSeconds(p.getDuplicateRefundWindow().toSeconds());
        s.setRefundMode(RefundResult.valueOf(p.getRefundMode().trim().toUpperCase()));
        s.setAsyncRefundDelayMs(p.getAsyncRefundDelay().toMillis());
        s.setDefaultNotificationMode(NotificationMode.valueOf(n.getDefaultMode().trim().toUpperCase()));
        s.setForcedNotificationUrl(n.getForcedUrl() == null ? "" : n.getForcedUrl().trim());
        s.setDuplicateCount(n.getDuplicateCount());
        s.setNotificationDelayMs(n.getDelay().toMillis());
        s.setRetryDelaysSeconds(n.getRetryDelays().stream().map(Duration::toSeconds).toList());
        s.setMaxAttempts(n.getMaxAttempts());
        s.setNotifyPaymentMethodChosen(n.isNotifyPaymentMethodChosen());
        s.setStrictAuth(properties.getAuth().isStrict());
        s.setEchoResponseStatus(200);
        s.setEchoResponseDelayMs(0L);
        return s;
    }
}
