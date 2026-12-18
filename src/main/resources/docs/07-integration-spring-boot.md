# Intégration Spring Boot

Architecture conseillée pour intégrer Worldline Direct (hosted checkout) avec le SDK officiel
`onlinepayments-sdk-java`. Le même code fonctionne contre le mock et contre Worldline : seules les propriétés changent.
Les statuts sont détaillés dans [Cycle de vie et équivalences SIPS](08-cycle-de-vie-et-sips.md), les identifiants dans
[Identifiants et suivi](09-identifiants-et-suivi.md).

## Vue d'ensemble

```
            ┌────────────── 1. CreateHostedCheckout ──────────────► Worldline
 Votre      │◄───────────── hostedCheckoutId, RETURNMAC, redirectUrl
 serveur    │
            │   2. redirection du client vers redirectUrl ───────► page de paiement
            │
            │◄── 3. retour client : returnUrl?hostedCheckoutId&RETURNMAC
            │──── GetHostedCheckout ──────────────────────────────► Worldline
            │
            │◄── 4. webhooks signés (payment.created, .captured…) ── Worldline
            │
            │──── 5. job : GetPayment / GetHostedCheckout ────────► Worldline
            └──── 6. capture / cancel / refund (+ idempotence) ───► Worldline
```

Les étapes 3, 4 et 5 aboutissent toutes à **la même fonction** `appliquerStatut`. Aucune ne suffit seule :
le client peut ne pas revenir, un webhook peut se perdre, le job rattrape les deux.

## Dépendance et configuration

```xml
<dependency>
    <groupId>com.worldline-solutions</groupId>
    <artifactId>onlinepayments-sdk-java</artifactId>
    <version>11.1.2</version>
</dependency>
```

```yaml
# application-local.yml : contre le mock
worldline:
  api-endpoint: http://localhost:8089
  merchant-id: BoutiqueLocal1
  api-key-id: MOCK-API-KEY
  api-secret: mock-api-secret
  webhook-key-id: MOCK-WEBHOOK-KEY
  webhook-secret: mock-webhook-secret
  return-url: http://localhost:8080/paiement/retour
  webhook-url: http://localhost:8080/webhooks/worldline
```

En préproduction, ces valeurs viennent du Merchant Portal (Developer → Payment API, Webhooks) et de votre coffre à secrets.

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

## États côté application

| État de la tentative | Statuts Worldline | Ce que voit l'usager |
|---|---|---|
| `EN_ATTENTE` (rang 0) | session `IN_PROGRESS` ; paiement `CREATED`, `REDIRECTED` | « Paiement en cours de traitement » |
| `ACCEPTEE` (rang 1) | `PENDING_CAPTURE` (5), `CAPTURE_REQUESTED` (91) | « Paiement accepté » (l'équivalent du `00` SIPS) |
| `PAYEE` (rang 2) | `CAPTURED` (9) | confirmation définitive |
| `REFUSEE` (rang 2) | `REJECTED` (2), `CANCELLED` (6) | « Paiement refusé » |
| `ABANDONNEE` (rang 2) | session `CANCELLED_BY_CONSUMER` ou expirée, sans paiement | « Paiement abandonné » |
| `ANOMALIE` (rang 3) | `REJECTED_CAPTURE` (93) | traitement manuel |

`CAPTURE_REQUESTED` n'est **pas** un refus : la banque a accepté, l'encaissement suit. Ne décidez pas sur
`status == CAPTURED`.

Les remboursements se suivent sur l'opération de remboursement (`REFUND_REQUESTED` puis `REFUNDED`), pas sur l'état
de la tentative.

## 1. Créer la session

```java
@Transactional
public String demarrerPaiement(Commande commande) {
    Tentative t = tentatives.nouvelle(commande);  // numéro = dernier + 1, unique (commande_id, numero)
    t.setMerchantReference(commande.getReference() + "-" + t.getNumero());  // ≤ 40 caractères

    CreateHostedCheckoutRequest req = new CreateHostedCheckoutRequest()
            .withOrder(new Order()
                    .withAmountOfMoney(new AmountOfMoney().withAmount(commande.getMontantCentimes()).withCurrencyCode("EUR"))
                    .withReferences(new OrderReferences().withMerchantReference(t.getMerchantReference())))
            .withHostedCheckoutSpecificInput(new HostedCheckoutSpecificInput()
                    .withReturnUrl(props.returnUrl()).withLocale("fr_FR"))
            .withCardPaymentMethodSpecificInput(new CardPaymentMethodSpecificInputBase().withAuthorizationMode("SALE"))
            .withFeedbacks(new Feedbacks().withWebhooksUrls(List.of(props.webhookUrl())));

    CreateHostedCheckoutResponse res = client.merchant(props.merchantId()).hostedCheckout().createHostedCheckout(req);
    t.setHostedCheckoutId(res.getHostedCheckoutId());
    t.setReturnMac(res.getRETURNMAC());
    t.setEtat(EtatTentative.EN_ATTENTE);
    return res.getRedirectUrl();  // et non "https://" + getPartialRedirectUrl()
}
```

- Avant de créer une session, **réutilisez la tentative en cours** de la commande si elle n'a pas expiré
  (double clic, deux onglets) : sinon deux paiements sont possibles.
- `sessionTimeout` (minutes, 180 par défaut) règle la durée de vie de la page de paiement.
- Mode `SALE` = encaissement automatique ; `FINAL_AUTHORIZATION` = vous capturez ensuite (voir l'étape 6).

## 2. Appliquer un statut (fonction unique)

```java
@Transactional
public void appliquerStatut(Tentative t, PaymentResponse payment, String source) {
    Tentative verrouillee = tentatives.findByIdForUpdate(t.getId());   // retour, webhook et job peuvent se croiser
    if (verrouillee.getPaymentId() == null) {
        verrouillee.setPaymentId(payment.getId());
    }
    historique.enregistrer(verrouillee, source, payment);              // voir « Identifiants et suivi »
    EtatTentative nouvel = switch (payment.getStatus()) {
        case "CAPTURED" -> EtatTentative.PAYEE;
        case "CAPTURE_REQUESTED", "PENDING_CAPTURE" -> EtatTentative.ACCEPTEE;
        case "REJECTED", "CANCELLED" -> EtatTentative.REFUSEE;
        case "REJECTED_CAPTURE" -> EtatTentative.ANOMALIE;
        default -> EtatTentative.EN_ATTENTE;
    };
    if (nouvel.rang() <= verrouillee.getEtat().rang()) {
        return;                                    // doublon, retard ou désordre : on ne recule jamais
    }
    verrouillee.setEtat(nouvel);
    switch (nouvel) {
        case ACCEPTEE -> commandes.marquerPayeePourUsager(verrouillee);   // comme le 00 SIPS
        case PAYEE -> commandes.confirmer(verrouillee);                   // e-mail, actions définitives
        case ANOMALIE -> alertes.paiement(verrouillee);
        default -> { }
    }
}
```

Choix métier : si ce que vous délivrez est immédiat et irréversible, attendez `PAYEE` pour le délivrer. Sinon,
`ACCEPTEE` suffit, comme avec SIPS.

## 3. Retour du client

```java
@GetMapping("/paiement/retour")
String retour(@RequestParam String hostedCheckoutId, @RequestParam("RETURNMAC") String mac) {
    Tentative t = tentatives.findByHostedCheckoutId(hostedCheckoutId).orElseThrow();
    if (!MessageDigest.isEqual(t.getReturnMac().getBytes(UTF_8), mac.getBytes(UTF_8))) {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }
    try {
        GetHostedCheckoutResponse hc = client.merchant(props.merchantId()).hostedCheckout().getHostedCheckout(hostedCheckoutId);
        PaymentResponse payment = hc.getCreatedPaymentOutput() == null ? null : hc.getCreatedPaymentOutput().getPayment();
        if (payment != null) {
            appliquerStatut(t, payment, "RETOUR_CLIENT");
        } else if ("CANCELLED_BY_CONSUMER".equals(hc.getStatus())) {
            tentatives.abandonner(t);          // pas de paiement : payment_id reste null
        }                                      // IN_PROGRESS : reste EN_ATTENTE
    } catch (CommunicationException | PlatformException e) {
        log.warn("Worldline indisponible au retour, relecture par la page d'attente", e);
    }
    return "redirect:/paiement/" + t.getId();  // la page affiche l'état ; chargement seulement si EN_ATTENTE
}
```

- Le retour navigateur ne contient **aucun résultat** : c'est `GetHostedCheckout` (serveur à serveur) qui fait foi, et
  il répond tout de suite. Contrairement à SIPS, pas besoin d'attendre la notification.
- En cas d'abandon, il n'y a **pas de paiement** : ne lisez pas `getPayment().getId()` sans vérifier, et laissez la
  colonne `payment_id` nullable (sinon : `NullPointerException` ou violation de contrainte `NOT NULL`).
- Le webhook peut arriver **avant** le retour : la tentative est alors déjà `PAYEE`, la règle « on ne recule jamais » la protège.

### Quand afficher une page de chargement

Seulement si l'état n'est pas tranché :

- session `IN_PROGRESS` ou paiement `CREATED` / `REDIRECTED` (client revenu trop vite, étape 3-D Secure, autre moyen de paiement) ;
- appel à Worldline en échec (5xx, délai dépassé).

La page interroge **votre** serveur toutes les 2 s (qui relit Worldline ou constate qu'un webhook est arrivé), pendant
20 à 30 s, puis affiche « paiement en cours de traitement, vous recevrez une confirmation ». Le webhook ou le job terminent.

## 4. Webhooks

```java
@PostMapping("/webhooks/worldline")
ResponseEntity<Void> webhook(@RequestBody byte[] body, @RequestHeader HttpHeaders headers) {
    List<RequestHeader> h = new ArrayList<>();
    headers.forEach((k, values) -> values.forEach(v -> h.add(new RequestHeader(k, v))));
    WebhooksEvent event;
    try {
        event = webhooksHelper.unmarshal(body, h);
    } catch (SignatureValidationException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();   // clé webhook différente de celle de Worldline
    }
    if (historique.dejaRecu(event.getId())) {
        return ResponseEntity.ok().build();                              // même évènement rejoué
    }
    if (event.getPayment() != null) {
        tentatives.findForPayment(event.getPayment())                    // par hostedCheckoutId, sinon merchantReference
                .ifPresent(t -> appliquerStatut(t, event.getPayment(), "WEBHOOK"));
    }
    return ResponseEntity.ok().build();                                  // répondre vite, en 2xx
}
```

- Lisez le corps en `byte[]` : la signature porte sur les octets exacts.
- Retrouvez la tentative avec `payment.hostedCheckoutSpecificOutput.hostedCheckoutId`, ou à défaut
  `payment.paymentOutput.references.merchantReference`.
- Un évènement `refund` (`refund.refund_requested`) porte un objet `refund` et non `payment`.
- Un webhook peut arriver deux fois, en retard ou dans le désordre ; aucun n'est envoyé pour un abandon.
- Une session peut contenir **plusieurs paiements** (refus puis nouvel essai avec une autre carte, selon
  `allowedNumberOfPaymentAttempts`) : chaque refus intermédiaire arrive en webhook avec son propre `payment.id`, alors
  que `GetHostedCheckout` n'en montre qu'un. Le mock, lui, termine la session au premier refus.

## 5. Job de relecture

```java
@Scheduled(fixedDelay = 15, timeUnit = TimeUnit.MINUTES)
void relire() {
    // 1. Tentatives acceptées ou en attente depuis trop longtemps : webhook perdu ?
    for (Tentative t : tentatives.findEnAttenteOuAccepteesDepuis(Duration.ofMinutes(30))) {
        relire(t);
    }
    // 2. Sessions plus vieilles que leur durée de vie : abandon (aucun webhook ne le signale)
    for (Tentative t : tentatives.findEnAttenteCreeesAvant(Instant.now().minus(Duration.ofMinutes(190)))) {
        relire(t);
        if (t.getEtat() == EtatTentative.EN_ATTENTE) {
            tentatives.abandonner(t);
        }
    }
}

private void relire(Tentative t) {
    try {
        PaymentResponse payment = t.getPaymentId() != null
                ? client.merchant(props.merchantId()).payments().getPayment(t.getPaymentId())
                : paymentOf(client.merchant(props.merchantId()).hostedCheckout().getHostedCheckout(t.getHostedCheckoutId()));
        if (payment != null) {
            appliquerStatut(t, payment, "JOB");
        }
    } catch (ReferenceException e) {
        // session expirée et introuvable : traitée comme un abandon par l'appelant
    }
}
```

## 6. Capture, annulation, remboursement

Toujours avec une clé d'idempotence **stable** dérivée de votre opération : si la réponse se perd (5xx, délai), le
nouvel essai renvoie le résultat du premier au lieu de refaire l'opération.

```java
public void rembourser(Remboursement r) {
    RefundRequest req = new RefundRequest()
            .withAmountOfMoney(new AmountOfMoney().withAmount(r.getMontantCentimes()).withCurrencyCode("EUR"));
    CallContext ctx = new CallContext().withIdempotenceKey("refund-" + r.getId());
    try {
        RefundResponse res = client.merchant(props.merchantId()).payments().refundPayment(r.getPaymentId(), req, ctx);
        r.setRefundId(res.getId());                       // ex. 3000000001_2
        r.setStatut(res.getStatus());                     // REFUND_REQUESTED, puis REFUNDED par webhook
    } catch (DeclinedRefundException e) {
        r.setStatut("REJECTED");                          // détail : e.getRefundResponse()
    } catch (IdempotenceException e) {
        // première requête encore en cours : réessayer plus tard avec la même clé
    }
}
```

| Opération | Appel | Condition | Réponse |
|---|---|---|---|
| Capture | `payments().capturePayment(paymentId, new CapturePaymentRequest().withAmount(…).withIsFinal(…), ctx)` | `PENDING_CAPTURE` (5) | `CAPTURE_REQUESTED`, puis `CAPTURED` |
| Annulation | `payments().cancelPayment(paymentId, new CancelPaymentRequest(), ctx)` | autorisation non capturée | `CANCELLED` |
| Remboursement | `payments().refundPayment(paymentId, req, ctx)` | montant ≤ capturé − remboursé | `REFUND_REQUESTED`, puis `REFUNDED` |

## Exceptions du SDK

| Exception | Cause | Réaction |
|---|---|---|
| `ValidationException` (400) | requête invalide, action interdite dans cet état | bug ou état mal connu : relire le paiement |
| `AuthorizationException` (403) | la clé API n'ouvre pas ce PSPID | configuration |
| `ReferenceException` (404) | paiement ou session inconnus pour ce PSPID | mauvais PSPID, ou session expirée |
| `IdempotenceException` (409) | même clé d'idempotence, première requête en cours | réessayer plus tard avec la même clé |
| `DeclinedRefundException` | remboursement refusé | `getRefundResponse()` |
| `PlatformException` (500, 502, 503) / `CommunicationException` | Worldline indisponible ou délai dépassé | réessayer **avec la même clé d'idempotence** ; l'opération a pu être faite |
| `ApiException` (autres, ex. 401) | clé API ou signature invalide | configuration |

## Tests automatisés contre le mock

```java
// Avant chaque test
rest.postForEntity("http://localhost:8089/mock/api/reset", null, String.class);

// Payer sans navigateur
rest.postForEntity("http://localhost:8089/mock/api/hostedcheckouts/" + hostedCheckoutId + "/customer-action",
        Map.of("action", "PAY", "cardNumber", "4111111111111111"), String.class);

// Ne pas attendre les délais asynchrones (91 → 9, 81 → 8)
rest.postForEntity("http://localhost:8089/mock/api/payments/" + paymentId + "/settle", null, String.class);
```

Ou `merchantParameters: "mock_scenario=AUTO_PAID"` à la création, puis attendre le webhook. La liste des cas à
couvrir est dans [Cycle de vie et équivalences SIPS](08-cycle-de-vie-et-sips.md).
