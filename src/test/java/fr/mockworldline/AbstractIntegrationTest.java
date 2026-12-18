package fr.mockworldline;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import com.onlinepayments.ClientInterface;
import com.onlinepayments.CommunicatorConfiguration;
import com.onlinepayments.Factory;
import com.onlinepayments.authentication.AuthorizationType;
import com.onlinepayments.domain.AmountOfMoney;
import com.onlinepayments.domain.CardPaymentMethodSpecificInputBase;
import com.onlinepayments.domain.CreateHostedCheckoutRequest;
import com.onlinepayments.domain.CreateHostedCheckoutResponse;
import com.onlinepayments.domain.Feedbacks;
import com.onlinepayments.domain.HostedCheckoutSpecificInput;
import com.onlinepayments.domain.Order;
import com.onlinepayments.domain.OrderReferences;
import com.onlinepayments.merchant.MerchantClientInterface;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Tests de bout en bout : vrai serveur HTTP sur port aléatoire, appelé avec le SDK Java officiel Worldline Direct,
 * exactement comme le ferait l'application marchande (signature GCS v1HMAC comprise).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

    protected static final String PSPID = "BoutiqueLocal1";
    protected static final String API_KEY = "MOCK-API-KEY";
    protected static final String API_SECRET = "mock-api-secret";
    protected static final String WEBHOOK_KEY = "MOCK-WEBHOOK-KEY";
    protected static final String WEBHOOK_SECRET = "mock-webhook-secret";

    @Value("${local.server.port}")
    protected int port;

    @Autowired
    protected ObjectMapper json;

    private final List<ClientInterface> clients = new ArrayList<>();

    protected final HttpClient http = HttpClient.newBuilder()
            .proxy(HttpClient.Builder.NO_PROXY)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public record Resp(int status, String body, HttpResponse<String> raw) {
        public JsonNode json(ObjectMapper m) {
            return m.readTree(body);
        }

        public String header(String name) {
            return raw.headers().firstValue(name).orElse(null);
        }
    }

    @BeforeEach
    void resetMock() {
        Resp r = post("/mock/api/reset", null);
        assertThat(r.status()).as(r.body()).isEqualTo(200);
    }

    @AfterEach
    void closeClients() throws Exception {
        for (ClientInterface c : clients) {
            c.close();
        }
        clients.clear();
    }

    protected String base() {
        return "http://localhost:" + port;
    }

    protected String echoUrl() {
        return base() + "/mock/echo/webhook";
    }

    // ------------------------------------------------------------------ SDK Worldline

    protected ClientInterface client(String apiKeyId, String secret) {
        CommunicatorConfiguration configuration = new CommunicatorConfiguration()
                .withApiEndpoint(URI.create(base()))
                .withApiKeyId(apiKeyId)
                .withSecretApiKey(secret)
                .withAuthorizationType(AuthorizationType.V1HMAC)
                .withConnectTimeout(5000)
                .withSocketTimeout(30000)
                .withIntegrator("tests-mock-worldline");
        ClientInterface c = Factory.createClient(configuration);
        clients.add(c);
        return c;
    }

    protected MerchantClientInterface merchant() {
        return client(API_KEY, API_SECRET).merchant(PSPID);
    }

    protected MerchantClientInterface merchant(String pspid) {
        return client(API_KEY, API_SECRET).merchant(pspid);
    }

    /** Requête de création d'un hosted checkout, comme l'enverrait une boutique. */
    protected CreateHostedCheckoutRequest checkoutRequest(String reference, long amount, String authorizationMode,
            String merchantParameters, String webhookUrl) {
        AmountOfMoney money = new AmountOfMoney();
        money.setAmount(amount);
        money.setCurrencyCode("EUR");
        OrderReferences refs = new OrderReferences();
        refs.setMerchantReference(reference);
        refs.setMerchantParameters(merchantParameters);
        Order order = new Order();
        order.setAmountOfMoney(money);
        order.setReferences(refs);
        HostedCheckoutSpecificInput hc = new HostedCheckoutSpecificInput();
        hc.setReturnUrl("http://localhost:8080/commande/retour");
        hc.setLocale("fr_FR");
        CreateHostedCheckoutRequest req = new CreateHostedCheckoutRequest();
        req.setOrder(order);
        req.setHostedCheckoutSpecificInput(hc);
        if (authorizationMode != null) {
            CardPaymentMethodSpecificInputBase card = new CardPaymentMethodSpecificInputBase();
            card.setAuthorizationMode(authorizationMode);
            req.setCardPaymentMethodSpecificInput(card);
        }
        if (webhookUrl != null) {
            Feedbacks f = new Feedbacks();
            f.setWebhooksUrls(List.of(webhookUrl));
            req.setFeedbacks(f);
        }
        return req;
    }

    protected CreateHostedCheckoutResponse createCheckout(String reference, long amount) {
        return merchant().hostedCheckout().createHostedCheckout(checkoutRequest(reference, amount, null, null, null));
    }

    /** Action du client sur la page de paiement (PAY, DECLINE, CANCEL, EXPIRE), via l'API de pilotage. */
    protected JsonNode customer(String hostedCheckoutId, String action) {
        return customer(hostedCheckoutId, action, null);
    }

    protected JsonNode customer(String hostedCheckoutId, String action, String cardNumber) {
        String body = "{\"action\":\"" + action + "\"" + (cardNumber == null ? "" : ",\"cardNumber\":\"" + cardNumber + "\"") + "}";
        Resp r = post("/mock/api/hostedcheckouts/" + hostedCheckoutId + "/customer-action", body);
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        return r.json(json);
    }

    /** Crée un hosted checkout et le fait payer par le client ; renvoie l'id du paiement (xxx_0). */
    protected String paidPayment(String reference, long amount, String authorizationMode) {
        CreateHostedCheckoutResponse hc = merchant().hostedCheckout()
                .createHostedCheckout(checkoutRequest(reference, amount, authorizationMode, null, null));
        return customer(hc.getHostedCheckoutId(), "PAY").get("paymentId").asString();
    }

    protected void settings(String jsonPatch) {
        Resp r = patch("/mock/api/settings", jsonPatch);
        assertThat(r.status()).as(r.body()).isEqualTo(200);
    }

    // ------------------------------------------------------------------ HTTP brut

    protected Resp send(HttpRequest.Builder b) {
        try {
            HttpResponse<String> r = http.send(b.timeout(Duration.ofSeconds(30)).build(), HttpResponse.BodyHandlers.ofString());
            return new Resp(r.statusCode(), r.body(), r);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    protected Resp get(String path) {
        return send(HttpRequest.newBuilder(URI.create(base() + path)).GET().header("Accept", "application/json"));
    }

    protected JsonNode getJson(String path) {
        Resp r = get(path);
        assertThat(r.status()).as(path + " : " + r.body()).isEqualTo(200);
        return r.json(json);
    }

    protected Resp post(String path, String jsonBody) {
        return send(HttpRequest.newBuilder(URI.create(base() + path))
                .header("Content-Type", "application/json").header("Accept", "application/json")
                .POST(jsonBody == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(jsonBody)));
    }

    protected Resp postForm(String path, String form) {
        return send(HttpRequest.newBuilder(URI.create(base() + path))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form == null ? "" : form)));
    }

    protected Resp put(String path, String jsonBody) {
        return send(HttpRequest.newBuilder(URI.create(base() + path)).header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(jsonBody)));
    }

    protected Resp patch(String path, String jsonBody) {
        return send(HttpRequest.newBuilder(URI.create(base() + path)).header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(jsonBody)));
    }

    protected Resp delete(String path) {
        return send(HttpRequest.newBuilder(URI.create(base() + path)).DELETE());
    }

    protected static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    protected static void await(String what, BooleanSupplier condition) {
        long deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        throw new AssertionError("Délai dépassé en attendant : " + what);
    }
}
