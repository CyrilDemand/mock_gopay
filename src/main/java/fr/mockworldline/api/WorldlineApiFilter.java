package fr.mockworldline.api;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingRequestWrapper;
import org.springframework.web.util.ContentCachingResponseWrapper;

import fr.mockworldline.api.dto.WorldlineModels.ErrorResponse;
import fr.mockworldline.config.MockProperties;
import fr.mockworldline.domain.ApiCall;
import fr.mockworldline.domain.AuthMode;
import fr.mockworldline.domain.Merchant;
import fr.mockworldline.service.ApiCallJournal;
import fr.mockworldline.service.IdempotenceService;
import fr.mockworldline.service.MerchantService;
import fr.mockworldline.service.SettingsService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.ObjectMapper;

/**
 * Point d'entrée de l'API /v2 : authentification GCS v1HMAC (stricte ou permissive), idempotence
 * (X-GCS-Idempotence-Key) et journal des appels.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class WorldlineApiFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(WorldlineApiFilter.class);
    public static final String REAL_STATUS = "mock.realStatus";
    public static final String REAL_BODY = "mock.realBody";
    private static final String PREFIX = "GCS v1HMAC:";

    private final MerchantService merchants;
    private final SettingsService settings;
    private final IdempotenceService idempotence;
    private final ApiCallJournal journal;
    private final ObjectMapper json;
    private final Duration maxSkew;

    public WorldlineApiFilter(MerchantService merchants, SettingsService settings, IdempotenceService idempotence,
            ApiCallJournal journal, ObjectMapper json, MockProperties properties) {
        this.merchants = merchants;
        this.settings = settings;
        this.idempotence = idempotence;
        this.journal = journal;
        this.json = json;
        this.maxSkew = properties.getAuth().getMaxClockSkew();
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return !(uri.equals("/v2") || uri.startsWith("/v2/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long start = System.nanoTime();
        ContentCachingRequestWrapper req = new ContentCachingRequestWrapper(request, 64 * 1024);
        ContentCachingResponseWrapper resp = new ContentCachingResponseWrapper(response);
        String path = request.getRequestURI();
        String[] segments = path.split("/");
        String merchantId = segments.length > 2 ? segments[2] : null;
        String idemKey = request.getHeader("X-GCS-Idempotence-Key");
        String reservedKey = null;
        boolean replay = false;
        AuthContext auth = null;
        try {
            auth = authenticate(request, merchantId);
            request.setAttribute(AuthContext.ATTRIBUTE, auth);
            if (settings.get().getAuthMode() == AuthMode.STRICT && auth.problem() != null) {
                if (Boolean.TRUE.equals(auth.signatureValid())) {
                    writeError(resp, Errors.merchantNotAllowed(auth.problem()));
                } else {
                    writeError(resp, Errors.invalidAuthorization(auth.problem()));
                }
                return;
            }
            if (merchantId != null && segments.length > 3 && !merchants.merchantExists(merchantId)) {
                merchants.ensureMerchant(merchantId);
            }
            if (idemKey != null && !idemKey.isBlank() && "POST".equals(request.getMethod()) && !path.endsWith("/hostedcheckouts")) {
                String k = IdempotenceService.key(merchantId, request.getMethod(), path, idemKey);
                IdempotenceService.Stored stored = idempotence.begin(k);
                if (IdempotenceService.inProgress(stored)) {
                    writeError(resp, Errors.idempotenceInProgress(idemKey));
                    return;
                }
                if (stored != null) {
                    replay = true;
                    resp.setStatus(stored.status());
                    resp.setContentType("application/json");
                    resp.setHeader("X-GCS-Idempotence-Request-Timestamp", String.valueOf(stored.requestTimestamp()));
                    if (stored.body() != null) {
                        resp.getOutputStream().write(stored.body().getBytes(StandardCharsets.UTF_8));
                    }
                    return;
                }
                reservedKey = k;
            }
            chain.doFilter(req, resp);
            if (reservedKey != null) {
                Object realStatus = request.getAttribute(REAL_STATUS);
                if (realStatus instanceof Integer s) {
                    idempotence.complete(reservedKey, s, (String) request.getAttribute(REAL_BODY));
                } else if (resp.getStatus() < 500) {
                    idempotence.complete(reservedKey, resp.getStatus(), body(resp.getContentAsByteArray()));
                } else {
                    idempotence.release(reservedKey);
                }
                reservedKey = null;
            }
        } finally {
            if (reservedKey != null) {
                idempotence.release(reservedKey);
            }
            long ms = (System.nanoTime() - start) / 1_000_000;
            journal.add(new ApiCall(journal.nextId(), Instant.now(), request.getMethod(),
                    path + (request.getQueryString() == null ? "" : "?" + request.getQueryString()), merchantId,
                    auth == null ? null : auth.apiKeyId(), auth == null ? null : auth.signatureValid(),
                    auth == null ? null : auth.problem(), idemKey, replay, resp.getStatus(), ms,
                    truncate(body(req.getContentAsByteArray())), truncate(body(resp.getContentAsByteArray()))));
            resp.copyBodyToResponse();
        }
    }

    private AuthContext authenticate(HttpServletRequest request, String merchantId) {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith(PREFIX)) {
            return new AuthContext(merchantId, null, false, "En-tête Authorization absent ou ne commençant pas par « GCS v1HMAC: »");
        }
        String[] parts = header.substring(PREFIX.length()).split(":", 2);
        if (parts.length != 2) {
            return new AuthContext(merchantId, null, false, "En-tête Authorization mal formé (attendu GCS v1HMAC:<apiKeyId>:<signature>)");
        }
        String keyId = parts[0];
        String signature = parts[1];
        List<MerchantService.ApiKey> keys = merchants.apiKeys(keyId);
        if (keys.isEmpty()) {
            return new AuthContext(merchantId, keyId, false, "Clé API inconnue : " + keyId
                    + " (déclarez-la sur un groupe de marchands ou un PSPID dans la page Marchands)");
        }
        String date = request.getHeader("Date");
        Map<String, String> xgcs = new TreeMap<>();
        for (String name : Collections.list(request.getHeaderNames())) {
            String lower = name.toLowerCase();
            if (lower.startsWith("x-gcs")) {
                xgcs.put(lower, String.join(",", Collections.list(request.getHeaders(name))));
            }
        }
        String data = GcsSignature.dataToSign(request.getMethod(), request.getHeader("Content-Type"), date, xgcs,
                request.getRequestURI(), request.getQueryString());
        byte[] bytes = data.getBytes(StandardCharsets.UTF_8);
        boolean valid = keys.stream().anyMatch(k -> k.secret() != null && GcsSignature.same(GcsSignature.hmacBase64(k.secret(), bytes), signature));
        if (!valid) {
            return new AuthContext(merchantId, keyId, false, "Signature invalide pour la clé " + keyId
                    + " : le secret API configuré dans l'application ne correspond pas à celui du mock");
        }
        String skew = checkDate(date);
        if (skew != null) {
            return new AuthContext(merchantId, keyId, false, skew);
        }
        if (merchantId != null) {
            Merchant m = merchants.merchant(merchantId).orElse(null);
            if (m == null) {
                return new AuthContext(merchantId, keyId, true, "PSPID inconnu : " + merchantId);
            }
            if (!merchants.keyOpens(keyId, m)) {
                return new AuthContext(merchantId, keyId, true, "La clé " + keyId + " ne donne pas accès au PSPID " + merchantId
                        + " (ni sa clé propre, ni celle de son groupe de marchands)");
            }
        }
        return new AuthContext(merchantId, keyId, true, null);
    }

    private String checkDate(String date) {
        if (date == null) {
            return "En-tête Date absent";
        }
        try {
            ZonedDateTime d = ZonedDateTime.parse(date, DateTimeFormatter.RFC_1123_DATE_TIME);
            Duration diff = Duration.between(d.toInstant(), Instant.now()).abs();
            if (diff.compareTo(maxSkew) > 0) {
                return "En-tête Date trop éloigné de l'horloge du mock (" + diff.toMinutes() + " min)";
            }
            return null;
        } catch (RuntimeException e) {
            return "En-tête Date illisible (RFC 1123 attendu) : " + date;
        }
    }

    private void writeError(ContentCachingResponseWrapper resp, WorldlineApiException e) throws IOException {
        resp.setStatus(e.getHttpStatus());
        resp.setContentType("application/json");
        ErrorResponse body = new ErrorResponse(UUID.randomUUID().toString(), e.getErrors(), null);
        resp.getOutputStream().write(json.writeValueAsBytes(body));
        log.debug("Appel /v2 refusé : {}", e.getMessage());
    }

    private static String body(byte[] b) {
        return b == null || b.length == 0 ? null : new String(b, StandardCharsets.UTF_8);
    }

    private static String truncate(String s) {
        return s == null || s.length() <= 8000 ? s : s.substring(0, 8000) + "…";
    }
}
