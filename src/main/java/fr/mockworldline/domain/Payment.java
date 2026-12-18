package fr.mockworldline.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Une session hosted checkout et le paiement qu'elle produit (au plus un dans le mock).
 * L'identifiant de base (ex. 3000000001) donne les id Worldline : 3000000001_0 pour le paiement,
 * 3000000001_1, _2... pour les opérations suivantes (capture, remboursement...).
 */
@Entity
@Table(name = "payment", indexes = {
        @Index(name = "idx_payment_hc", columnList = "hostedCheckoutId", unique = true),
        @Index(name = "idx_payment_merchant", columnList = "merchantId"),
        @Index(name = "idx_payment_ref", columnList = "merchantReference")})
public class Payment {

    @Id
    private Long id;
    @Version
    private long version;
    private String hostedCheckoutId;
    private String merchantId;
    private Instant createdAt;
    private Instant updatedAt;

    // ---- session hosted checkout
    @Enumerated(EnumType.STRING)
    private HostedCheckoutStatus checkoutStatus = HostedCheckoutStatus.IN_PROGRESS;
    private String returnMac;
    @Column(length = 2000)
    private String returnUrl;
    private String locale;
    private String variant;
    private Instant expiresAt;
    private boolean expired;

    // ---- commande
    private long amount;
    private String currency;
    @Column(length = 60)
    private String merchantReference;
    @Column(length = 1000)
    private String merchantParameters;
    private String customerEmail;
    private String customerName;
    /** SALE, FINAL_AUTHORIZATION ou PRE_AUTHORIZATION. */
    private String authorizationMode;
    @Column(length = 2000)
    private String requestWebhookUrls;
    @Enumerated(EnumType.STRING)
    private Scenario scenario;
    @Enumerated(EnumType.STRING)
    private WebhookMode webhookMode;
    /** Échéance de l'action automatique du scénario (null : rien de prévu). */
    private Instant autoActionAt;

    // ---- paiement (null tant que le client n'a pas agi)
    @Enumerated(EnumType.STRING)
    private PaymentStatus status;
    private Integer statusCode;
    private Instant statusChangedAt;
    private Instant paymentCreatedAt;
    private int lastSeq;
    private long capturedAmount;
    private long pendingCaptureAmount;
    /** Plus aucune capture possible (capture finale faite, ou autorisation annulée). */
    private boolean captureClosed;
    private long refundedAmount;
    private long pendingRefundAmount;

    private String cardNumber;
    private String cardBin;
    private String cardExpiry;
    private String cardHolder;
    private Integer paymentProductId;
    private String authorisationCode;

    private String errorId;
    private String errorCode;
    @Column(length = 500)
    private String errorMessage;

    public String paymentId(int seq) {
        return id + "_" + seq;
    }

    public String getCurrentId() {
        return paymentId(lastSeq);
    }

    public boolean hasPayment() {
        return status != null;
    }

    public long getAuthorizedRemaining() {
        return captureClosed ? 0 : Math.max(0, amount - capturedAmount - pendingCaptureAmount);
    }

    public long getRefundableAmount() {
        return Math.max(0, capturedAmount - refundedAmount - pendingRefundAmount);
    }

    public boolean isAuthorized() {
        return status == PaymentStatus.PENDING_CAPTURE || status == PaymentStatus.CAPTURE_REQUESTED
                || status == PaymentStatus.CAPTURED || status == PaymentStatus.REFUND_REQUESTED;
    }

    public boolean isCancellable() {
        return status == PaymentStatus.PENDING_CAPTURE && getAuthorizedRemaining() > 0;
    }

    public boolean isRefundable() {
        return (status == PaymentStatus.CAPTURED || status == PaymentStatus.PENDING_CAPTURE
                || status == PaymentStatus.REFUND_REQUESTED) && getRefundableAmount() > 0;
    }

    public boolean isCapturable() {
        return status == PaymentStatus.PENDING_CAPTURE && getAuthorizedRemaining() > 0;
    }

    public String getStatusCategory() {
        return status == null ? null : status.getCategory();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public long getVersion() { return version; }
    public String getHostedCheckoutId() { return hostedCheckoutId; }
    public void setHostedCheckoutId(String hostedCheckoutId) { this.hostedCheckoutId = hostedCheckoutId; }
    public String getMerchantId() { return merchantId; }
    public void setMerchantId(String merchantId) { this.merchantId = merchantId; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public HostedCheckoutStatus getCheckoutStatus() { return checkoutStatus; }
    public void setCheckoutStatus(HostedCheckoutStatus checkoutStatus) { this.checkoutStatus = checkoutStatus; }
    public String getReturnMac() { return returnMac; }
    public void setReturnMac(String returnMac) { this.returnMac = returnMac; }
    public String getReturnUrl() { return returnUrl; }
    public void setReturnUrl(String returnUrl) { this.returnUrl = returnUrl; }
    public String getLocale() { return locale; }
    public void setLocale(String locale) { this.locale = locale; }
    public String getVariant() { return variant; }
    public void setVariant(String variant) { this.variant = variant; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
    public boolean isExpired() { return expired; }
    public void setExpired(boolean expired) { this.expired = expired; }
    public long getAmount() { return amount; }
    public void setAmount(long amount) { this.amount = amount; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getMerchantReference() { return merchantReference; }
    public void setMerchantReference(String merchantReference) { this.merchantReference = merchantReference; }
    public String getMerchantParameters() { return merchantParameters; }
    public void setMerchantParameters(String merchantParameters) { this.merchantParameters = merchantParameters; }
    public String getCustomerEmail() { return customerEmail; }
    public void setCustomerEmail(String customerEmail) { this.customerEmail = customerEmail; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public String getAuthorizationMode() { return authorizationMode; }
    public void setAuthorizationMode(String authorizationMode) { this.authorizationMode = authorizationMode; }
    public String getRequestWebhookUrls() { return requestWebhookUrls; }
    public void setRequestWebhookUrls(String requestWebhookUrls) { this.requestWebhookUrls = requestWebhookUrls; }
    public Scenario getScenario() { return scenario; }
    public void setScenario(Scenario scenario) { this.scenario = scenario; }
    public WebhookMode getWebhookMode() { return webhookMode; }
    public void setWebhookMode(WebhookMode webhookMode) { this.webhookMode = webhookMode; }
    public Instant getAutoActionAt() { return autoActionAt; }
    public void setAutoActionAt(Instant autoActionAt) { this.autoActionAt = autoActionAt; }
    public PaymentStatus getStatus() { return status; }
    public void setStatus(PaymentStatus status) { this.status = status; }
    public Integer getStatusCode() { return statusCode; }
    public void setStatusCode(Integer statusCode) { this.statusCode = statusCode; }
    public Instant getStatusChangedAt() { return statusChangedAt; }
    public void setStatusChangedAt(Instant statusChangedAt) { this.statusChangedAt = statusChangedAt; }
    public Instant getPaymentCreatedAt() { return paymentCreatedAt; }
    public void setPaymentCreatedAt(Instant paymentCreatedAt) { this.paymentCreatedAt = paymentCreatedAt; }
    public int getLastSeq() { return lastSeq; }
    public void setLastSeq(int lastSeq) { this.lastSeq = lastSeq; }
    public long getCapturedAmount() { return capturedAmount; }
    public void setCapturedAmount(long capturedAmount) { this.capturedAmount = capturedAmount; }
    public long getPendingCaptureAmount() { return pendingCaptureAmount; }
    public void setPendingCaptureAmount(long pendingCaptureAmount) { this.pendingCaptureAmount = pendingCaptureAmount; }
    public boolean isCaptureClosed() { return captureClosed; }
    public void setCaptureClosed(boolean captureClosed) { this.captureClosed = captureClosed; }
    public long getRefundedAmount() { return refundedAmount; }
    public void setRefundedAmount(long refundedAmount) { this.refundedAmount = refundedAmount; }
    public long getPendingRefundAmount() { return pendingRefundAmount; }
    public void setPendingRefundAmount(long pendingRefundAmount) { this.pendingRefundAmount = pendingRefundAmount; }
    public String getCardNumber() { return cardNumber; }
    public void setCardNumber(String cardNumber) { this.cardNumber = cardNumber; }
    public String getCardBin() { return cardBin; }
    public void setCardBin(String cardBin) { this.cardBin = cardBin; }
    public String getCardExpiry() { return cardExpiry; }
    public void setCardExpiry(String cardExpiry) { this.cardExpiry = cardExpiry; }
    public String getCardHolder() { return cardHolder; }
    public void setCardHolder(String cardHolder) { this.cardHolder = cardHolder; }
    public Integer getPaymentProductId() { return paymentProductId; }
    public void setPaymentProductId(Integer paymentProductId) { this.paymentProductId = paymentProductId; }
    public String getAuthorisationCode() { return authorisationCode; }
    public void setAuthorisationCode(String authorisationCode) { this.authorisationCode = authorisationCode; }
    public String getErrorId() { return errorId; }
    public void setErrorId(String errorId) { this.errorId = errorId; }
    public String getErrorCode() { return errorCode; }
    public void setErrorCode(String errorCode) { this.errorCode = errorCode; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
}
