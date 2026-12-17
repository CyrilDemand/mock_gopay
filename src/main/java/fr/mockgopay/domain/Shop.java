package fr.mockgopay.domain;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Boutique GoPay : un GoID et les identifiants API (client_id / client_secret) qui y donnent accès.
 * Plusieurs boutiques peuvent partager le même client_id (un compte qui gère plusieurs boutiques).
 */
@Entity
@Table(name = "shop")
public class Shop {

    @Id
    private Long goid;
    private String name;
    private String clientId;
    private String clientSecret;
    private Instant createdAt;

    public Long getGoid() { return goid; }
    public void setGoid(Long goid) { this.goid = goid; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getClientId() { return clientId; }
    public void setClientId(String clientId) { this.clientId = clientId; }
    public String getClientSecret() { return clientSecret; }
    public void setClientSecret(String clientSecret) { this.clientSecret = clientSecret; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
