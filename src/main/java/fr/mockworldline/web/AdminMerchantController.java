package fr.mockworldline.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import fr.mockworldline.domain.Merchant;
import fr.mockworldline.domain.MerchantGroup;
import fr.mockworldline.service.BaseUrlResolver;
import fr.mockworldline.service.MerchantService;
import fr.mockworldline.service.SettingsService;

/** Page Marchands : groupes de marchands (clés partagées) et PSPID. */
@Controller
public class AdminMerchantController {

    private final MerchantService merchants;
    private final SettingsService settings;
    private final BaseUrlResolver baseUrl;

    public AdminMerchantController(MerchantService merchants, SettingsService settings, BaseUrlResolver baseUrl) {
        this.merchants = merchants;
        this.settings = settings;
        this.baseUrl = baseUrl;
    }

    @GetMapping("/admin/merchants")
    public String page(@RequestParam(required = false) String editMerchant, @RequestParam(required = false) String editGroup, Model model) {
        model.addAttribute("groups", merchants.groups());
        model.addAttribute("merchants", merchants.merchants());
        model.addAttribute("authMode", settings.get().getAuthMode());
        model.addAttribute("base", baseUrl.baseUrl());
        model.addAttribute("m", merchants.merchant(editMerchant).orElseGet(Merchant::new));
        model.addAttribute("g", merchants.group(editGroup).orElseGet(MerchantGroup::new));
        model.addAttribute("editingMerchant", editMerchant != null && merchants.merchantExists(editMerchant));
        model.addAttribute("editingGroup", editGroup != null && merchants.groupExists(editGroup));
        return "admin/merchants";
    }

    @PostMapping("/admin/merchants")
    public String saveMerchant(@RequestParam String pspid, @RequestParam(required = false) String name,
            @RequestParam(required = false) String groupId, @RequestParam(required = false) String apiKeyId,
            @RequestParam(required = false) String apiSecret, @RequestParam(required = false) String webhookKeyId,
            @RequestParam(required = false) String webhookSecret, @RequestParam(required = false) String webhookUrls,
            RedirectAttributes flash) {
        String id = MerchantService.blankToNull(pspid);
        if (id == null || !id.matches("[A-Za-z0-9_.-]+")) {
            flash.addFlashAttribute("flashError", "PSPID invalide (lettres, chiffres, . _ - uniquement)");
            return "redirect:/admin/merchants";
        }
        Merchant m = merchants.merchant(id).orElseGet(() -> {
            Merchant n = new Merchant();
            n.setPspid(id);
            return n;
        });
        m.setName(MerchantService.blankToNull(name));
        m.setGroupId(MerchantService.blankToNull(groupId));
        m.setApiKeyId(MerchantService.blankToNull(apiKeyId));
        m.setApiSecret(MerchantService.blankToNull(apiSecret));
        m.setWebhookKeyId(MerchantService.blankToNull(webhookKeyId));
        m.setWebhookSecret(MerchantService.blankToNull(webhookSecret));
        m.setWebhookUrls(MerchantService.joinUrls(MerchantService.splitUrls(webhookUrls)));
        m.setAutoCreated(false);
        try {
            merchants.saveMerchant(m);
            flash.addFlashAttribute("flashSuccess", "PSPID " + id + " enregistré");
        } catch (IllegalArgumentException e) {
            flash.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/admin/merchants";
    }

    @PostMapping("/admin/merchants/{pspid}/delete")
    public String deleteMerchant(@PathVariable String pspid, RedirectAttributes flash) {
        merchants.deleteMerchant(pspid);
        flash.addFlashAttribute("flashSuccess", "PSPID " + pspid + " supprimé");
        return "redirect:/admin/merchants";
    }

    @PostMapping("/admin/groups")
    public String saveGroup(@RequestParam String id, @RequestParam(required = false) String name,
            @RequestParam(required = false) String apiKeyId, @RequestParam(required = false) String apiSecret,
            @RequestParam(required = false) String webhookKeyId, @RequestParam(required = false) String webhookSecret,
            @RequestParam(required = false) String webhookUrls, RedirectAttributes flash) {
        String gid = MerchantService.blankToNull(id);
        if (gid == null) {
            flash.addFlashAttribute("flashError", "Identifiant de groupe obligatoire");
            return "redirect:/admin/merchants";
        }
        MerchantGroup g = merchants.group(gid).orElseGet(() -> {
            MerchantGroup n = new MerchantGroup();
            n.setId(gid);
            return n;
        });
        g.setName(MerchantService.blankToNull(name));
        g.setApiKeyId(MerchantService.blankToNull(apiKeyId));
        g.setApiSecret(MerchantService.blankToNull(apiSecret));
        g.setWebhookKeyId(MerchantService.blankToNull(webhookKeyId));
        g.setWebhookSecret(MerchantService.blankToNull(webhookSecret));
        g.setWebhookUrls(MerchantService.joinUrls(MerchantService.splitUrls(webhookUrls)));
        merchants.saveGroup(g);
        flash.addFlashAttribute("flashSuccess", "Groupe " + gid + " enregistré");
        return "redirect:/admin/merchants";
    }

    @PostMapping("/admin/groups/{id}/delete")
    public String deleteGroup(@PathVariable String id, RedirectAttributes flash) {
        merchants.deleteGroup(id);
        flash.addFlashAttribute("flashSuccess", "Groupe " + id + " supprimé (ses PSPID n'ont plus de groupe)");
        return "redirect:/admin/merchants";
    }

    @PostMapping("/admin/merchants/reset")
    public String reset(RedirectAttributes flash) {
        merchants.resetToConfiguration();
        flash.addFlashAttribute("flashSuccess", "Marchands et groupes remis comme dans application.yml");
        return "redirect:/admin/merchants";
    }
}
