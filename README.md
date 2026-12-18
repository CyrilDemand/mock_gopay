# Mock Worldline Direct

Simulateur local de l'**API Worldline Direct v2** (celle du SDK `onlinepayments-sdk-java`) en Spring Boot 4.2, avec une
interface Thymeleaf conforme au **Système de design de l'État (DSFR)**, embarquée et utilisable sans accès Internet.

Votre application Spring Boot l'appelle comme la préproduction Worldline : on ne change que l'endpoint du SDK.
Surtout, le mock **envoie les webhooks signés** que la vraie plateforme ne peut pas livrer à des serveurs hors d'Internet.

## Fonctionnalités

- **API Worldline Direct v2** (`/v2/{merchantId}/…`) : hosted checkout, lecture du paiement et de ses opérations,
  capture totale ou partielle, annulation, remboursement, webhooks de test. Même format d'erreur : le SDK lève les mêmes
  exceptions (`ValidationException`, `ReferenceException`, `DeclinedRefundException`, `IdempotenceException`…).
- **Authentification GCS v1HMAC** : mode `PERMISSIVE` (défaut, toute clé acceptée) ou `STRICT` (clé, signature et
  droits sur le PSPID vérifiés).
- **PSPID et groupes de marchands** : comme dans le Merchant Portal ; une clé de groupe ouvre tous ses PSPID.
- **Page de paiement simulée** avec cartes de test (acceptées, refusées), abandon, expiration, fermeture du navigateur.
- **Webhooks** `X-GCS-Signature` / `X-GCS-KeyId`, nouveaux essais, modes perdus / dupliqués / retardés / dans le
  désordre, URL forcée, récepteur de test intégré, relance manuelle.
- **Scénarios automatiques** via `merchantParameters` (`mock_scenario=AUTO_PAID;mock_webhooks=DUPLICATE`).
- **Pannes** par opération : 5xx avant ou après exécution, latence.
- **Idempotence** `X-GCS-Idempotence-Key` et détection des doublons.
- **API de pilotage** (`/mock/api`) pour les tests automatisés, **Swagger UI** et **documentation** intégrées.

## Démarrage

```bash
mvn spring-boot:run
```

Puis ouvrir http://localhost:8089 (tableau de bord), http://localhost:8089/swagger-ui.html et http://localhost:8089/docs.
Java 21 requis.

| Paramètre de votre application | Valeur |
|---|---|
| Endpoint du SDK | `http://localhost:8089` |
| PSPID (`merchantId`) | `BoutiqueLocal1` (ou le vôtre : créé automatiquement en mode permissif) |
| Clé API | n'importe laquelle en mode permissif ; sinon `MOCK-API-KEY` / `mock-api-secret` |
| Clé webhook | `MOCK-WEBHOOK-KEY` / `mock-webhook-secret` |

## Cartes de test

| Numéro | Résultat |
|---|---|
| 4111 1111 1111 1111 (Visa), 5555 5555 5555 4444 (Mastercard), 3714 496353 98431 (Amex) | Accepté |
| 4000 0000 0000 0002 | Refusé : fonds insuffisants |
| 4000 0000 0000 0069 | Refusé : carte expirée |
| 4000 0000 0000 0119 | Refusé : suspicion de fraude |

## Documentation

Dans `src/main/resources/docs`, affichée aussi dans l'interface :

1. [Démarrage](src/main/resources/docs/01-demarrage.md)
2. [API Worldline Direct simulée](src/main/resources/docs/02-api-worldline.md)
3. [Webhooks](src/main/resources/docs/03-webhooks.md)
4. [Scénarios et pannes](src/main/resources/docs/04-scenarios-et-pannes.md)
5. [Codes d'erreur](src/main/resources/docs/05-erreurs.md)
6. [Doublons et pièges](src/main/resources/docs/06-doublons-et-pieges.md)
7. [Intégration Spring Boot](src/main/resources/docs/07-integration-spring-boot.md)
8. [Cycle de vie Worldline Direct et équivalences SIPS](src/main/resources/docs/08-cycle-de-vie-et-sips.md)
9. [Identifiants et suivi](src/main/resources/docs/09-identifiants-et-suivi.md)

## Tests

```bash
mvn test
```

Les tests d'intégration utilisent le **SDK Worldline officiel** contre le mock démarré sur un port aléatoire, et
vérifient la signature des webhooks avec son `WebhooksHelper`.

Outil de test interne : ne pas exposer sur Internet.
