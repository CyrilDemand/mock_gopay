# Codes d'erreur

Les erreurs ont le format Worldline, que le SDK transforme en exception :

```json
{
  "errorId": "5b9f4c0e-…",
  "errors": [{
    "errorCode": "50001128", "category": "PAYMENT_PLATFORM_ERROR", "httpStatusCode": 400,
    "id": "ACTION_NOT_ALLOWED_ON_TRANSACTION", "message": "…", "retriable": false
  }]
}
```

| HTTP | `id` (`errorCode`) | Quand | Exception du SDK |
|---|---|---|---|
| 400 | `PARAMETER_NOT_FOUND_IN_REQUEST` (50001111) | Champ obligatoire absent (montant, devise, returnUrl…) | `ValidationException` |
| 400 | `INVALID_VALUE` (50001110) | Valeur incorrecte (montant ≤ 0, merchantReference > 40 caractères, URL non absolue…) | `ValidationException` |
| 400 | `INVALID_REQUEST_BODY` (50001112) | JSON illisible | `ValidationException` |
| 400 | `ACTION_NOT_ALLOWED_ON_TRANSACTION` (50001128) | Capture d'un paiement déjà capturé, remboursement supérieur au capturé, annulation d'un paiement capturé… | `ValidationException` |
| 401 | `MISSING_OR_INVALID_AUTHORIZATION` (9002) | Mode STRICT : clé inconnue, signature fausse, en-tête `Date` absent ou décalé | `ApiException` (statut 401) |
| 402 | `REFUND_REFUSED` (30171001) | Remboursement refusé (mode `REJECTED`) ; le corps contient `refundResult` | `DeclinedRefundException` (`getRefundResponse()`) |
| 403 | `ACCESS_TO_MERCHANT_NOT_ALLOWED` (9007) | Mode STRICT : la clé n'ouvre pas ce PSPID, ou PSPID inconnu | `AuthorizationException` |
| 404 | `UNKNOWN_PAYMENT_ID` (50001130) | Paiement inconnu pour ce PSPID | `ReferenceException` |
| 404 | `UNKNOWN_HOSTED_CHECKOUT_ID` (50001131) | Session inconnue pour ce PSPID | `ReferenceException` |
| 404 | `RESOURCE_NOT_FOUND` (1002) | Chemin `/v2/**` non simulé par le mock | `ReferenceException` |
| 409 | `DUPLICATE_REQUEST_IN_PROGRESS` (30001002) | Même `X-GCS-Idempotence-Key` alors que la première requête est en cours | `IdempotenceException` |
| 5xx | `INTERNAL_SERVER_ERROR` (30001001) | Panne simulée (`retriable: true`) | `PlatformException` (500, 502, 503), sinon `ApiException` |

## Refus de carte

Un refus de carte n'est **pas** une erreur d'API : le client voit le refus sur la page de paiement, le paiement passe en
`REJECTED` (statusCode 2) et `statusOutput.errors` donne la raison :

| Carte | `id` | `errorCode` |
|---|---|---|
| 4000 0000 0000 0002 | `AUTHORIZATION_REFUSED_INSUFFICIENT_FUNDS` | 30511001 |
| 4000 0000 0000 0069 | `CARD_EXPIRED` | 30331001 |
| 4000 0000 0000 0119 | `FRAUD_SUSPECTED` | 30591001 |

## Erreurs qui ne viennent pas du mock

| Symptôme | Cause probable |
|---|---|
| `NotFoundException` / 404 HTML | Mauvais endpoint (préfixe `/v2` en double, mauvais port), ou ancien mock lancé |
| `CommunicationException` | Mock arrêté, ou panne de latence plus longue que le timeout du SDK |
| Votre application rejette les webhooks (signature) | Sa clé webhook ne correspond pas à celle du PSPID ou du groupe dans le mock |
| Aucun webhook reçu | Pas d'URL configurée, mode `NONE`, ou URL injoignable : regardez la page **Webhooks** |
