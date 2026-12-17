package fr.mockgopay.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.boot.context.event.ApplicationStartedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import fr.mockgopay.api.GopayApiException;
import fr.mockgopay.api.GopayErrorCode;
import fr.mockgopay.config.MockProperties;
import fr.mockgopay.domain.Shop;
import fr.mockgopay.repo.ShopRepository;

/**
 * Boutiques (GoID) et identifiants API associés. Les boutiques de la configuration sont créées au démarrage si leur GoID
 * n'existe pas encore ; elles se modifient ensuite à chaud depuis l'interface ou l'API de pilotage.
 */
@Service
public class ShopService {

    /** Saisie d'une boutique (interface ou API de pilotage). */
    public record ShopInput(Long goid, String name, String clientId, String clientSecret) {
    }

    /** Résultat d'un enregistrement : nombre d'autres boutiques du même client_id dont le secret a été aligné. */
    public record SaveResult(Shop shop, boolean created, int secretsAligned) {
    }

    private final ShopRepository repo;
    private final MockProperties properties;
    /** Cache GoID -> nom, lu à chaque affichage de liste. */
    private volatile Map<Long, String> names = Map.of();

    public ShopService(ShopRepository repo, MockProperties properties) {
        this.repo = repo;
        this.properties = properties;
    }

    @EventListener(ApplicationStartedEvent.class)
    @Transactional
    public void seedFromConfiguration() {
        for (ShopInput in : configuredShops()) {
            if (in.goid() != null && !repo.existsById(in.goid())) {
                repo.save(toEntity(new Shop(), in));
            }
        }
        refreshNames();
    }

    /** Supprime toutes les boutiques et recrée celles de la configuration. */
    @Transactional
    public List<Shop> resetToConfiguration() {
        repo.deleteAllInBatch();
        repo.flush();
        seedFromConfiguration();
        return list();
    }

    @Transactional(readOnly = true)
    public List<Shop> list() {
        return repo.findAllByOrderByNameAscGoidAsc();
    }

    @Transactional(readOnly = true)
    public Shop get(long goid) {
        return repo.findById(goid).orElseThrow(() -> new GopayApiException(HttpStatus.NOT_FOUND, GopayErrorCode.INVALID_REQUEST,
                "goid", "Aucune boutique avec le GoID " + goid));
    }

    /** Crée ou met à jour la boutique. Un client_id n'a qu'un secret : il est appliqué à toutes ses boutiques. */
    @Transactional
    public SaveResult save(ShopInput in) {
        String name = trim(in.name());
        String clientId = trim(in.clientId());
        String secret = trim(in.clientSecret());
        List<GopayApiException.Item> errors = new ArrayList<>();
        if (in.goid() == null) {
            errors.add(new GopayApiException.Item(GopayErrorCode.MANDATORY, "goid", "Le GoID est obligatoire"));
        } else if (in.goid() <= 0) {
            errors.add(new GopayApiException.Item(GopayErrorCode.WRONG_FORMAT, "goid", "Le GoID doit être un nombre positif"));
        }
        if (name == null) {
            errors.add(new GopayApiException.Item(GopayErrorCode.MANDATORY, "name", "Le nom de la boutique est obligatoire"));
        }
        if (clientId == null) {
            errors.add(new GopayApiException.Item(GopayErrorCode.MANDATORY, "client_id", "Le client_id est obligatoire"));
        } else if (clientId.contains(":")) {
            errors.add(new GopayApiException.Item(GopayErrorCode.WRONG_FORMAT, "client_id", "Le client_id ne peut pas contenir « : »"));
        }
        if (secret == null) {
            errors.add(new GopayApiException.Item(GopayErrorCode.MANDATORY, "client_secret", "Le client_secret est obligatoire"));
        }
        if (!errors.isEmpty()) {
            throw new GopayApiException(HttpStatus.CONFLICT, errors);
        }
        Shop shop = repo.findById(in.goid()).orElse(null);
        boolean created = shop == null;
        if (created) {
            shop = new Shop();
        }
        shop = repo.save(toEntity(shop, new ShopInput(in.goid(), name, clientId, secret)));
        int aligned = 0;
        for (Shop other : repo.findByClientId(clientId)) {
            if (!other.getGoid().equals(shop.getGoid()) && !secret.equals(other.getClientSecret())) {
                other.setClientSecret(secret);
                aligned++;
            }
        }
        refreshNames();
        return new SaveResult(shop, created, aligned);
    }

    @Transactional
    public Shop delete(long goid) {
        Shop shop = get(goid);
        repo.delete(shop);
        repo.flush();
        refreshNames();
        return shop;
    }

    /** GoID accessibles avec ces identifiants ; vide si les identifiants sont incorrects. */
    @Transactional(readOnly = true)
    public Set<Long> goidsFor(String clientId, String clientSecret) {
        return repo.findByClientId(clientId).stream()
                .filter(s -> s.getClientSecret().equals(clientSecret))
                .map(Shop::getGoid)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** GoID actuellement rattachés à un client_id (pour les jetons déjà émis). */
    @Transactional(readOnly = true)
    public Set<Long> goidsFor(String clientId) {
        return repo.findByClientId(clientId).stream().map(Shop::getGoid).collect(Collectors.toUnmodifiableSet());
    }

    /** Nom de la boutique, ou null si le GoID n'est (plus) déclaré. */
    public String name(Long goid) {
        return goid == null ? null : names.get(goid);
    }

    /** Libellé pour l'affichage : « Nom » ou « GoID inconnu ». */
    public String label(Long goid) {
        String n = name(goid);
        return n != null ? n : "GoID " + goid + " (boutique inconnue)";
    }

    private void refreshNames() {
        Map<Long, String> m = new LinkedHashMap<>();
        for (Shop s : repo.findAll()) {
            m.put(s.getGoid(), s.getName());
        }
        names = Map.copyOf(m);
    }

    private List<ShopInput> configuredShops() {
        List<ShopInput> out = new ArrayList<>();
        for (MockProperties.Shop s : properties.getShops()) {
            out.add(new ShopInput(s.getGoid(), s.getName(), s.getClientId(), s.getClientSecret()));
        }
        for (MockProperties.Client c : properties.getAuth().getClients()) {
            if (c.getClientId() == null || c.getClientSecret() == null) {
                continue;
            }
            for (Long goid : c.getGoids()) {
                out.add(new ShopInput(goid, "Boutique " + goid, c.getClientId(), c.getClientSecret()));
            }
        }
        return out;
    }

    private static Shop toEntity(Shop shop, ShopInput in) {
        shop.setGoid(in.goid());
        shop.setName(in.name() == null || in.name().isBlank() ? "Boutique " + in.goid() : in.name().trim());
        shop.setClientId(in.clientId());
        shop.setClientSecret(in.clientSecret());
        if (shop.getCreatedAt() == null) {
            shop.setCreatedAt(Instant.now());
        }
        return shop;
    }

    private static String trim(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
