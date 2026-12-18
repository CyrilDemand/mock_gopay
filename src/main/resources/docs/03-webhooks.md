# Webhooks

C'est la raison d'être du mock : vos serveurs ne sont pas joignables depuis Internet, donc la vraie préproduction
Worldline ne peut pas vous envoyer ses webhooks. Le mock, lui, tourne à côté de votre application et les lui envoie.

## Format

Chaque évènement est un `POST` JSON :

```http
POST /webhooks/worldline HTTP/1.1
Content-Type: application/json; charset=utf-8
X-GCS-KeyId: MOCK-WEBHOOK-KEY
X-GCS-Signature: 6Jz0…=        (base64 de HmacSHA256(secret webhook, corps brut))
retry-count: 0
```

```json
{
  "apiVersion": "v1",
  "id": "8a1e6d1c-…",
  "created": "2026-12-18T10:00:03.120+01:00",
  "merchantId": "BoutiqueLocal1",
  "type": "payment.captured",
  "payment": {
    "id": "3000000001_0",
    "status": "CAPTURED",
    "statusOutput": { "statusCode": 9, "statusCategory": "COMPLETED", "isAuthorized": false, "isRefundable": true },
    "paymentOutput": { "amountOfMoney": { "amount": 3490, "currencyCode": "EUR" },
                       "references": { "merchantReference": "CMD-14" } }
  }
}
```

Le format est celui que lit `WebhooksHelper` du SDK : vous pouvez garder votre code de production tel quel.

```java
InMemorySecretKeyStore.INSTANCE.storeSecretKey("MOCK-WEBHOOK-KEY", "mock-webhook-secret");
WebhooksHelper helper = new WebhooksHelper(DefaultMarshaller.INSTANCE, InMemorySecretKeyStore.INSTANCE);
// body : corps brut (byte[]), headers : List<RequestHeader>
WebhooksEvent event = helper.unmarshal(body, headers); // SignatureValidationException si la signature est fausse
```

## Quels évènements ?

| Action | Webhooks envoyés (dans cet ordre) |
|---|---|
| Paiement SALE accepté | `payment.created`, `payment.capture_requested`, puis plus tard `payment.captured` |
| Paiement FINAL_AUTHORIZATION / PRE_AUTHORIZATION accepté | `payment.created`, `payment.pending_capture` |
| Carte refusée | `payment.created`, `payment.rejected` |
| Abandon ou expiration de la session | aucun (aucun paiement n'existe) |
| Capture | `payment.capture_requested`, puis `payment.captured` |
| Annulation | `payment.cancelled` |
| Remboursement | `refund.refund_requested` (objet `refund`), puis `payment.refunded` |

Les webhooks d'une même action partent à 400 ms d'intervalle, et ceux d'un même paiement sont envoyés l'un après l'autre.
**Mais votre application ne doit pas compter sur l'ordre** : voir le mode `OUT_OF_ORDER`.

## Où partent les webhooks ?

Par ordre de priorité :

1. l'**URL forcée** des réglages (pratique pour tout envoyer vers un seul poste) ;
2. les `feedbacks.webhooksUrls` de la requête `CreateHostedCheckout` (5 au maximum) ;
3. les URL du **PSPID** (page Marchands) ;
4. les URL de son **groupe de marchands**.

S'il n'y a aucune URL, ou aucune clé webhook pour signer, le webhook est enregistré comme « Non envoyée » avec la raison :
vous le voyez dans la page **Webhooks** et dans la fiche du paiement.

## Signature : la clé de votre application doit correspondre

Le mock signe avec la clé webhook du **PSPID** si elle existe, sinon avec celle de son **groupe**. Votre application doit
connaître la même paire (id + secret), par défaut `MOCK-WEBHOOK-KEY` / `mock-webhook-secret`. Si elle rejette les webhooks
avec une erreur de signature, comparez les deux.

Pour vérifier depuis votre application : `POST /v2/{merchantId}/webhooks/validateCredentials` avec
`{"key": "…", "secret": "…"}` répond `{"result": "Valid"}` ou `"Invalid"`, et
`POST /v2/{merchantId}/webhooks/sendtest` avec `{"url": "…"}` envoie un évènement `payment.test` signé.

## Réponses et nouveaux essais

- Une réponse **2xx** valide la livraison.
- Toute autre réponse, une redirection, un refus de connexion ou un délai dépassé déclenche un nouvel essai
  (par défaut après 10 s, 1 min, 2 min, 8 min, 24 min, 6 essais au total), puis le webhook est **abandonné**.
- L'en-tête `retry-count` vaut 0 au premier envoi, puis 1, 2…
- Un nouvel essai renvoie **le même évènement** (même `id`) : c'est votre clé de déduplication.

Dans la page **Webhooks** : « Renvoyer » rejoue un évènement, « Relancer maintenant » avance tous les nouveaux essais en attente.

## Récepteur de test intégré

`http://localhost:8089/mock/echo/webhook` reçoit les webhooks, vérifie leur signature avec les clés connues et les
affiche en bas de la page **Webhooks**. Son code de réponse est réglable (mettez 500 pour voir les nouveaux essais).

## Modes de livraison

Réglables globalement (**Scénarios & pannes**) ou par paiement via `merchantParameters` : `mock_webhooks=DUPLICATE`.

| Mode | Effet | Ce que vous testez |
|---|---|---|
| `NORMAL` | Un webhook par changement d'état | Le cas nominal |
| `NONE` | Aucun webhook | Votre application récupère l'état par `GetHostedCheckout` / `GetPayment` (au retour du client, par une tâche planifiée…) |
| `DUPLICATE` | Chaque webhook est envoyé plusieurs fois (3 par défaut), même `id` | Votre traitement est idempotent |
| `DELAYED` | Chaque webhook part avec du retard (30 s par défaut) | Le client revient avant le webhook |
| `OUT_OF_ORDER` | Les webhooks d'une action arrivent dans l'ordre inverse | Vous ne revenez pas en arrière (`captured` puis `capture_requested`) |
