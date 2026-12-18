package fr.mockworldline;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Les pages Thymeleaf se rendent sans erreur et chargent le DSFR embarqué ; Swagger et la doc sont servis. */
class WebUiTest extends AbstractIntegrationTest {

    @Test
    void pagesPrincipales() {
        String id = paidPayment("UI-1", 1990, "FINAL_AUTHORIZATION");
        String base = id.substring(0, id.indexOf('_'));
        for (String path : new String[] {"/", "/admin/payments", "/admin/payments/" + base, "/admin/webhooks",
                "/admin/api-calls", "/admin/merchants", "/admin/settings", "/docs"}) {
            Resp r = get(path);
            assertThat(r.status()).as(path + " : " + r.body()).isEqualTo(200);
            assertThat(r.body()).as(path).contains("fr-header").contains("dsfr.min.css").contains("Mock Worldline")
                    .doesNotContain(">null<").doesNotContain("GoPay");
        }
    }

    @Test
    void ressourcesDsfrServiesSansInternet() {
        assertThat(get("/webjars/gouvfr__dsfr/dist/dsfr.min.css").status()).isEqualTo(200);
        assertThat(get("/webjars/gouvfr__dsfr/dist/dsfr.module.min.js").status()).isEqualTo(200);
    }

    @Test
    void actionsDepuisLaFicheDuPaiement() {
        settings("{\"captureMode\":\"IMMEDIATE\"}");
        String id = paidPayment("UI-2", 1000, "FINAL_AUTHORIZATION");
        String base = id.substring(0, id.indexOf('_'));
        Resp r = postForm("/admin/payments/" + base + "/capture", "amount=10,00");
        assertThat(r.status()).isEqualTo(302);
        assertThat(merchant().payments().getPayment(id).getStatus()).isEqualTo("CAPTURED");

        Resp refund = postForm("/admin/payments/" + base + "/refund", "amount=4,00");
        assertThat(refund.status()).isEqualTo(302);
        assertThat(merchant().refunds().getRefunds(id).getRefunds()).hasSize(1);
    }

    @Test
    void reglagesDepuisLInterface() {
        Resp r = postForm("/admin/settings", "authMode=STRICT&defaultScenario=MANUAL&captureMode=IMMEDIATE&captureDelayMs=1000"
                + "&refundMode=ASYNC&refundDelayMs=1000&sessionTimeoutMinutes=180&duplicateRefundWindowSeconds=120"
                + "&webhookMode=NORMAL&forcedWebhookUrl=&duplicateCount=3&webhookDelayMs=1000&webhookRetryDelaysSeconds=1,2"
                + "&webhookMaxAttempts=3&autoDelayMs=300&echoResponseStatus=200&echoResponseDelayMs=0");
        assertThat(r.status()).as(r.body()).isEqualTo(302);
        assertThat(getJson("/mock/api/settings").get("authMode").asString()).isEqualTo("STRICT");
    }

    @Test
    void documentationEtOpenApi() {
        assertThat(get("/swagger-ui/index.html").status()).isEqualTo(200);
        Resp api = get("/v3/api-docs/1-tout");
        assertThat(api.status()).isEqualTo(200);
        assertThat(api.body()).contains("/v2/{merchantId}/hostedcheckouts").contains("/mock/api/reset");
        for (String slug : new String[] {"demarrage", "api-worldline", "webhooks", "scenarios-et-pannes", "erreurs",
                "doublons-et-pieges", "integration-spring-boot", "cycle-de-vie-et-sips", "identifiants-et-suivi"}) {
            Resp d = get("/docs/" + slug);
            assertThat(d.status()).as(slug).isEqualTo(200);
            assertThat(d.body()).as(slug).doesNotContain("GoPay").doesNotContain("gopay");
        }
    }
}
