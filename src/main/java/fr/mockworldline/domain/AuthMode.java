package fr.mockworldline.domain;

/** Contrôle de l'authentification GCS v1HMAC des appels à l'API /v2. */
public enum AuthMode {
    /** Toute clé et toute signature acceptées ; un PSPID inconnu est créé à la volée. Les anomalies sont journalisées. */
    PERMISSIVE("Permissif"),
    /** Comme Worldline : clé connue, signature valide, PSPID autorisé pour la clé (sa propre clé ou celle de son groupe). */
    STRICT("Strict");

    private final String label;

    AuthMode(String label) { this.label = label; }

    public String getLabel() { return label; }
}
