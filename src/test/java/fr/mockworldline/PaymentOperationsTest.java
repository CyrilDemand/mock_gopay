package fr.mockworldline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import com.onlinepayments.CallContext;
import com.onlinepayments.DeclinedRefundException;
import com.onlinepayments.IdempotenceException;
import com.onlinepayments.ReferenceException;
import com.onlinepayments.ValidationException;
import com.onlinepayments.domain.AmountOfMoney;
import com.onlinepayments.domain.CancelPaymentResponse;
import com.onlinepayments.domain.CapturePaymentRequest;
import com.onlinepayments.domain.CaptureResponse;
import com.onlinepayments.domain.PaymentDetailsResponse;
import com.onlinepayments.domain.PaymentResponse;
import com.onlinepayments.domain.RefundRequest;
import com.onlinepayments.domain.RefundResponse;
import com.onlinepayments.merchant.MerchantClientInterface;

/** Opérations de maintenance : capture, annulation, remboursement, listes, idempotence. */
class PaymentOperationsTest extends AbstractIntegrationTest {

    private static CapturePaymentRequest capture(Long amount, Boolean isFinal) {
        CapturePaymentRequest r = new CapturePaymentRequest();
        r.setAmount(amount);
        r.setIsFinal(isFinal);
        return r;
    }

    private static RefundRequest refund(long amount) {
        AmountOfMoney m = new AmountOfMoney();
        m.setAmount(amount);
        m.setCurrencyCode("EUR");
        RefundRequest r = new RefundRequest();
        r.setAmountOfMoney(m);
        return r;
    }

    @Test
    void captureTotaleDUneAutorisation() {
        settings("{\"captureMode\":\"ASYNC\",\"captureDelayMs\":300}");
        String id = paidPayment("OPS-1", 5000, "FINAL_AUTHORIZATION");
        MerchantClientInterface m = merchant();

        CaptureResponse c = m.payments().capturePayment(id, capture(5000L, true));
        assertThat(c.getStatus()).isEqualTo("CAPTURE_REQUESTED");
        assertThat(c.getStatusOutput().getStatusCode()).isEqualTo(91);
        assertThat(c.getId()).isNotEqualTo(id).startsWith(id.substring(0, id.indexOf('_')) + "_");
        assertThat(c.getCaptureOutput().getAmountOfMoney().getAmount()).isEqualTo(5000L);

        await("capture finalisée", () -> "CAPTURED".equals(m.payments().getPayment(id).getStatus()));
        assertThat(m.captures().getCaptures(id).getCaptures()).singleElement()
                .satisfies(cap -> assertThat(cap.getStatus()).isEqualTo("CAPTURED"));
    }

    @Test
    void capturesPartiellesDUnePreAutorisation() {
        settings("{\"captureMode\":\"IMMEDIATE\"}");
        String id = paidPayment("OPS-2", 10000, "PRE_AUTHORIZATION");
        MerchantClientInterface m = merchant();

        m.payments().capturePayment(id, capture(3000L, false));
        PaymentResponse p = m.payments().getPayment(id);
        assertThat(p.getStatus()).isEqualTo("PENDING_CAPTURE");
        assertThat(p.getStatusOutput().getIsRefundable()).isTrue();

        m.payments().capturePayment(id, capture(7000L, true));
        assertThat(m.payments().getPayment(id).getStatus()).isEqualTo("CAPTURED");
        assertThat(m.captures().getCaptures(id).getCaptures()).hasSize(2);

        assertThatThrownBy(() -> m.payments().capturePayment(id, capture(1L, true)))
                .isInstanceOfSatisfying(ValidationException.class, e -> assertThat(e.getErrors())
                        .anySatisfy(err -> assertThat(err.getId()).isEqualTo("ACTION_NOT_ALLOWED_ON_TRANSACTION")));
    }

    @Test
    void captureSuperieureAuMontantAutoriseRefusee() {
        String id = paidPayment("OPS-3", 1000, "FINAL_AUTHORIZATION");
        assertThatThrownBy(() -> merchant().payments().capturePayment(id, capture(1001L, true)))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void annulationDUneAutorisation() {
        String id = paidPayment("OPS-4", 1000, "FINAL_AUTHORIZATION");
        CancelPaymentResponse r = merchant().payments().cancelPayment(id, null);
        assertThat(r.getPayment().getStatus()).isEqualTo("CANCELLED");
        assertThat(r.getPayment().getStatusOutput().getStatusCode()).isEqualTo(6);
        assertThat(r.getPayment().getStatusOutput().getStatusCategory()).isEqualTo("UNSUCCESSFUL");

        assertThatThrownBy(() -> merchant().payments().refundPayment(id, refund(100)))
                .isInstanceOfSatisfying(ValidationException.class, e -> assertThat(e.getErrors())
                        .anySatisfy(err -> assertThat(err.getId()).isEqualTo("ACTION_NOT_ALLOWED_ON_TRANSACTION")));
        assertThatThrownBy(() -> merchant().payments().cancelPayment(id, null)).isInstanceOf(ValidationException.class);
    }

    @Test
    void remboursementPartielAsynchronePuisTotal() {
        settings("{\"captureMode\":\"IMMEDIATE\",\"refundMode\":\"ASYNC\",\"refundDelayMs\":300}");
        String id = paidPayment("OPS-5", 3000, "SALE");
        MerchantClientInterface m = merchant();

        RefundResponse r1 = m.payments().refundPayment(id, refund(1000));
        assertThat(r1.getStatus()).isEqualTo("REFUND_REQUESTED");
        assertThat(r1.getStatusOutput().getStatusCode()).isEqualTo(81);
        assertThat(r1.getRefundOutput().getAmountOfMoney().getAmount()).isEqualTo(1000L);

        await("remboursement finalisé", () -> m.refunds().getRefunds(id).getRefunds().stream()
                .allMatch(r -> "REFUNDED".equals(r.getStatus())));
        PaymentResponse partial = m.payments().getPayment(id);
        assertThat(partial.getStatusOutput().getStatusCategory()).isEqualTo("COMPLETED");
        assertThat(partial.getStatusOutput().getIsRefundable()).isTrue();

        m.payments().refundPayment(id, refund(2000));
        await("remboursement total", () -> "REFUNDED".equals(m.payments().getPayment(id).getStatus()));
        PaymentResponse full = m.payments().getPayment(id);
        assertThat(full.getStatusOutput().getStatusCode()).isEqualTo(8);
        assertThat(full.getStatusOutput().getStatusCategory()).isEqualTo("REFUNDED");
        assertThat(full.getStatusOutput().getIsRefundable()).isFalse();
        assertThat(m.refunds().getRefunds(id).getRefunds()).hasSize(2);
    }

    @Test
    void remboursementSuperieurAuMontantCapture() {
        settings("{\"captureMode\":\"IMMEDIATE\"}");
        String id = paidPayment("OPS-6", 1000, "SALE");
        assertThatThrownBy(() -> merchant().payments().refundPayment(id, refund(1001))).isInstanceOf(ValidationException.class);
    }

    @Test
    void remboursementRefuseParLAcquereur() {
        settings("{\"captureMode\":\"IMMEDIATE\",\"refundMode\":\"REJECTED\"}");
        String id = paidPayment("OPS-7", 1000, "SALE");
        assertThatThrownBy(() -> merchant().payments().refundPayment(id, refund(500)))
                .isInstanceOfSatisfying(DeclinedRefundException.class, e ->
                        assertThat(e.getRefundResponse().getStatus()).isEqualTo("REJECTED"));
    }

    @Test
    void remboursementImmediat() {
        settings("{\"captureMode\":\"IMMEDIATE\",\"refundMode\":\"IMMEDIATE\"}");
        String id = paidPayment("OPS-8", 1000, "SALE");
        RefundResponse r = merchant().payments().refundPayment(id, refund(1000));
        assertThat(r.getStatus()).isEqualTo("REFUNDED");
        assertThat(merchant().payments().getPayment(id).getStatus()).isEqualTo("REFUNDED");
    }

    @Test
    void lIdentifiantChangeAvecLesOperationsMaisLAncienResteLisible() {
        settings("{\"captureMode\":\"IMMEDIATE\",\"refundMode\":\"IMMEDIATE\"}");
        String id = paidPayment("OPS-9", 2000, "FINAL_AUTHORIZATION");
        MerchantClientInterface m = merchant();
        CaptureResponse c = m.payments().capturePayment(id, capture(2000L, true));
        RefundResponse r = m.payments().refundPayment(c.getId(), refund(500));

        PaymentDetailsResponse d = m.payments().getPaymentDetails(id);
        assertThat(d.getId()).isEqualTo(r.getId());
        assertThat(d.getOperations()).extracting(o -> o.getId()).contains(id, c.getId(), r.getId());
        assertThat(m.payments().getPayment(id).getId()).isEqualTo(r.getId());
    }

    @Test
    void paiementInconnu() {
        assertThatThrownBy(() -> merchant().payments().getPayment("3999999999_0"))
                .isInstanceOfSatisfying(ReferenceException.class, e -> assertThat(e.getStatusCode()).isEqualTo(404));
        assertThatThrownBy(() -> merchant().payments().getPayment("pas-un-id"))
                .isInstanceOf(ReferenceException.class);
    }

    @Test
    void idempotenceDUnRemboursementRejoue() {
        settings("{\"captureMode\":\"IMMEDIATE\",\"refundMode\":\"IMMEDIATE\"}");
        String id = paidPayment("OPS-10", 3000, "SALE");
        MerchantClientInterface m = merchant();

        CallContext first = new CallContext().withIdempotenceKey("refund-OPS-10-1");
        RefundResponse r1 = m.payments().refundPayment(id, refund(1000), first);
        assertThat(first.getIdempotenceRequestTimestamp()).isNull();

        CallContext second = new CallContext().withIdempotenceKey("refund-OPS-10-1");
        RefundResponse r2 = m.payments().refundPayment(id, refund(1000), second);
        assertThat(r2.getId()).isEqualTo(r1.getId());
        assertThat(second.getIdempotenceRequestTimestamp()).isNotNull();
        assertThat(m.refunds().getRefunds(id).getRefunds()).hasSize(1);
    }

    @Test
    void sansCleDIdempotenceUnRejeuCreeUnDoublon() {
        settings("{\"captureMode\":\"IMMEDIATE\",\"refundMode\":\"IMMEDIATE\"}");
        String id = paidPayment("OPS-11", 3000, "SALE");
        merchant().payments().refundPayment(id, refund(1000));
        merchant().payments().refundPayment(id, refund(1000));
        assertThat(merchant().refunds().getRefunds(id).getRefunds()).hasSize(2);

        String base = id.substring(0, id.indexOf('_'));
        assertThat(getJson("/mock/api/payments/" + base).get("events").toString()).contains("doublon");
    }

    @Test
    void requeteIdempotenteEncoreEnCours() throws Exception {
        settings("{\"captureMode\":\"IMMEDIATE\",\"refundMode\":\"IMMEDIATE\"}");
        String id = paidPayment("OPS-12", 3000, "SALE");
        put("/mock/api/faults/REFUND", "{\"mode\":\"NONE\",\"latencyMs\":1500,\"remaining\":0,\"httpStatus\":500}");

        CompletableFuture<RefundResponse> slow = CompletableFuture.supplyAsync(() ->
                merchant().payments().refundPayment(id, refund(1000), new CallContext().withIdempotenceKey("cle-lente")));
        Thread.sleep(400);
        assertThatThrownBy(() -> merchant().payments().refundPayment(id, refund(1000), new CallContext().withIdempotenceKey("cle-lente")))
                .isInstanceOfSatisfying(IdempotenceException.class, e -> assertThat(e.getStatusCode()).isEqualTo(409));
        assertThat(slow.get(10, TimeUnit.SECONDS).getStatus()).isEqualTo("REFUNDED");
    }
}
