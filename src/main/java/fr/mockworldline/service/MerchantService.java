package fr.mockworldline.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import fr.mockworldline.config.MockProperties;
import fr.mockworldline.domain.Merchant;
import fr.mockworldline.domain.MerchantGroup;
import fr.mockworldline.repo.MerchantGroupRepository;
import fr.mockworldline.repo.MerchantRepository;

/** Marchands (PSPID), groupes de marchands et leurs clés API / webhook. */
@Service
public class MerchantService {

    private static final Logger log = LoggerFactory.getLogger(MerchantService.class);

    /** Clé API candidate : son secret et le PSPID (null = tous ceux du groupe) qu'elle ouvre. */
    public record ApiKey(String keyId, String secret, String ownerLabel) {
    }

    public record WebhookKey(String keyId, String secret) {
    }

    private final MerchantRepository merchants;
    private final MerchantGroupRepository groups;
    private final MockProperties properties;

    public MerchantService(MerchantRepository merchants, MerchantGroupRepository groups, MockProperties properties) {
        this.merchants = merchants;
        this.groups = groups;
        this.properties = properties;
    }

    /** Au démarrage : crée les groupes et marchands de la configuration qui n'existent pas encore. */
    @EventListener(ApplicationReadyEvent.class)
    @Order(Ordered.HIGHEST_PRECEDENCE)
    @Transactional
    public void initFromConfiguration() {
        for (MockProperties.Group g : properties.getGroups()) {
            if (g.getId() != null && !groups.existsById(g.getId())) {
                groups.save(toGroup(g));
                log.info("Groupe de marchands {} créé depuis la configuration", g.getId());
            }
        }
        for (MockProperties.MerchantConfig m : properties.getMerchants()) {
            if (m.getPspid() != null && !merchants.existsById(m.getPspid())) {
                merchants.save(toMerchant(m));
                log.info("Marchand {} créé depuis la configuration", m.getPspid());
            }
        }
    }

    /** Remet groupes et marchands exactement comme dans la configuration. */
    @Transactional
    public void resetToConfiguration() {
        merchants.deleteAllInBatch();
        groups.deleteAllInBatch();
        merchants.flush();
        properties.getGroups().stream().filter(g -> g.getId() != null).forEach(g -> groups.save(toGroup(g)));
        properties.getMerchants().stream().filter(m -> m.getPspid() != null).forEach(m -> merchants.save(toMerchant(m)));
    }

    private static MerchantGroup toGroup(MockProperties.Group g) {
        MerchantGroup e = new MerchantGroup();
        e.setId(g.getId().trim());
        e.setName(g.getName());
        e.setApiKeyId(blankToNull(g.getApiKeyId()));
        e.setApiSecret(blankToNull(g.getApiSecret()));
        e.setWebhookKeyId(blankToNull(g.getWebhookKeyId()));
        e.setWebhookSecret(blankToNull(g.getWebhookSecret()));
        e.setWebhookUrls(joinUrls(g.getWebhookUrls()));
        return e;
    }

    private static Merchant toMerchant(MockProperties.MerchantConfig m) {
        Merchant e = new Merchant();
        e.setPspid(m.getPspid().trim());
        e.setName(m.getName());
        e.setGroupId(blankToNull(m.getGroup()));
        e.setApiKeyId(blankToNull(m.getApiKeyId()));
        e.setApiSecret(blankToNull(m.getApiSecret()));
        e.setWebhookKeyId(blankToNull(m.getWebhookKeyId()));
        e.setWebhookSecret(blankToNull(m.getWebhookSecret()));
        e.setWebhookUrls(joinUrls(m.getWebhookUrls()));
        return e;
    }

    // ------------------------------------------------------------------ lecture

    public List<Merchant> merchants() {
        return merchants.findAllByOrderByPspidAsc();
    }

    public List<MerchantGroup> groups() {
        return groups.findAllByOrderByIdAsc();
    }

    public Optional<Merchant> merchant(String pspid) {
        return pspid == null ? Optional.empty() : merchants.findById(pspid);
    }

    public Optional<MerchantGroup> group(String id) {
        return id == null ? Optional.empty() : groups.findById(id);
    }

    /** Toutes les clés API portant cet identifiant (en principe une seule). */
    public List<ApiKey> apiKeys(String keyId) {
        List<ApiKey> keys = new ArrayList<>();
        for (MerchantGroup g : groups.findByApiKeyId(keyId)) {
            keys.add(new ApiKey(keyId, g.getApiSecret(), "groupe " + g.getId()));
        }
        for (Merchant m : merchants.findByApiKeyId(keyId)) {
            keys.add(new ApiKey(keyId, m.getApiSecret(), "PSPID " + m.getPspid()));
        }
        return keys;
    }

    /** La clé API {@code keyId} donne-t-elle accès au PSPID ? (sa propre clé, ou celle de son groupe) */
    public boolean keyOpens(String keyId, Merchant m) {
        if (keyId == null || m == null) {
            return false;
        }
        if (keyId.equals(m.getApiKeyId())) {
            return true;
        }
        return group(m.getGroupId()).map(g -> keyId.equals(g.getApiKeyId())).orElse(false);
    }

    public Optional<WebhookKey> webhookKey(String pspid) {
        Optional<Merchant> m = merchant(pspid);
        if (m.isPresent() && m.get().getWebhookKeyId() != null && m.get().getWebhookSecret() != null) {
            return Optional.of(new WebhookKey(m.get().getWebhookKeyId(), m.get().getWebhookSecret()));
        }
        return m.flatMap(x -> group(x.getGroupId()))
                .filter(g -> g.getWebhookKeyId() != null && g.getWebhookSecret() != null)
                .map(g -> new WebhookKey(g.getWebhookKeyId(), g.getWebhookSecret()));
    }

    /** Secret webhook associé à un identifiant de clé (pour le récepteur de test). */
    public Optional<String> webhookSecret(String keyId) {
        if (keyId == null) {
            return Optional.empty();
        }
        return groups.findByWebhookKeyId(keyId).stream().map(MerchantGroup::getWebhookSecret).findFirst()
                .or(() -> merchants.findByWebhookKeyId(keyId).stream().map(Merchant::getWebhookSecret).findFirst());
    }

    public boolean webhookCredentialsValid(String keyId, String secret) {
        return webhookSecret(keyId).map(s -> s.equals(secret)).orElse(false);
    }

    /** URL de webhook configurées pour le PSPID, sinon pour son groupe. */
    public List<String> configuredWebhookUrls(String pspid) {
        Optional<Merchant> m = merchant(pspid);
        List<String> own = m.map(x -> splitUrls(x.getWebhookUrls())).orElse(List.of());
        if (!own.isEmpty()) {
            return own;
        }
        return m.flatMap(x -> group(x.getGroupId())).map(g -> splitUrls(g.getWebhookUrls())).orElse(List.of());
    }

    // ------------------------------------------------------------------ écriture

    /** Crée le PSPID à la volée (mode permissif) dans le premier groupe. */
    @Transactional
    public Merchant ensureMerchant(String pspid) {
        return merchants.findById(pspid).orElseGet(() -> {
            Merchant m = new Merchant();
            m.setPspid(pspid);
            m.setName(pspid + " (créé automatiquement)");
            m.setGroupId(groups.findAllByOrderByIdAsc().stream().findFirst().map(MerchantGroup::getId).orElse(null));
            m.setAutoCreated(true);
            log.info("PSPID {} inconnu : créé automatiquement (mode permissif)", pspid);
            return merchants.save(m);
        });
    }

    @Transactional
    public Merchant saveMerchant(Merchant m) {
        if (m.getGroupId() != null && !groups.existsById(m.getGroupId())) {
            throw new IllegalArgumentException("Groupe de marchands inconnu : " + m.getGroupId());
        }
        return merchants.save(m);
    }

    @Transactional
    public MerchantGroup saveGroup(MerchantGroup g) {
        return groups.save(g);
    }

    @Transactional
    public boolean deleteMerchant(String pspid) {
        if (!merchants.existsById(pspid)) {
            return false;
        }
        merchants.deleteById(pspid);
        return true;
    }

    /** Supprime le groupe ; ses marchands restent mais n'ont plus de clés héritées. */
    @Transactional
    public boolean deleteGroup(String id) {
        if (!groups.existsById(id)) {
            return false;
        }
        for (Merchant m : merchants.findByGroupId(id)) {
            m.setGroupId(null);
        }
        groups.deleteById(id);
        return true;
    }

    public boolean merchantExists(String pspid) {
        return merchants.existsById(pspid);
    }

    public boolean groupExists(String id) {
        return groups.existsById(id);
    }

    // ------------------------------------------------------------------ utilitaires

    public static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    public static String joinUrls(List<String> urls) {
        if (urls == null) {
            return null;
        }
        String joined = String.join("\n", urls.stream().map(String::trim).filter(u -> !u.isEmpty()).toList());
        return joined.isEmpty() ? null : joined;
    }

    public static List<String> splitUrls(String urls) {
        if (urls == null || urls.isBlank()) {
            return List.of();
        }
        return Arrays.stream(urls.split("[\\s,]+")).map(String::trim).filter(u -> !u.isEmpty()).toList();
    }
}
