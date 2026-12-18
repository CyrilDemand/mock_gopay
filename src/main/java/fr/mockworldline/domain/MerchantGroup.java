package fr.mockworldline.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Groupe de marchands (Merchant Portal) : une clé API et une clé webhook partagées par tous ses PSPID.
 */
@Entity
@Table(name = "merchant_group")
public class MerchantGroup {

    @Id
    private String id;
    private String name;
    private String apiKeyId;
    private String apiSecret;
    private String webhookKeyId;
    private String webhookSecret;
    /** URL(s) de webhook configurées pour le groupe (une par ligne). */
    @Column(length = 2000)
    private String webhookUrls;
    private Instant createdAt = Instant.now();

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getApiKeyId() { return apiKeyId; }
    public void setApiKeyId(String apiKeyId) { this.apiKeyId = apiKeyId; }
    public String getApiSecret() { return apiSecret; }
    public void setApiSecret(String apiSecret) { this.apiSecret = apiSecret; }
    public String getWebhookKeyId() { return webhookKeyId; }
    public void setWebhookKeyId(String webhookKeyId) { this.webhookKeyId = webhookKeyId; }
    public String getWebhookSecret() { return webhookSecret; }
    public void setWebhookSecret(String webhookSecret) { this.webhookSecret = webhookSecret; }
    public String getWebhookUrls() { return webhookUrls; }
    public void setWebhookUrls(String webhookUrls) { this.webhookUrls = webhookUrls; }
    public Instant getCreatedAt() { return createdAt; }
}
