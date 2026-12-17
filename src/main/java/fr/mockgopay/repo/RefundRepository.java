package fr.mockgopay.repo;

import java.time.Instant;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import fr.mockgopay.domain.Refund;
import fr.mockgopay.domain.RefundResult;

public interface RefundRepository extends JpaRepository<Refund, Long> {

    List<Refund> findByPaymentIdOrderByCreatedAtAsc(Long paymentId);

    List<Refund> findByResultAndFinishAtLessThanEqual(RefundResult result, Instant now);

    @Query("select max(r.id) from Refund r")
    Long findMaxId();

    long countByPossibleDuplicateTrue();
}
