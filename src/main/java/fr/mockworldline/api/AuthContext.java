package fr.mockworldline.api;

/** Résultat de l'authentification d'un appel /v2 (attribut de requête {@link #ATTRIBUTE}). */
public record AuthContext(String merchantId, String apiKeyId, Boolean signatureValid, String problem) {

    public static final String ATTRIBUTE = "mock.auth";
}
