package fr.mockgopay;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Tests de bout en bout : vrai serveur HTTP sur port aléatoire, vrais appels comme le ferait l'application marchande,
 * vraies notifications reçues par le récepteur de test intégré.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

    protected static final long GOID = 8123456789L;

    @Value("${local.server.port}")
    protected int port;

    @Autowired
    protected ObjectMapper json;

    protected final HttpClient http = HttpClient.newBuilder()
            .proxy(HttpClient.Builder.NO_PROXY)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public record Resp(int status, String body, HttpResponse<String> raw) {
        public JsonNode json(ObjectMapper m) {
            return m.readTree(body);
        }
    }

    @BeforeEach
    void resetMock() {
        delete("/mock/api/data");
        delete("/mock/api/faults");
        post("/mock/api/settings/reset", null);
        delete("/mock/api/echo");
        post("/mock/api/shops/reset", null);
    }

    protected String base() {
        return "http://localhost:" + port;
    }

    protected String echoUrl() {
        return base() + "/mock/echo/notify";
    }

    // ------------------------------------------------------------------ HTTP

    protected Resp send(HttpRequest.Builder b) {
        try {
            HttpResponse<String> r = http.send(b.timeout(Duration.ofSeconds(30)).build(), HttpResponse.BodyHandlers.ofString());
            return new Resp(r.statusCode(), r.body(), r);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    protected Resp get(String path, String token) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base() + path)).GET().header("Accept", "application/json");
        if (token != null) {
            b.header("Authorization", "Bearer " + token);
        }
        return send(b);
    }

    protected Resp get(String path) {
        return send(HttpRequest.newBuilder(URI.create(base() + path)).GET());
    }

    protected Resp post(String path, String jsonBody) {
        return postJson(path, jsonBody, null);
    }

    protected Resp postJson(String path, String jsonBody, String token) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base() + path))
                .header("Content-Type", "application/json").header("Accept", "application/json")
                .POST(jsonBody == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(jsonBody));
        if (token != null) {
            b.header("Authorization", "Bearer " + token);
        }
        return send(b);
    }

    protected Resp postForm(String path, String form, String authorization) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base() + path))
                .header("Content-Type", "application/x-www-form-urlencoded").header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(form == null ? "" : form));
        if (authorization != null) {
            b.header("Authorization", authorization);
        }
        return send(b);
    }

    protected Resp put(String path, String jsonBody) {
        return send(HttpRequest.newBuilder(URI.create(base() + path)).header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(jsonBody)));
    }

    protected Resp delete(String path) {
        return send(HttpRequest.newBuilder(URI.create(base() + path)).DELETE());
    }

    // ------------------------------------------------------------------ GoPay

    protected static String basic(String id, String secret) {
        return "Basic " + Base64.getEncoder().encodeToString((id + ":" + secret).getBytes(StandardCharsets.UTF_8));
    }

    protected String token(String scope) {
        Resp r = postForm("/api/oauth2/token", "grant_type=client_credentials&scope=" + scope, basic("1234567890", "mock-secret"));
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        return r.json(json).get("access_token").asString();
    }

    protected String token() {
        return token("payment-all");
    }

    protected String paymentJson(String orderNumber, long amount, String scenario, String notification, String extra) {
        StringBuilder params = new StringBuilder();
        if (scenario != null) {
            params.append("{\"name\":\"mock_scenario\",\"value\":\"").append(scenario).append("\"}");
        }
        if (notification != null) {
            if (!params.isEmpty()) {
                params.append(',');
            }
            params.append("{\"name\":\"mock_notification\",\"value\":\"").append(notification).append("\"}");
        }
        return """
                {
                  "payer": {"allowed_payment_instruments": ["PAYMENT_CARD","BANK_ACCOUNT"], "default_payment_instrument": "PAYMENT_CARD",
                            "contact": {"first_name": "Marianne", "last_name": "Dupont", "email": "m@example.org"}},
                  "target": {"type": "ACCOUNT", "goid": %d},
                  "amount": %d, "currency": "EUR", "order_number": "%s", "order_description": "Test",
                  "items": [{"type": "ITEM", "name": "Article", "amount": %d, "count": 1}],
                  "additional_params": [%s],
                  "callback": {"return_url": "http://localhost:9999/retour", "notification_url": "%s"},
                  "lang": "FR"%s
                }""".formatted(GOID, amount, orderNumber, amount, params, echoUrl(), extra == null ? "" : "," + extra);
    }

    protected JsonNode createPayment(String token, String orderNumber, long amount, String scenario, String notification, String extra) {
        Resp r = postJson("/api/payments/payment", paymentJson(orderNumber, amount, scenario, notification, extra), token);
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        return r.json(json);
    }

    protected JsonNode createPayment(String token, String orderNumber, long amount) {
        return createPayment(token, orderNumber, amount, null, null, null);
    }

    protected JsonNode status(String token, long id) {
        Resp r = get("/api/payments/payment/" + id, token);
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        return r.json(json);
    }

    protected void payerAction(long id, String action) {
        Resp r = post("/mock/api/payments/" + id + "/payer-action", "{\"action\":\"" + action + "\"}");
        assertThat(r.status()).as(r.body()).isEqualTo(200);
    }

    protected JsonNode detail(long id) {
        Resp r = get("/mock/api/payments/" + id, null);
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        return r.json(json);
    }

    protected JsonNode echo() {
        return get("/mock/api/echo", null).json(json);
    }

    protected static int firstErrorCode(JsonNode body) {
        return body.get("errors").get(0).get("error_code").asInt();
    }

    protected static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    protected static void await(String what, Duration max, BooleanSupplier condition) {
        long end = System.nanoTime() + max.toNanos();
        while (System.nanoTime() < end) {
            if (condition.getAsBoolean()) {
                return;
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        throw new AssertionError("Délai dépassé en attendant : " + what);
    }
}
