# Intégration côté application Spring Boot

Exemple d'intégration d'une application marchande Spring Boot avec GoPay, testée contre le mock. Le code est
indicatif : adaptez les noms à votre domaine. Il applique les parades de [Doublons et pièges](06-doublons-et-pieges.md).

## Configuration

```yaml
# application-local.yml de l'application marchande
gopay:
  api-url: http://localhost:8089/api
  client-id: "1234567890"
  client-secret: mock-secret
  goid: 8123456789
  return-url: http://localhost:8080/paiement/retour
  notification-url: http://localhost:8080/api/gopay/notification
```

En production, seules ces valeurs changent (`https://gate.gopay.cz/api`, vrais identifiants).

## Client GoPay avec cache de jeton

```java
@Component
public class GopayClient {

    private final RestClient http;
    private final GopayProperties props;
    private volatile String token;
    private volatile Instant tokenExpiry = Instant.EPOCH;

    public GopayClient(RestClient.Builder builder, GopayProperties props) {
        this.props = props;
        var factory = new JdkClientHttpRequestFactory();
        factory.setReadTimeout(Duration.ofSeconds(15));
        this.http = builder.baseUrl(props.apiUrl()).requestFactory(factory).build();
    }

    private synchronized String token(boolean renew) {
        if (renew || token == null || Instant.now().isAfter(tokenExpiry.minusSeconds(300))) {
            var form = new LinkedMultiValueMap<String, String>();
            form.add("grant_type", "client_credentials");
            form.add("scope", "payment-all");
            TokenResponse t = http.post().uri("/oauth2/token")
                    .headers(h -> h.setBasicAuth(props.clientId(), props.clientSecret()))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form).retrieve().body(TokenResponse.class);
            token = t.accessToken();
            tokenExpiry = Instant.now().plusSeconds(t.expiresIn());
        }
        return token;
    }

    /** Rejoue une seule fois sur 403 (jeton expiré ou révoqué). */
    private <T> T withToken(Function<String, T> call) {
        try {
            return call.apply(token(false));
        } catch (HttpClientErrorException.Forbidden e) {
            return call.apply(token(true));
        }
    }

    public PaymentResponse create(CreatePaymentRequest request) {
        return withToken(t -> http.post().uri("/payments/payment").headers(h -> h.setBearerAuth(t))
                .contentType(MediaType.APPLICATION_JSON).body(request).retrieve().body(PaymentResponse.class));
    }

    public PaymentResponse status(long id) {
        return withToken(t -> http.get().uri("/payments/payment/{id}", id).headers(h -> h.setBearerAuth(t))
                .retrieve().body(PaymentResponse.class));
    }

    public OperationResult refund(long id, long amountCents) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("amount", Long.toString(amountCents));
        return withToken(t -> http.post().uri("/payments/payment/{id}/refund", id).headers(h -> h.setBearerAuth(t))
                .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve().body(OperationResult.class));
    }
}
```

Les records `TokenResponse`, `PaymentResponse`… reprennent les champs snake_case (`@JsonProperty("access_token")`).
Le contrat exact est téléchargeable sur `http://localhost:8089/v3/api-docs/2-gopay` (génération possible avec
`openapi-generator`).

## Création : enregistrer avant de rediriger

```java
@Transactional
public URI startPayment(Order order) {
    if (paymentRepo.existsByOrderIdAndStatusIn(order.getId(), List.of(PENDING, PAID))) {
        throw new IllegalStateException("Un paiement est déjà en cours ou payé pour cette commande");
    }
    LocalPayment local = paymentRepo.save(LocalPayment.creating(order));   // statut CREATING, n° de tentative
    PaymentResponse gp = gopay.create(buildRequest(order, local.attemptOrderNumber()));
    local.attach(gp.id());                                                 // id GoPay stocké AVANT la redirection
    return URI.create(gp.gwUrl());
}
```

Si `create` lève une exception réseau, **ne relancez pas automatiquement** : laissez la ligne en `CREATING`,
le batch de réconciliation la traitera (et le payeur pourra relancer, avec un nouveau numéro de tentative).

## Traitement idempotent d'un changement d'état

Notification, retour navigateur et batch appellent **la même méthode** :

```java
@Transactional
public void synchronize(long gopayId) {
    LocalPayment local = paymentRepo.findByGopayIdForUpdate(gopayId)      // SELECT ... FOR UPDATE
            .orElse(null);
    if (local == null) {
        log.warn("Notification pour un paiement inconnu {}", gopayId);   // pas d'exception : on répond 200
        return;
    }
    PaymentResponse remote = gopay.status(gopayId);
    LocalStatus target = switch (remote.state()) {
        case "PAID" -> LocalStatus.PAID;
        case "CANCELED", "TIMEOUTED" -> LocalStatus.FAILED;
        case "REFUNDED" -> LocalStatus.REFUNDED;
        case "PARTIALLY_REFUNDED" -> LocalStatus.PARTIALLY_REFUNDED;
        case "AUTHORIZED" -> LocalStatus.AUTHORIZED;
        default -> LocalStatus.PENDING;    // CREATED, PAYMENT_METHOD_CHOSEN (y compris refus _5xxx)
    };
    if (local.getStatus() == target) {
        return;                            // doublon : rien à faire
    }
    if (local.getStatus() == LocalStatus.FAILED && target == LocalStatus.PAID) {
        alerting.latePayment(local);       // virement tardif : à traiter explicitement
    }
    local.transitionTo(target);            // + effets métier / outbox dans la même transaction
}
```

`findByGopayIdForUpdate` :

```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("select p from LocalPayment p where p.gopayId = :id")
Optional<LocalPayment> findByGopayIdForUpdate(long id);
```

## Endpoint de notification

```java
@RestController
@RequestMapping("/api/gopay")
public class GopayNotificationController {

    private final PaymentSyncService sync;

    @GetMapping("/notification")
    public ResponseEntity<Void> notification(@RequestParam long id,
                                             @RequestParam(name = "parent_id", required = false) Long parentId) {
        try {
            sync.synchronize(id);
        } catch (Exception e) {
            log.error("Échec du traitement de la notification {}", id, e);
            return ResponseEntity.internalServerError().build();   // GoPay (et le mock) rejoueront
        }
        return ResponseEntity.ok().build();
    }
}
```

Avec Spring Security, l'endpoint doit être public (pas de redirection 302 vers le login, qui est un échec pour
le mock comme pour GoPay) :

```java
http.authorizeHttpRequests(a -> a
        .requestMatchers(HttpMethod.GET, "/api/gopay/notification").permitAll()
        .anyRequest().authenticated());
```

## Page de retour

```java
@GetMapping("/paiement/retour")
public String back(@RequestParam long id, Model model) {
    sync.synchronize(id);                                   // même code que la notification
    model.addAttribute("payment", paymentRepo.findByGopayId(id).orElseThrow());
    return "paiement-retour";                               // « en cours de vérification » si PENDING
}
```

## Réconciliation

```java
@Scheduled(fixedDelay = 300_000)
public void reconcile() {
    paymentRepo.findPendingOlderThan(Instant.now().minus(Duration.ofMinutes(10)))
            .forEach(p -> {
                try {
                    sync.synchronize(p.getGopayId());
                } catch (Exception e) {
                    log.warn("Réconciliation impossible pour {}", p.getGopayId(), e);
                }
            });
}
```

## Tests d'intégration contre le mock

Lancez le mock (en local ou dans la CI), puis pilotez-le depuis vos tests :

```java
@SpringBootTest(webEnvironment = RANDOM_PORT, properties = "gopay.api-url=http://localhost:8089/api")
class PaymentFlowIT {

    RestClient mock = RestClient.create("http://localhost:8089/mock/api");

    @BeforeEach
    void reset() {
        mock.delete().uri("/data").retrieve().toBodilessEntity();
        mock.delete().uri("/faults").retrieve().toBodilessEntity();
        // le mock doit pouvoir joindre l'application testée, lancée sur un port aléatoire
        mock.put().uri("/settings").contentType(MediaType.APPLICATION_JSON)
            .body(Map.of("forced_notification_url", "http://localhost:" + port + "/api/gopay/notification"))
            .retrieve().toBodilessEntity();
    }

    @Test
    void notificationEnDoubleNActiveQuUneFois() {
        long id = service.startPaymentAndReturnGopayId(order);
        mock.post().uri("/payments/{id}/payer-action", id).contentType(MediaType.APPLICATION_JSON)
            .body(Map.of("action", "PAY")).retrieve().toBodilessEntity();
        mock.post().uri("/payments/{id}/notifications", id).contentType(MediaType.APPLICATION_JSON)
            .body(Map.of("count", 5)).retrieve().toBodilessEntity();

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
            assertThat(paymentRepo.findByGopayId(id).orElseThrow().getStatus()).isEqualTo(PAID));
        assertThat(mailbox.sentTo(order.customerEmail())).hasSize(1);
    }
}
```

Idées de tests : `mock_scenario = AUTO_DECLINED` (la commande reste en attente), `AUTO_PAID_AFTER_TIMEOUT`
(alerte virement tardif), faute `ERROR_AFTER` sur `CREATE_PAYMENT` (pas de second paiement), faute `REFUND` avec
latence (pas de double remboursement), `mock_notification = NONE` + réconciliation.
