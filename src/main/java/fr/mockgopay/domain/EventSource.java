package fr.mockgopay.domain;

/** Origine d'un évènement de l'historique d'un paiement. */
public enum EventSource {
    API("API GoPay"), GATEWAY("Passerelle"), ADMIN("Administration"), PILOTAGE("API de pilotage"),
    SCHEDULER("Planificateur"), NOTIFICATION("Notification");

    private final String label;

    EventSource(String label) { this.label = label; }

    public String getLabel() { return label; }
}
