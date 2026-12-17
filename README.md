# Mock GoPay

Simulateur local de l'**API REST GoPay v3** en Spring Boot 4.2, avec une interface Thymeleaf conforme au
**Système de design de l'État (DSFR)**, embarquée et utilisable sans accès Internet.

Il est conçu pour être appelé par une application Spring Boot hébergée sur la même machine (ou le même réseau
privé). Il remplace la passerelle GoPay en développement et en recette, et **envoie les notifications
(webhooks)** que la vraie passerelle ne peut pas délivrer à des serveurs hors d'Internet.

## Fonctionnalités

- **API compatible GoPay** (`/api`) : OAuth2 `client_credentials`, création et état des paiements, remboursements
  totaux et partiels, préautorisation (capture / annulation), récurrence à la demande, historique des
  remboursements, même format d'erreur que GoPay.
- **Passerelle simulée** (`gw_url`) : paiement par carte ou virement, refus bancaires (`_5xxx`), annulation,
  expiration, fermeture du navigateur.
- **Notifications** `GET notification_url?id=...` après chaque changement d'état, rejouées si votre application
  ne répond pas 2xx. Modes perdue / dupliquée / retardée. Journal détaillé, relance manuelle, URL forcée,
  récepteur de test intégré.
- **Scénarios automatiques** via `additional_params` (`mock_scenario`, `mock_notification`), sans modifier votre
  code.
- **Injection de pannes** par opération : erreur avant ou après exécution, latence, nombre d'appels concernés.
- **Détection des doublons** : `order_number` réutilisés, remboursements rejoués.
- **Plusieurs boutiques** : chaque GoID a ses identifiants API, gérés à chaud dans la page Boutiques ; une boutique
  ne voit pas les paiements des autres.
- **API de pilotage** (`/mock/api`) pour les tests automatisés.
- **Swagger UI** et **documentation** intégrées.

## Démarrage

```bash
mvn spring-boot:run
```

Puis ouvrir http://localhost:8089 (tableau de bord), http://localhost:8089/swagger-ui.html et
http://localhost:8089/docs.

| Paramètre | Valeur par défaut |
|---|---|
| URL de base GoPay | `http://localhost:8089/api` |
| ClientID / ClientSecret | `1234567890` / `mock-secret` |
| GoID | `8123456789` |

Plusieurs boutiques (GoID + identifiants) se déclarent dans `mock.shops` ou se gèrent à chaud dans la page
**Boutiques** : voir [Démarrage](src/main/resources/docs/01-demarrage.md#plusieurs-boutiques).

## Documentation

La documentation est rendue dans l'application (`/docs`) à partir de ces fichiers :

1. [Démarrage rapide](src/main/resources/docs/01-demarrage.md)
2. [API compatible GoPay](src/main/resources/docs/02-api-gopay.md)
3. [Notifications (webhooks)](src/main/resources/docs/03-notifications.md)
4. [Scénarios, pannes et API de pilotage](src/main/resources/docs/04-scenarios-et-pannes.md)
5. [Codes d'erreur](src/main/resources/docs/05-erreurs.md)
6. [Doublons et pièges](src/main/resources/docs/06-doublons-et-pieges.md)
7. [Intégration côté application Spring Boot](src/main/resources/docs/07-integration-spring-boot.md)

## Tests

```bash
mvn test
```

Les tests d'intégration démarrent le mock sur un port aléatoire et l'utilisent comme le ferait une application
marchande, en HTTP réel. Ils couvrent OAuth2, la validation, la passerelle, les scénarios, les remboursements,
la préautorisation, la récurrence, les notifications (rejeu, abandon, doublons, redirection 302, URL forcée),
l'injection de pannes et le rendu des pages.

## Pile technique

Java 21, Spring Boot 4.2 (Web MVC, Data JPA, Thymeleaf, Actuator), H2 (fichier `./data`), springdoc-openapi 3,
DSFR 1.15 (webjar), commonmark.

> Outil de test interne : l'interface et l'API de pilotage ne sont pas authentifiées. Ne pas exposer sur Internet.
