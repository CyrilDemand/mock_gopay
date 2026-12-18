package fr.mockworldline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.onlinepayments.CallContext;
import com.onlinepayments.PlatformException;
import com.onlinepayments.domain.AmountOfMoney;
import com.onlinepayments.domain.RefundRequest;
import com.onlinepayments.domain.RefundResponse;

/** Pannes injectées : erreur avant traitement, erreur après traitement (le cas piège), latence. */
class FaultsTest extends AbstractIntegrationTest {

    private static RefundRequest refund(long amount) {
        AmountOfMoney m = new AmountOfMoney();
        m.setAmount(amount);
        m.setCurrencyCode("EUR");
        RefundRequest r = new RefundRequest();
        r.setAmountOfMoney(m);
        return r;
    }

    @Test
    void erreurAvantTraitementRienNEstFait() {
        settings("{\"captureMode\":\"IMMEDIATE\",\"refundMode\":\"IMMEDIATE\"}");
        String id = paidPayment("F-1", 1000, "SALE");
        put("/mock/api/faults/REFUND", "{\"mode\":\"ERROR_BEFORE\",\"latencyMs\":0,\"remaining\":1,\"httpStatus\":503}");

        assertThatThrownBy(() -> merchant().payments().refundPayment(id, refund(500)))
                .isInstanceOfSatisfying(PlatformException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(503);
                    assertThat(e.getErrors()).anySatisfy(err -> assertThat(err.getRetriable()).isTrue());
                });
        assertThat(merchant().refunds().getRefunds(id).getRefunds()).isNullOrEmpty();

        // la panne ne concernait qu'un appel
        assertThat(merchant().payments().refundPayment(id, refund(500)).getStatus()).isEqualTo("REFUNDED");
    }

    @Test
    void erreurApresTraitementLeRemboursementAEuLieuEtLaCleDIdempotenceSauve() {
        settings("{\"captureMode\":\"IMMEDIATE\",\"refundMode\":\"IMMEDIATE\"}");
        String id = paidPayment("F-2", 1000, "SALE");
        put("/mock/api/faults/REFUND", "{\"mode\":\"ERROR_AFTER\",\"latencyMs\":0,\"remaining\":1,\"httpStatus\":500}");

        assertThatThrownBy(() -> merchant().payments().refundPayment(id, refund(400), new CallContext().withIdempotenceKey("F-2-r1")))
                .isInstanceOf(PlatformException.class);
        assertThat(merchant().refunds().getRefunds(id).getRefunds()).hasSize(1);

        CallContext retry = new CallContext().withIdempotenceKey("F-2-r1");
        RefundResponse r = merchant().payments().refundPayment(id, refund(400), retry);
        assertThat(r.getStatus()).isEqualTo("REFUNDED");
        assertThat(retry.getIdempotenceRequestTimestamp()).isNotNull();
        assertThat(merchant().refunds().getRefunds(id).getRefunds()).hasSize(1);
    }

    @Test
    void latenceInjectee() {
        String id = createCheckout("F-3", 100).getHostedCheckoutId();
        put("/mock/api/faults/GET_HOSTED_CHECKOUT", "{\"mode\":\"NONE\",\"latencyMs\":600,\"remaining\":0,\"httpStatus\":500}");
        long start = System.currentTimeMillis();
        merchant().hostedCheckout().getHostedCheckout(id);
        assertThat(System.currentTimeMillis() - start).isGreaterThanOrEqualTo(600);

        delete("/mock/api/faults");
        assertThat(getJson("/mock/api/faults").get("GET_HOSTED_CHECKOUT").get("latencyMs").asLong()).isZero();
    }

    @Test
    void panneSurLaCreationDuHostedCheckout() {
        put("/mock/api/faults/CREATE_HOSTED_CHECKOUT", "{\"mode\":\"ERROR_BEFORE\",\"latencyMs\":0,\"remaining\":-1,\"httpStatus\":502}");
        assertThatThrownBy(() -> createCheckout("F-4", 100))
                .isInstanceOfSatisfying(PlatformException.class, e -> assertThat(e.getStatusCode()).isEqualTo(502));
    }
}
