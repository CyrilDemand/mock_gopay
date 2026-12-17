package fr.mockgopay.domain;

/** Issue simulée d'un paiement. Choisie via additional_params « mock_scenario » ou le scénario par défaut. */
public enum Scenario {
    MANUAL("Manuel", "Le paiement attend une action sur la passerelle (gw_url) ou dans l'interface d'administration."),
    AUTO_PAID("Payé automatiquement", "Passe à PAID (ou AUTHORIZED si préautorisation) après le délai automatique."),
    AUTO_DECLINED("Refusé automatiquement", "Refus bancaire (sub_state _5006, fonds insuffisants) : le paiement reste en PAYMENT_METHOD_CHOSEN, comme chez GoPay."),
    AUTO_CANCELED("Annulé automatiquement", "Le payeur annule : passe à CANCELED."),
    AUTO_TIMEOUTED("Expiré automatiquement", "Le payeur abandonne : passe à TIMEOUTED."),
    AUTO_BANK_TRANSFER("Virement en attente puis payé", "PAYMENT_METHOD_CHOSEN (_101, virement en attente), puis PAID après un second délai : le cas « paiement asynchrone »."),
    AUTO_PAID_AFTER_TIMEOUT("Payé après expiration", "TIMEOUTED puis, après un second délai, PAID : un virement arrivé en retard. Cas pénible à gérer côté marchand.");

    private final String label;
    private final String description;

    Scenario(String label, String description) {
        this.label = label;
        this.description = description;
    }

    public String getLabel() { return label; }
    public String getDescription() { return description; }
}
