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
import jakarta.persistence.Table;

/** Ligne d'historique d'un paiement (appel d'API, changement d'état, alerte doublon...). */
@Entity
@Table(name = "payment_event", indexes = @Index(name = "idx_event_payment", columnList = "paymentId"))
public class PaymentEvent {

    public enum Level { INFO, SUCCESS, WARNING, ERROR }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long paymentId;
    private Instant at;
    @Enumerated(EnumType.STRING)
    private EventSource source;
    @Enumerated(EnumType.STRING)
    private Level level = Level.INFO;
    @Column(length = 2000)
    private String message;

    public PaymentEvent() {
    }

    public PaymentEvent(Long paymentId, EventSource source, Level level, String message) {
        this.paymentId = paymentId;
        this.source = source;
        this.level = level;
        this.message = message;
        this.at = Instant.now();
    }

    public String getAlertClass() {
        return switch (level) {
            case INFO -> "fr-badge--info";
            case SUCCESS -> "fr-badge--success";
            case WARNING -> "fr-badge--warning";
            case ERROR -> "fr-badge--error";
        };
    }

    public Long getId() { return id; }
    public Long getPaymentId() { return paymentId; }
    public Instant getAt() { return at; }
    public EventSource getSource() { return source; }
    public Level getLevel() { return level; }
    public String getMessage() { return message; }
}
