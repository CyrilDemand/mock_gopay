package fr.mockgopay.auth;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Set;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import fr.mockgopay.api.GopayApiException;
import fr.mockgopay.api.GopayErrorCode;
import fr.mockgopay.config.MockProperties;
import fr.mockgopay.service.SettingsService;
import fr.mockgopay.service.ShopService;

/** Émission et vérification des jetons OAuth2 (client_credentials), stockés en mémoire. */
@Service
public class TokenService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final MockProperties properties;
    private final SettingsService settings;
    private final ShopService shops;
    private final Map<String, AuthContext> tokens = new ConcurrentHashMap<>();

    public TokenService(MockProperties properties, SettingsService settings, ShopService shops) {
        this.properties = properties;
        this.settings = settings;
        this.shops = shops;
    }

    public record IssuedToken(String token, AuthContext context) {
    }

    public IssuedToken issue(String authorizationHeader, String grantType, String scope) {
        String[] credentials = decodeBasic(authorizationHeader);
        if (grantType == null || grantType.isBlank()) {
            throw GopayApiException.validation(GopayErrorCode.MANDATORY, "grant_type", "grant_type est obligatoire (client_credentials)");
        }
        if (!"client_credentials".equals(grantType)) {
            throw new GopayApiException(HttpStatus.FORBIDDEN, GopayErrorCode.UNSUPPORTED_GRANT, "grant_type",
                    "Seul grant_type=client_credentials est supporté");
        }
        if (scope == null || scope.isBlank()) {
            throw GopayApiException.validation(GopayErrorCode.MANDATORY, "scope", "scope est obligatoire (payment-create ou payment-all)");
        }
        if (!AuthContext.SCOPE_CREATE.equals(scope) && !AuthContext.SCOPE_ALL.equals(scope)) {
            throw GopayApiException.validation(GopayErrorCode.WRONG_FORMAT, "scope", "scope inconnu : " + scope);
        }
        Set<Long> goids = null;
        if (Boolean.TRUE.equals(settings.get().getStrictAuth())) {
            goids = shops.goidsFor(credentials[0], credentials[1]);
            if (goids.isEmpty()) {
                throw GopayApiException.unauthorized(GopayErrorCode.WRONG_CREDENTIALS,
                        "ClientID ou ClientSecret incorrect (voir la page Boutiques du mock)");
            }
        }
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = "MOCK" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        AuthContext ctx = new AuthContext(credentials[0], scope, goids,
                Instant.now().plus(properties.getAuth().getTokenTtl()));
        tokens.put(token, ctx);
        return new IssuedToken(token, ctx);
    }

    public long ttlSeconds() {
        return properties.getAuth().getTokenTtl().toSeconds();
    }

    /** Vérifie l'en-tête Authorization: Bearer ... et le scope requis. */
    public AuthContext authenticate(String authorizationHeader, boolean requiresAll) {
        if (authorizationHeader == null || !authorizationHeader.regionMatches(true, 0, "Bearer ", 0, 7)) {
            throw GopayApiException.unauthorized(GopayErrorCode.UNAUTHORIZED_ACCESS,
                    "En-tête « Authorization: Bearer <access_token> » absent");
        }
        String token = authorizationHeader.substring(7).trim();
        AuthContext ctx = Optional.ofNullable(tokens.get(token)).orElseThrow(() -> GopayApiException.unauthorized(
                GopayErrorCode.UNAUTHORIZED_ACCESS, "Jeton inconnu ou révoqué (redémarrage du mock ?) : redemandez un jeton"));
        if (ctx.expiresAt().isBefore(Instant.now())) {
            tokens.remove(token);
            throw GopayApiException.unauthorized(GopayErrorCode.UNAUTHORIZED_ACCESS, "Jeton expiré : redemandez un jeton");
        }
        if (requiresAll && !AuthContext.SCOPE_ALL.equals(ctx.scope())) {
            throw GopayApiException.unauthorized(GopayErrorCode.UNAUTHORIZED_ACCESS,
                    "Le scope payment-create ne permet que la création de paiement : utilisez payment-all");
        }
        // Les boutiques se modifient à chaud : un jeton déjà émis suit les GoID actuels de son client_id.
        return ctx.restricted() ? ctx.withGoids(shops.goidsFor(ctx.clientId())) : ctx;
    }

    public int activeTokens() {
        return tokens.size();
    }

    /** Révoque tous les jetons (simule leur perte côté GoPay). */
    public int revokeAll() {
        int n = tokens.size();
        tokens.clear();
        return n;
    }

    @Scheduled(fixedDelay = 60_000)
    public void purgeExpired() {
        Instant now = Instant.now();
        tokens.values().removeIf(c -> c.expiresAt().isBefore(now));
    }

    private static String[] decodeBasic(String header) {
        if (header == null || !header.regionMatches(true, 0, "Basic ", 0, 6)) {
            throw GopayApiException.unauthorized(GopayErrorCode.WRONG_CREDENTIALS,
                    "En-tête « Authorization: Basic base64(client_id:client_secret) » absent");
        }
        String decoded;
        try {
            decoded = new String(Base64.getDecoder().decode(header.substring(6).trim()), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw GopayApiException.unauthorized(GopayErrorCode.WRONG_CREDENTIALS, "En-tête Basic mal encodé");
        }
        int idx = decoded.indexOf(':');
        if (idx < 0) {
            throw GopayApiException.unauthorized(GopayErrorCode.WRONG_CREDENTIALS, "En-tête Basic mal formé (client_id:client_secret attendu)");
        }
        return new String[] {decoded.substring(0, idx), decoded.substring(idx + 1)};
    }
}
