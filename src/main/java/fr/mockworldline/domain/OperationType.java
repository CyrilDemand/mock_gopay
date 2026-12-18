package fr.mockworldline.domain;

public enum OperationType {
    AUTHORIZATION("Paiement"), CAPTURE("Capture"), CANCEL("Annulation"), REFUND("Remboursement");

    private final String label;

    OperationType(String label) { this.label = label; }

    public String getLabel() { return label; }
}
