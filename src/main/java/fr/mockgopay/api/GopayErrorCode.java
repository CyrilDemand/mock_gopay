package fr.mockgopay.api;

/** Codes d'erreur de l'API GoPay reproduits par le mock. */
public enum GopayErrorCode {
    SYSTEM_ERROR(100, "Erreur système"),
    MANDATORY(110, "Champ obligatoire manquant"),
    WRONG_FORMAT(111, "Format incorrect"),
    ALREADY_EXISTS(112, "Existe déjà"),
    CANNOT_BE_CHANGED(113, "Ne peut pas être modifié"),
    AMBIGUOUS(115, "Ambigu"),
    INVALID_REQUEST(116, "Requête invalide"),
    UNAUTHORIZED_ACCESS(200, "Accès non autorisé"),
    UNSUPPORTED_GRANT(201, "Mode d'obtention du jeton non supporté"),
    WRONG_CREDENTIALS(202, "Identifiants incorrects"),
    PAYMENT_CREATE_FAILED(301, "Le paiement ne peut pas être créé"),
    PAYMENT_EXECUTION_FAILED(302, "Le paiement ne peut pas être exécuté"),
    PAYMENT_WRONG_STATE(303, "Paiement dans un état incorrect"),
    PAYMENT_NOT_FOUND(304, "Paiement introuvable"),
    ESHOP_DEACTIVATED(305, "Boutique désactivée"),
    REFUND_FAILED(330, "Le paiement ne peut pas être remboursé"),
    REFUND_FAILED_2(331, "Le paiement ne peut pas être remboursé"),
    WRONG_AMOUNT(332, "Montant incorrect"),
    INSUFFICIENT_FUNDS(333, "Fonds insuffisants sur le compte marchand"),
    RECURRENCE_FAILED(340, "Échec du paiement récurrent"),
    RECURRENCE_NOT_SUPPORTED(341, "Paiement récurrent non supporté"),
    RECURRENCE_STOPPED(342, "Récurrence arrêtée"),
    RECURRENCE_EXPIRED(343, "Récurrence échue"),
    PREAUTH_FAILED(350, "Échec de la préautorisation"),
    PREAUTH_VOIDED(351, "Préautorisation déjà annulée"),
    PREAUTH_VOID_FAILED(352, "Échec de l'annulation de la préautorisation"),
    PREAUTH_NOT_SUPPORTED(353, "Préautorisation non supportée");

    private final int code;
    private final String label;

    GopayErrorCode(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int getCode() { return code; }
    public String getLabel() { return label; }
}
