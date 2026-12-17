# Codes d'erreur

## Format

Toutes les erreurs de `/api` (et de `/mock/api`) ont le format GoPay :

```json
{
  "date_issued": "2026-12-17T10:15:30.000+0100",
  "errors": [
    {
      "scope": "F",
      "field": "amount",
      "error_code": 110,
      "error_name": "MANDATORY",
      "message": "Champ obligatoire manquant",
      "description": "amount est obligatoire (en centimes)"
    }
  ]
}
```

* `scope` : `G` (globale) ou `F` (liée au champ `field`) ;
* plusieurs erreurs de validation sont renvoyées **en une seule fois** ;
* `description` explique précisément la cause (texte propre au mock).

Ne basez pas votre logique sur `message` ni sur `description`, mais sur le **code HTTP** et l'`error_code`.

## Codes HTTP

| HTTP | Quand | Que faire côté client |
|---|---|---|
| 200 | Succès | — |
| 400 | JSON illisible | Bug client : ne pas réessayer |
| 403 | Jeton absent, expiré, révoqué, scope insuffisant, mauvais identifiants, GoID non autorisé | Redemander **un** jeton puis rejouer **une** fois |
| 404 | Paiement inconnu (304) | Ne pas réessayer ; vérifier l'id stocké |
| 405 / 415 | Mauvaise méthode / mauvais Content-Type | Bug client |
| 409 | Validation ou état incompatible | Ne pas réessayer tel quel |
| 500 / 502 / 503 / 504 | Panne (simulée ici) | Réessayer **avec précaution** : l'opération a pu être faite (voir doublons) |
| *timeout* | Pas de réponse | Idem : **état inconnu**, relire avant de rejouer |

## Codes `error_code`

| Code | Nom | Cas typiques dans le mock |
|---|---|---|
| 100 | `SYSTEM_ERROR` | Panne injectée, erreur inattendue |
| 110 | `MANDATORY` | `amount`, `currency`, `order_number`, `target.goid`, `callback.return_url`, `scope`, `grant_type` manquants ; remboursement sans `amount` |
| 111 | `WRONG_FORMAT` | Montant ≤ 0, devise inconnue, URL invalide, moyen de paiement inconnu, `mock_scenario` inconnu, JSON illisible |
| 112 | `ALREADY_EXISTS` | `order_number` déjà utilisé, **seulement** si `reject-duplicate-order-number` est activé |
| 115 | `AMBIGUOUS` | Préautorisation et récurrence demandées ensemble |
| 116 | `INVALID_REQUEST` | Corps absent, méthode ou Content-Type non supportés |
| 200 | `UNAUTHORIZED_ACCESS` | Jeton absent / inconnu / expiré / révoqué, scope `payment-create` pour une lecture, autre GoID |
| 201 | `UNSUPPORTED_GRANT` | `grant_type` autre que `client_credentials` |
| 202 | `WRONG_CREDENTIALS` | ClientID / ClientSecret faux, en-tête Basic absent ou mal formé |
| 303 | `PAYMENT_WRONG_STATE` | Capture / annulation hors `AUTHORIZED`, action payeur sur un paiement terminé |
| 304 | `PAYMENT_NOT_FOUND` | Id inconnu (HTTP 404) |
| 330 | `REFUND_FAILED` | Remboursement d'un paiement non `PAID` / `PARTIALLY_REFUNDED`, ou `AUTHORIZED` |
| 332 | `WRONG_AMOUNT` | Remboursement > reste remboursable (en comptant les remboursements `ACCEPTED` en cours), capture > montant autorisé |
| 340 | `RECURRENCE_FAILED` | Échéance demandée alors que le paiement initial n'est pas payé |
| 341 | `RECURRENCE_NOT_SUPPORTED` | Paiement non récurrent, ou cycle autre que `ON_DEMAND` |
| 342 | `RECURRENCE_STOPPED` | Récurrence arrêtée par `void-recurrence` |
| 343 | `RECURRENCE_EXPIRED` | `recurrence_date_to` dépassée |
| 351 | `PREAUTH_VOIDED` | Préautorisation déjà annulée |
| 353 | `PREAUTH_NOT_SUPPORTED` | Capture / annulation d'un paiement non préautorisé |

## Résultats d'opération (`result`)

Remboursement, capture et annulations renvoient `{"id": ..., "result": "..."}` :

| `result` | Signification |
|---|---|
| `FINISHED` | Fait |
| `ACCEPTED` | Pris en compte, sera fait plus tard (l'état du paiement change ensuite, avec notification) |
| `FAILED` | Échec, HTTP 200 quand même : **vérifiez toujours `result`** |

## Sous-états (`sub_state`)

| Code | Signification |
|---|---|
| `_101` | Paiement en attente (virement initié, fonds non reçus) |
| `_102` | En attente de confirmation en ligne |
| `_3001` | Virement confirmé par avis bancaire |
| `_5002` | Plafond de la carte dépassé |
| `_5003` | Refus de la banque émettrice |
| `_5005` | Carte bloquée |
| `_5006` | Fonds insuffisants |
| `_5007` | Carte expirée |
| `_5009` | Échec du contrôle CVV/CVC |
| `_5017` | Échec de l'authentification 3-D Secure |

Un `sub_state` en `_5xxx` sur un paiement `PAYMENT_METHOD_CHOSEN` signifie « tentative refusée » : ce n'est **pas
un échec définitif**, le payeur peut réessayer tant que le paiement n'est pas `CANCELED` ou `TIMEOUTED`.
