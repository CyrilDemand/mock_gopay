package fr.mockgopay.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** Paiement simulé. Les champs reprennent le modèle de l'API REST GoPay. */
@Entity
@Table(name = "payment", indexes = {
        @Index(name = "idx_payment_order", columnList = "orderNumber"),
        @Index(name = "idx_payment_gw", columnList = "gwToken", unique = true),
        @Index(name = "idx_payment_parent", columnList = "parentId")})
public class Payment {

    @Id
    private Long id;
    private Long parentId;
    @Column(nullable = false, length = 64)
    private String gwToken;
    @Version
    private long version;

    private String clientId;
    private String targetType = "ACCOUNT";
    private Long goid;

    @Column(nullable = false)
    private String orderNumber;
    private String orderDescription;
    private long amount;
    private long originalAmount;
    private long refundedAmount;
    @Column(length = 3)
    private String currency;
    private String lang;

    @Enumerated(EnumType.STRING)
    private PaymentState state = PaymentState.CREATED;
    private String subState;
    private String paymentInstrument;

    private String allowedInstruments;
    private String defaultInstrument;
    private String allowedSwifts;
    private String defaultSwift;

    private String contactFirstName;
    private String contactLastName;
    private String contactEmail;
    private String contactPhone;
    private String contactCity;
    private String contactStreet;
    private String contactPostalCode;
    private String contactCountryCode;

    private String cardNumber;
    private String cardExpiration;
    private String cardBrand;
    private String cardIssuerCountry;
    private String cardIssuerBank;
    private String bankSwift;

    @Column(length = 2000)
    private String returnUrl;
    @Column(length = 2000)
    private String notificationUrl;

    private boolean preauthorization;
    private String preauthorizationState;

    private String recurrenceCycle;
    private Integer recurrencePeriod;
    private String recurrenceDateTo;
    private String recurrenceState;

    @Lob
    private String itemsJson;
    @Lob
    private String additionalParamsJson;

    @Enumerated(EnumType.STRING)
    private Scenario scenario = Scenario.MANUAL;
    @Enumerated(EnumType.STRING)
    private NotificationMode notificationMode = NotificationMode.NORMAL;

    /** Action automatique programmée (scénarios AUTO_*). */
    private String scheduledAction;
    private Instant scheduledAt;

    private Instant createdAt;
    private Instant updatedAt;
    private Instant expiresAt;
    private Instant paidAt;

    public long getRemainingRefundable() {
        return Math.max(0, amount - refundedAmount);
    }

    public String getContactFullName() {
        String n = ((contactFirstName == null ? "" : contactFirstName) + " "
                + (contactLastName == null ? "" : contactLastName)).trim();
        return n.isEmpty() ? null : n;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getParentId() { return parentId; }
    public void setParentId(Long parentId) { this.parentId = parentId; }
    public String getGwToken() { return gwToken; }
    public void setGwToken(String gwToken) { this.gwToken = gwToken; }
    public long getVersion() { return version; }
    public String getClientId() { return clientId; }
    public void setClientId(String clientId) { this.clientId = clientId; }
    public String getTargetType() { return targetType; }
    public void setTargetType(String targetType) { this.targetType = targetType; }
    public Long getGoid() { return goid; }
    public void setGoid(Long goid) { this.goid = goid; }
    public String getOrderNumber() { return orderNumber; }
    public void setOrderNumber(String orderNumber) { this.orderNumber = orderNumber; }
    public String getOrderDescription() { return orderDescription; }
    public void setOrderDescription(String orderDescription) { this.orderDescription = orderDescription; }
    public long getAmount() { return amount; }
    public void setAmount(long amount) { this.amount = amount; }
    public long getOriginalAmount() { return originalAmount; }
    public void setOriginalAmount(long originalAmount) { this.originalAmount = originalAmount; }
    public long getRefundedAmount() { return refundedAmount; }
    public void setRefundedAmount(long refundedAmount) { this.refundedAmount = refundedAmount; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getLang() { return lang; }
    public void setLang(String lang) { this.lang = lang; }
    public PaymentState getState() { return state; }
    public void setState(PaymentState state) { this.state = state; }
    public String getSubState() { return subState; }
    public void setSubState(String subState) { this.subState = subState; }
    public String getPaymentInstrument() { return paymentInstrument; }
    public void setPaymentInstrument(String paymentInstrument) { this.paymentInstrument = paymentInstrument; }
    public String getAllowedInstruments() { return allowedInstruments; }
    public void setAllowedInstruments(String allowedInstruments) { this.allowedInstruments = allowedInstruments; }
    public String getDefaultInstrument() { return defaultInstrument; }
    public void setDefaultInstrument(String defaultInstrument) { this.defaultInstrument = defaultInstrument; }
    public String getAllowedSwifts() { return allowedSwifts; }
    public void setAllowedSwifts(String allowedSwifts) { this.allowedSwifts = allowedSwifts; }
    public String getDefaultSwift() { return defaultSwift; }
    public void setDefaultSwift(String defaultSwift) { this.defaultSwift = defaultSwift; }
    public String getContactFirstName() { return contactFirstName; }
    public void setContactFirstName(String v) { this.contactFirstName = v; }
    public String getContactLastName() { return contactLastName; }
    public void setContactLastName(String v) { this.contactLastName = v; }
    public String getContactEmail() { return contactEmail; }
    public void setContactEmail(String v) { this.contactEmail = v; }
    public String getContactPhone() { return contactPhone; }
    public void setContactPhone(String v) { this.contactPhone = v; }
    public String getContactCity() { return contactCity; }
    public void setContactCity(String v) { this.contactCity = v; }
    public String getContactStreet() { return contactStreet; }
    public void setContactStreet(String v) { this.contactStreet = v; }
    public String getContactPostalCode() { return contactPostalCode; }
    public void setContactPostalCode(String v) { this.contactPostalCode = v; }
    public String getContactCountryCode() { return contactCountryCode; }
    public void setContactCountryCode(String v) { this.contactCountryCode = v; }
    public String getCardNumber() { return cardNumber; }
    public void setCardNumber(String cardNumber) { this.cardNumber = cardNumber; }
    public String getCardExpiration() { return cardExpiration; }
    public void setCardExpiration(String cardExpiration) { this.cardExpiration = cardExpiration; }
    public String getCardBrand() { return cardBrand; }
    public void setCardBrand(String cardBrand) { this.cardBrand = cardBrand; }
    public String getCardIssuerCountry() { return cardIssuerCountry; }
    public void setCardIssuerCountry(String v) { this.cardIssuerCountry = v; }
    public String getCardIssuerBank() { return cardIssuerBank; }
    public void setCardIssuerBank(String v) { this.cardIssuerBank = v; }
    public String getBankSwift() { return bankSwift; }
    public void setBankSwift(String bankSwift) { this.bankSwift = bankSwift; }
    public String getReturnUrl() { return returnUrl; }
    public void setReturnUrl(String returnUrl) { this.returnUrl = returnUrl; }
    public String getNotificationUrl() { return notificationUrl; }
    public void setNotificationUrl(String notificationUrl) { this.notificationUrl = notificationUrl; }
    public boolean isPreauthorization() { return preauthorization; }
    public void setPreauthorization(boolean preauthorization) { this.preauthorization = preauthorization; }
    public String getPreauthorizationState() { return preauthorizationState; }
    public void setPreauthorizationState(String v) { this.preauthorizationState = v; }
    public String getRecurrenceCycle() { return recurrenceCycle; }
    public void setRecurrenceCycle(String recurrenceCycle) { this.recurrenceCycle = recurrenceCycle; }
    public Integer getRecurrencePeriod() { return recurrencePeriod; }
    public void setRecurrencePeriod(Integer recurrencePeriod) { this.recurrencePeriod = recurrencePeriod; }
    public String getRecurrenceDateTo() { return recurrenceDateTo; }
    public void setRecurrenceDateTo(String recurrenceDateTo) { this.recurrenceDateTo = recurrenceDateTo; }
    public String getRecurrenceState() { return recurrenceState; }
    public void setRecurrenceState(String recurrenceState) { this.recurrenceState = recurrenceState; }
    public String getItemsJson() { return itemsJson; }
    public void setItemsJson(String itemsJson) { this.itemsJson = itemsJson; }
    public String getAdditionalParamsJson() { return additionalParamsJson; }
    public void setAdditionalParamsJson(String v) { this.additionalParamsJson = v; }
    public Scenario getScenario() { return scenario; }
    public void setScenario(Scenario scenario) { this.scenario = scenario; }
    public NotificationMode getNotificationMode() { return notificationMode; }
    public void setNotificationMode(NotificationMode notificationMode) { this.notificationMode = notificationMode; }
    public String getScheduledAction() { return scheduledAction; }
    public void setScheduledAction(String scheduledAction) { this.scheduledAction = scheduledAction; }
    public Instant getScheduledAt() { return scheduledAt; }
    public void setScheduledAt(Instant scheduledAt) { this.scheduledAt = scheduledAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
    public Instant getPaidAt() { return paidAt; }
    public void setPaidAt(Instant paidAt) { this.paidAt = paidAt; }
}
