package fr.mockworldline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.net.http.HttpRequest;

import org.junit.jupiter.api.Test;

import com.onlinepayments.ApiException;
import com.onlinepayments.AuthorizationException;
import com.onlinepayments.ReferenceException;
import com.onlinepayments.domain.CreatePaymentRequest;

import tools.jackson.databind.JsonNode;

/** Authentification GCS v1HMAC, PSPID, groupe de marchands, mode permissif / strict, routes non simulées. */
class AuthTest extends AbstractIntegrationTest {

    @Test
    void modePermissifAccepteToutEtCreeLesPspidInconnus() {
        var r = client("N-IMPORTE-QUOI", "mauvais-secret").merchant("BoutiqueInconnue")
                .hostedCheckout().createHostedCheckout(checkoutRequest("AUTH-1", 100, null, null, null));
        assertThat(r.getHostedCheckoutId()).isNotBlank();

        JsonNode merchants = getJson("/mock/api/merchants");
        assertThat(merchants.toString()).contains("BoutiqueInconnue");
    }

    @Test
    void modeStrictVerifieLaCleEtLaSignature() {
        settings("{\"authMode\":\"STRICT\"}");

        assertThat(merchant().hostedCheckout().createHostedCheckout(checkoutRequest("AUTH-2", 100, null, null, null))
                .getHostedCheckoutId()).isNotBlank();

        assertThatThrownBy(() -> client(API_KEY, "mauvais-secret").merchant(PSPID).hostedCheckout()
                .createHostedCheckout(checkoutRequest("AUTH-3", 100, null, null, null)))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(401);
                    assertThat(e.getErrors()).anySatisfy(err -> assertThat(err.getId()).isEqualTo("MISSING_OR_INVALID_AUTHORIZATION"));
                });

        assertThatThrownBy(() -> client("CLE-INCONNUE", API_SECRET).merchant(PSPID).hostedCheckout()
                .createHostedCheckout(checkoutRequest("AUTH-4", 100, null, null, null)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatusCode()).isEqualTo(401));
    }

    @Test
    void modeStrictLaCleDuGroupeOuvreToutesSesBoutiques() {
        settings("{\"authMode\":\"STRICT\"}");
        assertThat(merchant("BoutiqueLocal2").hostedCheckout().createHostedCheckout(checkoutRequest("AUTH-5", 100, null, null, null))
                .getHostedCheckoutId()).isNotBlank();

        assertThatThrownBy(() -> merchant("BoutiqueSeule").hostedCheckout()
                .createHostedCheckout(checkoutRequest("AUTH-6", 100, null, null, null)))
                .isInstanceOfSatisfying(AuthorizationException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(403);
                    assertThat(e.getErrors()).anySatisfy(err -> assertThat(err.getId()).isEqualTo("ACCESS_TO_MERCHANT_NOT_ALLOWED"));
                });

        assertThat(client("SEULE-API-KEY", "seule-api-secret").merchant("BoutiqueSeule").hostedCheckout()
                .createHostedCheckout(checkoutRequest("AUTH-7", 100, null, null, null)).getHostedCheckoutId()).isNotBlank();

        assertThatThrownBy(() -> merchant("PspidInexistant").hostedCheckout()
                .createHostedCheckout(checkoutRequest("AUTH-8", 100, null, null, null)))
                .isInstanceOf(AuthorizationException.class);
    }

    @Test
    void modeStrictSansEnteteAuthorization() {
        settings("{\"authMode\":\"STRICT\"}");
        Resp r = post("/v2/" + PSPID + "/hostedcheckouts", "{}");
        assertThat(r.status()).isEqualTo(401);
        assertThat(r.header("Content-Type")).contains("application/json");
        JsonNode body = r.json(json);
        assertThat(body.get("errorId").asString()).isNotBlank();
        assertThat(body.get("errors").get(0).get("id").asString()).isEqualTo("MISSING_OR_INVALID_AUTHORIZATION");
    }

    @Test
    void routeNonSimuleeRenvoieUne404AuFormatWorldline() {
        CreatePaymentRequest req = new CreatePaymentRequest();
        assertThatThrownBy(() -> merchant().payments().createPayment(req))
                .isInstanceOfSatisfying(ReferenceException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(404);
                    assertThat(e.getErrors().getFirst().getMessage()).contains("simul");
                });

        Resp raw = send(HttpRequest.newBuilder(URI.create(base() + "/v2/" + PSPID + "/products")).GET());
        assertThat(raw.status()).isEqualTo(404);
        assertThat(raw.json(json).get("errors").get(0).get("message").asString()).contains("/v2/" + PSPID + "/products");
    }

    @Test
    void journalDesAppelsApi() {
        createCheckout("AUTH-9", 100);
        JsonNode calls = getJson("/mock/api/api-calls");
        assertThat(calls.get(0).get("method").asString()).isEqualTo("POST");
        assertThat(calls.get(0).get("path").asString()).isEqualTo("/v2/" + PSPID + "/hostedcheckouts");
        assertThat(calls.get(0).get("status").asInt()).isEqualTo(201);
        assertThat(calls.get(0).get("apiKeyId").asString()).isEqualTo(API_KEY);
        assertThat(calls.get(0).get("signatureValid").asBoolean()).isTrue();
    }
}
