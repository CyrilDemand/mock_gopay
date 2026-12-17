package fr.mockgopay.service;

import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import fr.mockgopay.domain.Payment;
import fr.mockgopay.domain.PaymentState;
import fr.mockgopay.domain.Refund;
import fr.mockgopay.domain.RefundResult;
import fr.mockgopay.repo.PaymentRepository;
import fr.mockgopay.repo.RefundRepository;

/** Exécute les scénarios automatiques, les expirations et les remboursements asynchrones. */
@Component
public class MockScheduler {

    private static final Logger log = LoggerFactory.getLogger(MockScheduler.class);
    private static final List<PaymentState> PENDING = List.of(PaymentState.CREATED, PaymentState.PAYMENT_METHOD_CHOSEN);

    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final PaymentService service;

    public MockScheduler(PaymentRepository payments, RefundRepository refunds, PaymentService service) {
        this.payments = payments;
        this.refunds = refunds;
        this.service = service;
    }

    @Scheduled(fixedDelay = 250, initialDelay = 1000)
    public void run() {
        Instant now = Instant.now();
        for (Payment p : payments.findByScheduledAtLessThanEqual(now)) {
            safely(() -> service.runScheduledAction(p.getId()), p.getId());
        }
        for (Payment p : payments.findExpired(PENDING, now)) {
            safely(() -> service.expireIfDue(p.getId()), p.getId());
        }
        for (Refund r : refunds.findByResultAndFinishAtLessThanEqual(RefundResult.ACCEPTED, now)) {
            safely(() -> service.finishAsyncRefund(r.getId()), r.getPaymentId());
        }
    }

    private static void safely(Runnable r, Long paymentId) {
        try {
            r.run();
        } catch (RuntimeException e) {
            // Conflit de version (action concurrente sur la passerelle) : on réessaiera au prochain passage.
            log.debug("Traitement planifié du paiement {} reporté : {}", paymentId, e.getMessage());
        }
    }
}
