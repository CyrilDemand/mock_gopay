package fr.mockgopay.service;

import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Component;

import fr.mockgopay.repo.PaymentRepository;
import fr.mockgopay.repo.RefundRepository;

/** Identifiants à 10 chiffres « façon GoPay ». Repart du maximum en base au démarrage. */
@Component
public class IdGenerator {

    private static final long PAYMENT_START = 3_000_000_000L;
    private static final long REFUND_START = 3_500_000_000L;

    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private AtomicLong paymentSeq;
    private AtomicLong refundSeq;

    public IdGenerator(PaymentRepository payments, RefundRepository refunds) {
        this.payments = payments;
        this.refunds = refunds;
    }

    public synchronized long nextPaymentId() {
        if (paymentSeq == null) {
            Long max = payments.findMaxId();
            paymentSeq = new AtomicLong(max == null ? PAYMENT_START : max);
        }
        return paymentSeq.incrementAndGet();
    }

    public synchronized long nextRefundId() {
        if (refundSeq == null) {
            Long max = refunds.findMaxId();
            refundSeq = new AtomicLong(max == null ? REFUND_START : max);
        }
        return refundSeq.incrementAndGet();
    }

    public synchronized void reset() {
        paymentSeq = null;
        refundSeq = null;
    }
}
