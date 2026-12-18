package fr.mockworldline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.onlinepayments.domain.AmountOfMoney;
import com.onlinepayments.domain.CreateHostedCheckoutResponse;
import com.onlinepayments.domain.RefundRequest;
import com.onlinepayments.domain.SendTestRequest;
import com.onlinepayments.domain.ValidateCredentialsRequest;
import com.onlinepayments.domain.WebhooksEvent;
import com.onlinepayments.webhooks.SignatureValidationException;

import tools.jackson.databind.JsonNode;

/** Webhooks signés (X-GCS-Signature) envoyés à l'application marchande, rejeux, doublons, désordre. */
class WebhookTest extends AbstractIntegrationTest {

    private WebhookReceiver receiver;

    @BeforeEach
    void startReceiver() throws Exception {
        receiver = new WebhookReceiver();
        settings("{\"captureMode\":\"IMMEDIATE\"}");
    }

    @AfterEach
    void stopReceiver() {
        receiver.close();
    }

    private String pay(String reference, String merchantParameters) {
        CreateHostedCheckoutResponse hc = merchant().hostedCheckout()
                .createHostedCheckout(checkoutRequest(reference, 1990, "SALE", merchantParameters, receiver.url()));
        return customer(hc.getHostedCheckoutId(), "PAY").get("paymentId").asString();
    }

    private List<String> types() {
        return receiver.received().stream().map(r -> r.verify(WEBHOOK_KEY, WEBHOOK_SECRET).getType()).toList();
    }

    @Test
    void paiementEnvoieDesWebhooksSignesLisiblesParLeSdk() {
        String id = pay("WH-1", null);
        await("webhook payment.captured", () -> types().contains("payment.captured"));

        WebhookReceiver.Received captured = receiver.received().stream()
                .filter(r -> r.body().contains("payment.captured")).findFirst().orElseThrow();
        assertThat(captured.header("X-GCS-KeyId")).isEqualTo(WEBHOOK_KEY);
        assertThat(captured.header("X-GCS-Signature")).isNotBlank();
        assertThat(captured.header("retry-count")).isEqualTo("0");
        assertThat(captured.header("Content-Type")).startsWith("application/json");

        WebhooksEvent e = captured.verify(WEBHOOK_KEY, WEBHOOK_SECRET);
        assertThat(e.getApiVersion()).isEqualTo("v1");
        assertThat(e.getId()).isNotBlank();
        assertThat(e.getCreated()).isNotBlank();
        assertThat(e.getMerchantId()).isEqualTo(PSPID);
        assertThat(e.getPayment().getId()).isEqualTo(id);
        assertThat(e.getPayment().getStatus()).isEqualTo("CAPTURED");
        assertThat(e.getPayment().getPaymentOutput().getReferences().getMerchantReference()).isEqualTo("WH-1");
        assertThat(types()).contains("payment.created");

        assertThatThrownBy(() -> captured.verify(WEBHOOK_KEY, "pas-le-bon-secret")).isInstanceOf(SignatureValidationException.class);
    }

    @Test
    void boutiqueAvecSaPropreCleWebhook() {
        CreateHostedCheckoutResponse hc = client("SEULE-API-KEY", "seule-api-secret").merchant("BoutiqueSeule").hostedCheckout()
                .createHostedCheckout(checkoutRequest("WH-2", 100, "SALE", null, receiver.url()));
        customer(hc.getHostedCheckoutId(), "PAY");
        await("webhook", () -> !receiver.received().isEmpty());
        WebhookReceiver.Received r = receiver.received().getFirst();
        assertThat(r.header("X-GCS-KeyId")).isEqualTo("SEULE-WEBHOOK-KEY");
        assertThat(r.verify("SEULE-WEBHOOK-KEY", "seule-webhook-secret").getMerchantId()).isEqualTo("BoutiqueSeule");
    }

    @Test
    void rejeuQuandLeMarchandRepondEnErreur() {
        receiver.respondWith(500, 500);
        pay("WH-3", "mock_webhooks=NORMAL");
        await("rejeu réussi", () -> receiver.received().stream()
                .anyMatch(r -> r.body().contains("payment.captured") && "1".equals(r.header("retry-count")))
                || receiver.received().stream().anyMatch(r -> "1".equals(r.header("retry-count"))));

        await("toutes les livraisons terminées", () -> {
            JsonNode list = getJson("/mock/api/webhooks");
            for (JsonNode d : list) {
                if (!"DELIVERED".equals(d.get("status").asString())) {
                    return false;
                }
            }
            return list.size() >= 2;
        });
        JsonNode list = getJson("/mock/api/webhooks");
        int totalAttempts = 0;
        for (JsonNode d : list) {
            totalAttempts += d.get("attempts").asInt();
        }
        assertThat(totalAttempts).isEqualTo(list.size() + 2);
    }

    @Test
    void abandonApresLeNombreMaximalDeTentatives() {
        receiver.respondWith(503, 503, 503, 503, 503, 503, 503, 503);
        settings("{\"webhookMaxAttempts\":2,\"webhookRetryDelaysSeconds\":[1]}");
        CreateHostedCheckoutResponse hc = merchant().hostedCheckout()
                .createHostedCheckout(checkoutRequest("WH-4", 100, "FINAL_AUTHORIZATION", null, receiver.url()));
        customer(hc.getHostedCheckoutId(), "PAY");
        await("abandon", () -> getJson("/mock/api/webhooks").toString().contains("ABANDONED"));
    }

    @Test
    void modeDuplicateEnvoiePlusieursFoisLeMemeEvenement() {
        pay("WH-5", "mock_webhooks=DUPLICATE");
        await("doublons", () -> receiver.received().stream().filter(r -> r.body().contains("payment.captured")).count() >= 2);
        List<String> ids = receiver.received().stream().filter(r -> r.body().contains("payment.captured"))
                .map(r -> r.verify(WEBHOOK_KEY, WEBHOOK_SECRET).getId()).distinct().toList();
        assertThat(ids).hasSize(1);
    }

    @Test
    void modeNonePerdLesWebhooks() throws Exception {
        pay("WH-6", "mock_webhooks=NONE");
        Thread.sleep(800);
        assertThat(receiver.received()).isEmpty();
        assertThat(getJson("/mock/api/webhooks").toString()).contains("SKIPPED");
    }

    @Test
    void modeOutOfOrderEnvoieLeDernierEvenementEnPremier() {
        pay("WH-7", "mock_webhooks=OUT_OF_ORDER");
        await("deux webhooks", () -> receiver.received().size() >= 2);
        assertThat(types().getFirst()).isEqualTo("payment.captured");
        assertThat(types()).contains("payment.created");
    }

    @Test
    void sansUrlDeWebhookLaLivraisonEstMarqueeNonEnvoyee() {
        CreateHostedCheckoutResponse hc = createCheckout("WH-8", 100);
        customer(hc.getHostedCheckoutId(), "PAY");
        await("livraison non envoyée", () -> getJson("/mock/api/webhooks").toString().contains("SKIPPED"));
        assertThat(getJson("/mock/api/webhooks").get(0).get("lastError").asString()).contains("URL");
    }

    @Test
    void urlForceeRemplaceCelleDeLaRequete() {
        settings("{\"forcedWebhookUrl\":\"" + receiver.url() + "\"}");
        CreateHostedCheckoutResponse hc = merchant().hostedCheckout()
                .createHostedCheckout(checkoutRequest("WH-9", 100, "SALE", null, "https://boutique.example/webhooks"));
        customer(hc.getHostedCheckoutId(), "PAY");
        await("webhook reçu", () -> !receiver.received().isEmpty());
    }

    @Test
    void urlConfigureeSurLeGroupeDeMarchands() {
        Resp r = put("/mock/api/groups/groupe-local", """
                {"name":"Groupe local","apiKeyId":"MOCK-API-KEY","apiSecret":"mock-api-secret",
                 "webhookKeyId":"MOCK-WEBHOOK-KEY","webhookSecret":"mock-webhook-secret","webhookUrls":["%s"]}"""
                .formatted(receiver.url()));
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        CreateHostedCheckoutResponse hc = createCheckout("WH-10", 100);
        customer(hc.getHostedCheckoutId(), "PAY");
        await("webhook reçu", () -> !receiver.received().isEmpty());
    }

    @Test
    void remboursementEnvoieRefundRequestedPuisRefunded() {
        settings("{\"refundMode\":\"ASYNC\",\"refundDelayMs\":300}");
        String id = pay("WH-11", null);
        AmountOfMoney m = new AmountOfMoney();
        m.setAmount(500L);
        m.setCurrencyCode("EUR");
        RefundRequest req = new RefundRequest();
        req.setAmountOfMoney(m);
        merchant().payments().refundPayment(id, req);

        await("refund.refund_requested", () -> types().contains("refund.refund_requested"));
        await("payment.refunded", () -> types().contains("payment.refunded"));
        WebhooksEvent requested = receiver.received().stream().map(r -> r.verify(WEBHOOK_KEY, WEBHOOK_SECRET))
                .filter(e -> e.getType().equals("refund.refund_requested")).findFirst().orElseThrow();
        assertThat(requested.getRefund().getRefundOutput().getAmountOfMoney().getAmount()).isEqualTo(500L);
    }

    @Test
    void renvoiManuelDepuisLePilotage() {
        pay("WH-12", null);
        await("webhook", () -> types().contains("payment.captured"));
        int before = receiver.received().size();
        JsonNode delivery = getJson("/mock/api/webhooks").get(0);
        Resp r = post("/mock/api/webhooks/" + delivery.get("id").asLong() + "/resend", null);
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        await("renvoi", () -> receiver.received().size() > before);
    }

    @Test
    void sendTestWebhookEtValidateCredentials() {
        SendTestRequest test = new SendTestRequest();
        test.setUrl(receiver.url());
        merchant().webhooks().sendTestWebhook(test);
        await("payment.test", () -> !receiver.received().isEmpty());
        assertThat(receiver.received().getFirst().verify(WEBHOOK_KEY, WEBHOOK_SECRET).getType()).isEqualTo("payment.test");

        ValidateCredentialsRequest ok = new ValidateCredentialsRequest();
        ok.setKey(WEBHOOK_KEY);
        ok.setSecret(WEBHOOK_SECRET);
        assertThat(merchant().webhooks().validateWebhookCredentials(ok).getResult()).isEqualTo("Valid");

        ValidateCredentialsRequest ko = new ValidateCredentialsRequest();
        ko.setKey(WEBHOOK_KEY);
        ko.setSecret("faux");
        assertThat(merchant().webhooks().validateWebhookCredentials(ko).getResult()).isEqualTo("Invalid");
    }

    @Test
    void recepteurDeTestIntegreVerifieLaSignature() {
        CreateHostedCheckoutResponse hc = merchant().hostedCheckout()
                .createHostedCheckout(checkoutRequest("WH-13", 100, "SALE", null, echoUrl()));
        customer(hc.getHostedCheckoutId(), "PAY");
        await("écho", () -> getJson("/mock/api/echo").size() >= 2);
        JsonNode first = getJson("/mock/api/echo").get(0);
        assertThat(first.get("signatureValid").asBoolean()).isTrue();
        assertThat(first.get("keyId").asString()).isEqualTo(WEBHOOK_KEY);
        assertThat(first.get("merchantId").asString()).isEqualTo(PSPID);
    }
}
