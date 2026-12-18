package fr.mockworldline.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

/** Webhook à délivrer : POST JSON signé (X-GCS-Signature) vers une URL du marchand. */
@Entity
@Table(name = "webhook_delivery", indexes = {
        @Index(name = "idx_webhook_payment", columnList = "paymentId"),
        @Index(name = "idx_webhook_status", columnList = "status,nextAttemptAt")})
public class WebhookDelivery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long paymentId;
    private String merchantId;
    /** Identifiant de l'évènement (identique pour les doublons et les rejeux). */
    private String eventId;
    private String eventType;
    @Column(length = 2100)
    private String url;
    private String keyId;
    @Lob
    @Column(columnDefinition = "CLOB")
    private String body;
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
    private int copyIndex = 1;
    private int copyCount = 1;

    public Long getId() { return id; }
    public Long getPaymentId() { return paymentId; }
    public void setPaymentId(Long paymentId) { this.paymentId = paymentId; }
    public String getMerchantId() { return merchantId; }
    public void setMerchantId(String merchantId) { this.merchantId = merchantId; }
    public String getEventId() { return eventId; }
    public void setEventId(String eventId) { this.eventId = eventId; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public String getKeyId() { return keyId; }
    public void setKeyId(String keyId) { this.keyId = keyId; }
    public String getBody() { return body; }
    public void setBody(String body) { this.body = body; }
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
