# Démarrage rapide

Mock GoPay simule l'API REST GoPay v3 **sur votre machine**. Votre application Spring Boot l'appelle exactement
comme elle appellerait GoPay, et le mock lui envoie les **notifications (webhooks)**, ce que la vraie passerelle
ne peut pas faire quand vos serveurs ne sont pas joignables depuis Internet.

## Lancer le mock

Prérequis : Java 21+ et Maven (ou le jar déjà construit). Aucun accès Internet n'est nécessaire à l'exécution :
le DSFR, Swagger UI et la base H2 sont embarqués.

```bash
mvn spring-boot:run
# ou
mvn package && java -jar target/mock-gopay-1.0.0-SNAPSHOT.jar
```

| Adresse | Contenu |
|---|---|
| `http://localhost:8089/` | Tableau de bord |
| `http://localhost:8089/swagger-ui.html` | Swagger UI (API GoPay + API de pilotage) |
| `http://localhost:8089/v3/api-docs/2-gopay` | Contrat OpenAPI de l'API compatible GoPay |
| `http://localhost:8089/docs` | Cette documentation |
| `http://localhost:8089/api` | **URL de base à donner à votre client GoPay** |

## Identifiants par défaut

| Paramètre | Valeur |
|---|---|
| ClientID | `1234567890` |
| ClientSecret | `mock-secret` |
| GoID | `8123456789` |

Ils se changent dans `application.yml` (section `mock.auth.clients`, plusieurs clients possibles).
Avec `mock.auth.strict: false`, n'importe quel couple ClientID / ClientSecret est accepté.

## Configurer l'application marchande

Dans votre application, remplacez l'URL GoPay par celle du mock, par exemple dans un profil `local` / `recette` :

```yaml
gopay:
  api-url: http://localhost:8089/api        # au lieu de https://gw.sandbox.gopay.com/api
  client-id: "1234567890"
  client-secret: mock-secret
  goid: 8123456789
  notification-url: http://localhost:8080/api/gopay/notification
  return-url: http://localhost:8080/paiement/retour
```

Si votre application ne permet pas de changer la `notification_url` (elle envoie par exemple l'URL de production),
renseignez **`mock.notifications.forced-url`** : toutes les notifications partiront vers cette URL.

## Premier essai sans application marchande

1. Ouvrez le tableau de bord et utilisez « Créer un paiement de test » : la `notification_url` par défaut est le
   **récepteur de test intégré** (`/mock/echo/notify`).
2. Sur la passerelle simulée, cliquez sur « Payer ».
3. Le navigateur revient sur une page de retour de démonstration ; la notification apparaît dans
   « Notifications » > « Récepteur de test intégré ».

Ou en ligne de commande :

```bash
TOKEN=$(curl -s -u 1234567890:mock-secret -d 'grant_type=client_credentials&scope=payment-all' \
  http://localhost:8089/api/oauth2/token | jq -r .access_token)

curl -s -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  http://localhost:8089/api/payments/payment -d '{
    "target": {"type": "ACCOUNT", "goid": 8123456789},
    "amount": 1990, "currency": "EUR", "order_number": "CMD-001",
    "additional_params": [{"name": "mock_scenario", "value": "AUTO_PAID"}],
    "callback": {"return_url": "http://localhost:8080/retour",
                 "notification_url": "http://localhost:8089/mock/echo/notify"}
  }'

# 2 secondes plus tard : PAID, et une notification GET ...?id=3000000001 a été envoyée
curl -s -H "Authorization: Bearer $TOKEN" http://localhost:8089/api/payments/payment/3000000001
curl -s http://localhost:8089/mock/api/echo
```

## Données

Les paiements sont stockés dans une base H2 fichier (`./data/mockgopay.mv.db`) : ils survivent à un redémarrage,
ce qui évite des 404 sur des paiements que votre application connaît encore. Pour repartir de zéro : bouton
« Tout effacer » (Scénarios & pannes) ou `DELETE /mock/api/data`. Pour une base en mémoire :
`--spring.datasource.url=jdbc:h2:mem:mockgopay`.

Les **jetons OAuth2 et les paramètres modifiés à chaud ne sont pas persistés** : après un redémarrage,
votre application doit redemander un jeton (elle reçoit une 403, comme quand un jeton GoPay expire).

## Sécurité

L'interface et l'API de pilotage (`/mock/**`) ne sont **pas authentifiées**. C'est un outil de test : ne l'exposez
pas sur Internet. Pour n'écouter qu'en local : `server.address: 127.0.0.1`.
