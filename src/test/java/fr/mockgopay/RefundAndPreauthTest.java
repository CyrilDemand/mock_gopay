package fr.mockgopay;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

class RefundAndPreauthTest extends AbstractIntegrationTest {

    private long paidPayment(String t, String order, long amount) {
        long id = createPayment(t, order, amount).get("id").asLong();
        payerAction(id, "PAY");
        return id;
    }

    @Test
    void remboursementPartielPuisTotalEnFormulaire() {
        String t = token();
        long id = paidPayment(t, "CMD-R1", 1000);

        Resp r1 = postForm("/api/payments/payment/" + id + "/refund", "amount=300", "Bearer " + t);
        assertThat(r1.status()).as(r1.body()).isEqualTo(200);
        assertThat(r1.json(json).get("id").asLong()).isEqualTo(id);
        assertThat(r1.json(json).get("result").asString()).isEqualTo("FINISHED");
        assertThat(status(t, id).get("state").asString()).isEqualTo("PARTIALLY_REFUNDED");

        Resp r2 = postJson("/api/payments/payment/" + id + "/refund", "{\"amount\":700}", t);
        assertThat(r2.status()).as(r2.body()).isEqualTo(200);
        assertThat(status(t, id).get("state").asString()).isEqualTo("REFUNDED");

        Resp history = get("/api/payments/payment/" + id + "/refunds", t);
        assertThat(history.json(json).size()).isEqualTo(2);
    }

    @Test
    void remboursementSuperieurAuResteRenvoie332() {
        String t = token();
        long id = paidPayment(t, "CMD-R2", 1000);
        Resp r = postForm("/api/payments/payment/" + id + "/refund", "amount=1001", "Bearer " + t);
        assertThat(r.status()).isEqualTo(409);
        assertThat(firstErrorCode(r.json(json))).isEqualTo(332);
    }

    @Test
    void remboursementDUnPaiementNonPayeRenvoie330() {
        String t = token();
        long id = createPayment(t, "CMD-R3", 1000).get("id").asLong();
        Resp r = postForm("/api/payments/payment/" + id + "/refund", "amount=100", "Bearer " + t);
        assertThat(r.status()).isEqualTo(409);
        assertThat(firstErrorCode(r.json(json))).isEqualTo(330);
    }

    @Test
    void montantManquant() {
        String t = token();
        long id = paidPayment(t, "CMD-R4", 1000);
        Resp r = postForm("/api/payments/payment/" + id + "/refund", "", "Bearer " + t);
        assertThat(r.status()).isEqualTo(409);
        assertThat(firstErrorCode(r.json(json))).isEqualTo(110);
    }

    @Test
    void remboursementRejoueEstAccepteMaisSignaleCommeDoublon() {
        String t = token();
        long id = paidPayment(t, "CMD-R5", 1000);
        postForm("/api/payments/payment/" + id + "/refund", "amount=200", "Bearer " + t);
        Resp again = postForm("/api/payments/payment/" + id + "/refund", "amount=200", "Bearer " + t);
        assertThat(again.status()).isEqualTo(200);
        JsonNode refunds = detail(id).get("refunds");
        assertThat(refunds.get(0).get("possible_duplicate").asBoolean()).isFalse();
        assertThat(refunds.get(1).get("possible_duplicate").asBoolean()).isTrue();
        assertThat(detail(id).get("refunded_amount").asLong()).isEqualTo(400);
    }

    @Test
    void remboursementAsynchroneAccepteePuisFinalise() {
        put("/mock/api/settings", "{\"refund_mode\":\"ACCEPTED\"}");
        String t = token();
        long id = paidPayment(t, "CMD-R6", 1000);
        Resp r = postForm("/api/payments/payment/" + id + "/refund", "amount=1000", "Bearer " + t);
        assertThat(r.json(json).get("result").asString()).isEqualTo("ACCEPTED");
        assertThat(status(t, id).get("state").asString()).isEqualTo("PAID");
        // le montant en cours est réservé : impossible de le rembourser une seconde fois
        assertThat(postForm("/api/payments/payment/" + id + "/refund", "amount=1", "Bearer " + t).status()).isEqualTo(409);
        await("REFUNDED", Duration.ofSeconds(5), () -> "REFUNDED".equals(status(t, id).get("state").asString()));
    }

    @Test
    void remboursementEnEchec() {
        put("/mock/api/settings", "{\"refund_mode\":\"FAILED\"}");
        String t = token();
        long id = paidPayment(t, "CMD-R7", 1000);
        Resp r = postForm("/api/payments/payment/" + id + "/refund", "amount=1000", "Bearer " + t);
        assertThat(r.json(json).get("result").asString()).isEqualTo("FAILED");
        assertThat(status(t, id).get("state").asString()).isEqualTo("PAID");
    }

    @Test
    void preautorisationCapturePartielle() {
        String t = token();
        long id = createPayment(t, "CMD-P1", 5000, null, null, "\"preauthorization\": true").get("id").asLong();
        payerAction(id, "PAY");
        JsonNode s = status(t, id);
        assertThat(s.get("state").asString()).isEqualTo("AUTHORIZED");
        assertThat(s.get("preauthorization").get("state").asString()).isEqualTo("AUTHORIZED");

        Resp refund = postForm("/api/payments/payment/" + id + "/refund", "amount=100", "Bearer " + t);
        assertThat(refund.status()).isEqualTo(409);

        Resp capture = postJson("/api/payments/payment/" + id + "/capture", "{\"amount\":3000}", t);
        assertThat(capture.status()).as(capture.body()).isEqualTo(200);
        s = status(t, id);
        assertThat(s.get("state").asString()).isEqualTo("PAID");
        assertThat(s.get("amount").asLong()).isEqualTo(3000);
        assertThat(s.get("preauthorization").get("state").asString()).isEqualTo("CAPTURED");

        Resp again = postJson("/api/payments/payment/" + id + "/capture", null, t);
        assertThat(again.status()).isEqualTo(409);
        assertThat(firstErrorCode(again.json(json))).isEqualTo(303);
    }

    @Test
    void annulationDePreautorisation() {
        String t = token();
        long id = createPayment(t, "CMD-P2", 5000, null, null, "\"preauthorization\": true").get("id").asLong();
        payerAction(id, "PAY");
        assertThat(postJson("/api/payments/payment/" + id + "/void-authorization", null, t).status()).isEqualTo(200);
        assertThat(status(t, id).get("state").asString()).isEqualTo("CANCELED");
        Resp again = postJson("/api/payments/payment/" + id + "/void-authorization", null, t);
        assertThat(firstErrorCode(again.json(json))).isEqualTo(351);
    }

    @Test
    void captureDUnPaiementNonPreautorise() {
        String t = token();
        long id = paidPayment(t, "CMD-P3", 1000);
        Resp r = postJson("/api/payments/payment/" + id + "/capture", null, t);
        assertThat(firstErrorCode(r.json(json))).isEqualTo(353);
    }

    @Test
    void recurrenceALaDemandeAvecNotificationParentId() {
        String t = token();
        String rec = "\"recurrence\": {\"recurrence_cycle\": \"ON_DEMAND\", \"recurrence_date_to\": \"2099-12-31\"}";
        long parent = createPayment(t, "CMD-REC", 1000, null, null, rec).get("id").asLong();

        Resp tooEarly = postJson("/api/payments/payment/" + parent + "/create-recurrence",
                "{\"amount\":500,\"currency\":\"EUR\",\"order_number\":\"CMD-REC-1\"}", t);
        assertThat(firstErrorCode(tooEarly.json(json))).isEqualTo(340);

        payerAction(parent, "PAY");
        assertThat(status(t, parent).get("recurrence").get("recurrence_state").asString()).isEqualTo("STARTED");

        Resp child = postJson("/api/payments/payment/" + parent + "/create-recurrence",
                "{\"amount\":500,\"currency\":\"EUR\",\"order_number\":\"CMD-REC-1\"}", t);
        assertThat(child.status()).as(child.body()).isEqualTo(200);
        long childId = child.json(json).get("id").asLong();
        assertThat(child.json(json).get("parent_id").asLong()).isEqualTo(parent);
        await("enfant PAID", Duration.ofSeconds(5), () -> "PAID".equals(status(t, childId).get("state").asString()));
        await("notification parent_id", Duration.ofSeconds(5), () -> {
            for (JsonNode n : echo()) {
                if (String.valueOf(childId).equals(n.get("id").asString()) && String.valueOf(parent).equals(n.path("parentId").asString(""))) {
                    return true;
                }
            }
            return false;
        });

        assertThat(postJson("/api/payments/payment/" + parent + "/void-recurrence", null, t).status()).isEqualTo(200);
        Resp stopped = postJson("/api/payments/payment/" + parent + "/create-recurrence",
                "{\"amount\":500,\"currency\":\"EUR\",\"order_number\":\"CMD-REC-2\"}", t);
        assertThat(firstErrorCode(stopped.json(json))).isEqualTo(342);
    }
}
