# Notifications (webhooks)

C'est la raison d'être du mock. La vraie passerelle GoPay ne peut pas appeler des serveurs qui ne sont pas
exposés sur Internet. Le mock, lui, tourne à côté de votre application et l'appelle directement.

## Format

À chaque changement d'état d'un paiement, le mock appelle :

```
GET {notification_url}?id={id}
GET {notification_url}?id={id}&parent_id={parent}      (paiement récurrent)
```

* Méthode **GET**, sans corps, sans signature, comme GoPay.
* La notification **ne contient pas l'état**. Votre application doit appeler `GET /api/payments/payment/{id}`.
* Les paramètres déjà présents dans `notification_url` sont conservés (`...?src=gopay&id=...`).
* En-tête `User-Agent: mock-gopay-notifier/1.0`.
* La notification n'est envoyée **qu'après validation de la transaction** : quand votre application rappelle
  l'état, elle voit toujours le nouvel état.

## Quand une notification part-elle ?

| Évènement | Notification |
|---|---|
| CREATED → PAID / AUTHORIZED / CANCELED / TIMEOUTED | oui |
| Passage en PAYMENT_METHOD_CHOSEN (refus carte, virement en attente) | oui, désactivable (`notify-payment-method-chosen`) |
| Nouveau refus carte (changement de `sub_state`) | oui |
| Capture / annulation de préautorisation | oui |
| Chaque remboursement effectif (y compris asynchrone) | oui |
| Création du paiement | **non** |
| Forçage d'état « sans notification » | non |

## Succès, échec et rejeu

* **Succès = réponse HTTP 2xx.** Le corps est ignoré.
* **Échec** : code 4xx / 5xx, délai de connexion (3 s) ou de lecture (10 s) dépassé, hôte injoignable,
  **ou redirection 3xx** : les redirections ne sont pas suivies. Une 302 vers une page de connexion
  (Spring Security) est donc un échec, et c'est très souvent la cause n°1 des notifications « perdues ».
* En cas d'échec, la notification est rejouée après 10 s, 30 s, 1 min, 5 min, 15 min, 30 min, puis abandonnée
  au bout de 7 tentatives (réglable : `mock.notifications.retry-delays`, `max-attempts`).
* Une notification abandonnée peut être relancée depuis l'interface ou `POST /mock/api/notifications/{id}/retry`.
* Les envois en cours lors d'un arrêt du mock sont repris au redémarrage.

Le journal (« Notifications » dans le menu, ou `GET /mock/api/notifications`) donne pour chaque envoi l'URL exacte,
le nombre de tentatives, le dernier code HTTP, la durée et l'erreur.

## Modes de notification

Par paiement, via `additional_params` (`mock_notification`), ou globalement (« Scénarios & pannes ») :

| Mode | Comportement | Ce que ça teste chez vous |
|---|---|---|
| `NORMAL` | Une notification par changement d'état | Le cas nominal |
| `NONE` | Rien n'est envoyé (tracé « Non envoyée ») | Le **rattrapage par polling** : votre batch de réconciliation |
| `DUPLICATE` | N exemplaires identiques simultanés (3 par défaut) | L'**idempotence** et les accès concurrents |
| `DELAYED` | Envoi retardé (30 s par défaut) | Le retour navigateur **avant** la notification |

```json
"additional_params": [{"name": "mock_notification", "value": "DUPLICATE"}]
```

## Envois manuels

Depuis la fiche d'un paiement ou l'API de pilotage, vous pouvez à tout moment renvoyer la notification, en plusieurs
exemplaires et/ou avec retard :

```bash
curl -X POST -H 'Content-Type: application/json' -d '{"count": 5, "delay_ms": 0}' \
  http://localhost:8089/mock/api/payments/3000000001/notifications
```

## URL forcée

Si votre application envoie une `notification_url` inutilisable en local (URL publique de production, nom DNS
externe…), renseignez `mock.notifications.forced-url` (ou le champ dans l'interface). Elle remplace la
`notification_url` de **tous** les paiements ; `?id=` est ajouté comme d'habitude.

## Récepteur de test intégré

`http://localhost:8089/mock/echo/notify` accepte les notifications et les affiche (menu Notifications,
`GET /mock/api/echo`). Son code de réponse et sa latence sont réglables pour observer la politique de rejeu sans
toucher à votre application.

## Ce que doit faire votre endpoint de notification

1. Répondre vite (< 1 s) et **200**, même si le paiement est inconnu ou déjà traité. Un code d'erreur provoque
   des rejeux inutiles.
2. Ne jamais faire confiance au contenu : relire l'état via l'API.
3. Être **idempotent** : la même notification peut arriver plusieurs fois, en même temps, dans le désordre, ou
   jamais.
4. Être accessible sans authentification (ou avec une authentification que le mock peut passer : l'URL peut
   contenir un jeton en paramètre).

Voir [Intégration Spring Boot](07-integration-spring-boot.md) pour un exemple de code.
