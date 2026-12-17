package fr.mockgopay.repo;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import fr.mockgopay.domain.PaymentEvent;

public interface PaymentEventRepository extends JpaRepository<PaymentEvent, Long> {

    List<PaymentEvent> findByPaymentIdOrderByAtAscIdAsc(Long paymentId);
}
