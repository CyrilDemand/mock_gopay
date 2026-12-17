package fr.mockgopay.domain;

/** Comportement des notifications (webhooks) d'un paiement. Via additional_params « mock_notification ». */
public enum NotificationMode {
    NORMAL("Normal", "Une notification par changement d'état, rejouée tant que le marchand ne répond pas 2xx."),
    NONE("Perdue", "Aucune notification n'est envoyée : le marchand doit interroger l'état lui-même (polling)."),
    DUPLICATE("Dupliquée", "Chaque notification est envoyée plusieurs fois, quasi simultanément."),
    DELAYED("Retardée", "Chaque notification part avec un retard (souvent après le retour navigateur sur return_url).");

    private final String label;
    private final String description;

    NotificationMode(String label, String description) {
        this.label = label;
        this.description = description;
    }

    public String getLabel() { return label; }
    public String getDescription() { return description; }
}
