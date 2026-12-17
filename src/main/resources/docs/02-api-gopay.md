# API compatible GoPay

Les endpoints sous `/api` reprennent le contrat de l'API REST GoPay v3 : mêmes chemins, mêmes noms de champs
(snake_case), mêmes états, même format d'erreur. Le détail de chaque champ est dans
[Swagger](/swagger-ui.html).

## Endpoints

| Méthode | Chemin | Scope | Rôle |
|---|---|---|---|
| POST | `/api/oauth2/token` | — | Jeton d'accès (Basic auth, formulaire) |
| POST | `/api/payments/payment` | `payment-create` | Créer un paiement |
| GET | `/api/payments/payment/{id}` | `payment-all` | État d'un paiement |
| POST | `/api/payments/payment/{id}/refund` | `payment-all` | Rembourser (formulaire `amount=`) |
| GET | `/api/payments/payment/{id}/refunds` | `payment-all` | Historique des remboursements |
| POST | `/api/payments/payment/{id}/capture` | `payment-all` | Capturer une préautorisation |
| POST | `/api/payments/payment/{id}/void-authorization` | `payment-all` | Annuler une préautorisation |
| POST | `/api/payments/payment/{id}/create-recurrence` | `payment-all` | Échéance d'une récurrence ON_DEMAND |
| POST | `/api/payments/payment/{id}/void-recurrence` | `payment-all` | Arrêter une récurrence |

`payment-create` ne permet **que** la création. Toute autre opération avec ce scope renvoie une 403.
C'est un piège classique quand on réutilise le jeton de création pour lire l'état.

## Cycle de vie d'un paiement

```
                 ┌──────────── refus carte (_5xxx), le payeur peut réessayer ───────────┐
                 ▼                                                                      │
CREATED ──► PAYMENT_METHOD_CHOSEN ──► PAID ──► PARTIALLY_REFUNDED ──► REFUNDED           │
   │                │      (_101 virement en attente)  └──────────────► REFUNDED         │
   │                └────────────────────────────────────────────────────────────────────┘
   ├──► CANCELED   (le payeur annule)
   ├──► TIMEOUTED  (délai dépassé)
   └──► AUTHORIZED (préautorisation) ──► PAID (capture) | CANCELED (void-authorization)
```

| État | Signification | Final ? |
|---|---|---|
| `CREATED` | Créé, le payeur n'a encore rien fait | non |
| `PAYMENT_METHOD_CHOSEN` | Moyen choisi : virement en attente (`_101`) ou **refus carte** (`_5xxx`) | non |
| `PAID` | Payé | oui (sauf remboursement) |
| `AUTHORIZED` | Fonds bloqués (préautorisation) | non : capture ou annulation |
| `CANCELED` | Annulé par le payeur ou préautorisation annulée | oui |
| `TIMEOUTED` | Expiré | oui… **sauf virement tardif** (voir [Doublons et pièges](06-doublons-et-pieges.md)) |
| `PARTIALLY_REFUNDED` | Partiellement remboursé | non |
| `REFUNDED` | Totalement remboursé | oui |

## Parcours nominal

1. `POST /api/oauth2/token` → `access_token` (30 min).
2. `POST /api/payments/payment` → `id` + `gw_url`. **Enregistrez l'`id` avant de rediriger le payeur.**
3. Redirection du navigateur vers `gw_url` (passerelle simulée).
4. Le payeur paie. Le mock :
   * envoie `GET {notification_url}?id={id}` à votre application ;
   * redirige le navigateur vers `{return_url}?id={id}`.
5. Dans les deux cas, votre application appelle `GET /api/payments/payment/{id}` et agit selon `state`.

## Exemple de réponse

```json
{
  "id": 3000000001,
  "order_number": "CMD-001",
  "state": "PAID",
  "amount": 1990,
  "currency": "EUR",
  "payment_instrument": "PAYMENT_CARD",
  "payer": {
    "allowed_payment_instruments": ["PAYMENT_CARD", "BANK_ACCOUNT"],
    "default_payment_instrument": "PAYMENT_CARD",
    "contact": {"first_name": "Marianne", "last_name": "Dupont", "email": "marianne.dupont@example.org"},
    "payment_card": {"card_number": "411111******1111", "card_expiration": "3012", "card_brand": "VISA",
                     "card_issuer_country": "FRA", "card_issuer_bank": "BANQUE SIMULEE"}
  },
  "target": {"type": "ACCOUNT", "goid": 8123456789},
  "additional_params": [{"name": "mock_scenario", "value": "AUTO_PAID"}],
  "lang": "FR",
  "gw_url": "http://localhost:8089/gw/v3/5c0b2f..."
}
```

## Montants

Tous les montants sont des **entiers en centimes** (`1990` = 19,90 €). Un montant décimal (`19.90`) est refusé.

## Remboursements

```bash
curl -X POST -H "Authorization: Bearer $TOKEN" -d amount=500 \
  http://localhost:8089/api/payments/payment/3000000001/refund
# {"id":3000000001,"result":"FINISHED"}
```

* Possible uniquement en `PAID` ou `PARTIALLY_REFUNDED`.
* `result` : `FINISHED` (fait), `ACCEPTED` (sera fait plus tard : l'état change de façon **asynchrone**
  et une notification part à ce moment-là), `FAILED`. Le mode se règle dans « Scénarios & pannes ».
* Chaque remboursement effectif déclenche une notification.
* `id` dans la réponse est l'id **du paiement**, pas du remboursement.

## Préautorisation

Créez le paiement avec `"preauthorization": true`. Payé sur la passerelle, il passe en `AUTHORIZED`. Ensuite :

* `POST .../capture` (corps vide = totalité, `{"amount": 1000}` = capture partielle) → `PAID` ;
* `POST .../void-authorization` → `CANCELED`.

Un paiement `AUTHORIZED` ne se rembourse pas : il s'annule.

## Récurrence

Créez le paiement avec :

```json
"recurrence": {"recurrence_cycle": "ON_DEMAND", "recurrence_date_to": "2030-12-31"}
```

Une fois le paiement initial `PAID`, `recurrence_state` passe à `STARTED` et vous pouvez appeler :

```bash
curl -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"amount": 990, "currency": "EUR", "order_number": "CMD-001-R1"}' \
  http://localhost:8089/api/payments/payment/3000000001/create-recurrence
```

Le paiement enfant (`parent_id` renseigné) est créé en `CREATED` puis passe en `PAID` après le délai automatique.
Sa notification porte **`?id={enfant}&parent_id={parent}`**.

Limite : les récurrences automatiques `DAY` / `WEEK` / `MONTH` sont acceptées à la création mais le mock ne génère
pas lui-même les échéances. Utilisez « Créer un paiement récurrent » dans l'interface pour les simuler.

## Différences avec GoPay

| Sujet | GoPay | Mock |
|---|---|---|
| Passerelle | Page GoPay, vrais moyens de paiement | Page DSFR avec boutons de simulation |
| Remboursement | Formulaire uniquement | Formulaire **ou** JSON `{"amount":...}` |
| Paramètres `mock_scenario`, `mock_notification` | Ignorés | Pilotent le scénario |
| EET, `items` détaillés, liste des moyens de paiement par boutique | Supportés | Stockés tels quels / non simulés |
| Récurrences automatiques DAY/WEEK/MONTH | Générées par GoPay | Non générées |
| Expiration d'une préautorisation (7 jours) | Oui | Non |
