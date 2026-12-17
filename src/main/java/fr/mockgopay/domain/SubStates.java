package fr.mockgopay.domain;

import java.util.LinkedHashMap;
import java.util.Map;

/** Sous-états (sub_state) GoPay les plus courants. */
public final class SubStates {

    public static final String PENDING_PAYMENT = "_101";
    public static final String PENDING_ONLINE = "_102";
    public static final String BANK_CONFIRMED = "_3001";
    public static final String INSUFFICIENT_FUNDS = "_5006";

    /** Sous-états de refus bancaire proposés sur la passerelle. */
    public static final Map<String, String> DECLINES = new LinkedHashMap<>();
    /** Tous les sous-états connus. */
    public static final Map<String, String> ALL = new LinkedHashMap<>();

    static {
        DECLINES.put("_5006", "Fonds insuffisants");
        DECLINES.put("_5002", "Plafond de la carte dépassé");
        DECLINES.put("_5005", "Carte bloquée");
        DECLINES.put("_5007", "Carte expirée");
        DECLINES.put("_5009", "Échec du contrôle CVV/CVC");
        DECLINES.put("_5017", "Échec de l'authentification 3-D Secure");
        DECLINES.put("_5003", "Refus de la banque émettrice");

        ALL.put("_101", "Paiement en attente (ex. virement non encore reçu)");
        ALL.put("_102", "Paiement en attente de confirmation en ligne");
        ALL.put("_3001", "Virement confirmé par avis bancaire");
        ALL.putAll(DECLINES);
    }

    private SubStates() {
    }

    public static String label(String subState) {
        return subState == null ? "" : ALL.getOrDefault(subState, subState);
    }
}
