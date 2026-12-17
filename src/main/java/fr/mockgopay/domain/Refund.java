package fr.mockgopay.domain;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/** Remboursement (total ou partiel) d'un paiement. */
@Entity
@Table(name = "refund", indexes = @Index(name = "idx_refund_payment", columnList = "paymentId"))
public class Refund {

    @Id
    private Long id;
    private Long paymentId;
    private long amount;
    @Enumerated(EnumType.STRING)
    private RefundResult result;
    /** Un remboursement identique a été demandé peu de temps avant : doublon probable. */
    private boolean possibleDuplicate;
    private String failureReason;
    private Instant createdAt;
    private Instant finishAt;
    private Instant finishedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getPaymentId() { return paymentId; }
    public void setPaymentId(Long paymentId) { this.paymentId = paymentId; }
    public long getAmount() { return amount; }
    public void setAmount(long amount) { this.amount = amount; }
    public RefundResult getResult() { return result; }
    public void setResult(RefundResult result) { this.result = result; }
    public boolean isPossibleDuplicate() { return possibleDuplicate; }
    public void setPossibleDuplicate(boolean possibleDuplicate) { this.possibleDuplicate = possibleDuplicate; }
    public String getFailureReason() { return failureReason; }
    public void setFailureReason(String failureReason) { this.failureReason = failureReason; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getFinishAt() { return finishAt; }
    public void setFinishAt(Instant finishAt) { this.finishAt = finishAt; }
    public Instant getFinishedAt() { return finishedAt; }
    public void setFinishedAt(Instant finishedAt) { this.finishedAt = finishedAt; }
}
