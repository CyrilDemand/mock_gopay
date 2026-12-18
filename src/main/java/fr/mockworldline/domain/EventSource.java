package fr.mockworldline.domain;

/** Origine d'un évènement de l'historique d'un paiement. */
public enum EventSource {
    API("API Worldline"), CHECKOUT("Page de paiement"), ADMIN("Administration"), PILOTAGE("API de pilotage"),
    SCHEDULER("Planificateur"), WEBHOOK("Webhook");

    private final String label;

    EventSource(String label) { this.label = label; }

    public String getLabel() { return label; }
}
