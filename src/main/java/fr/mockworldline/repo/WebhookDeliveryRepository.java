package fr.mockworldline.repo;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import fr.mockworldline.domain.DeliveryStatus;
import fr.mockworldline.domain.WebhookDelivery;

public interface WebhookDeliveryRepository extends JpaRepository<WebhookDelivery, Long> {

    List<WebhookDelivery> findByPaymentIdOrderByCreatedAtAscIdAsc(Long paymentId);

    @Query("select d from WebhookDelivery d where d.status in :statuses and d.nextAttemptAt <= :now order by d.nextAttemptAt asc, d.id asc")
    List<WebhookDelivery> findDue(Collection<DeliveryStatus> statuses, Instant now, Pageable pageable);

    @Query("""
            select d from WebhookDelivery d
            where (:status is null or d.status = :status) and (:paymentId is null or d.paymentId = :paymentId)
            order by d.createdAt desc, d.id desc""")
    List<WebhookDelivery> search(DeliveryStatus status, Long paymentId, Pageable pageable);

    long countByStatus(DeliveryStatus status);

    /** Réservation atomique d'un webhook par le répartiteur (évite un double envoi). */
    @Modifying
    @Query("update WebhookDelivery d set d.status = fr.mockworldline.domain.DeliveryStatus.IN_PROGRESS where d.id = :id and d.status in :statuses")
    int claim(Long id, Collection<DeliveryStatus> statuses);

    @Modifying
    @Query("update WebhookDelivery d set d.status = fr.mockworldline.domain.DeliveryStatus.RETRYING where d.status = fr.mockworldline.domain.DeliveryStatus.IN_PROGRESS")
    int releaseInProgress();

    @Modifying
    @Query("update WebhookDelivery d set d.nextAttemptAt = :now where d.status = fr.mockworldline.domain.DeliveryStatus.RETRYING")
    int retryAllNow(Instant now);
}
