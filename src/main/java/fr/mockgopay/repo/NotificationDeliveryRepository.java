package fr.mockgopay.repo;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import fr.mockgopay.domain.DeliveryStatus;
import fr.mockgopay.domain.NotificationDelivery;

public interface NotificationDeliveryRepository extends JpaRepository<NotificationDelivery, Long> {

    List<NotificationDelivery> findByPaymentIdOrderByCreatedAtAscIdAsc(Long paymentId);

    @Query("select d from NotificationDelivery d where d.status in :statuses and d.nextAttemptAt <= :now order by d.nextAttemptAt asc, d.id asc")
    List<NotificationDelivery> findDue(Collection<DeliveryStatus> statuses, Instant now, Pageable pageable);

    @Query("""
            select d from NotificationDelivery d
            where (:status is null or d.status = :status) and (:paymentId is null or d.paymentId = :paymentId)
            order by d.createdAt desc, d.id desc""")
    List<NotificationDelivery> search(DeliveryStatus status, Long paymentId, Pageable pageable);

    long countByStatus(DeliveryStatus status);

    /** Réservation atomique d'une notification par le répartiteur (évite un double envoi). */
    @Modifying
    @Query("update NotificationDelivery d set d.status = fr.mockgopay.domain.DeliveryStatus.IN_PROGRESS where d.id = :id and d.status in :statuses")
    int claim(Long id, Collection<DeliveryStatus> statuses);

    @Modifying
    @Query("update NotificationDelivery d set d.status = fr.mockgopay.domain.DeliveryStatus.RETRYING where d.status = fr.mockgopay.domain.DeliveryStatus.IN_PROGRESS")
    int releaseInProgress();
}
