package fr.mockgopay;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpRequest;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/** Plusieurs boutiques (GoID) avec leurs identifiants, gérées à chaud. */
class ShopTest extends AbstractIntegrationTest {

    private String tokenFor(String clientId, String secret) {
        Resp r = postForm("/api/oauth2/token", "grant_type=client_credentials&scope=payment-all", basic(clientId, secret));
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        return r.json(json).get("access_token").asString();
    }

    private int tokenStatus(String clientId, String secret) {
        return postForm("/api/oauth2/token", "grant_type=client_credentials&scope=payment-all", basic(clientId, secret)).status();
    }

    private Resp createOn(long goid, String token, String orderNumber) {
        return postJson("/api/payments/payment",
                paymentJson(orderNumber, 1000, null, null, null).replace(String.valueOf(GOID), String.valueOf(goid)), token);
    }

    private Resp putShop(long goid, String name, String clientId, String secret) {
        return put("/mock/api/shops/" + goid, """
                {"name": "%s", "client_id": "%s", "client_secret": "%s"}""".formatted(name, clientId, secret));
    }

    private JsonNode shop(long goid) {
        for (JsonNode s : get("/mock/api/shops", null).json(json)) {
            if (s.get("goid").asLong() == goid) {
                return s;
            }
        }
        return null;
    }

    @Test
    void boutiquesDeLaConfigurationSontCreees() {
        assertThat(shop(GOID).get("name").asString()).isEqualTo("Boutique principale");
        assertThat(shop(GOID).get("client_id").asString()).isEqualTo("1234567890");
        assertThat(shop(8222222222L).get("name").asString()).isEqualTo("Boutique B");
        // ancienne syntaxe mock.auth.clients[].goids
        assertThat(shop(8333333333L).get("client_id").asString()).isEqualTo("3333333333");
        assertThat(tokenStatus("3333333333", "secret-c")).isEqualTo(200);
    }

    @Test
    void chaqueBoutiqueNePeutUtiliserQueSonGoid() {
        String b = tokenFor("2222222222", "secret-b");
        Resp ok = createOn(8222222222L, b, "CMD-B1");
        assertThat(ok.status()).as(ok.body()).isEqualTo(200);
        assertThat(ok.json(json).get("target").get("goid").asLong()).isEqualTo(8222222222L);

        assertThat(createOn(GOID, b, "CMD-B2").status()).isEqualTo(403);
        long idB = ok.json(json).get("id").asLong();
        assertThat(get("/api/payments/payment/" + idB, token()).status()).isEqualTo(403);
        assertThat(get("/api/payments/payment/" + idB, b).status()).isEqualTo(200);
    }

    @Test
    void ajoutModificationEtSuppressionAChaud() {
        assertThat(tokenStatus("4444444444", "s1")).isEqualTo(403);

        Resp created = putShop(8444444444L, "Boutique D", "4444444444", "s1");
        assertThat(created.status()).as(created.body()).isEqualTo(200);
        String t = tokenFor("4444444444", "s1");
        assertThat(createOn(8444444444L, t, "CMD-D1").status()).isEqualTo(200);

        assertThat(putShop(8444444444L, "Boutique D renommée", "4444444444", "s2").status()).isEqualTo(200);
        assertThat(shop(8444444444L).get("name").asString()).isEqualTo("Boutique D renommée");
        assertThat(tokenStatus("4444444444", "s1")).isEqualTo(403);
        assertThat(tokenStatus("4444444444", "s2")).isEqualTo(200);

        assertThat(delete("/mock/api/shops/8444444444").status()).isEqualTo(200);
        assertThat(shop(8444444444L)).isNull();
        assertThat(tokenStatus("4444444444", "s2")).isEqualTo(403);
        // un jeton déjà émis perd l'accès à la boutique supprimée
        assertThat(createOn(8444444444L, t, "CMD-D2").status()).isEqualTo(403);
    }

    @Test
    void unClientPeutAvoirPlusieursBoutiques() {
        String t = tokenFor("2222222222", "secret-b");
        assertThat(putShop(8555555555L, "Boutique B bis", "2222222222", "secret-b").status()).isEqualTo(200);
        // le jeton émis avant l'ajout voit la nouvelle boutique
        assertThat(createOn(8555555555L, t, "CMD-B3").status()).isEqualTo(200);
        assertThat(createOn(8222222222L, t, "CMD-B4").status()).isEqualTo(200);
    }

    @Test
    void unClientIdGardeUnSeulSecret() {
        assertThat(putShop(8666666666L, "Boutique B ter", "2222222222", "nouveau").status()).isEqualTo(200);
        assertThat(tokenStatus("2222222222", "secret-b")).isEqualTo(403);
        String t = tokenFor("2222222222", "nouveau");
        assertThat(createOn(8222222222L, t, "CMD-B5").status()).isEqualTo(200);
        assertThat(shop(8222222222L).get("client_secret").asString()).isEqualTo("nouveau");
    }

    @Test
    void validationDesBoutiques() {
        Resp r = putShop(8777777777L, "", "", "");
        assertThat(r.status()).isEqualTo(409);
        assertThat(r.body()).contains("name").contains("client_id").contains("client_secret");
        assertThat(delete("/mock/api/shops/1").status()).isEqualTo(404);
    }

    @Test
    void reinitialisationRevientALaConfiguration() {
        putShop(8888888888L, "Temporaire", "8888888888", "x");
        delete("/mock/api/shops/" + GOID);
        assertThat(post("/mock/api/shops/reset", null).status()).isEqualTo(200);
        assertThat(shop(8888888888L)).isNull();
        assertThat(shop(GOID)).isNotNull();
    }

    // ------------------------------------------------------------------ interface

    private Resp postAdminForm(String path, String form) {
        return send(HttpRequest.newBuilder(URI.create(base() + path))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)));
    }

    @Test
    void pageBoutiques() {
        createPayment(token(), "CMD-P1", 1000);
        Resp page = get("/admin/shops");
        assertThat(page.status()).as(page.body()).isEqualTo(200);
        assertThat(page.body()).contains("Boutique principale").contains("8123456789").contains("Boutique B")
                .contains("2222222222").contains("secret-b").doesNotContain(">null<");

        Resp created = postAdminForm("/admin/shops", "goid=8999999999&name=" + enc("Boutique créée") + "&clientId=9999999999&clientSecret=abc");
        assertThat(created.status()).isEqualTo(302);
        assertThat(shop(8999999999L).get("name").asString()).isEqualTo("Boutique créée");
        assertThat(get("/admin/shops").body()).contains("Boutique créée");
        assertThat(get("/admin/shops?edit=8999999999").body()).contains("value=\"Boutique créée\"");

        assertThat(postAdminForm("/admin/shops/8999999999/delete", "").status()).isEqualTo(302);
        assertThat(shop(8999999999L)).isNull();
    }

    @Test
    void erreurDeSaisieDansLaPageBoutiques() {
        Resp r = postAdminForm("/admin/shops", "goid=&name=&clientId=&clientSecret=");
        assertThat(r.status()).isEqualTo(302);
        assertThat(get("/mock/api/shops", null).json(json).size()).isEqualTo(3);
    }

    @Test
    void lesBoutiquesApparaissentDansLInterface() {
        long idA = createPayment(token(), "CMD-A", 1000).get("id").asLong();
        long idB = createOn(8222222222L, tokenFor("2222222222", "secret-b"), "CMD-B").json(json).get("id").asLong();

        String list = get("/admin/payments").body();
        assertThat(list).contains("Boutique principale").contains("Boutique B");

        String filtered = get("/admin/payments?goid=8222222222").body();
        assertThat(filtered).contains("CMD-B").doesNotContain("CMD-A");

        assertThat(get("/admin/payments/" + idB).body()).contains("Boutique B");
        assertThat(get("/admin/payments/" + idA).body()).contains("Boutique principale");

        String dashboard = get("/").body();
        assertThat(dashboard).contains("<option value=\"8222222222\"").contains("Boutique B").contains("secret-b");

        String gw = detail(idB).get("payment").get("gw_url").asString();
        assertThat(send(HttpRequest.newBuilder(URI.create(gw)).GET()).body()).contains("Boutique B");
    }

    @Test
    void creationDepuisLInterfaceSurUneAutreBoutique() {
        Resp r = postAdminForm("/admin/quick-payment", "amount=10&currency=EUR&orderNumber=CMD-QB&scenario=MANUAL"
                + "&notificationMode=NORMAL&goid=8222222222&openGateway=false");
        assertThat(r.status()).isEqualTo(302);
        assertThat(get("/mock/api/payments?order_number=CMD-QB", null).json(json).get(0).get("goid").asLong()).isEqualTo(8222222222L);
    }

    @Test
    void paiementDUneBoutiqueSupprimeeResteAffichable() {
        long id = createOn(8222222222L, tokenFor("2222222222", "secret-b"), "CMD-ORPH").json(json).get("id").asLong();
        delete("/mock/api/shops/8222222222");
        Resp r = get("/admin/payments/" + id);
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.body()).contains("8222222222").doesNotContain(">null<");
        assertThat(get("/admin/payments").status()).isEqualTo(200);
    }
}
