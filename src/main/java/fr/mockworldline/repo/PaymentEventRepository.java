package fr.mockworldline.repo;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import fr.mockworldline.domain.PaymentEvent;

public interface PaymentEventRepository extends JpaRepository<PaymentEvent, Long> {

    List<PaymentEvent> findByPaymentIdOrderByAtAscIdAsc(Long paymentId);
}
