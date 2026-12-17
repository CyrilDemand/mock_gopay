package fr.mockgopay.service;

import org.springframework.stereotype.Component;

import fr.mockgopay.domain.EventSource;
import fr.mockgopay.domain.PaymentEvent;
import fr.mockgopay.domain.PaymentEvent.Level;
import fr.mockgopay.repo.PaymentEventRepository;

/** Historique des paiements (affiché dans l'interface et l'API de pilotage). */
@Component
public class EventLog {

    private final PaymentEventRepository repo;

    public EventLog(PaymentEventRepository repo) {
        this.repo = repo;
    }

    public void info(Long paymentId, EventSource source, String message) {
        repo.save(new PaymentEvent(paymentId, source, Level.INFO, message));
    }

    public void success(Long paymentId, EventSource source, String message) {
        repo.save(new PaymentEvent(paymentId, source, Level.SUCCESS, message));
    }

    public void warning(Long paymentId, EventSource source, String message) {
        repo.save(new PaymentEvent(paymentId, source, Level.WARNING, message));
    }

    public void error(Long paymentId, EventSource source, String message) {
        repo.save(new PaymentEvent(paymentId, source, Level.ERROR, message));
    }
}
