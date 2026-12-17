package fr.mockgopay.repo;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import fr.mockgopay.domain.Payment;
import fr.mockgopay.domain.PaymentState;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    Optional<Payment> findByGwToken(String gwToken);

    List<Payment> findByOrderNumberOrderByCreatedAtAsc(String orderNumber);

    long countByOrderNumber(String orderNumber);

    List<Payment> findByParentIdOrderByCreatedAtAsc(Long parentId);

    long countByState(PaymentState state);

    @Query("select max(p.id) from Payment p")
    Long findMaxId();

    @Query("""
            select p from Payment p
            where (:state is null or p.state = :state)
              and (:goid is null or p.goid = :goid)
              and (:q is null or lower(p.orderNumber) like lower(concat('%', :q, '%'))
                   or str(p.id) like concat('%', :q, '%')
                   or lower(p.orderDescription) like lower(concat('%', :q, '%')))
            order by p.createdAt desc""")
    List<Payment> search(PaymentState state, Long goid, String q, Pageable pageable);

    /** [goid, nombre de paiements, nombre de paiements payés (PAID et remboursés)] par GoID. */
    @Query("""
            select p.goid, count(p),
                   sum(case when p.state in (fr.mockgopay.domain.PaymentState.PAID, fr.mockgopay.domain.PaymentState.PARTIALLY_REFUNDED,
                                             fr.mockgopay.domain.PaymentState.REFUNDED) then 1 else 0 end)
            from Payment p group by p.goid""")
    List<Object[]> countByGoid();

    @Query("select p.orderNumber from Payment p group by p.orderNumber having count(p) > 1")
    List<String> findDuplicatedOrderNumbers();

    List<Payment> findByScheduledAtLessThanEqual(Instant now);

    @Query("select p from Payment p where p.state in :states and p.expiresAt is not null and p.expiresAt <= :now")
    List<Payment> findExpired(List<PaymentState> states, Instant now);
}
