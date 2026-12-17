# Scénarios, pannes et API de pilotage

Trois façons de piloter le mock, de la plus simple à la plus automatisable :

1. **À la main** sur la passerelle (`gw_url`) et dans l'interface d'administration ;
2. **Par la requête de création**, via `additional_params` (aucune modification de votre code : les SDK GoPay
   transmettent ce champ tel quel) ;
3. **Par l'API de pilotage** `/mock/api/**`, idéale pour les tests d'intégration automatisés.

## Scénarios de paiement (`mock_scenario`)

```json
"additional_params": [
  {"name": "mock_scenario", "value": "AUTO_PAID"},
  {"name": "mock_notification", "value": "DUPLICATE"}
]
```

| Valeur | Déroulement (délai par défaut : 2 s) |
|---|---|
| `MANUAL` *(défaut)* | Attend une action sur la passerelle ou dans l'administration |
| `AUTO_PAID` | → `PAID` (ou `AUTHORIZED` si préautorisation) |
| `AUTO_DECLINED` | → `PAYMENT_METHOD_CHOSEN` / `_5006` (fonds insuffisants). Le paiement **reste ouvert** |
| `AUTO_CANCELED` | → `CANCELED` |
| `AUTO_TIMEOUTED` | → `TIMEOUTED` |
| `AUTO_BANK_TRANSFER` | → `PAYMENT_METHOD_CHOSEN` / `_101` (virement en attente), puis → `PAID` |
| `AUTO_PAID_AFTER_TIMEOUT` | → `TIMEOUTED`, puis → `PAID` : virement reçu après expiration |

Valeur inconnue : erreur 409 / 111 listant les valeurs possibles. Le scénario par défaut se règle dans
`mock.payment.default-scenario` ou dans l'interface. Mettez par exemple `AUTO_PAID` pour que tous les paiements de
votre environnement de recette se paient seuls.

Un paiement récurrent (enfant) suit `AUTO_PAID` par défaut.

## Passerelle simulée

La page `gw_url` propose :

* **Payer** avec le moyen choisi (carte fictive préremplie : le préfixe 4 donne VISA, 5 MASTERCARD) ;
* **Virement (en attente)** : `PAYMENT_METHOD_CHOSEN` / `_101` ;
* **Refus bancaire** avec choix du motif (`_5002`, `_5003`, `_5005`, `_5006`, `_5007`, `_5009`, `_5017`) ;
* **Annuler** (`CANCELED`) et **Laisser expirer** (`TIMEOUTED`) ;
* **Simuler la fermeture du navigateur** : pas de retour sur `return_url`, seule la notification informe votre
  application.

Une seconde soumission (double clic, second onglet, retour arrière) est ignorée et tracée dans l'historique.

## Administration

La fiche d'un paiement permet en plus : remboursement, capture, annulation de préautorisation, échéance de
récurrence, renvoi de notifications (multiples / différées) et **forçage d'état sans contrôle**, pour produire
les transitions que la passerelle ne produit pas (`TIMEOUTED → PAID`, `PAID → CANCELED`…).

## Injection de pannes

« Scénarios & pannes » > « Pannes », ou `PUT /mock/api/faults/{operation}`, pour chacune des opérations
`TOKEN`, `CREATE_PAYMENT`, `PAYMENT_STATUS`, `REFUND`, `CAPTURE`, `VOID_AUTHORIZATION`, `CREATE_RECURRENCE`,
`VOID_RECURRENCE` :

| Champ | Effet |
|---|---|
| `mode: ERROR_BEFORE` | Erreur HTTP (`http_status`, 500 par défaut) **sans** exécuter l'opération |
| `mode: ERROR_AFTER` | L'opération **est exécutée**, puis erreur HTTP : votre application croit à un échec |
| `latency_ms` | Réponse retardée **après** exécution : provoque les timeouts côté client |
| `remaining` | Nombre d'appels en erreur (`1` = le prochain seulement, `-1` = tous jusqu'à suppression) |

```bash
# Le prochain paiement est créé mais le client reçoit une 502 : il réessaie → doublon
curl -X PUT -H 'Content-Type: application/json' \
  -d '{"mode":"ERROR_AFTER","remaining":1,"latency_ms":0,"http_status":502}' \
  http://localhost:8089/mock/api/faults/CREATE_PAYMENT

# GoPay indisponible pour la lecture d'état jusqu'à nouvel ordre
curl -X PUT -H 'Content-Type: application/json' \
  -d '{"mode":"ERROR_BEFORE","remaining":-1,"latency_ms":0,"http_status":503}' \
  http://localhost:8089/mock/api/faults/PAYMENT_STATUS

# Tout remettre d'aplomb
curl -X DELETE http://localhost:8089/mock/api/faults
```

## API de pilotage (`/mock/api`)

Sans authentification. Contrat complet dans Swagger, groupe « API de pilotage du mock ».

| Méthode | Chemin | Rôle |
|---|---|---|
| GET | `/mock/api/payments?order_number=&state=&q=` | Rechercher |
| GET | `/mock/api/payments/{id}` | Détail : réponse GoPay + scénario, remboursements, notifications, historique |
| POST | `/mock/api/payments/{id}/payer-action` | `{"action":"PAY"}` · `DECLINE` (+`sub_state`) · `BANK_TRANSFER_PENDING` · `CANCEL` · `TIMEOUT` |
| POST | `/mock/api/payments/{id}/state` | Forcer : `{"state":"PAID","sub_state":"_3001","notify":true}` |
| POST | `/mock/api/payments/{id}/refund` | Rembourser sans jeton : `{"amount":500}` |
| POST | `/mock/api/payments/{id}/notifications` | Renvoyer : `{"count":3,"delay_ms":0}` |
| GET | `/mock/api/notifications?payment_id=&status=` | Journal des envois |
| POST | `/mock/api/notifications/{id}/retry` | Relancer un envoi en échec |
| GET / DELETE | `/mock/api/echo` | Notifications reçues par le récepteur de test |
| GET / PUT | `/mock/api/settings` | Paramètres (PUT partiel : `{"refund_mode":"ACCEPTED"}`) |
| POST | `/mock/api/settings/reset` | Revenir à `application.yml` |
| GET / PUT / DELETE | `/mock/api/faults[/{operation}]` | Pannes |
| POST | `/mock/api/tokens/revoke` | Révoquer tous les jetons (prochain appel : 403) |
| DELETE | `/mock/api/data` | Tout effacer (paramètres et pannes conservés) |

Les erreurs de l'API de pilotage utilisent le même format que GoPay.

## Paramètres principaux (`application.yml`)

| Propriété | Défaut | Rôle |
|---|---|---|
| `server.port` | `8089` | Port HTTP |
| `mock.public-base-url` | *(déduite)* | Base de `gw_url` si le mock est derrière un proxy |
| `mock.auth.strict` | `true` | N'accepter que les clients déclarés |
| `mock.auth.token-ttl` | `30m` | Durée de vie des jetons |
| `mock.payment.default-scenario` | `MANUAL` | Scénario par défaut |
| `mock.payment.auto-delay` | `2s` | Délai des scénarios automatiques |
| `mock.payment.timeout` | `60m` | Expiration des paiements non finalisés (`0` = jamais) |
| `mock.payment.reject-duplicate-order-number` | `false` | Erreur 112 sur un order_number déjà vu |
| `mock.payment.refund-mode` | `FINISHED` | `FINISHED`, `ACCEPTED`, `FAILED` |
| `mock.payment.async-refund-delay` | `5s` | Délai d'un remboursement `ACCEPTED` |
| `mock.payment.duplicate-refund-window` | `2m` | Fenêtre de détection des remboursements en double |
| `mock.notifications.default-mode` | `NORMAL` | `NORMAL`, `NONE`, `DUPLICATE`, `DELAYED` |
| `mock.notifications.forced-url` | *(vide)* | Remplace toutes les `notification_url` |
| `mock.notifications.retry-delays` | `10s,30s,1m,5m,15m,30m` | Délais entre tentatives |
| `mock.notifications.max-attempts` | `7` | Tentatives avant abandon |
| `mock.notifications.connect-timeout` / `read-timeout` | `3s` / `10s` | Délais HTTP vers votre application |

Toute propriété se surcharge par variable d'environnement (`MOCK_NOTIFICATIONS_FORCED_URL=...`) ou en ligne de
commande (`--mock.payment.default-scenario=AUTO_PAID`).
