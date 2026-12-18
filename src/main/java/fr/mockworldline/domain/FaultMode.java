package fr.mockworldline.domain;

/** Type de panne injectée sur une opération. */
public enum FaultMode {
    NONE("Aucune panne"),
    ERROR_BEFORE("Erreur 500 sans effet (l'opération n'est pas exécutée)"),
    ERROR_AFTER("Erreur 500 après exécution (l'opération EST exécutée : piège à doublons)");

    private final String label;

    FaultMode(String label) { this.label = label; }

    public String getLabel() { return label; }
}
