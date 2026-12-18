package fr.mockworldline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.net.http.HttpRequest;

import org.junit.jupiter.api.Test;

import com.onlinepayments.ReferenceException;
import com.onlinepayments.ValidationException;
import com.onlinepayments.domain.CreateHostedCheckoutRequest;
import com.onlinepayments.domain.CreateHostedCheckoutResponse;
import com.onlinepayments.domain.GetHostedCheckoutResponse;
import com.onlinepayments.domain.PaymentDetailsResponse;
import com.onlinepayments.domain.PaymentResponse;

import tools.jackson.databind.JsonNode;

/** Parcours hosted checkout : création, page de paiement, retour boutique, lecture du résultat. */
class HostedCheckoutTest extends AbstractIntegrationTest {

    @Test
    void creationRenvoieLaPageDePaiementDuMock() {
        CreateHostedCheckoutResponse r = createCheckout("CMD-1", 1990);

        assertThat(r.getHostedCheckoutId()).isNotBlank();
        assertThat(r.getRETURNMAC()).isNotBlank();
        assertThat(r.getMerchantReference()).isEqualTo("CMD-1");
        assertThat(r.getRedirectUrl()).startsWith(base() + "/hostedcheckout/");
        assertThat(r.getPartialRedirectUrl()).doesNotStartWith("http").contains("hostedcheckout/");

        GetHostedCheckoutResponse status = merchant().hostedCheckout().getHostedCheckout(r.getHostedCheckoutId());
        assertThat(status.getStatus()).isEqualTo("IN_PROGRESS");
        assertThat(status.getCreatedPaymentOutput()).isNull();
    }

    @Test
    void paiementAccepteVenteDirecte() {
        settings("{\"captureMode\":\"IMMEDIATE\"}");
        CreateHostedCheckoutResponse r = createCheckout("CMD-2", 2500);

        JsonNode action = customer(r.getHostedCheckoutId(), "PAY");
        String redirect = action.get("redirectUrl").asString();
        assertThat(redirect).startsWith("http://localhost:8080/commande/retour?")
                .contains("RETURNMAC=" + r.getRETURNMAC())
                .contains("hostedCheckoutId=" + r.getHostedCheckoutId());

        GetHostedCheckoutResponse hc = merchant().hostedCheckout().getHostedCheckout(r.getHostedCheckoutId());
        assertThat(hc.getStatus()).isEqualTo("PAYMENT_CREATED");
        assertThat(hc.getCreatedPaymentOutput().getPaymentStatusCategory()).isEqualTo("SUCCESSFUL");
        PaymentResponse p = hc.getCreatedPaymentOutput().getPayment();
        assertThat(p.getId()).endsWith("_0");
        assertThat(p.getStatus()).isEqualTo("CAPTURED");
        assertThat(p.getStatusOutput().getStatusCode()).isEqualTo(9);
        assertThat(p.getStatusOutput().getStatusCategory()).isEqualTo("COMPLETED");
        assertThat(p.getStatusOutput().getIsAuthorized()).isTrue();
        assertThat(p.getStatusOutput().getIsRefundable()).isTrue();
        assertThat(p.getPaymentOutput().getAmountOfMoney().getAmount()).isEqualTo(2500L);
        assertThat(p.getPaymentOutput().getReferences().getMerchantReference()).isEqualTo("CMD-2");
        assertThat(p.getPaymentOutput().getPaymentMethod()).isEqualTo("card");
        assertThat(p.getPaymentOutput().getCardPaymentMethodSpecificOutput().getCard().getCardNumber()).endsWith("1111").startsWith("*");
        assertThat(p.getPaymentOutput().getCardPaymentMethodSpecificOutput().getPaymentProductId()).isEqualTo(1);
        assertThat(p.getHostedCheckoutSpecificOutput().getHostedCheckoutId()).isEqualTo(r.getHostedCheckoutId());
    }

    @Test
    void venteDirecteAsynchronePasseParCaptureRequested() {
        settings("{\"captureMode\":\"ASYNC\",\"captureDelayMs\":300}");
        String id = paidPayment("CMD-3", 1000, "SALE");

        PaymentResponse p = merchant().payments().getPayment(id);
        assertThat(p.getStatus()).isEqualTo("CAPTURE_REQUESTED");
        assertThat(p.getStatusOutput().getStatusCode()).isEqualTo(91);
        assertThat(p.getStatusOutput().getIsAuthorized()).isTrue();

        await("capture finalisée", () -> "CAPTURED".equals(merchant().payments().getPayment(id).getStatus()));
    }

    @Test
    void autorisationSeuleResteEnAttenteDeCapture() {
        String id = paidPayment("CMD-4", 4200, "FINAL_AUTHORIZATION");

        PaymentResponse p = merchant().payments().getPayment(id);
        assertThat(p.getStatus()).isEqualTo("PENDING_CAPTURE");
        assertThat(p.getStatusOutput().getStatusCode()).isEqualTo(5);
        assertThat(p.getStatusOutput().getStatusCategory()).isEqualTo("PENDING_MERCHANT");
        assertThat(p.getStatusOutput().getIsCancellable()).isTrue();
        assertThat(p.getStatusOutput().getIsRefundable()).isFalse();
    }

    @Test
    void paiementRefuseParLaBanque() {
        CreateHostedCheckoutResponse r = createCheckout("CMD-5", 1500);
        customer(r.getHostedCheckoutId(), "DECLINE");

        GetHostedCheckoutResponse hc = merchant().hostedCheckout().getHostedCheckout(r.getHostedCheckoutId());
        assertThat(hc.getStatus()).isEqualTo("PAYMENT_CREATED");
        assertThat(hc.getCreatedPaymentOutput().getPaymentStatusCategory()).isEqualTo("REJECTED");
        PaymentResponse p = hc.getCreatedPaymentOutput().getPayment();
        assertThat(p.getStatus()).isEqualTo("REJECTED");
        assertThat(p.getStatusOutput().getStatusCode()).isEqualTo(2);
        assertThat(p.getStatusOutput().getStatusCategory()).isEqualTo("UNSUCCESSFUL");
        assertThat(p.getStatusOutput().getErrors()).isNotEmpty();
    }

    @Test
    void carteDeTestRefuseeDeclencheUnRefus() {
        CreateHostedCheckoutResponse r = createCheckout("CMD-5B", 1500);
        customer(r.getHostedCheckoutId(), "PAY", "4000000000000002");
        PaymentResponse p = merchant().hostedCheckout().getHostedCheckout(r.getHostedCheckoutId()).getCreatedPaymentOutput().getPayment();
        assertThat(p.getStatus()).isEqualTo("REJECTED");
    }

    @Test
    void abandonEtExpirationDeLaSession() {
        CreateHostedCheckoutResponse cancelled = createCheckout("CMD-6", 1000);
        customer(cancelled.getHostedCheckoutId(), "CANCEL");
        assertThat(merchant().hostedCheckout().getHostedCheckout(cancelled.getHostedCheckoutId()).getStatus())
                .isEqualTo("CANCELLED_BY_CONSUMER");

        CreateHostedCheckoutResponse expired = createCheckout("CMD-7", 1000);
        customer(expired.getHostedCheckoutId(), "EXPIRE");
        GetHostedCheckoutResponse hc = merchant().hostedCheckout().getHostedCheckout(expired.getHostedCheckoutId());
        assertThat(hc.getStatus()).isEqualTo("CANCELLED_BY_CONSUMER");
    }

    @Test
    void scenarioAutomatiqueViaMerchantParameters() {
        CreateHostedCheckoutRequest req = checkoutRequest("CMD-8", 990, null, "mock_scenario=AUTO_PAID", null);
        String id = merchant().hostedCheckout().createHostedCheckout(req).getHostedCheckoutId();

        await("paiement automatique", () -> "PAYMENT_CREATED".equals(merchant().hostedCheckout().getHostedCheckout(id).getStatus()));
        assertThat(merchant().hostedCheckout().getHostedCheckout(id).getCreatedPaymentOutput().getPaymentStatusCategory())
                .isEqualTo("SUCCESSFUL");
    }

    @Test
    void scenarioParDefautRegleDansLesParametres() {
        settings("{\"defaultScenario\":\"AUTO_DECLINED\"}");
        String id = createCheckout("CMD-9", 990).getHostedCheckoutId();
        await("refus automatique", () -> "PAYMENT_CREATED".equals(merchant().hostedCheckout().getHostedCheckout(id).getStatus()));
        assertThat(merchant().hostedCheckout().getHostedCheckout(id).getCreatedPaymentOutput().getPaymentStatusCategory())
                .isEqualTo("REJECTED");
    }

    @Test
    void hostedCheckoutInconnu() {
        assertThatThrownBy(() -> merchant().hostedCheckout().getHostedCheckout("9999999999"))
                .isInstanceOfSatisfying(ReferenceException.class, e -> assertThat(e.getStatusCode()).isEqualTo(404));
    }

    @Test
    void hostedCheckoutDUneAutreBoutiqueEstInvisible() {
        String id = createCheckout("CMD-10", 990).getHostedCheckoutId();
        assertThatThrownBy(() -> merchant("BoutiqueLocal2").hostedCheckout().getHostedCheckout(id))
                .isInstanceOf(ReferenceException.class);
    }

    @Test
    void validationDeLaRequete() {
        CreateHostedCheckoutRequest noAmount = checkoutRequest("CMD-11", 100, null, null, null);
        noAmount.getOrder().setAmountOfMoney(null);
        assertThatThrownBy(() -> merchant().hostedCheckout().createHostedCheckout(noAmount))
                .isInstanceOfSatisfying(ValidationException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(400);
                    assertThat(e.getErrors()).anySatisfy(err -> assertThat(err.getPropertyName()).isEqualTo("order.amountOfMoney"));
                });

        CreateHostedCheckoutRequest longRef = checkoutRequest("R".repeat(41), 100, null, null, null);
        assertThatThrownBy(() -> merchant().hostedCheckout().createHostedCheckout(longRef))
                .isInstanceOfSatisfying(ValidationException.class, e ->
                        assertThat(e.getErrors()).anySatisfy(err ->
                                assertThat(err.getPropertyName()).isEqualTo("order.references.merchantReference")));

        CreateHostedCheckoutRequest badMode = checkoutRequest("CMD-12", 100, "PAS_UN_MODE", null, null);
        assertThatThrownBy(() -> merchant().hostedCheckout().createHostedCheckout(badMode))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void detailsAccessiblesAvecLIdentifiantDeBaseOuDeTentative() {
        String id = paidPayment("CMD-13", 1200, "FINAL_AUTHORIZATION");
        String baseId = id.substring(0, id.indexOf('_'));

        PaymentDetailsResponse d1 = merchant().payments().getPaymentDetails(id);
        PaymentDetailsResponse d2 = merchant().payments().getPaymentDetails(baseId);
        assertThat(d1.getStatus()).isEqualTo("PENDING_CAPTURE");
        assertThat(d2.getId()).isEqualTo(d1.getId());
        assertThat(d1.getOperations()).isNotEmpty();
    }

    @Test
    void pageDePaiementPuisFormulaireRedirigeVersLaBoutique() {
        CreateHostedCheckoutResponse r = createCheckout("CMD-14", 3490);

        Resp page = send(HttpRequest.newBuilder(URI.create(r.getRedirectUrl())).GET());
        assertThat(page.status()).isEqualTo(200);
        assertThat(page.body()).contains("34,90").contains("CMD-14").contains("BoutiqueLocal1").contains("fr-header");

        Resp submit = postForm("/hostedcheckout/" + r.getHostedCheckoutId() + "/pay",
                "cardNumber=4111+1111+1111+1111&expiry=12%2F30&cvc=123&holder=Jean+Test");
        assertThat(submit.status()).isEqualTo(302);
        assertThat(submit.header("Location")).startsWith("http://localhost:8080/commande/retour?")
                .contains("RETURNMAC=" + r.getRETURNMAC());

        Resp again = send(HttpRequest.newBuilder(URI.create(r.getRedirectUrl())).GET());
        assertThat(again.status()).isEqualTo(200);
        assertThat(again.body()).contains("déjà");
    }
}
