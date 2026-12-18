package fr.mockworldline.repo;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import fr.mockworldline.domain.HostedCheckoutStatus;
import fr.mockworldline.domain.Payment;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    Optional<Payment> findByHostedCheckoutId(String hostedCheckoutId);

    @Query("select max(p.id) from Payment p")
    Long maxId();

    @Query("""
            select p from Payment p
            where (:merchantId is null or p.merchantId = :merchantId)
              and (:reference is null or lower(p.merchantReference) like lower(concat('%', :reference, '%')))
            order by p.createdAt desc, p.id desc""")
    List<Payment> search(String merchantId, String reference, Pageable pageable);

    @Query("select p.id from Payment p where p.autoActionAt is not null and p.autoActionAt <= :now")
    List<Long> findAutoActionsDue(Instant now);

    @Query("select p.id from Payment p where p.checkoutStatus = :status and p.expiresAt is not null and p.expiresAt <= :now")
    List<Long> findExpired(HostedCheckoutStatus status, Instant now);

    @Query("select p.merchantReference from Payment p where p.merchantReference is not null group by p.merchantId, p.merchantReference having count(p) > 1")
    List<String> duplicatedReferences();

    long countByStatusIsNotNull();
}
