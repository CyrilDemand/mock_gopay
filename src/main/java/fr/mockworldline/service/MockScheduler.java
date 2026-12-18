package fr.mockworldline.service;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import fr.mockworldline.domain.EventSource;
import fr.mockworldline.domain.HostedCheckoutStatus;
import fr.mockworldline.repo.OperationRepository;
import fr.mockworldline.repo.PaymentRepository;

/** Tâches différées : scénarios automatiques, expiration des sessions, finalisation des captures et remboursements. */
@Component
public class MockScheduler {

    private static final Logger log = LoggerFactory.getLogger(MockScheduler.class);

    private final PaymentRepository payments;
    private final OperationRepository operations;
    private final PaymentService service;

    public MockScheduler(PaymentRepository payments, OperationRepository operations, PaymentService service) {
        this.payments = payments;
        this.operations = operations;
        this.service = service;
    }

    @Scheduled(fixedDelay = 200, initialDelay = 1000)
    public void tick() {
        Instant now = Instant.now();
        for (Long id : payments.findAutoActionsDue(now)) {
            run(() -> service.runAutoAction(id));
        }
        for (Long id : payments.findExpired(HostedCheckoutStatus.IN_PROGRESS, now)) {
            run(() -> service.expire(id));
        }
        for (String opId : operations.findDueSettlements(now)) {
            run(() -> service.settle(opId, EventSource.SCHEDULER));
        }
    }

    private static void run(Runnable r) {
        try {
            r.run();
        } catch (RuntimeException e) {
            // conflit de version (le marchand agissait en même temps) : nouvel essai au prochain passage
            log.debug("Tâche différée reportée : {}", e.toString());
        }
    }
}
