# Doublons et pièges

Les cas ci-dessous sont ceux qui posent problème en production. Pour chacun : ce qui se passe, la parade côté
application, et comment le reproduire avec le mock.

> Règle d'or : **l'API GoPay (`GET /payment/{id}`) est la seule source de vérité.** Une notification, un retour
> navigateur ou une réponse en erreur ne sont que des signaux pour aller relire l'état.

## 1. Double création de paiement après un timeout

**Ce qui se passe.** Votre appel `POST /payment` expire (ou reçoit une 5xx) alors que GoPay a bien créé le
paiement. Votre code réessaie : un second paiement est créé. GoPay **n'a pas de clé d'idempotence** et **accepte
deux paiements avec le même `order_number`**. Si le payeur paie les deux (deux onglets, retour arrière…), il est
débité deux fois.

**Parade.**
* Créez votre ligne « paiement » locale **avant** l'appel, avec un statut `CREATION_EN_COURS`.
* Ne rejouez **pas** automatiquement une création en échec réseau ; ou bien, avant de rejouer, cherchez si un
  paiement existe déjà (le mock et votre base gardent l'`order_number`).
* Utilisez un `order_number` unique par **tentative** (`CMD-123-1`, `CMD-123-2`) et gardez le lien commande ↔
  tentatives : vous pourrez annuler/rembourser les tentatives orphelines.
* Si une commande a déjà un paiement `PAID`, refusez d'en créer un autre et remboursez tout paiement
  supplémentaire qui passerait `PAID`.

**Reproduire.**
* Pannes > `CREATE_PAYMENT` > `ERROR_AFTER`, 1 appel ; ou latence de 15 s avec un timeout client de 10 s ;
* ou créez deux fois le même `order_number` depuis le tableau de bord.
* Le mock affiche le badge **Doublon**, un avertissement dans l'historique, et le filtre « Doublons seulement ».
* `mock.payment.reject-duplicate-order-number: true` vous montre ce que donnerait un contrôle d'unicité
  (erreur 112), mais **GoPay ne le fait pas** : ne comptez pas dessus.

## 2. Notifications en double ou simultanées

**Ce qui se passe.** La même notification arrive plusieurs fois : rejeu après un timeout de votre endpoint, une
notification par changement d'état, notification + retour navigateur en même temps. Deux threads traitent le
même paiement en parallèle : double envoi d'e-mail, double activation de droits, double écriture comptable.

**Parade.**
* Traitement **idempotent** : relire l'état, comparer à l'état local, n'agir que sur une **transition**
  (`EN_ATTENTE → PAYE`) et l'enregistrer dans la même transaction que l'effet métier.
* Verrou ou concurrence optimiste sur la ligne paiement (`@Version`, `SELECT ... FOR UPDATE`), ou contrainte
  d'unicité sur `(paiement_id, etat)` dans une table d'évènements traités.
* Effets externes (e-mail…) via une table « outbox » alimentée dans la transaction.

**Reproduire.** `mock_notification = DUPLICATE` (3 envois simultanés), ou « Envoyer une notification » ×10
depuis la fiche du paiement.

## 3. Notification perdue

**Ce qui se passe.** Votre application était arrêtée, répondait 500, ou était derrière une authentification qui
renvoie une 302. Après le dernier rejeu, plus rien n'arrive. Le paiement est `PAID` chez GoPay et `EN_ATTENTE`
chez vous.

**Parade.**
* Un **batch de réconciliation** relit régulièrement l'état des paiements non finalisés de plus de N minutes.
* Le retour navigateur (`return_url`) relit aussi l'état : il rattrape la plupart des cas… sauf si le payeur
  ferme son navigateur.
* Endpoint de notification **exclu** de l'authentification Spring Security et du CSRF, réponse 200 rapide.

**Reproduire.** `mock_notification = NONE` ; ou réglez le récepteur de test sur 500 ; ou arrêtez votre
application pendant un paiement et observez les rejeux puis l'abandon dans le journal ; ou cochez « Simuler la
fermeture du navigateur » sur la passerelle.

## 4. Course entre retour navigateur et notification

**Ce qui se passe.** Le payeur revient sur `return_url` pendant que la notification est traitée (ou avant
qu'elle arrive). Votre page de retour affiche « paiement en attente » alors qu'il est payé, ou les deux traitements
appliquent l'effet métier.

**Parade.** La page de retour relit l'état chez GoPay et passe par **le même code idempotent** que la
notification. Si l'état n'est pas final, affichez « en cours de vérification » et rafraîchissez.

**Reproduire.** `mock_notification = DELAYED` : le navigateur revient 30 s avant la notification.

## 5. Refus carte ≠ échec définitif

**Ce qui se passe.** Après un refus carte, le paiement passe en `PAYMENT_METHOD_CHOSEN` avec un `sub_state`
`_5xxx`, et une notification est envoyée. Si votre code traite tout état autre que `PAID` comme un échec,
vous annulez la commande… puis le payeur réessaie avec une autre carte et paie.

**Parade.** Seuls `CANCELED` et `TIMEOUTED` sont des échecs définitifs. `CREATED` et `PAYMENT_METHOD_CHOSEN`
sont « en attente », quel que soit le `sub_state`.

**Reproduire.** « Refuser le paiement » sur la passerelle puis « Payer » ; ou `AUTO_DECLINED`.

## 6. Paiement après expiration (virement tardif)

**Ce qui se passe.** Un paiement par virement passe en `TIMEOUTED`, vous libérez la commande… puis les fonds
arrivent et le paiement passe en `PAID`.

**Parade.** Ne considérez jamais `TIMEOUTED` / `CANCELED` comme irréversibles dans votre code : sur une
transition vers `PAID` d'une commande déjà annulée, déclenchez un traitement d'exception (remboursement ou
réactivation), plutôt qu'une erreur silencieuse.

**Reproduire.** `AUTO_PAID_AFTER_TIMEOUT`, ou forçage d'état `TIMEOUTED → PAID` dans l'administration.

## 7. Double remboursement

**Ce qui se passe.** La requête de remboursement expire, votre code (ou un utilisateur qui reclique) la rejoue.
GoPay n'a pas d'idempotence : **le second remboursement est exécuté** tant qu'il reste un montant remboursable.
Deux remboursements partiels de 50 € sur un paiement de 100 € passent tous les deux.

**Parade.**
* Enregistrez la **demande** de remboursement localement (avec un identifiant unique) avant l'appel.
* Sur timeout / 5xx : **ne rejouez pas** ; relisez l'état du paiement (et `GET .../refunds`) pour savoir si le
  remboursement a eu lieu.
* Bouton désactivé après clic, contrôle « une demande en cours par paiement ».

**Reproduire.** Remboursez deux fois le même montant : le mock accepte et marque le second **« Doublon
probable »**. Pour le timeout : Pannes > `REFUND` > latence 15 000 ms.

## 8. Remboursement asynchrone

**Ce qui se passe.** `result: ACCEPTED` : le remboursement n'est pas encore fait. L'état du paiement reste `PAID`
puis change plus tard, avec une notification. Un second remboursement tenté entre-temps est refusé (332) car le
montant est réservé.

**Parade.** Traitez `ACCEPTED` comme « en cours », confirmez à réception de la notification, et vérifiez toujours
`result` (une réponse 200 peut contenir `FAILED`).

**Reproduire.** Paramètre « Résultat des remboursements » = `ACCEPTED` ou `FAILED`.

## 9. Jeton expiré ou révoqué

**Ce qui se passe.** Le jeton dure 30 minutes. Un jeton mis en cache trop longtemps, ou invalidé, provoque des
403 en série.

**Parade.** Cache du jeton avec marge (renouveler à 25 min), et sur une 403 code 200 : invalider le cache,
redemander un jeton et rejouer **une seule fois**.

**Reproduire.** « Révoquer tous les jetons », ou redémarrer le mock.

## 10. Scope insuffisant

**Ce qui se passe.** Un jeton `payment-create` ne permet que la création ; la lecture d'état renvoie 403.

**Parade.** Utilisez `payment-all` pour tout ce qui n'est pas une simple création, ou deux jetons distincts.

## 11. Montants en centimes et capture partielle

* `amount` est un entier en centimes : `19.90` est refusé, `1990` est attendu.
* Après une capture partielle, `amount` du paiement devient le montant capturé : ne comparez pas à votre montant
  de commande initial sans en tenir compte.

## 12. GoPay indisponible

**Ce qui se passe.** 5xx ou timeouts sur toutes les opérations pendant quelques minutes.

**Parade.** Disjoncteur / retry avec backoff **uniquement** sur les lectures ; message clair à l'utilisateur ;
le batch de réconciliation rattrapera les états.

**Reproduire.** Pannes > `PAYMENT_STATUS` (et/ou `CREATE_PAYMENT`) > `ERROR_BEFORE`, appels `-1`, HTTP 503.

## Liste de contrôle avant la mise en production

- [ ] L'id GoPay est enregistré avant la redirection vers `gw_url`.
- [ ] Une commande ne peut pas avoir deux paiements actifs ; les paiements orphelins sont détectés.
- [ ] Les créations et remboursements en échec réseau ne sont pas rejoués à l'aveugle.
- [ ] L'endpoint de notification répond 200 vite, sans authentification ni CSRF, et ne fait que relire l'état.
- [ ] Le traitement d'un changement d'état est idempotent et protégé contre la concurrence.
- [ ] La page de retour relit l'état et partage le même code que la notification.
- [ ] Un batch réconcilie les paiements non finalisés (notifications perdues).
- [ ] `PAYMENT_METHOD_CHOSEN` + `_5xxx` n'annule pas la commande.
- [ ] Une transition `TIMEOUTED`/`CANCELED` → `PAID` est gérée.
- [ ] `result` est vérifié sur chaque remboursement ; `ACCEPTED` est géré.
- [ ] Le jeton est renouvelé avant expiration et sur 403.
