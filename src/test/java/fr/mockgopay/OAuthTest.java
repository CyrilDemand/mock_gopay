package fr.mockgopay;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class OAuthTest extends AbstractIntegrationTest {

    @Test
    void emetUnJetonBearerPourUnClientConnu() {
        Resp r = postForm("/api/oauth2/token", "grant_type=client_credentials&scope=payment-all", basic("1234567890", "mock-secret"));
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.json(json).get("token_type").asString()).isEqualTo("bearer");
        assertThat(r.json(json).get("expires_in").asLong()).isEqualTo(1800);
        assertThat(r.json(json).get("access_token").asString()).isNotBlank();
    }

    @Test
    void refuseDeMauvaisIdentifiantsAvecErreur202() {
        Resp r = postForm("/api/oauth2/token", "grant_type=client_credentials&scope=payment-all", basic("1234567890", "faux"));
        assertThat(r.status()).isEqualTo(403);
        assertThat(firstErrorCode(r.json(json))).isEqualTo(202);
        assertThat(r.json(json).get("date_issued").asString()).isNotBlank();
    }

    @Test
    void sansAuthentificationBasicLaRequeteEstRefusee() {
        Resp r = postForm("/api/oauth2/token", "grant_type=client_credentials&scope=payment-all", null);
        assertThat(r.status()).isEqualTo(403);
        assertThat(firstErrorCode(r.json(json))).isEqualTo(202);
    }

    @Test
    void scopeManquantOuInconnu() {
        Resp missing = postForm("/api/oauth2/token", "grant_type=client_credentials", basic("1234567890", "mock-secret"));
        assertThat(missing.status()).isEqualTo(409);
        assertThat(firstErrorCode(missing.json(json))).isEqualTo(110);

        Resp unknown = postForm("/api/oauth2/token", "grant_type=client_credentials&scope=tout", basic("1234567890", "mock-secret"));
        assertThat(unknown.status()).isEqualTo(409);
        assertThat(firstErrorCode(unknown.json(json))).isEqualTo(111);
    }

    @Test
    void grantTypeNonSupporte() {
        Resp r = postForm("/api/oauth2/token", "grant_type=password&scope=payment-all", basic("1234567890", "mock-secret"));
        assertThat(r.status()).isEqualTo(403);
        assertThat(firstErrorCode(r.json(json))).isEqualTo(201);
    }

    @Test
    void modeNonStrictAccepteNimporteQuelClient() {
        put("/mock/api/settings", "{\"strict_auth\":false}");
        Resp r = postForm("/api/oauth2/token", "grant_type=client_credentials&scope=payment-all", basic("autre", "secret"));
        assertThat(r.status()).isEqualTo(200);
    }

    @Test
    void appelSansJetonOuAvecJetonInconnu() {
        assertThat(get("/api/payments/payment/1", null).status()).isEqualTo(403);
        Resp r = get("/api/payments/payment/1", "inconnu");
        assertThat(r.status()).isEqualTo(403);
        assertThat(firstErrorCode(r.json(json))).isEqualTo(200);
    }

    @Test
    void leScopePaymentCreateNePermetQueLaCreation() {
        String create = token("payment-create");
        long id = createPayment(create, "CMD-SCOPE", 1000).get("id").asLong();
        Resp r = get("/api/payments/payment/" + id, create);
        assertThat(r.status()).isEqualTo(403);
        assertThat(r.json(json).get("errors").get(0).get("description").asString()).contains("payment-all");
    }

    @Test
    void jetonRevoqueDonne403() {
        String t = token();
        post("/mock/api/tokens/revoke", null);
        assertThat(get("/api/payments/payment/1", t).status()).isEqualTo(403);
    }
}
