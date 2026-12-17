package fr.mockgopay.auth;

import java.time.Instant;
import java.util.List;

/** Client authentifié par un jeton Bearer. goids vide = tous autorisés (mode non strict). */
public record AuthContext(String clientId, String scope, List<Long> goids, Instant expiresAt) {

    public static final String SCOPE_CREATE = "payment-create";
    public static final String SCOPE_ALL = "payment-all";

    /** Contexte utilisé par l'interface et l'API de pilotage : aucun contrôle. */
    public static final AuthContext INTERNAL = new AuthContext("mock-admin", SCOPE_ALL, List.of(), Instant.MAX);

    public boolean canAccessGoid(Long goid) {
        return goids.isEmpty() || goids.contains(goid);
    }
}
