package fr.mockworldline.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Compte marchand Worldline, identifié par son PSPID (le {merchantId} des URL /v2/{merchantId}/...).
 * Ses clés sont les siennes ou, à défaut, celles de son groupe de marchands.
 */
@Entity
@Table(name = "merchant")
public class Merchant {

    @Id
    private String pspid;
    private String name;
    private String groupId;
    private String apiKeyId;
    private String apiSecret;
    private String webhookKeyId;
    private String webhookSecret;
    @Column(length = 2000)
    private String webhookUrls;
    /** Créé automatiquement au premier appel (mode d'authentification permissif). */
    private boolean autoCreated;
    private Instant createdAt = Instant.now();

    public String getPspid() { return pspid; }
    public void setPspid(String pspid) { this.pspid = pspid; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getGroupId() { return groupId; }
    public void setGroupId(String groupId) { this.groupId = groupId; }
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
    public boolean isAutoCreated() { return autoCreated; }
    public void setAutoCreated(boolean autoCreated) { this.autoCreated = autoCreated; }
    public Instant getCreatedAt() { return createdAt; }
}
