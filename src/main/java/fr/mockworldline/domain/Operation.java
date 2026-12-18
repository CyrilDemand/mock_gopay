package fr.mockworldline.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/** Opération sur un paiement : autorisation (_0), capture, annulation, remboursement (_1, _2...). */
@Entity
@Table(name = "payment_operation", indexes = @Index(name = "idx_operation_payment", columnList = "paymentId"))
public class Operation {

    @Id
    private String id;
    private Long paymentId;
    private int seq;
    @Enumerated(EnumType.STRING)
    private OperationType type;
    private long amount;
    private String currency;
    @Enumerated(EnumType.STRING)
    private PaymentStatus status;
    private Integer statusCode;
    private Instant createdAt;
    private Instant statusChangedAt;
    /** Date de finalisation prévue d'une opération asynchrone (capture ou remboursement demandé). */
    private Instant settleAt;
    private boolean finalCapture;
    @Column(length = 100)
    private String idempotenceKey;
    @Column(length = 200)
    private String reason;
    /** Opération identique à une autre faite peu avant, sans clé d'idempotence : doublon probable côté marchand. */
    private boolean possibleDuplicate;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public Long getPaymentId() { return paymentId; }
    public void setPaymentId(Long paymentId) { this.paymentId = paymentId; }
    public int getSeq() { return seq; }
    public void setSeq(int seq) { this.seq = seq; }
    public OperationType getType() { return type; }
    public void setType(OperationType type) { this.type = type; }
    public long getAmount() { return amount; }
    public void setAmount(long amount) { this.amount = amount; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public PaymentStatus getStatus() { return status; }
    public void setStatus(PaymentStatus status) { this.status = status; }
    public Integer getStatusCode() { return statusCode; }
    public void setStatusCode(Integer statusCode) { this.statusCode = statusCode; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getStatusChangedAt() { return statusChangedAt; }
    public void setStatusChangedAt(Instant statusChangedAt) { this.statusChangedAt = statusChangedAt; }
    public Instant getSettleAt() { return settleAt; }
    public void setSettleAt(Instant settleAt) { this.settleAt = settleAt; }
    public boolean isFinalCapture() { return finalCapture; }
    public void setFinalCapture(boolean finalCapture) { this.finalCapture = finalCapture; }
    public String getIdempotenceKey() { return idempotenceKey; }
    public void setIdempotenceKey(String idempotenceKey) { this.idempotenceKey = idempotenceKey; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public boolean isPossibleDuplicate() { return possibleDuplicate; }
    public void setPossibleDuplicate(boolean possibleDuplicate) { this.possibleDuplicate = possibleDuplicate; }
}
