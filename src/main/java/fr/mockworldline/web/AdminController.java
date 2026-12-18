package fr.mockworldline.web;

import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import fr.mockworldline.api.WorldlineApiException;
import fr.mockworldline.api.dto.WorldlineModels.AmountOfMoney;
import fr.mockworldline.api.dto.WorldlineModels.CardPaymentMethodSpecificInput;
import fr.mockworldline.api.dto.WorldlineModels.CreateHostedCheckoutRequest;
import fr.mockworldline.api.dto.WorldlineModels.Feedbacks;
import fr.mockworldline.api.dto.WorldlineModels.HostedCheckoutSpecificInput;
import fr.mockworldline.api.dto.WorldlineModels.Order;
import fr.mockworldline.api.dto.WorldlineModels.OrderReferences;
import fr.mockworldline.domain.ApiOperation;
import fr.mockworldline.domain.AuthMode;
import fr.mockworldline.domain.CaptureMode;
import fr.mockworldline.domain.DeliveryStatus;
import fr.mockworldline.domain.EventSource;
import fr.mockworldline.domain.FaultMode;
import fr.mockworldline.domain.HostedCheckoutStatus;
import fr.mockworldline.domain.Payment;
import fr.mockworldline.domain.RefundMode;
import fr.mockworldline.domain.Scenario;
import fr.mockworldline.domain.WebhookMode;
import fr.mockworldline.repo.OperationRepository;
import fr.mockworldline.repo.PaymentEventRepository;
import fr.mockworldline.repo.PaymentRepository;
import fr.mockworldline.repo.WebhookDeliveryRepository;
import fr.mockworldline.service.ApiCallJournal;
import fr.mockworldline.service.BaseUrlResolver;
import fr.mockworldline.service.EchoStore;
import fr.mockworldline.service.FaultService;
import fr.mockworldline.service.MerchantService;
import fr.mockworldline.service.MockDataService;
import fr.mockworldline.service.MockSettings;
import fr.mockworldline.service.PaymentService;
import fr.mockworldline.service.PaymentService.CustomerAction;
import fr.mockworldline.service.SettingsService;
import fr.mockworldline.service.WebhookService;

/** Interface d'administration : tableau de bord, paiements, webhooks, appels API, réglages et pannes. */
@Controller
public class AdminController {

    private final PaymentService paymentService;
    private final PaymentRepository payments;
    private final OperationRepository operations;
    private final WebhookDeliveryRepository deliveries;
    private final PaymentEventRepository events;
    private final WebhookService webhooks;
    private final MerchantService merchants;
    private final SettingsService settings;
    private final FaultService faults;
    private final EchoStore echo;
    private final ApiCallJournal journal;
    private final MockDataService data;
    private final BaseUrlResolver baseUrl;

    public AdminController(PaymentService paymentService, PaymentRepository payments, OperationRepository operations,
            WebhookDeliveryRepository deliveries, PaymentEventRepository events, WebhookService webhooks, MerchantService merchants,
            SettingsService settings, FaultService faults, EchoStore echo, ApiCallJournal journal, MockDataService data,
            BaseUrlResolver baseUrl) {
        this.paymentService = paymentService;
        this.payments = payments;
        this.operations = operations;
        this.deliveries = deliveries;
        this.events = events;
        this.webhooks = webhooks;
        this.merchants = merchants;
        this.settings = settings;
        this.faults = faults;
        this.echo = echo;
        this.journal = journal;
        this.data = data;
        this.baseUrl = baseUrl;
    }

    // ------------------------------------------------------------------ tableau de bord

    @GetMapping("/")
    public String dashboard(Model model) {
        List<Payment> recent = payments.search(null, null, PageRequest.of(0, 10));
        model.addAttribute("recent", recent);
        model.addAttribute("paymentCount", payments.count());
        model.addAttribute("pendingWebhooks", deliveries.countByStatus(DeliveryStatus.PENDING) + deliveries.countByStatus(DeliveryStatus.RETRYING));
        model.addAttribute("abandonedWebhooks", deliveries.countByStatus(DeliveryStatus.ABANDONED));
        model.addAttribute("deliveredWebhooks", deliveries.countByStatus(DeliveryStatus.DELIVERED));
        model.addAttribute("merchants", merchants.merchants());
        model.addAttribute("s", settings.get());
        model.addAttribute("scenarios", Scenario.values());
        model.addAttribute("webhookModes", WebhookMode.values());
        model.addAttribute("echoUrl", baseUrl.baseUrl() + "/mock/echo/webhook");
        model.addAttribute("base", baseUrl.baseUrl());
        model.addAttribute("activeFaults", faults.all().values().stream().filter(FaultService.Fault::isActive).count());
        return "dashboard";
    }

    @PostMapping("/admin/quick-payment")
    public String quickPayment(@RequestParam String merchantId, @RequestParam String amount, @RequestParam(defaultValue = "EUR") String currency,
            @RequestParam(required = false) String merchantReference, @RequestParam(defaultValue = "SALE") String authorizationMode,
            @RequestParam(defaultValue = "MANUAL") Scenario scenario, @RequestParam(defaultValue = "NORMAL") WebhookMode webhookMode,
            @RequestParam(required = false) String webhookUrl, @RequestParam(defaultValue = "true") boolean openCheckout,
            RedirectAttributes flash) {
        try {
            String params = "mock_scenario=" + scenario.name() + ";mock_webhooks=" + webhookMode.name();
            String ref = merchantReference == null || merchantReference.isBlank() ? "TEST-" + System.currentTimeMillis() % 1_000_000 : merchantReference.trim();
            CreateHostedCheckoutRequest req = new CreateHostedCheckoutRequest(
                    new Order(new AmountOfMoney(Amounts.toCents(amount), currency), new OrderReferences(ref, params, null), null),
                    new HostedCheckoutSpecificInput(baseUrl.baseUrl() + "/mock/return", "fr_FR", null, null, null, null),
                    new CardPaymentMethodSpecificInput(authorizationMode),
                    webhookUrl == null || webhookUrl.isBlank() ? null : new Feedbacks(List.of(webhookUrl.trim()), null));
            merchants.ensureMerchant(merchantId);
            Payment p = paymentService.createHostedCheckout(merchantId, req);
            return openCheckout ? "redirect:/hostedcheckout/" + p.getHostedCheckoutId() : "redirect:/admin/payments/" + p.getId();
        } catch (WorldlineApiException | IllegalArgumentException | ArithmeticException e) {
            flash.addFlashAttribute("flashError", "Création impossible : " + e.getMessage());
            return "redirect:/";
        }
    }

    // ------------------------------------------------------------------ paiements

    @GetMapping("/admin/payments")
    public String payments(@RequestParam(required = false) String merchantId, @RequestParam(required = false) String q, Model model) {
        List<Payment> list = payments.search(MerchantService.blankToNull(merchantId), MerchantService.blankToNull(q), PageRequest.of(0, 300));
        model.addAttribute("payments", list);
        model.addAttribute("merchants", merchants.merchants());
        model.addAttribute("merchantId", merchantId);
        model.addAttribute("q", q);
        model.addAttribute("duplicateRefs", payments.duplicatedReferences());
        return "admin/payments";
    }

    @GetMapping("/admin/payments/{id}")
    public String payment(@PathVariable long id, Model model, RedirectAttributes flash) {
        Payment p = payments.findById(id).orElse(null);
        if (p == null) {
            flash.addFlashAttribute("flashError", "Paiement inconnu : " + id);
            return "redirect:/admin/payments";
        }
        model.addAttribute("p", p);
        model.addAttribute("operations", operations.findByPaymentIdOrderBySeqAsc(id));
        model.addAttribute("webhooks", deliveries.findByPaymentIdOrderByCreatedAtAscIdAsc(id));
        model.addAttribute("events", events.findByPaymentIdOrderByAtAscIdAsc(id));
        model.addAttribute("returnUrl", PaymentService.returnUrl(p));
        model.addAttribute("webhookUrls", webhooks.urlsFor(p));
        model.addAttribute("webhookMode", webhooks.modeOf(p));
        model.addAttribute("webhookModes", WebhookMode.values());
        model.addAttribute("open", p.getCheckoutStatus() == HostedCheckoutStatus.IN_PROGRESS);
        return "admin/payment";
    }

    @PostMapping("/admin/payments/{id}/customer")
    public String customer(@PathVariable long id, @RequestParam CustomerAction action, @RequestParam(required = false) String cardNumber,
            RedirectAttributes flash) {
        return run(id, flash, "Action client " + action.name() + " effectuée", () -> paymentService.customerAction(
                payments.findById(id).orElseThrow().getHostedCheckoutId(), action, cardNumber, null, null, EventSource.ADMIN));
    }

    @PostMapping("/admin/payments/{id}/capture")
    public String capture(@PathVariable long id, @RequestParam(required = false) String amount,
            @RequestParam(defaultValue = "false") boolean isFinal, RedirectAttributes flash) {
        return run(id, flash, "Capture demandée", () -> {
            Payment p = payments.findById(id).orElseThrow();
            paymentService.capture(p.getMerchantId(), p.getCurrentId(), Amounts.toCents(amount), isFinal ? Boolean.TRUE : null, null, EventSource.ADMIN);
        });
    }

    @PostMapping("/admin/payments/{id}/cancel")
    public String cancel(@PathVariable long id, RedirectAttributes flash) {
        return run(id, flash, "Autorisation annulée", () -> {
            Payment p = payments.findById(id).orElseThrow();
            paymentService.cancel(p.getMerchantId(), p.getCurrentId(), null, EventSource.ADMIN);
        });
    }

    @PostMapping("/admin/payments/{id}/refund")
    public String refund(@PathVariable long id, @RequestParam(required = false) String amount, RedirectAttributes flash) {
        return run(id, flash, "Remboursement demandé", () -> {
            Payment p = payments.findById(id).orElseThrow();
            paymentService.refund(p.getMerchantId(), p.getCurrentId(), Amounts.toCents(amount), null, null, EventSource.ADMIN);
        });
    }

    @PostMapping("/admin/payments/{id}/settle")
    public String settle(@PathVariable long id, RedirectAttributes flash) {
        return run(id, flash, "Opérations en attente finalisées", () -> paymentService.settleAll(id, EventSource.ADMIN));
    }

    @PostMapping("/admin/payments/{id}/webhook")
    public String sendWebhook(@PathVariable long id, @RequestParam(required = false) WebhookMode mode,
            @RequestParam(required = false) String url, RedirectAttributes flash) {
        return run(id, flash, "Webhook de l'état actuel programmé", () -> paymentService.emitCurrentState(id, mode, url));
    }

    private String run(long id, RedirectAttributes flash, String ok, Runnable action) {
        try {
            action.run();
            flash.addFlashAttribute("flashSuccess", ok);
        } catch (WorldlineApiException e) {
            flash.addFlashAttribute("flashError", e.getMessage());
        } catch (RuntimeException e) {
            flash.addFlashAttribute("flashError", e.getMessage() == null ? e.toString() : e.getMessage());
        }
        return "redirect:/admin/payments/" + id;
    }

    // ------------------------------------------------------------------ webhooks

    @GetMapping("/admin/webhooks")
    public String webhookList(@RequestParam(required = false) DeliveryStatus status, Model model) {
        model.addAttribute("deliveries", deliveries.search(status, null, PageRequest.of(0, 300)));
        model.addAttribute("statuses", DeliveryStatus.values());
        model.addAttribute("status", status);
        model.addAttribute("echo", echo.list());
        model.addAttribute("echoUrl", baseUrl.baseUrl() + "/mock/echo/webhook");
        return "admin/webhooks";
    }

    @PostMapping("/admin/webhooks/{id}/resend")
    public String resend(@PathVariable long id, @RequestParam(required = false) String url, RedirectAttributes flash) {
        boolean ok = webhooks.resend(id, url).isPresent();
        flash.addFlashAttribute(ok ? "flashSuccess" : "flashError", ok ? "Webhook renvoyé (même évènement, même id)" : "Livraison inconnue");
        return "redirect:/admin/webhooks";
    }

    @PostMapping("/admin/webhooks/retry-now")
    public String retryNow(RedirectAttributes flash) {
        flash.addFlashAttribute("flashSuccess", webhooks.retryAllNow() + " webhook(s) relancé(s)");
        return "redirect:/admin/webhooks";
    }

    @PostMapping("/admin/webhooks/echo/clear")
    public String clearEcho(RedirectAttributes flash) {
        echo.clear();
        flash.addFlashAttribute("flashSuccess", "Récepteur de test vidé");
        return "redirect:/admin/webhooks";
    }

    // ------------------------------------------------------------------ appels API

    @GetMapping("/admin/api-calls")
    public String apiCalls(@RequestParam(required = false) Long id, Model model) {
        model.addAttribute("calls", journal.list());
        model.addAttribute("selected", id == null ? null : journal.get(id));
        return "admin/api-calls";
    }

    // ------------------------------------------------------------------ réglages et pannes

    @GetMapping("/admin/settings")
    public String settingsPage(Model model) {
        model.addAttribute("s", settings.get());
        model.addAttribute("authModes", AuthMode.values());
        model.addAttribute("scenarios", Scenario.values());
        model.addAttribute("captureModes", CaptureMode.values());
        model.addAttribute("refundModes", RefundMode.values());
        model.addAttribute("webhookModes", WebhookMode.values());
        model.addAttribute("faults", faults.all());
        model.addAttribute("faultModes", FaultMode.values());
        model.addAttribute("echoUrl", baseUrl.baseUrl() + "/mock/echo/webhook");
        return "admin/settings";
    }

    @PostMapping("/admin/settings")
    public String saveSettings(@ModelAttribute MockSettings form, RedirectAttributes flash) {
        try {
            if (form.getForcedWebhookUrl() == null) {
                form.setForcedWebhookUrl("");
            }
            settings.update(form);
            flash.addFlashAttribute("flashSuccess", "Réglages enregistrés");
        } catch (RuntimeException e) {
            flash.addFlashAttribute("flashError", "Réglages invalides : " + e.getMessage());
        }
        return "redirect:/admin/settings";
    }

    @PostMapping("/admin/settings/reset")
    public String resetSettings(RedirectAttributes flash) {
        settings.reset();
        flash.addFlashAttribute("flashSuccess", "Réglages remis aux valeurs de application.yml");
        return "redirect:/admin/settings";
    }

    @PostMapping("/admin/faults")
    public String saveFault(@RequestParam ApiOperation operation, @RequestParam FaultMode mode, @RequestParam(defaultValue = "0") long latencyMs,
            @RequestParam(defaultValue = "1") int remaining, @RequestParam(defaultValue = "500") int httpStatus, RedirectAttributes flash) {
        faults.set(operation, new FaultService.Fault(mode, latencyMs, remaining, httpStatus));
        flash.addFlashAttribute("flashSuccess", "Panne enregistrée sur " + operation.getLabel());
        return "redirect:/admin/settings#pannes";
    }

    @PostMapping("/admin/faults/reset")
    public String resetFaults(RedirectAttributes flash) {
        faults.reset();
        flash.addFlashAttribute("flashSuccess", "Pannes supprimées");
        return "redirect:/admin/settings#pannes";
    }

    @PostMapping("/admin/data/clear")
    public String clearData(RedirectAttributes flash) {
        data.clearData();
        flash.addFlashAttribute("flashSuccess", "Paiements, webhooks et historiques effacés");
        return "redirect:/";
    }
}
