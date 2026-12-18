# API Worldline Direct simulée

Le détail de chaque champ est dans [Swagger](/swagger-ui.html) (groupe « 2-worldline »). Cette page résume le cycle de vie.

## Authentification

Chaque appel porte les en-têtes du SDK :

```
Date: Thu, 18 Dec 2026 10:00:00 GMT
Content-Type: application/json
Authorization: GCS v1HMAC:MOCK-API-KEY:<base64(HmacSHA256(secret, chaîne à signer))>
```

La chaîne à signer est celle de Worldline : méthode, Content-Type, Date, en-têtes `X-GCS-*` triés, chemin (et requête),
chacun suivi d'un saut de ligne.

| Mode | Comportement |
|---|---|
| `PERMISSIVE` (défaut) | Tout est accepté. Un PSPID inconnu est créé dans le premier groupe. Les problèmes de signature sont visibles dans **Appels API**. |
| `STRICT` | Clé inconnue, signature fausse ou date décalée de plus de 15 min : `401`. Clé valide mais qui n'ouvre pas ce PSPID, ou PSPID inconnu : `403`. |

Une clé ouvre un PSPID si c'est la clé propre du PSPID ou la clé de son groupe.

## Identifiants

| Identifiant | Format | Exemple |
|---|---|---|
| `hostedCheckoutId` | 10 chiffres | `4000000001` |
| Paiement (autorisation) | `<base>_0` | `3000000001_0` |
| Capture, remboursement… | `<base>_1`, `<base>_2`… | `3000000001_1` |

Comme chez Worldline, une capture ou un remboursement a son propre identifiant, et `GET /payments/3000000001_1` renvoie
l'état courant du paiement.

## Cycle de vie

```
POST hostedcheckouts ──► session IN_PROGRESS (aucun paiement encore)
        │
        ├── client paie ──► SALE : CAPTURE_REQUESTED (91) ──► CAPTURED (9)
        │                   FINAL_AUTHORIZATION / PRE_AUTHORIZATION : PENDING_CAPTURE (5)
        │                         ├── capture ──► CAPTURE_REQUESTED (91) ──► CAPTURED (9)
        │                         └── cancel  ──► CANCELLED (6)
        ├── carte refusée ──► REJECTED (2)
        └── abandon / expiration ──► session CANCELLED_BY_CONSUMER, aucun paiement, aucun webhook
CAPTURED ── refund ──► REFUND_REQUESTED (81) ──► REFUNDED (8)
```

| status | statusCode | statusCategory |
|---|---|---|
| CREATED | 0 | CREATED |
| REDIRECTED | 46 | PENDING_PAYMENT |
| PENDING_CAPTURE | 5 | PENDING_MERCHANT |
| CAPTURE_REQUESTED | 91 | PENDING_CONNECT_OR_3RD_PARTY |
| CAPTURED | 9 | COMPLETED |
| REJECTED | 2 | UNSUCCESSFUL |
| REJECTED_CAPTURE | 93 | UNSUCCESSFUL |
| CANCELLED | 6 | UNSUCCESSFUL |
| REFUND_REQUESTED | 81 | PENDING_CONNECT_OR_3RD_PARTY |
| REFUNDED | 8 | REFUNDED |

Par défaut, captures et remboursements sont **asynchrones** (comme en préproduction) : ils passent par l'état « requested »
puis sont finalisés après quelques secondes. Réglable dans **Scénarios & pannes** (`IMMEDIATE`).

## CreateHostedCheckout

```json
POST /v2/BoutiqueLocal1/hostedcheckouts
{
  "order": {
    "amountOfMoney": { "amount": 3490, "currencyCode": "EUR" },
    "references": { "merchantReference": "CMD-14", "merchantParameters": "mock_scenario=MANUAL" }
  },
  "hostedCheckoutSpecificInput": { "returnUrl": "http://localhost:8080/commande/retour", "locale": "fr_FR" },
  "cardPaymentMethodSpecificInput": { "authorizationMode": "SALE" },
  "feedbacks": { "webhooksUrls": ["http://localhost:8080/webhooks/worldline"] }
}
```

Réponse `201` :

```json
{
  "hostedCheckoutId": "4000000001",
  "RETURNMAC": "6f1c…",
  "merchantReference": "CMD-14",
  "redirectUrl": "http://localhost:8089/hostedcheckout/4000000001",
  "partialRedirectUrl": "localhost:8089/hostedcheckout/4000000001"
}
```

Contrôles : montant > 0, devise sur 3 lettres, `merchantReference` ≤ 40 caractères, `returnUrl` absolue,
`sessionTimeout` entre 1 et 1440 minutes, au plus 5 `webhooksUrls`. Une erreur donne un `400` (`ValidationException`).

## Retour du client

Le client revient sur `returnUrl?hostedCheckoutId=4000000001&RETURNMAC=6f1c…`. Vérifiez que `RETURNMAC` est celui reçu
à la création, puis appelez `GetHostedCheckout` : **ne vous fiez jamais au simple retour du navigateur**.

`GetHostedCheckout` renvoie `status` = `IN_PROGRESS`, `PAYMENT_CREATED` ou `CANCELLED_BY_CONSUMER` et, si un paiement existe,
`createdPaymentOutput.payment` (avec `id`, `status`, `statusOutput`).

## Capture, annulation, remboursement

| Appel | Corps | Réponse | Conditions |
|---|---|---|---|
| capture | `{"amount": 1000, "isFinal": false}` (montant facultatif = reste) | `200` CaptureResponse | Statut PENDING_CAPTURE, montant ≤ reste autorisé |
| cancel | vide | `200` CancelPaymentResponse | Autorisation non capturée |
| refund | `{"amountOfMoney": {"amount": 400, "currencyCode": "EUR"}}` | `201` RefundResponse | Montant ≤ capturé − remboursé |

Hors conditions : `400 ACTION_NOT_ALLOWED_ON_TRANSACTION`.

## API de pilotage du mock

Sous `/mock/api` (groupe Swagger « 3-pilotage »), pour vos tests automatisés :

| Besoin | Appel |
|---|---|
| Tout remettre à zéro | `POST /mock/api/reset` |
| Simuler le client sans navigateur | `POST /mock/api/hostedcheckouts/{id}/customer-action` `{"action":"PAY","cardNumber":"4111111111111111"}` |
| Finaliser tout de suite les opérations asynchrones | `POST /mock/api/payments/{id}/settle` |
| Changer les réglages | `PATCH /mock/api/settings` `{"captureMode":"IMMEDIATE"}` |
| Lister / relancer les webhooks | `GET /mock/api/webhooks`, `POST /mock/api/webhooks/{id}/resend`, `POST /mock/api/webhooks/retry-now` |
| Gérer PSPID et groupes | `/mock/api/merchants`, `/mock/api/groups` |
