package fr.mockgopay.web;

import java.security.SecureRandom;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import fr.mockgopay.api.GopayApiException;
import fr.mockgopay.domain.Shop;
import fr.mockgopay.repo.PaymentRepository;
import fr.mockgopay.service.ShopService;
import fr.mockgopay.service.ShopService.SaveResult;
import fr.mockgopay.service.ShopService.ShopInput;

/** Gestion des boutiques (GoID + identifiants API) depuis l'interface. */
@Controller
@RequestMapping("/admin/shops")
public class AdminShopController {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String ALPHABET = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    /** Valeurs du formulaire (chaînes brutes, pour pouvoir réafficher une saisie invalide). */
    public record ShopForm(String goid, String name, String clientId, String clientSecret, boolean editing) {
    }

    /** Nombre de paiements d'une boutique. */
    public record ShopStats(long total, long paid) {
    }

    private final ShopService shops;
    private final PaymentRepository payments;

    public AdminShopController(ShopService shops, PaymentRepository payments) {
        this.shops = shops;
        this.payments = payments;
    }

    @GetMapping
    public String list(@RequestParam(required = false) Long edit, Model model) {
        List<Shop> all = shops.list();
        Map<Long, ShopStats> stats = new HashMap<>();
        for (Object[] row : payments.countByGoid()) {
            if (row[0] != null) {
                stats.put((Long) row[0], new ShopStats(((Number) row[1]).longValue(), row[2] == null ? 0 : ((Number) row[2]).longValue()));
            }
        }
        Set<Long> known = all.stream().map(Shop::getGoid).collect(Collectors.toSet());
        Set<Long> orphans = new TreeSet<>(stats.keySet());
        orphans.removeAll(known);

        Shop editing = edit == null ? null : all.stream().filter(s -> s.getGoid().equals(edit)).findFirst().orElse(null);
        if (!model.containsAttribute("form")) {
            model.addAttribute("form", editing != null
                    ? new ShopForm(String.valueOf(editing.getGoid()), editing.getName(), editing.getClientId(), editing.getClientSecret(), true)
                    : new ShopForm(newGoid(known), "", digits(10), randomSecret(), false));
        }
        model.addAttribute("shops", all);
        model.addAttribute("stats", stats);
        model.addAttribute("emptyStats", new ShopStats(0, 0));
        model.addAttribute("orphans", orphans);
        return "admin/shops";
    }

    @PostMapping
    public String save(@RequestParam(required = false) String goid, @RequestParam(required = false) String name,
            @RequestParam(required = false) String clientId, @RequestParam(required = false) String clientSecret,
            @RequestParam(defaultValue = "false") boolean editing, RedirectAttributes ra) {
        ShopForm form = new ShopForm(goid, name, clientId, clientSecret, editing);
        Long parsed = null;
        if (goid != null && !goid.isBlank()) {
            try {
                parsed = Long.parseLong(goid.trim());
            } catch (NumberFormatException e) {
                return fail(ra, form, "Le GoID doit être un nombre (ex. 8123456789).");
            }
        }
        Long target = parsed;
        if (!editing && target != null && shops.list().stream().anyMatch(s -> s.getGoid().equals(target))) {
            return fail(ra, form, "Une boutique utilise déjà le GoID " + parsed + " : modifiez-la plutôt.");
        }
        try {
            SaveResult r = shops.save(new ShopInput(parsed, name, clientId, clientSecret));
            String msg = "Boutique « " + r.shop().getName() + " » " + (r.created() ? "créée" : "modifiée") + ".";
            if (r.secretsAligned() > 0) {
                msg += " Le secret a aussi été appliqué aux " + r.secretsAligned()
                        + " autre(s) boutique(s) du client_id " + r.shop().getClientId() + ".";
            }
            ra.addFlashAttribute("flashSuccess", msg);
            return "redirect:/admin/shops";
        } catch (GopayApiException e) {
            return fail(ra, form, e.getItems().stream().map(GopayApiException.Item::description).collect(Collectors.joining(" ")));
        }
    }

    @PostMapping("/{goid}/delete")
    public String delete(@PathVariable long goid, RedirectAttributes ra) {
        try {
            Shop s = shops.delete(goid);
            ra.addFlashAttribute("flashSuccess", "Boutique « " + s.getName() + " » supprimée. Ses paiements sont conservés.");
        } catch (GopayApiException e) {
            ra.addFlashAttribute("flashError", e.getItems().get(0).description());
        }
        return "redirect:/admin/shops";
    }

    private static String fail(RedirectAttributes ra, ShopForm form, String message) {
        ra.addFlashAttribute("flashError", message);
        ra.addFlashAttribute("form", form);
        return form.editing() && form.goid() != null ? "redirect:/admin/shops?edit=" + form.goid().trim() : "redirect:/admin/shops";
    }

    private static String newGoid(Set<Long> used) {
        String g;
        do {
            g = "8" + digits(9);
        } while (used.contains(Long.parseLong(g)));
        return g;
    }

    private static String digits(int n) {
        StringBuilder sb = new StringBuilder();
        sb.append(1 + RANDOM.nextInt(9));
        while (sb.length() < n) {
            sb.append(RANDOM.nextInt(10));
        }
        return sb.toString();
    }

    private static String randomSecret() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 12; i++) {
            sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }
}
