package fr.mockgopay;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpRequest;

import org.junit.jupiter.api.Test;

/** Les pages Thymeleaf se rendent sans erreur et chargent le DSFR embarqué. */
class WebUiTest extends AbstractIntegrationTest {

    @Test
    void pagesPrincipales() {
        String t = token();
        long id = createPayment(t, "CMD-UI", 1990, null, null, "\"preauthorization\": true").get("id").asLong();
        payerAction(id, "PAY");
        for (String path : new String[] {"/", "/admin/payments", "/admin/payments?duplicates=true", "/admin/payments/" + id,
                "/admin/notifications", "/admin/settings", "/docs", "/mock/return?id=" + id}) {
            Resp r = get(path);
            assertThat(r.status()).as(path + " : " + r.body()).isEqualTo(200);
            assertThat(r.body()).as(path).contains("fr-header").contains("dsfr.min.css").doesNotContain(">null<");
        }
    }

    @Test
    void ressourcesDsfrServiesSansInternet() {
        Resp css = get("/webjars/gouvfr__dsfr/dist/dsfr.min.css");
        assertThat(css.status()).isEqualTo(200);
        assertThat(get("/webjars/gouvfr__dsfr/dist/dsfr.module.min.js").status()).isEqualTo(200);
        assertThat(get("/webjars/gouvfr__dsfr/dist/utility/icons/icons.min.css").status()).isEqualTo(200);
    }

    @Test
    void pageDePaiementEtPageDejaTraitee() {
        String gw = createPayment(token(), "CMD-UI2", 500).get("gw_url").asString();
        Resp page = send(HttpRequest.newBuilder(URI.create(gw)).GET());
        assertThat(page.status()).isEqualTo(200);
        assertThat(page.body()).contains("Choisissez votre moyen de paiement").contains("Carte bancaire").contains("Virement bancaire");
        send(HttpRequest.newBuilder(URI.create(gw + "/cancel")).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("redirect=false")));
        Resp done = send(HttpRequest.newBuilder(URI.create(gw)).GET());
        assertThat(done.body()).contains("Ce paiement est terminé");
    }

    @Test
    void creationDepuisLInterface() {
        Resp r = send(HttpRequest.newBuilder(URI.create(base() + "/admin/quick-payment"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("amount=12,50&currency=EUR&orderNumber=CMD-UI3&scenario=MANUAL"
                        + "&notificationMode=NORMAL&notificationUrl=" + enc(echoUrl()) + "&openGateway=false")));
        assertThat(r.status()).isEqualTo(302);
        assertThat(get("/mock/api/payments?order_number=CMD-UI3", null).json(json).get(0).get("amount").asLong()).isEqualTo(1250);
    }

    @Test
    void documentationEtOpenApi() {
        assertThat(get("/swagger-ui/index.html").status()).isEqualTo(200);
        Resp api = get("/v3/api-docs/1-tout");
        assertThat(api.status()).isEqualTo(200);
        assertThat(api.body()).contains("/api/payments/payment").contains("/mock/api/faults/{operation}").contains("order_number");
    }

    @Test
    void toutesLesPagesDeDocumentationEtLiensInternes() {
        for (String slug : new String[] {"demarrage", "api-gopay", "notifications", "scenarios-et-pannes", "erreurs",
                "doublons-et-pieges", "integration-spring-boot"}) {
            Resp r = get("/docs/" + slug);
            assertThat(r.status()).as(slug).isEqualTo(200);
            assertThat(r.body()).as(slug).contains("fr-sidemenu").doesNotContain(".md\"");
        }
        assertThat(get("/docs/doublons-et-pieges").body()).contains("href=\"/docs/integration-spring-boot\"");
        assertThat(get("/docs/inconnue").status()).isEqualTo(404);
    }
}
