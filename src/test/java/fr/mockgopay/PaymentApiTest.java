package fr.mockgopay;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

class PaymentApiTest extends AbstractIntegrationTest {

    @Test
    void creationRenvoieUnPaiementCreatedAvecGwUrl() {
        JsonNode p = createPayment(token(), "CMD-1", 1990);
        assertThat(p.get("id").asLong()).isGreaterThan(3_000_000_000L);
        assertThat(p.get("state").asString()).isEqualTo("CREATED");
        assertThat(p.get("amount").asLong()).isEqualTo(1990);
        assertThat(p.get("order_number").asString()).isEqualTo("CMD-1");
        assertThat(p.get("target").get("goid").asLong()).isEqualTo(GOID);
        assertThat(p.get("gw_url").asString()).startsWith(base() + "/gw/v3/");
        assertThat(p.get("payer").get("contact").get("email").asString()).isEqualTo("m@example.org");
    }

    @Test
    void validationRenvoieToutesLesErreursEn409() {
        Resp r = postJson("/api/payments/payment", """
                {"target":{"type":"ACCOUNT","goid":8123456789},"currency":"XXX","callback":{"return_url":"pas-une-url"}}""", token());
        assertThat(r.status()).isEqualTo(409);
        List<String> fields = new ArrayList<>();
        r.json(json).get("errors").forEach(e -> fields.add(e.get("field").asString() + ":" + e.get("error_code").asInt()));
        assertThat(fields).contains("amount:110", "currency:111", "order_number:110", "callback.return_url:111");
    }

    @Test
    void jsonIllisibleRenvoie400() {
        Resp r = postJson("/api/payments/payment", "{pas du json", token());
        assertThat(r.status()).isEqualTo(400);
        assertThat(firstErrorCode(r.json(json))).isEqualTo(111);
    }

    @Test
    void goidNonAutoriseEstRefuse() {
        Resp r = postJson("/api/payments/payment", paymentJson("CMD-G", 100, null, null, null).replace("8123456789", "999"), token());
        assertThat(r.status()).isEqualTo(403);
    }

    @Test
    void scenarioInconnuEstSignale() {
        Resp r = postJson("/api/payments/payment", paymentJson("CMD-S", 100, "N_EXISTE_PAS", null, null), token());
        assertThat(r.status()).isEqualTo(409);
        assertThat(r.json(json).get("errors").get(0).get("field").asString()).isEqualTo("additional_params.mock_scenario");
    }

    @Test
    void paiementInconnuRenvoie404() {
        Resp r = get("/api/payments/payment/42", token());
        assertThat(r.status()).isEqualTo(404);
        assertThat(firstErrorCode(r.json(json))).isEqualTo(304);
    }

    @Test
    void parcoursPasserelleNavigateurJusquAuRetourBoutique() {
        String t = token();
        JsonNode p = createPayment(t, "CMD-GW", 2500);
        long id = p.get("id").asLong();
        String gwUrl = p.get("gw_url").asString();

        Resp page = send(HttpRequest.newBuilder(URI.create(gwUrl)).GET());
        assertThat(page.status()).isEqualTo(200);
        assertThat(page.body()).contains("CMD-GW").contains("25,00");

        Resp submit = send(HttpRequest.newBuilder(URI.create(gwUrl + "/pay"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("instrument=PAYMENT_CARD&cardNumber=" + enc("5555 5555 5555 4444") + "&cardExpiration=1230")));
        assertThat(submit.status()).isEqualTo(302);
        String location = submit.raw().headers().firstValue("Location").orElseThrow();
        assertThat(location).endsWith("/gw/v3/" + gwUrl.substring(gwUrl.lastIndexOf('/') + 1) + "/return");

        Resp ret = send(HttpRequest.newBuilder(URI.create(gwUrl).resolve(location)).GET());
        assertThat(ret.status()).isEqualTo(302);
        assertThat(ret.raw().headers().firstValue("Location").orElseThrow()).isEqualTo("http://localhost:9999/retour?id=" + id);

        JsonNode s = status(t, id);
        assertThat(s.get("state").asString()).isEqualTo("PAID");
        assertThat(s.get("payment_instrument").asString()).isEqualTo("PAYMENT_CARD");
        assertThat(s.get("payer").get("payment_card").get("card_number").asString()).isEqualTo("555555******4444");
        assertThat(s.get("payer").get("payment_card").get("card_brand").asString()).isEqualTo("MASTERCARD");
    }

    @Test
    void secondPaiementSurLaPasserelleEstIgnore() {
        String t = token();
        JsonNode p = createPayment(t, "CMD-2X", 1000);
        String gwUrl = p.get("gw_url").asString();
        HttpRequest.Builder pay = HttpRequest.newBuilder(URI.create(gwUrl + "/pay"))
                .header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString("instrument=PAYMENT_CARD"));
        assertThat(send(pay).raw().headers().firstValue("Location").orElseThrow()).endsWith("/return");
        // Second onglet / double clic : on revient sur la passerelle sans nouvelle opération
        assertThat(send(pay).raw().headers().firstValue("Location").orElseThrow()).endsWith(gwUrl.substring(gwUrl.indexOf("/gw/")));
        long paidEvents = 0;
        for (JsonNode n : detail(p.get("id").asLong()).get("notifications")) {
            if ("PAID".equals(n.get("state_at_trigger").asString())) {
                paidEvents++;
            }
        }
        assertThat(paidEvents).isEqualTo(1);
    }

    @Test
    void refusCarteLaissePaiementOuvertPuisLePayeurReessaie() {
        String t = token();
        long id = createPayment(t, "CMD-DECL", 1000).get("id").asLong();
        Resp r = post("/mock/api/payments/" + id + "/payer-action", "{\"action\":\"DECLINE\",\"sub_state\":\"_5007\"}");
        assertThat(r.status()).isEqualTo(200);
        JsonNode s = status(t, id);
        assertThat(s.get("state").asString()).isEqualTo("PAYMENT_METHOD_CHOSEN");
        assertThat(s.get("sub_state").asString()).isEqualTo("_5007");
        payerAction(id, "PAY");
        assertThat(status(t, id).get("state").asString()).isEqualTo("PAID");
        assertThat(status(t, id).has("sub_state")).isFalse();
    }

    @Test
    void actionPayeurSurPaiementTermineRenvoie409() {
        long id = createPayment(token(), "CMD-END", 1000).get("id").asLong();
        payerAction(id, "CANCEL");
        Resp r = post("/mock/api/payments/" + id + "/payer-action", "{\"action\":\"PAY\"}");
        assertThat(r.status()).isEqualTo(409);
        assertThat(firstErrorCode(r.json(json))).isEqualTo(303);
    }

    @Test
    void scenarioAutoPaidPasseAPaidTout() {
        String t = token();
        long id = createPayment(t, "CMD-AUTO", 1000, "AUTO_PAID", null, null).get("id").asLong();
        assertThat(status(t, id).get("state").asString()).isEqualTo("CREATED");
        await("PAID", Duration.ofSeconds(5), () -> "PAID".equals(status(t, id).get("state").asString()));
    }

    @Test
    void scenarioPayeApresExpiration() {
        String t = token();
        long id = createPayment(t, "CMD-LATE", 1000, "AUTO_PAID_AFTER_TIMEOUT", null, null).get("id").asLong();
        await("TIMEOUTED", Duration.ofSeconds(5), () -> "TIMEOUTED".equals(status(t, id).get("state").asString()));
        await("PAID", Duration.ofSeconds(5), () -> "PAID".equals(status(t, id).get("state").asString()));
    }

    @Test
    void scenarioVirementEnAttentePuisPaye() {
        String t = token();
        long id = createPayment(t, "CMD-BANK", 1000, "AUTO_BANK_TRANSFER", null, null).get("id").asLong();
        await("_101", Duration.ofSeconds(5), () -> "_101".equals(status(t, id).path("sub_state").asString("")));
        await("PAID", Duration.ofSeconds(5), () -> "PAID".equals(status(t, id).get("state").asString()));
        assertThat(status(t, id).get("payment_instrument").asString()).isEqualTo("BANK_ACCOUNT");
    }

    @Test
    void forcageDEtatSansControle() {
        String t = token();
        long id = createPayment(t, "CMD-F", 1000).get("id").asLong();
        payerAction(id, "TIMEOUT");
        Resp r = post("/mock/api/payments/" + id + "/state", "{\"state\":\"PAID\",\"sub_state\":\"_3001\",\"notify\":false}");
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        assertThat(status(t, id).get("state").asString()).isEqualTo("PAID");
    }

    @Test
    void expirationAutomatiqueDesPaiementsNonFinalises() {
        put("/mock/api/settings", "{\"payment_timeout_minutes\":0}");
        String t = token();
        long id = createPayment(t, "CMD-NOEXP", 1000).get("id").asLong();
        assertThat(detail(id).has("expires_at")).isFalse();
    }
}
