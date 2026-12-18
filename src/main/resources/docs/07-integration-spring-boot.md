# Intégration Spring Boot

Exemple d'intégration avec le SDK officiel `onlinepayments-sdk-java`, qui marche à l'identique contre le mock et contre
Worldline : seules les propriétés changent.

## Dépendance

```xml
<dependency>
    <groupId>com.worldline-solutions</groupId>
    <artifactId>onlinepayments-sdk-java</artifactId>
    <version>11.1.2</version>
</dependency>
```

## Configuration

```yaml
# application-local.yml : contre le mock
worldline:
  api-endpoint: http://localhost:8089
  merchant-id: BoutiqueLocal1
  api-key-id: MOCK-API-KEY
  api-secret: mock-api-secret
  webhook-key-id: MOCK-WEBHOOK-KEY
  webhook-secret: mock-webhook-secret
  return-url: http://localhost:8080/commande/retour
  webhook-url: http://localhost:8080/webhooks/worldline
```

En préproduction, ces valeurs viennent du Merchant Portal (Developer → Payment API et Webhooks) et de votre coffre à secrets.

```java
@ConfigurationProperties("worldline")
public record WorldlineProperties(URI apiEndpoint, String merchantId, String apiKeyId, String apiSecret,
        String webhookKeyId, String webhookSecret, String returnUrl, String webhookUrl) {
}

@Configuration
@EnableConfigurationProperties(WorldlineProperties.class)
class WorldlineConfig {

    @Bean(destroyMethod = "close")
    ClientInterface worldlineClient(WorldlineProperties p) {
        return Factory.createClient(new CommunicatorConfiguration()
                .withApiEndpoint(p.apiEndpoint())
                .withApiKeyId(p.apiKeyId())
                .withSecretApiKey(p.apiSecret())
                .withAuthorizationType(AuthorizationType.V1HMAC)
                .withConnectTimeout(5000)
                .withSocketTimeout(30000)
                .withIntegrator("ma-boutique"));
    }

    @Bean
    WebhooksHelper webhooksHelper(WorldlineProperties p) {
        InMemorySecretKeyStore.INSTANCE.storeSecretKey(p.webhookKeyId(), p.webhookSecret());
        return new WebhooksHelper(DefaultMarshaller.INSTANCE, InMemorySecretKeyStore.INSTANCE);
    }
}
```

## Créer le paiement

```java
public String startPayment(Order order) {
    CreateHostedCheckoutRequest req = new CreateHostedCheckoutRequest()
            .withOrder(new com.onlinepayments.domain.Order()
                    .withAmountOfMoney(new AmountOfMoney().withAmount(order.amountInCents()).withCurrencyCode("EUR"))
                    .withReferences(new OrderReferences().withMerchantReference(order.reference())))
            .withHostedCheckoutSpecificInput(new HostedCheckoutSpecificInput()
                    .withReturnUrl(props.returnUrl()).withLocale("fr_FR"))
            .withCardPaymentMethodSpecificInput(new CardPaymentMethodSpecificInputBase()
                    .withAuthorizationMode("SALE"))
            .withFeedbacks(new Feedbacks().withWebhooksUrls(List.of(props.webhookUrl())));

    CreateHostedCheckoutResponse res = client.merchant(props.merchantId()).hostedCheckout().createHostedCheckout(req);
    orders.savePaymentSession(order.id(), res.getHostedCheckoutId(), res.getRETURNMAC());
    return res.getRedirectUrl(); // et non "https://" + getPartialRedirectUrl()
}
```

## Retour du client

```java
@GetMapping("/commande/retour")
String back(@RequestParam String hostedCheckoutId, @RequestParam("RETURNMAC") String mac) {
    PaymentSession s = orders.findSession(hostedCheckoutId).orElseThrow();
    if (!s.returnMac().equals(mac)) {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }
    GetHostedCheckoutResponse hc = client.merchant(props.merchantId()).hostedCheckout().getHostedCheckout(hostedCheckoutId);
    if (hc.getCreatedPaymentOutput() != null && hc.getCreatedPaymentOutput().getPayment() != null) {
        orders.applyPaymentState(s.orderId(), hc.getCreatedPaymentOutput().getPayment()); // même code que pour les webhooks
    }
    return "redirect:/commande/" + s.orderId();
}
```

## Recevoir les webhooks

```java
@PostMapping("/webhooks/worldline")
ResponseEntity<Void> webhook(@RequestBody byte[] body, @RequestHeader HttpHeaders headers) {
    List<RequestHeader> h = new ArrayList<>();
    headers.forEach((k, values) -> values.forEach(v -> h.add(new RequestHeader(k, v))));
    WebhooksEvent event;
    try {
        event = webhooksHelper.unmarshal(body, h);
    } catch (SignatureValidationException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build(); // mauvaise clé : vérifiez la clé webhook
    }
    if (!processedEvents.add(event.getId())) {
        return ResponseEntity.ok().build();              // déjà traité : doublon
    }
    if (event.getPayment() != null) {
        orders.applyPaymentState(event.getPayment());    // ne jamais faire reculer l'état
    }
    return ResponseEntity.ok().build();                  // répondre vite, en 2xx
}
```

Lisez le corps en `byte[]` : la signature porte sur les octets exacts, un `String` ou un objet re-sérialisé ne passe pas.

## Capture et remboursement idempotents

```java
public void refund(String paymentId, long amount, String operationId) {
    RefundRequest req = new RefundRequest()
            .withAmountOfMoney(new AmountOfMoney().withAmount(amount).withCurrencyCode("EUR"));
    CallContext ctx = new CallContext().withIdempotenceKey("refund-" + operationId); // stable entre les essais
    try {
        client.merchant(props.merchantId()).payments().refundPayment(paymentId, req, ctx);
    } catch (DeclinedRefundException e) {
        // refus de l'acquéreur : e.getRefundResponse()
    } catch (IdempotenceException e) {
        // la première tentative est encore en cours : réessayer plus tard avec la même clé
    }
}
```

## Tests automatisés contre le mock

```java
// Avant chaque test
rest.postForEntity("http://localhost:8089/mock/api/reset", null, String.class);

// Payer sans navigateur
rest.postForEntity("http://localhost:8089/mock/api/hostedcheckouts/" + hostedCheckoutId + "/customer-action",
        Map.of("action", "PAY", "cardNumber", "4111111111111111"), String.class);

// Ne pas attendre les délais asynchrones
rest.postForEntity("http://localhost:8089/mock/api/payments/" + paymentId + "/settle", null, String.class);
```

Ou `merchantParameters: "mock_scenario=AUTO_PAID"` à la création, puis attendre le webhook.
