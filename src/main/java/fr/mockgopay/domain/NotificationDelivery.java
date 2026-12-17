package fr.mockgopay.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/** Notification (webhook) à délivrer au marchand : GET notification_url?id=... */
@Entity
@Table(name = "notification_delivery", indexes = {
        @Index(name = "idx_delivery_payment", columnList = "paymentId"),
        @Index(name = "idx_delivery_status", columnList = "status,nextAttemptAt")})
public class NotificationDelivery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long paymentId;
    @Column(length = 2100)
    private String url;
    /** État du paiement au moment où la notification a été déclenchée. */
    @Enumerated(EnumType.STRING)
    private PaymentState stateAtTrigger;
    @Column(length = 500)
    private String reason;
    @Enumerated(EnumType.STRING)
    private DeliveryStatus status = DeliveryStatus.PENDING;
    private int attempts;
    private int maxAttempts;
    private Instant createdAt;
    private Instant nextAttemptAt;
    private Instant lastAttemptAt;
    private Instant deliveredAt;
    private Integer lastHttpStatus;
    private Long lastDurationMs;
    @Column(length = 1000)
    private String lastError;
    /** Numéro d'exemplaire en mode DUPLICATE (1..n). */
    private int copyIndex = 1;
    private int copyCount = 1;

    public Long getId() { return id; }
    public Long getPaymentId() { return paymentId; }
    public void setPaymentId(Long paymentId) { this.paymentId = paymentId; }
    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public PaymentState getStateAtTrigger() { return stateAtTrigger; }
    public void setStateAtTrigger(PaymentState s) { this.stateAtTrigger = s; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public DeliveryStatus getStatus() { return status; }
    public void setStatus(DeliveryStatus status) { this.status = status; }
    public int getAttempts() { return attempts; }
    public void setAttempts(int attempts) { this.attempts = attempts; }
    public int getMaxAttempts() { return maxAttempts; }
    public void setMaxAttempts(int maxAttempts) { this.maxAttempts = maxAttempts; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public void setNextAttemptAt(Instant nextAttemptAt) { this.nextAttemptAt = nextAttemptAt; }
    public Instant getLastAttemptAt() { return lastAttemptAt; }
    public void setLastAttemptAt(Instant lastAttemptAt) { this.lastAttemptAt = lastAttemptAt; }
    public Instant getDeliveredAt() { return deliveredAt; }
    public void setDeliveredAt(Instant deliveredAt) { this.deliveredAt = deliveredAt; }
    public Integer getLastHttpStatus() { return lastHttpStatus; }
    public void setLastHttpStatus(Integer lastHttpStatus) { this.lastHttpStatus = lastHttpStatus; }
    public Long getLastDurationMs() { return lastDurationMs; }
    public void setLastDurationMs(Long lastDurationMs) { this.lastDurationMs = lastDurationMs; }
    public String getLastError() { return lastError; }
    public void setLastError(String lastError) { this.lastError = lastError; }
    public int getCopyIndex() { return copyIndex; }
    public void setCopyIndex(int copyIndex) { this.copyIndex = copyIndex; }
    public int getCopyCount() { return copyCount; }
    public void setCopyCount(int copyCount) { this.copyCount = copyCount; }
}
