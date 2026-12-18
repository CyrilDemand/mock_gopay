# Scénarios et pannes

## Scénarios de paiement

Le scénario décide de ce que fait le « client » sur la page de paiement. Choisissez-le globalement dans
**Scénarios & pannes**, ou par paiement dans `order.references.merchantParameters` :

```json
"references": { "merchantReference": "CMD-14", "merchantParameters": "mock_scenario=AUTO_PAID;mock_webhooks=DUPLICATE" }
```

| Scénario | Effet |
|---|---|
| `MANUAL` (défaut) | Rien d'automatique : vous agissez sur la page de paiement, dans la fiche du paiement ou via `/mock/api/hostedcheckouts/{id}/customer-action` |
| `AUTO_PAID` | Paiement accepté automatiquement après le délai (2 s par défaut) |
| `AUTO_DECLINED` | Carte refusée automatiquement |
| `AUTO_CANCELLED` | Le client abandonne |
| `AUTO_EXPIRED` | La session expire |

Les scénarios automatiques sont parfaits pour les tests de bout en bout sans navigateur : créez le checkout, attendez
le webhook.

## Captures et remboursements

| Réglage | Valeurs |
|---|---|
| Captures | `ASYNC` (défaut, comme en préproduction) : `CAPTURE_REQUESTED` puis `CAPTURED` après 5 s. `IMMEDIATE` : `CAPTURED` tout de suite. |
| Remboursements | `ASYNC` (défaut) : `REFUND_REQUESTED` puis `REFUNDED` après 5 s. `IMMEDIATE`. `REJECTED` : refus de l'acquéreur, réponse `402` que le SDK transforme en `DeclinedRefundException`. |

Le bouton « Finaliser maintenant » de la fiche (ou `POST /mock/api/payments/{id}/settle`) termine sans attendre les
opérations en cours.

## Pannes simulées

Pour chaque opération (création de checkout, lecture, capture, annulation, remboursement…), vous pouvez programmer :

| Panne | Effet | Exception côté SDK |
|---|---|---|
| `ERROR_BEFORE` | Réponse 5xx, **rien n'est fait** | `PlatformException` (500, 502, 503) ou `ApiException` |
| `ERROR_AFTER` | Réponse 5xx **alors que l'opération est faite** | idem : c'est le piège qui crée des doublons si vous réessayez sans clé d'idempotence |
| Latence | La réponse arrive après N ms | `CommunicationException` si votre timeout est plus court |

« Appels concernés » : 1 = seulement le prochain appel, -1 = tous jusqu'à désactivation.

Via l'API : `PUT /mock/api/faults/REFUND` `{"mode":"ERROR_AFTER","remaining":1,"httpStatus":502,"latencyMs":0}`.

## Expiration des sessions

Une session non utilisée expire après `sessionTimeout` minutes (180 par défaut, comme Worldline) :
`GetHostedCheckout` renvoie alors `CANCELLED_BY_CONSUMER`, sans paiement ni webhook.

## Remise à zéro

- `POST /mock/api/reset` : efface paiements, webhooks, journal, pannes, et remet réglages et marchands comme dans `application.yml`.
- `DELETE /mock/api/data` : efface seulement les paiements et webhooks.
