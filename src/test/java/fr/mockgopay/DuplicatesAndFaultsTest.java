package fr.mockgopay;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpTimeoutException;
import java.time.Duration;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

class DuplicatesAndFaultsTest extends AbstractIntegrationTest {

    @Test
    void deuxPaiementsAvecLeMemeOrderNumberSontAcceptesEtSignales() {
        String t = token();
        long a = createPayment(t, "CMD-DUP", 1000).get("id").asLong();
        long b = createPayment(t, "CMD-DUP", 1000).get("id").asLong();
        assertThat(a).isNotEqualTo(b);
        JsonNode list = get("/mock/api/payments?order_number=CMD-DUP", null).json(json);
        assertThat(list.size()).isEqualTo(2);
        assertThat(list.get(0).get("duplicate_order_number").asBoolean()).isTrue();
        assertThat(detail(b).get("same_order_number_ids").get(0).asLong()).isEqualTo(a);
    }

    @Test
    void optionDeRejetDesDoublonsRenvoie112() {
        put("/mock/api/settings", "{\"reject_duplicate_order_number\":true}");
        String t = token();
        createPayment(t, "CMD-DUP2", 1000);
        Resp r = postJson("/api/payments/payment", paymentJson("CMD-DUP2", 1000, null, null, null), t);
        assertThat(r.status()).isEqualTo(409);
        assertThat(firstErrorCode(r.json(json))).isEqualTo(112);
    }

    @Test
    void erreurApresExecutionCreeQuandMemeLePaiement() {
        put("/mock/api/faults/CREATE_PAYMENT", "{\"mode\":\"ERROR_AFTER\",\"remaining\":1,\"latency_ms\":0,\"http_status\":502}");
        String t = token();
        Resp failed = postJson("/api/payments/payment", paymentJson("CMD-FAULT", 1000, null, null, null), t);
        assertThat(failed.status()).isEqualTo(502);
        assertThat(firstErrorCode(failed.json(json))).isEqualTo(100);
        // le client réessaie : doublon
        createPayment(t, "CMD-FAULT", 1000);
        assertThat(get("/mock/api/payments?order_number=CMD-FAULT", null).json(json).size()).isEqualTo(2);
    }

    @Test
    void erreurAvantExecutionNeCreeRienEtNeDureQueLeNombreDAppelsDemande() {
        put("/mock/api/faults/CREATE_PAYMENT", "{\"mode\":\"ERROR_BEFORE\",\"remaining\":2,\"latency_ms\":0,\"http_status\":500}");
        String t = token();
        assertThat(postJson("/api/payments/payment", paymentJson("CMD-F2", 1000, null, null, null), t).status()).isEqualTo(500);
        assertThat(postJson("/api/payments/payment", paymentJson("CMD-F2", 1000, null, null, null), t).status()).isEqualTo(500);
        assertThat(get("/mock/api/payments?order_number=CMD-F2", null).json(json).size()).isZero();
        createPayment(t, "CMD-F2", 1000);
    }

    @Test
    void latenceProvoqueUnTimeoutClientAlorsQueLeRemboursementEstFait() throws Exception {
        String t = token();
        long id = createPayment(t, "CMD-SLOW", 1000).get("id").asLong();
        payerAction(id, "PAY");
        put("/mock/api/faults/REFUND", "{\"mode\":\"NONE\",\"remaining\":0,\"latency_ms\":1500,\"http_status\":500}");
        HttpClient client = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();
        HttpRequest req = HttpRequest.newBuilder(URI.create(base() + "/api/payments/payment/" + id + "/refund"))
                .timeout(Duration.ofMillis(500))
                .header("Authorization", "Bearer " + t)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("amount=1000")).build();
        boolean timedOut = false;
        try {
            client.send(req, java.net.http.HttpResponse.BodyHandlers.ofString());
        } catch (HttpTimeoutException e) {
            timedOut = true;
        }
        assertThat(timedOut).isTrue();
        await("remboursement effectué malgré le timeout", Duration.ofSeconds(5),
                () -> "REFUNDED".equals(status(t, id).get("state").asString()));
    }

    @Test
    void indisponibiliteDuStatut() {
        String t = token();
        long id = createPayment(t, "CMD-503", 1000).get("id").asLong();
        put("/mock/api/faults/PAYMENT_STATUS", "{\"mode\":\"ERROR_BEFORE\",\"remaining\":-1,\"latency_ms\":0,\"http_status\":503}");
        assertThat(get("/api/payments/payment/" + id, t).status()).isEqualTo(503);
        assertThat(get("/api/payments/payment/" + id, t).status()).isEqualTo(503);
        delete("/mock/api/faults");
        assertThat(get("/api/payments/payment/" + id, t).status()).isEqualTo(200);
    }
}
