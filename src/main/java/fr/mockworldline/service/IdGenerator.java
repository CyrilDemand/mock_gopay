package fr.mockworldline.service;

import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Component;

import fr.mockworldline.repo.PaymentRepository;

/**
 * Identifiants de paiement (10 chiffres, à partir de 3000000001) et de hosted checkout.
 * Le compteur n'est pas remis à zéro quand les données sont effacées : l'application marchande
 * ne retrouve jamais un ancien identifiant attribué à un nouveau paiement.
 */
@Component
public class IdGenerator {

    private static final long FIRST = 3_000_000_000L;
    private final AtomicLong next;

    public IdGenerator(PaymentRepository payments) {
        Long max = payments.maxId();
        next = new AtomicLong(max == null ? FIRST : Math.max(max, FIRST));
    }

    public long nextPaymentId() {
        return next.incrementAndGet();
    }

    /** Hosted checkout : même suffixe que le paiement, préfixe 4 (ex. 3000000042 -> 4000000042). */
    public static String hostedCheckoutId(long paymentId) {
        return String.valueOf(paymentId + 1_000_000_000L);
    }
}
