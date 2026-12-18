# Identifiants et suivi

À quoi sert chaque identifiant, lesquels stocker, comment retrouver une transaction (payée, refusée, abandonnée) en
run, et comment migrer depuis SIPS.

## Les identifiants

| Identifiant | Créé par | Quand | Unique | Sert à |
|---|---|---|---|---|
| **PSPID** (`merchantId`) | Worldline (Merchant Portal) | une fois | oui | désigner la boutique dans les URL `/v2/{merchantId}/…` |
| **`merchantReference`** | **vous** | avant l'appel | non exigé | retrouver la commande (portail, webhooks, journaux) ; 40 caractères max |
| **`hostedCheckoutId`** | Worldline | réponse de `CreateHostedCheckout` | oui | identifier la **session** de paiement : retour du client, `GetHostedCheckout` |
| **`RETURNMAC`** | Worldline | réponse de `CreateHostedCheckout` | par session | vérifier que le retour du client correspond à la session (à comparer, jamais à afficher) |
| **`payment.id`** (`3000000001_0`) | Worldline | quand le client valide une carte | oui | identifier le **paiement** : capture, annulation, remboursement, `GetPayment`, portail |
| id d'opération (`3000000001_1`, `_2`…) | Worldline | à chaque capture ou remboursement | oui | suivre l'opération (`CaptureResponse.id`, `RefundResponse.id`) |
| **`event.id`** (webhook) | Worldline | à chaque évènement | oui (rejoué à l'identique) | dédupliquer les webhooks |
| clé d'idempotence | **vous** | à chaque capture / remboursement | par opération | rejouer sans risque après une erreur (`X-GCS-Idempotence-Key`) |

### `hostedCheckoutId` : la session

*Hosted checkout* = la page de paiement hébergée par Worldline (l'équivalent de la Paypage SIPS). Le `hostedCheckoutId`
identifie **une visite de cette page** pour une tentative de paiement :

- il existe **avant** que le client ne paie, et même s'il abandonne ;
- il vit `sessionTimeout` minutes (180 par défaut) ;
- il revient dans l'URL de retour (`?hostedCheckoutId=…&RETURNMAC=…`) et dans chaque paiement
  (`payment.hostedCheckoutSpecificOutput.hostedCheckoutId`, y compris dans les webhooks) ;
- à ma connaissance, il n'est pas visible dans le portail Worldline (qui liste des paiements, pas des sessions).

### `payment.id` : le paiement

Créé quand le client valide une carte, **acceptée ou refusée**. Une session peut donc avoir :

| Cas | Paiements dans la session |
|---|---|
| Abandon, expiration | **aucun** (pas de `payment.id`, pas de webhook, rien dans le portail) |
| Paiement accepté du premier coup | 1 |
| Refus | 1, en `REJECTED` |
| Refus puis nouvel essai avec une autre carte | plusieurs : chacun son `payment.id` ; `GetHostedCheckout` n'en montre qu'un (le mock s'arrête au premier refus) |

Le suffixe `_0` désigne l'autorisation, `_1`, `_2`… les captures et remboursements suivants.
`GetPayment` avec n'importe lequel renvoie l'état courant du paiement.

## Correspondance avec le Merchant Portal

Les libellés du portail ne reprennent pas les noms de l'API. Correspondance probable, **à vérifier une fois** en
préproduction : faites un paiement, enregistrez la réponse complète de `GetPaymentDetails`, puis comparez avec la fiche
de la transaction dans le portail.

| Portail | API (probable) |
|---|---|
| ID transaction (Worldline) | `payment.id` sans le suffixe (`3000000001` pour `3000000001_0`) |
| ID commande (Worldline) | identifiant de commande côté Worldline, à confirmer (peut-être lié à la session) |
| ID transaction (émetteur) | référence de la banque ou du réseau carte (`paymentOutput.cardPaymentMethodSpecificOutput`), utile en cas de litige |
| Référence marchand | votre `merchantReference` |

Aucun de ces identifiants ne remplace votre id métier : ils sont créés par Worldline ou la banque **après** votre appel.

## Ce qu'il faut stocker

```sql
create table tentative_paiement (
    id                 uuid primary key,
    commande_id        bigint not null references commande(id),
    numero             int not null,                 -- 1, 2, 3… pour cette commande
    prestataire        varchar(10) not null,         -- SIPS / WORLDLINE
    merchant_reference varchar(40) not null unique,  -- CMD-2026-001234-2
    hosted_checkout_id varchar(40) unique,           -- dès la création
    return_mac         varchar(100),
    payment_id         varchar(40) unique,           -- NULLABLE : vide tant qu'aucune carte n'est validée, et pour toujours si abandon
    etat               varchar(20) not null,         -- EN_ATTENTE, ACCEPTEE, PAYEE, REFUSEE, ABANDONNEE, ANOMALIE
    cree_le            timestamp not null,
    unique (commande_id, numero)
);

create table historique_paiement (
    id           bigserial primary key,
    tentative_id uuid not null references tentative_paiement(id),
    source       varchar(20) not null,   -- RETOUR_CLIENT, WEBHOOK, JOB, CAPTURE, REMBOURSEMENT
    event_id     varchar(64) unique,     -- id du webhook : déduplication
    payment_id   varchar(40),
    statut       varchar(30) not null,
    status_code  int,
    montant      bigint,
    recu_le      timestamp not null,
    payload      text                    -- JSON brut : support, litiges
);
```

- **`merchant_reference`** = votre id métier + numéro de tentative. Pas de séquence dédiée : l'unicité vient de
  `unique (commande_id, numero)`. Si plusieurs environnements partagent un PSPID, préfixez (`REC-CMD-…`).
- **`payment_id` nullable** : l'exiger provoque une erreur (`NullPointerException`, contrainte `NOT NULL`) à chaque abandon.
- **`historique_paiement`** : l'API ne fournit pas l'historique des transitions (`GetPaymentDetails` donne les
  opérations, chacune avec son **statut actuel** seulement). Chaque webhook et chaque lecture enregistrés ici donnent
  l'historique complet et horodaté.

### Migrer une base SIPS existante

Plutôt que de tout recoder, réutiliser la colonne de référence de transaction SIPS est acceptable :

1. y mettre le **`hostedCheckoutId`** (disponible dès la création, unique, présent au retour et dans les webhooks),
   plutôt que `payment.id` (absent avant le paiement et en cas d'abandon) ;
2. ajouter une colonne **`payment_id`** nullable ;
3. ajouter une colonne **`prestataire`** (ou utiliser une date de bascule) pour distinguer les lignes ;
4. ne pas réécrire les anciennes lignes SIPS ;
5. vérifier la taille de la colonne (prévoir 40 caractères) et le code qui la lit (exports, écrans, comptabilité).

## Retrouver une transaction en run

| Situation | Dans votre base | Dans le portail Worldline | Par l'API |
|---|---|---|---|
| Payée ou en cours d'encaissement | tentative `ACCEPTEE` / `PAYEE`, `payment_id` | par `merchantReference` ou ID transaction (`payment_id` sans `_0`) | `GetPaymentDetails(payment_id)` |
| Refusée | tentative `REFUSEE`, `payment_id`, raison dans l'historique | oui, transaction refusée | `GetPayment(payment_id)` → `statusOutput.errors` |
| Refus intermédiaires (nouvel essai) | `historique_paiement` (webhooks `payment.rejected`) | oui, une transaction par essai, même `merchantReference` | — (`GetHostedCheckout` ne montre que le dernier) |
| Abandonnée / expirée | tentative `ABANDONNEE`, `hosted_checkout_id`, pas de `payment_id` | **non** : aucun paiement n'existe | `GetHostedCheckout(hosted_checkout_id)` tant que la session est consultable |
| Remboursée | opération de remboursement, id `…_1`, `…_2` | oui | `GetRefunds(payment_id)` |

Avec SIPS, les abandons apparaissaient dans le back-office (réponse automatique, code 17). Avec Worldline Direct, seule
votre base les connaît : c'est le job de relecture qui les clôt (voir [Intégration Spring Boot](07-integration-spring-boot.md)).

## Journaux applicatifs

Mettez les identifiants dans le MDC pour qu'ils figurent sur **toutes** les lignes d'un traitement (retour client,
webhook, job) :

```java
try (var ref = MDC.putCloseable("merchantRef", t.getMerchantReference());
     var hc  = MDC.putCloseable("hostedCheckoutId", t.getHostedCheckoutId());
     var pay = MDC.putCloseable("paymentId", t.getPaymentId())) {
    log.info("Statut {} appliqué", payment.getStatus());
}
```

```yaml
logging:
  pattern:
    level: "%5p [ref=%X{merchantRef:-} hc=%X{hostedCheckoutId:-} pay=%X{paymentId:-}]"
```

Dans un webhook, retrouvez d'abord la tentative (`hostedCheckoutSpecificOutput.hostedCheckoutId` ou
`paymentOutput.references.merchantReference`), puis remplissez le MDC.

Ne journalisez jamais `RETURNMAC`, les secrets API ou webhook, ni les corps de requête complets en dehors de
`historique_paiement`.
