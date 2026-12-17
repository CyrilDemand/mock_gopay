package fr.mockgopay.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import fr.mockgopay.auth.TokenService;
import fr.mockgopay.domain.ApiOperation;
import fr.mockgopay.domain.FaultMode;
import fr.mockgopay.domain.NotificationMode;
import fr.mockgopay.domain.RefundResult;
import fr.mockgopay.domain.Scenario;
import fr.mockgopay.service.EchoStore;
import fr.mockgopay.service.FaultService;
import fr.mockgopay.service.MockSettings;
import fr.mockgopay.service.PaymentService;
import fr.mockgopay.service.SettingsService;

@Controller
@RequestMapping("/admin/settings")
public class AdminSettingsController {

    private final SettingsService settings;
    private final FaultService faults;
    private final TokenService tokens;
    private final PaymentService payments;
    private final EchoStore echo;

    public AdminSettingsController(SettingsService settings, FaultService faults, TokenService tokens, PaymentService payments, EchoStore echo) {
        this.settings = settings;
        this.faults = faults;
        this.tokens = tokens;
        this.payments = payments;
        this.echo = echo;
    }

    @GetMapping
    public String page(Model model) {
        model.addAttribute("s", settings.get());
        java.util.Map<String, FaultService.Fault> byName = new java.util.LinkedHashMap<>();
        faults.all().forEach((op, f) -> byName.put(op.name(), f));
        model.addAttribute("faults", byName);
        model.addAttribute("scenarios", Scenario.values());
        model.addAttribute("notificationModes", NotificationMode.values());
        model.addAttribute("refundModes", RefundResult.values());
        model.addAttribute("faultModes", FaultMode.values());
        model.addAttribute("operations", ApiOperation.values());
        model.addAttribute("activeTokens", tokens.activeTokens());
        return "admin/settings";
    }

    @PostMapping
    public String save(@ModelAttribute MockSettings form, @RequestParam(defaultValue = "false") boolean rejectDuplicateOrderNumberChecked,
            @RequestParam(defaultValue = "false") boolean notifyPaymentMethodChosenChecked,
            @RequestParam(defaultValue = "false") boolean strictAuthChecked, RedirectAttributes ra) {
        form.setRejectDuplicateOrderNumber(rejectDuplicateOrderNumberChecked);
        form.setNotifyPaymentMethodChosen(notifyPaymentMethodChosenChecked);
        form.setStrictAuth(strictAuthChecked);
        settings.update(form);
        ra.addFlashAttribute("flashSuccess", "Paramètres enregistrés (effet immédiat).");
        return "redirect:/admin/settings";
    }

    @PostMapping("/reset")
    public String reset(RedirectAttributes ra) {
        settings.reset();
        ra.addFlashAttribute("flashSuccess", "Paramètres réinitialisés depuis application.yml.");
        return "redirect:/admin/settings";
    }

    @PostMapping("/faults")
    public String fault(@RequestParam ApiOperation operation, @RequestParam FaultMode mode, @RequestParam(defaultValue = "0") long latencyMs,
            @RequestParam(defaultValue = "1") int remaining, @RequestParam(defaultValue = "500") int httpStatus, RedirectAttributes ra) {
        faults.set(operation, new FaultService.Fault(mode, latencyMs, remaining, httpStatus));
        ra.addFlashAttribute("flashSuccess", "Panne configurée sur " + operation.getEndpoint() + ".");
        return "redirect:/admin/settings#pannes";
    }

    @PostMapping("/faults/reset")
    public String resetFaults(RedirectAttributes ra) {
        faults.reset();
        ra.addFlashAttribute("flashSuccess", "Toutes les pannes ont été supprimées.");
        return "redirect:/admin/settings#pannes";
    }

    @PostMapping("/tokens/revoke")
    public String revoke(RedirectAttributes ra) {
        ra.addFlashAttribute("flashSuccess", tokens.revokeAll() + " jeton(s) révoqué(s).");
        return "redirect:/admin/settings#outils";
    }

    @PostMapping("/data/reset")
    public String resetData(RedirectAttributes ra) {
        payments.deleteAll();
        echo.clear();
        ra.addFlashAttribute("flashSuccess", "Toutes les données ont été effacées.");
        return "redirect:/admin/settings#outils";
    }
}
