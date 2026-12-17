package fr.mockgopay.auth;

import java.time.Instant;
import java.util.Set;

/**
 * Client authentifié par un jeton Bearer.
 *
 * @param goids GoID des boutiques accessibles, relus à chaque appel ; {@code null} = toutes (mode non strict, interface)
 */
public record AuthContext(String clientId, String scope, Set<Long> goids, Instant expiresAt) {

    public static final String SCOPE_CREATE = "payment-create";
    public static final String SCOPE_ALL = "payment-all";

    /** Contexte utilisé par l'interface et l'API de pilotage : aucun contrôle. */
    public static final AuthContext INTERNAL = new AuthContext("mock-admin", SCOPE_ALL, null, Instant.MAX);

    public boolean canAccessGoid(Long goid) {
        return goids == null || goids.contains(goid);
    }

    public boolean restricted() {
        return goids != null;
    }

    public AuthContext withGoids(Set<Long> newGoids) {
        return new AuthContext(clientId, scope, newGoids, expiresAt);
    }
}
