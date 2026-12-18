# Doublons et pièges

Les paiements en ligne sont pleins de cas « qui n'arrivent jamais » en développement et toujours en production.
Le mock permet de les provoquer.

## 1. Le même webhook reçu plusieurs fois

Worldline garantit « au moins une » livraison, pas « exactement une ». Un nouvel essai après un timeout de votre côté, et
vous recevez deux fois le même évènement.

**À faire** : dédupliquer sur `event.id`, ou mieux, rendre le traitement idempotent (passer à « payé » une commande déjà
payée ne fait rien).

**Tester** : `mock_webhooks=DUPLICATE`, ou répondre 500 puis 200.

## 2. Les webhooks dans le désordre

`payment.captured` peut arriver avant `payment.capture_requested`. Si vous appliquez bêtement le dernier statut reçu,
la commande « recule ».

**À faire** : ne jamais revenir à un état moins avancé, ou relire l'état courant avec `GetPayment` à chaque webhook.

**Tester** : `mock_webhooks=OUT_OF_ORDER`.

## 3. Le webhook qui n'arrive jamais

Réseau, déploiement, URL mal configurée : un webhook peut être perdu.

**À faire** : au retour du client (`returnUrl`), appeler `GetHostedCheckout` ; et une tâche planifiée qui relit les
paiements restés « en attente ».

**Tester** : `mock_webhooks=NONE`, ou `mock_webhooks=DELAYED` pour un client qui revient avant le webhook.

## 4. Le client revient sans payer… ou paie sans revenir

Le retour sur `returnUrl` ne prouve rien : le client peut fermer l'onglet après avoir payé (case « fermer le navigateur »
de la page de paiement simulée), ou revenir après un refus.

**À faire** : vérifier `RETURNMAC`, puis l'état avec `GetHostedCheckout`. La vérité vient de Worldline, pas du navigateur.

## 5. Le 500 qui a quand même fonctionné

Votre application demande un remboursement, reçoit une erreur 502… mais le remboursement a été fait. Elle réessaie :
le client est remboursé deux fois.

**À faire** : envoyer un en-tête `X-GCS-Idempotence-Key` (la même valeur à chaque nouvel essai de la même opération).
Le mock, comme Worldline, renvoie alors la réponse de la première requête (avec `X-GCS-Idempotence-Request-Timestamp`)
au lieu de refaire l'opération. Si la première est encore en cours : `409` / `IdempotenceException`, attendez et réessayez.

```java
CallContext ctx = new CallContext().withIdempotenceKey("refund-CMD-14-1");
client.merchant(pspid).payments().refundPayment(paymentId, request, ctx);
```

**Tester** : panne `ERROR_AFTER` sur `Remboursement`, puis réessayer avec et sans clé.

Le mock applique l'idempotence à tous les `POST` sauf la création de hosted checkout.

## 6. Deux remboursements identiques

Sans clé d'idempotence, deux remboursements du même montant sont acceptés, comme chez Worldline. Le mock les accepte
aussi mais marque le second « doublon probable » dans la fiche du paiement s'il arrive dans la fenêtre configurée
(2 min par défaut).

## 7. Deux paiements pour la même commande

Double clic, bouton « retour » du navigateur, deux onglets : deux hosted checkouts pour la même `merchantReference`,
et parfois deux paiements. Worldline ne l'interdit pas.

**À faire** : réutiliser la session en cours de la commande plutôt que d'en créer une nouvelle, et rembourser ou annuler
automatiquement un second paiement. La liste des paiements du mock signale les `merchantReference` en double.

## 8. `CAPTURE_REQUESTED` pris pour un refus

En mode `SALE`, le client revient alors que le paiement est en `CAPTURE_REQUESTED` (91) : la banque a accepté,
l'encaissement suit (`CAPTURED`, 9, quelques secondes à quelques heures plus tard). Un code qui teste
`status == CAPTURED` affiche « paiement refusé » à un client qui sera débité. Même chose après une capture
(`CAPTURE_REQUESTED`) ou un remboursement (`REFUND_REQUESTED`).

**À faire** : 91 et 5 = accepté (l'équivalent du `00` SIPS), 9 = encaissé, confirmation par webhook ou job.
Ne pas attendre `CAPTURED` sur la page de retour.

**Tester** : mode `SALE` avec les captures `ASYNC` (défaut) ; `IMMEDIATE` masque le problème.

## 9. Pas de paiement en cas d'abandon

Quand le client annule ou laisse expirer la session, `GetHostedCheckout` renvoie `CANCELLED_BY_CONSUMER` **sans**
`createdPaymentOutput.payment`, et aucun webhook n'est envoyé. Lire `getPayment().getId()` sans vérifier, ou une
colonne `payment_id NOT NULL`, fait planter le retour.

**À faire** : tester la présence du paiement avant de le lire, `payment_id` nullable, et un job qui clôt les sessions
expirées (personne ne vous prévient).

**Tester** : « Annuler et revenir au site », « Laisser expirer la session », `mock_scenario=AUTO_EXPIRED`.

## 10. Plusieurs paiements dans une même session

Sur la vraie page Worldline, après un refus, le client peut réessayer avec une autre carte : chaque essai est un
paiement distinct (son propre `payment.id`), mais `GetHostedCheckout` n'en montre qu'un. Un code qui suppose
« une session = un paiement » perd la trace des refus intermédiaires, ou associe un webhook à la mauvaise opération.

**À faire** : rattacher chaque webhook par `hostedCheckoutId` / `merchantReference`, et conserver chaque évènement dans
votre historique. Le mock termine la session au premier refus : ce cas se teste en préproduction.

## 11. Montants en centimes

`amount: 3490` veut dire 34,90 €. Une erreur d'un facteur 100 passe facilement inaperçue avec de petits montants.
