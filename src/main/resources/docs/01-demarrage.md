# Démarrage

Mock Worldline Direct imite l'API **Worldline Direct v2** (celle du SDK `onlinepayments-sdk-java`) sur votre machine.
Votre application l'appelle exactement comme la préproduction Worldline : vous ne changez que l'**endpoint**.
Et surtout, le mock **envoie les webhooks** vers vos serveurs, même s'ils sont hors d'Internet.

## Lancer le mock

```bash
mvn spring-boot:run
```

- Interface : <http://localhost:8089>
- Swagger : <http://localhost:8089/swagger-ui.html>
- Base de données H2 (fichier `./data/mockworldline`) : les paiements survivent au redémarrage.

Java 21 et Maven suffisent. Aucune ressource n'est chargée depuis Internet (le DSFR est embarqué).

## Le vocabulaire Worldline

| Terme | Ce que c'est | Où le trouver dans le mock |
|---|---|---|
| **PSPID** | L'identifiant d'une boutique dans le Merchant Portal. C'est le `merchantId` des URL `/v2/{merchantId}/…`. | Page **Marchands (PSPID)** |
| **Groupe de marchands** | Plusieurs PSPID qui partagent une clé API et une clé de webhook. | Page **Marchands (PSPID)** |
| **Clé API** (API Key ID + Secret API Key) | Sert à signer les appels (`Authorization: GCS v1HMAC:<keyId>:<signature>`). Une clé de groupe ouvre tous les PSPID du groupe. | Groupe ou PSPID |
| **Clé webhook** (Webhook Key ID + Secret webhook) | Sert à signer les webhooks envoyés à votre application (`X-GCS-KeyId`, `X-GCS-Signature`). | Groupe ou PSPID |

Configuration livrée (`application.yml`) :

| | Valeur |
|---|---|
| Groupe | `groupe-local` |
| Clé API du groupe | `MOCK-API-KEY` / `mock-api-secret` |
| Clé webhook du groupe | `MOCK-WEBHOOK-KEY` / `mock-webhook-secret` |
| PSPID | `BoutiqueLocal1` (dans `groupe-local`) |

## Configurer votre application

Ne copiez pas vos vraies clés de préproduction dans le mock : ce n'est pas nécessaire.

1. **Endpoint** du SDK : `http://localhost:8089` (au lieu de `https://payment.preprod.direct.worldline-solutions.com`).
2. **PSPID** : gardez le vôtre (`BoutiqueLocal1`…). En mode `PERMISSIVE` (par défaut), un PSPID inconnu est créé
   automatiquement dans le premier groupe.
3. **Clé API** : en mode `PERMISSIVE`, n'importe quelle clé est acceptée (la signature n'est pas bloquante,
   les anomalies apparaissent dans **Appels API**). En mode `STRICT`, utilisez `MOCK-API-KEY` / `mock-api-secret`
   ou les clés que vous avez déclarées.
4. **Clé webhook** de votre application : `MOCK-WEBHOOK-KEY` / `mock-webhook-secret`, ou la clé webhook que vous avez
   mise sur le groupe ou le PSPID dans l'interface. Sinon votre application rejettera la signature des webhooks.
5. **URL des webhooks** : voir [Webhooks](03-webhooks.md#où-partent-les-webhooks-). Le plus simple est de la mettre sur
   le groupe de marchands dans la page **Marchands**.

```yaml
# application-local.yml de votre application (exemple)
worldline:
  api-endpoint: http://localhost:8089
  merchant-id: BoutiqueLocal1
  api-key-id: MOCK-API-KEY
  api-secret: mock-api-secret
  webhook-key-id: MOCK-WEBHOOK-KEY
  webhook-secret: mock-webhook-secret
```

## Premier paiement

1. Votre application appelle `POST /v2/BoutiqueLocal1/hostedcheckouts`.
2. Le mock répond `201` avec `hostedCheckoutId`, `RETURNMAC` et `redirectUrl`
   (`http://localhost:8089/hostedcheckout/<id>`). Redirigez le client vers `redirectUrl`.
3. Sur la page de paiement simulée, saisissez une carte de test et validez.
4. Le client revient sur votre `returnUrl` avec `?hostedCheckoutId=…&RETURNMAC=…`.
5. Les webhooks partent vers votre application (`payment.created`, `payment.capture_requested`, `payment.captured`…).

> Utilisez `redirectUrl` et non `partialRedirectUrl` : le SDK et la plupart des intégrations préfixent
> `partialRedirectUrl` par `https://`, alors que le mock est en `http`.

Le tableau de bord propose aussi un formulaire « Créer un paiement de test » qui fait tout cela sans votre application.

## Cartes de test

| Numéro | Réseau | Résultat |
|---|---|---|
| 4111 1111 1111 1111 | Visa | Accepté |
| 5555 5555 5555 4444 | Mastercard | Accepté |
| 3714 496353 98431 | American Express | Accepté |
| 4000 0000 0000 0002 | Visa | Refusé : fonds insuffisants |
| 4000 0000 0000 0069 | Visa | Refusé : carte expirée |
| 4000 0000 0000 0119 | Visa | Refusé : suspicion de fraude |

Toute autre carte est acceptée. Date d'expiration et cryptogramme sont libres.

## Ce qui est simulé

| Opération Worldline | Méthode et chemin |
|---|---|
| CreateHostedCheckout | `POST /v2/{merchantId}/hostedcheckouts` |
| GetHostedCheckout | `GET /v2/{merchantId}/hostedcheckouts/{hostedCheckoutId}` |
| GetPayment | `GET /v2/{merchantId}/payments/{paymentId}` |
| GetPaymentDetails | `GET /v2/{merchantId}/payments/{paymentId}/details` |
| CapturePayment | `POST /v2/{merchantId}/payments/{paymentId}/capture` |
| CancelPayment | `POST /v2/{merchantId}/payments/{paymentId}/cancel` |
| RefundPayment | `POST /v2/{merchantId}/payments/{paymentId}/refund` |
| GetRefunds / GetCaptures | `GET /v2/{merchantId}/payments/{paymentId}/refunds` et `/captures` |
| SendTestWebhook / ValidateWebhookCredentials | `POST /v2/{merchantId}/webhooks/sendtest` et `/validateCredentials` |

Tout autre chemin `/v2/**` répond un `404` JSON `RESOURCE_NOT_FOUND` lisible par le SDK, qui indique que l'opération
n'est pas simulée.

## Par où continuer

| Vous voulez… | Page |
|---|---|
| Comprendre les états d'un paiement et leurs équivalents SIPS | [Cycle de vie et équivalences SIPS](08-cycle-de-vie-et-sips.md) |
| Savoir à quoi sert chaque identifiant, quoi stocker, comment retrouver une transaction en run | [Identifiants et suivi](09-identifiants-et-suivi.md) |
| Intégrer le paiement dans votre application (retour client, webhooks, job, remboursements) | [Intégration Spring Boot](07-integration-spring-boot.md) |
| Recevoir et vérifier les webhooks | [Webhooks](03-webhooks.md) |
| Éviter les doublons et les pièges classiques | [Doublons et pièges](06-doublons-et-pieges.md) |
| Interpréter une erreur | [Codes d'erreur](05-erreurs.md) |
