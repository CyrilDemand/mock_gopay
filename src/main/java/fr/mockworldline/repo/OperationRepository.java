package fr.mockworldline.repo;

import java.time.Instant;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import fr.mockworldline.domain.Operation;
import fr.mockworldline.domain.OperationType;

public interface OperationRepository extends JpaRepository<Operation, String> {

    List<Operation> findByPaymentIdOrderBySeqAsc(Long paymentId);

    List<Operation> findByPaymentIdAndTypeOrderBySeqAsc(Long paymentId, OperationType type);

    @Query("select o.id from Operation o where o.settleAt is not null and o.settleAt <= :now")
    List<String> findDueSettlements(Instant now);
}
