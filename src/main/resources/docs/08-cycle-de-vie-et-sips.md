# Cycle de vie Worldline Direct et équivalences SIPS

Cette page explique comment vit un paiement Worldline Direct (hosted checkout), ce que signifie chaque état, ce que votre
application doit en faire, et à quoi cela correspond si vous connaissez SIPS.

> Les équivalences SIPS sont données de mémoire (SIPS 2.0, Paypage) : vérifiez-les avec votre ancien code ou la
> documentation SIPS si un détail compte. Les comportements Worldline sont à confirmer en préproduction sur une
> transaction de test : c'est ce que reproduit le mock.

## En une phrase

Worldline Direct sépare deux choses que SIPS mélangeait : la **session de paiement** (la page ouverte pour une commande,
`hostedCheckoutId`) et le **paiement** (la carte débitée, `payment.id`). Une session peut n'avoir aucun paiement
(abandon), un seul, ou plusieurs (refus puis nouvel essai).

## Vocabulaire

| Worldline Direct | Signification | Équivalent SIPS |
|---|---|---|
| **PSPID** | Identifiant de la boutique (le `merchantId` des URL `/v2/{merchantId}/…`) | `merchantId` |
| **Groupe de marchands** | Plusieurs PSPID qui partagent une clé API et une clé webhook | — |
| **Clé API** (API Key ID + secret) | Signe les appels de votre serveur vers Worldline (`Authorization: GCS v1HMAC:…`) | clé secrète + `keyVersion` (calcul du `Seal`) |
| **Clé webhook** (Key ID + secret) | Signe les webhooks envoyés par Worldline (`X-GCS-Signature`) | même clé secrète, pour vérifier le `Seal` de la réponse automatique |
| **Hosted checkout** | Page de paiement hébergée par Worldline | Paypage |
| **`hostedCheckoutId`** | Identifiant de la session de paiement, connu dès sa création | — (pas d'équivalent distinct) |
| **`payment.id`** (`3000000001_0`) | Identifiant du paiement, créé quand le client valide une carte. Le suffixe `_0`, `_1`… numérote les opérations (autorisation, captures, remboursements) | `transactionReference` côté banque / identifiant de transaction du back-office |
| **`merchantReference`** | Votre référence métier (40 caractères max), libre, **pas forcément unique** | `transactionReference` (qui, elle, devait être unique) / `orderId` |
| **`RETURNMAC`** | Jeton renvoyé au retour du client, à comparer avec celui reçu à la création | `Seal` de la réponse manuelle |
| **Webhook** | Notification serveur à serveur à chaque changement d'état d'un paiement | réponse automatique (`automaticResponseUrl`) |
| **`returnUrl`** | Page de votre site où revient le client | `normalReturnUrl` |

## Les deux niveaux d'état

### 1. La session (`GetHostedCheckout` → `status`)

| Statut | Signification | Que faire |
|---|---|---|
| `IN_PROGRESS` | Le client est sur la page, ou n'a encore rien validé | Attendre. Si le client est revenu : page de chargement puis relecture |
| `PAYMENT_CREATED` | Un paiement existe : lire `createdPaymentOutput.payment` | Appliquer le statut du paiement (tableau suivant) |
| `CANCELLED_BY_CONSUMER` | Le client a annulé (ou, dans le mock, la session a expiré). **Aucun paiement** | Tentative abandonnée. Pas de `payment.id` : ne pas le lire ni l'exiger en base |

Une session dure `sessionTimeout` minutes (180 par défaut). Après expiration, vérifiez en préproduction ce que renvoie
`GetHostedCheckout` (statut annulé ou session introuvable, en 404) et traitez les deux cas comme un abandon.

### 2. Le paiement (`payment.status` / `statusOutput.statusCode`)

| `status` | Code | `statusCategory` | Signification | Pour votre application | Équivalent SIPS |
|---|---|---|---|---|---|
| `CREATED` | 0 | CREATED | Paiement créé, pas encore traité | En attente | — |
| `REDIRECTED` | 46 | PENDING_PAYMENT | Client renvoyé vers un tiers (3-D Secure, autre moyen de paiement) | En attente, relire plus tard | — |
| `PENDING_CAPTURE` | 5 | PENDING_MERCHANT | **Autorisé**, argent bloqué, en attente de **votre** capture (modes `FINAL_AUTHORIZATION` / `PRE_AUTHORIZATION`) | **Accepté** ; capturer ou annuler | `responseCode=00` en mode `VALIDATION`, état `TO_VALIDATE` |
| `CAPTURE_REQUESTED` | 91 | PENDING_CONNECT_OR_3RD_PARTY | **Autorisé**, encaissement demandé, en cours (mode `SALE`, ou après votre capture) | **Accepté** (paiement validé pour l'usager), confirmation à venir | `responseCode=00` en mode `AUTHOR_CAPTURE`, état `TO_CAPTURE` (« à remettre ») |
| `CAPTURED` | 9 | COMPLETED | **Encaissé** | **Payé, définitif** | état `CAPTURED` (après la remise en banque) |
| `REJECTED` | 2 | UNSUCCESSFUL | Refusé par la banque ou l'antifraude ; raison dans `statusOutput.errors` | Refusé | `responseCode` ≠ 00 (05, 51, 34…), état `REFUSED` |
| `REJECTED_CAPTURE` | 93 | UNSUCCESSFUL | Autorisé mais l'encaissement a échoué (rare : incident acquéreur, autorisation expirée) | **Anomalie** : commande non payée, alerter | remise refusée / autorisation expirée (`EXPIRED`) |
| `CANCELLED` | 6 | UNSUCCESSFUL | Autorisation annulée par vous avant capture | Annulé | état `CANCELLED` |
| `REFUND_REQUESTED` | 81 | PENDING_CONNECT_OR_3RD_PARTY | Remboursement demandé, en cours | Remboursement en cours | état `TO_CREDIT` |
| `REFUNDED` | 8 | REFUNDED | Remboursé | Remboursé | état `CREDITED` |

**Le piège principal** : `CAPTURE_REQUESTED` (91) n'est **pas** un refus. C'est l'équivalent du `00` de SIPS : la banque a
accepté, l'encaissement suit. Tester `status == CAPTURED` pour décider si le paiement est accepté refuse des clients qui
seront pourtant débités.

## Schéma

```
                         CreateHostedCheckout (votre serveur)
                                       │  → hostedCheckoutId, RETURNMAC, redirectUrl
                                       ▼
                    ┌──────────────────────────────────────┐
                    │ SESSION  IN_PROGRESS                 │   SIPS : client sur la Paypage
                    └───┬──────────────────────────────┬───┘
     client valide      │                              │ client annule / session expirée
     une carte          │                              ▼
                        │               ┌──────────────────────────────────┐
                        │               │ SESSION  CANCELLED_BY_CONSUMER   │  aucun paiement, aucun webhook
                        │               └──────────────────────────────────┘  SIPS : responseCode 17 (annulation) / 97 (délai)
                        ▼
              ┌───────────────────┐   banque : NON    ┌──────────────────┐
              │ PAIEMENT CREATED  │ ────────────────► │ REJECTED (2)     │  SIPS : responseCode ≠ 00, REFUSED
              │ (0)               │                   └──────────────────┘  (le client peut réessayer : nouveau paiement)
              └─────────┬─────────┘
                        │ banque : OUI (isAuthorized = true)          SIPS : responseCode 00
          ┌─────────────┴──────────────────────────┐
          │ FINAL_AUTHORIZATION / PRE_AUTHORIZATION │ SALE
          ▼                                         │
 ┌──────────────────────┐  cancel  ┌──────────────┐ │
 │ PENDING_CAPTURE (5)  │ ───────► │ CANCELLED (6)│ │        SIPS : TO_VALIDATE → CANCELLED
 └──────────┬───────────┘          └──────────────┘ │
            │ capture (votre serveur)               │
            ▼                                       ▼
          ┌──────────────────────────────────────────────┐
          │ CAPTURE_REQUESTED (91)  accepté, encaissement │  SIPS : TO_CAPTURE (à remettre)
          └───────────────┬─────────────────────┬────────┘
                 normal   │                     │ rare
                          ▼                     ▼
              ┌──────────────────┐    ┌────────────────────────┐
              │ CAPTURED (9)     │    │ REJECTED_CAPTURE (93)  │
              │ encaissé         │    │ encaissement échoué    │
              └────────┬─────────┘    └────────────────────────┘
                       │ refund (votre serveur)
                       ▼
          ┌─────────────────────────┐        ┌───────────────┐
          │ REFUND_REQUESTED (81)   │ ─────► │ REFUNDED (8)  │   SIPS : TO_CREDIT → CREDITED
          └─────────────────────────┘        └───────────────┘
```

## Modes d'autorisation

| Worldline Direct (`cardPaymentMethodSpecificInput.authorizationMode`) | Effet | Équivalent SIPS (`captureMode`) |
|---|---|---|
| `SALE` | Autorisation et encaissement automatique : 91 puis 9 | `AUTHOR_CAPTURE` (remise automatique après `captureDay` jours) |
| `FINAL_AUTHORIZATION` | Autorisation seule ; vous capturez ensuite (totale ou partielle) | `VALIDATION` (validation par le commerçant) |
| `PRE_AUTHORIZATION` | Comme ci-dessus, pour un montant estimé (capture plus tard, éventuellement différente) | `VALIDATION` avec délai plus long |

## Comment votre application apprend le résultat

| Canal | Worldline Direct | SIPS |
|---|---|---|
| Retour navigateur | `returnUrl?hostedCheckoutId=…&RETURNMAC=…` : **aucun résultat** dedans. Votre serveur vérifie `RETURNMAC` puis appelle `GetHostedCheckout` (serveur à serveur, fiable, immédiat) | `normalReturnUrl` avec `Data` + `Seal` : résultat présent, mais la réponse automatique faisait foi |
| Notification serveur | **Webhooks** à chaque changement d'état d'un paiement, signés `X-GCS-Signature`, rejoués en cas d'échec, parfois en double ou dans le désordre | réponse automatique (`automaticResponseUrl`), une par transaction |
| Ce qui fait foi | Le statut lu par **votre serveur** (`GetHostedCheckout`, `GetPayment`) ou reçu par webhook signé | la réponse automatique |
| Client qui ne revient pas | Webhooks, plus un job de relecture | réponse automatique |
| Abandon | **Rien** n'est envoyé : à détecter par votre job (session expirée ou `CANCELLED_BY_CONSUMER`) | réponse automatique avec `responseCode` 17 |

Conséquence : avec SIPS, une page de chargement attendait la réponse automatique quand le client revenait trop vite.
Avec Worldline Direct, le retour appelle `GetHostedCheckout` et a la réponse tout de suite. Le chargement ne sert plus
que si l'état n'est pas encore tranché (`IN_PROGRESS`, `CREATED`, `REDIRECTED`) ou si l'appel échoue.

## Identifiants : lesquels stocker

| Colonne | Valeur | Rempli quand | Sert à |
|---|---|---|---|
| `merchant_reference` | votre id métier + n° de tentative (`CMD-2026-001234-2`) | avant l'appel | lisibilité, recherche dans le portail, pas de séquence dédiée |
| `hosted_checkout_id` | réponse de `CreateHostedCheckout` | à la création | retrouver la tentative au retour du client et dans les webhooks (`payment.hostedCheckoutSpecificOutput.hostedCheckoutId`) |
| `payment_id` (**nullable**) | `payment.id` | au retour ou au premier webhook ; **jamais** en cas d'abandon | captures, remboursements, portail (« ID transaction (Worldline) », sans `_0`) |
| `prestataire` | `SIPS` / `WORLDLINE` | toujours | ne pas mélanger anciennes références SIPS et nouvelles |

Avec SIPS, la `transactionReference` devait être unique et c'est elle qui produisait des doublons. Avec Worldline
Direct, les identifiants uniques sont générés par Worldline ; une `merchantReference` en double est acceptée.

Dans le portail Worldline : un abandon n'apparaît pas (pas de paiement) ; un refus apparaît comme une transaction refusée.

## États conseillés côté application

| État de votre tentative | Statuts Worldline | Visible par l'usager |
|---|---|---|
| `EN_ATTENTE` | session `IN_PROGRESS`, paiement `CREATED`, `REDIRECTED` | « Paiement en cours de traitement » |
| `ACCEPTEE` | `PENDING_CAPTURE` (5), `CAPTURE_REQUESTED` (91) | « Paiement accepté » (comme le `00` de SIPS) |
| `PAYEE` | `CAPTURED` (9) | confirmation définitive (e-mail, livraison…) |
| `REFUSEE` | `REJECTED` (2), `CANCELLED` (6) | « Paiement refusé » |
| `ABANDONNEE` | session `CANCELLED_BY_CONSUMER` ou expirée | « Paiement abandonné » |
| `ANOMALIE` | `REJECTED_CAPTURE` (93) | traitement manuel |
| `REMBOURSEE` | `REFUND_REQUESTED` (81) puis `REFUNDED` (8) | — |

Règles :

1. **Une seule fonction** applique un statut, appelée par le retour client, les webhooks et le job de relecture.
2. **On ne recule jamais** (`PAYEE` ne redevient pas `ACCEPTEE`) : les webhooks peuvent arriver en double, en retard ou dans le désordre.
3. **Un job** relit les tentatives `EN_ATTENTE` / `ACCEPTEE` trop anciennes (`GetPayment` / `GetHostedCheckout`) et clôt les sessions expirées en `ABANDONNEE`.
4. Captures et remboursements avec `X-GCS-Idempotence-Key` dérivée de votre opération.

## Codes de refus de carte

| Worldline (`statusOutput.errors[].id`) | Signification | SIPS (`responseCode`) |
|---|---|---|
| `AUTHORIZATION_REFUSED_INSUFFICIENT_FUNDS` (mock : carte …0002) | Fonds insuffisants | 51 |
| `CARD_EXPIRED` (mock : carte …0069) | Carte expirée | 54 / 33 |
| `FRAUD_SUSPECTED` (mock : carte …0119) | Suspicion de fraude | 34 |
| autre refus d'autorisation | Refus de l'émetteur | 05 |

Les identifiants d'erreur exacts varient selon l'acquéreur : comptez sur `status` / `statusCategory` pour décider, et
gardez `errors` pour l'affichage et les journaux.

## Tester chaque cas avec le mock

| Cas | Comment |
|---|---|
| Paiement accepté (91 puis 9) | carte 4111 1111 1111 1111, mode `SALE` |
| Autorisation puis capture (5) | `authorizationMode: FINAL_AUTHORIZATION`, puis `capture` |
| Refus | cartes 4000 0000 0000 0002 / 0069 / 0119, ou `mock_scenario=AUTO_DECLINED` |
| Abandon | « Annuler et revenir au site », ou `mock_scenario=AUTO_CANCELLED` |
| Expiration | « Laisser expirer la session », ou `mock_scenario=AUTO_EXPIRED` |
| Client qui ne revient pas | case « Simuler la fermeture du navigateur » |
| Webhooks perdus, en double, en retard, dans le désordre | `mock_webhooks=NONE` / `DUPLICATE` / `DELAYED` / `OUT_OF_ORDER` |
| Worldline indisponible | panne `ERROR_BEFORE` dans Scénarios & pannes |
| Erreur après exécution (piège à doublons) | panne `ERROR_AFTER` sur capture ou remboursement |
| Remboursement refusé | Remboursements : `REJECTED` |
