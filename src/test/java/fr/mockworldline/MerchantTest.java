package fr.mockworldline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.onlinepayments.AuthorizationException;

import tools.jackson.databind.JsonNode;

/** Marchands (PSPID) et groupes de marchands : configuration, gestion à chaud, interface. */
class MerchantTest extends AbstractIntegrationTest {

    @Test
    void configurationInitiale() {
        JsonNode groups = getJson("/mock/api/groups");
        assertThat(groups.toString()).contains("groupe-local").contains("MOCK-API-KEY");
        JsonNode merchants = getJson("/mock/api/merchants");
        assertThat(merchants.toString()).contains("BoutiqueLocal1").contains("BoutiqueLocal2").contains("BoutiqueSeule");
    }

    @Test
    void creationDUnGroupeEtDUnMarchandPuisUtilisationEnModeStrict() {
        Resp g = post("/mock/api/groups", """
                {"id":"groupe-b","name":"Groupe B","apiKeyId":"KEY-B","apiSecret":"secret-b",
                 "webhookKeyId":"WH-B","webhookSecret":"wh-secret-b","webhookUrls":[]}""");
        assertThat(g.status()).as(g.body()).isEqualTo(201);
        Resp m = post("/mock/api/merchants", """
                {"pspid":"BoutiqueB1","name":"Boutique B1","groupId":"groupe-b"}""");
        assertThat(m.status()).as(m.body()).isEqualTo(201);

        settings("{\"authMode\":\"STRICT\"}");
        assertThat(client("KEY-B", "secret-b").merchant("BoutiqueB1").hostedCheckout()
                .createHostedCheckout(checkoutRequest("M-1", 100, null, null, null)).getHostedCheckoutId()).isNotBlank();
        assertThatThrownBy(() -> client("KEY-B", "secret-b").merchant(PSPID).hostedCheckout()
                .createHostedCheckout(checkoutRequest("M-2", 100, null, null, null))).isInstanceOf(AuthorizationException.class);

        assertThat(post("/mock/api/merchants", "{\"pspid\":\"BoutiqueB1\",\"groupId\":\"groupe-b\"}").status()).isEqualTo(409);
        assertThat(post("/mock/api/merchants", "{\"pspid\":\"BoutiqueX\",\"groupId\":\"groupe-inexistant\"}").status()).isEqualTo(400);
    }

    @Test
    void suppressionDUnMarchand() {
        assertThat(delete("/mock/api/merchants/BoutiqueLocal2").status()).isEqualTo(204);
        assertThat(getJson("/mock/api/merchants").toString()).doesNotContain("BoutiqueLocal2");
        assertThat(delete("/mock/api/merchants/BoutiqueLocal2").status()).isEqualTo(404);
    }

    @Test
    void lesPaiementsSontFiltresParPspid() {
        createCheckout("M-3", 100);
        merchant("BoutiqueLocal2").hostedCheckout().createHostedCheckout(checkoutRequest("M-4", 100, null, null, null));
        assertThat(getJson("/mock/api/hostedcheckouts?merchantId=BoutiqueLocal2").size()).isEqualTo(1);
    }

    @Test
    void pageMarchands() {
        Resp r = get("/admin/merchants");
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.body()).contains("BoutiqueLocal1").contains("groupe-local").contains("MOCK-API-KEY").contains("PSPID");
    }

    @Test
    void creationDepuisLInterface() {
        Resp r = postForm("/admin/merchants", "pspid=BoutiqueUi&name=Boutique+UI&groupId=groupe-local");
        assertThat(r.status()).isEqualTo(302);
        assertThat(getJson("/mock/api/merchants").toString()).contains("BoutiqueUi");
    }
}
