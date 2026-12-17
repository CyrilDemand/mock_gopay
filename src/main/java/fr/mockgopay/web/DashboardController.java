package fr.mockgopay.web;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import fr.mockgopay.api.GopayApiException;
import fr.mockgopay.api.dto.GopayModels.AdditionalParam;
import fr.mockgopay.api.dto.GopayModels.Callback;
import fr.mockgopay.api.dto.GopayModels.Contact;
import fr.mockgopay.api.dto.GopayModels.CreatePaymentRequest;
import fr.mockgopay.api.dto.GopayModels.Item;
import fr.mockgopay.api.dto.GopayModels.Payer;
import fr.mockgopay.api.dto.GopayModels.Recurrence;
import fr.mockgopay.api.dto.GopayModels.Target;
import fr.mockgopay.auth.AuthContext;
import fr.mockgopay.auth.TokenService;
import fr.mockgopay.domain.DeliveryStatus;
import fr.mockgopay.domain.EventSource;
import fr.mockgopay.domain.NotificationMode;
import fr.mockgopay.domain.Payment;
import fr.mockgopay.domain.PaymentState;
import fr.mockgopay.domain.Scenario;
import fr.mockgopay.domain.Shop;
import fr.mockgopay.repo.NotificationDeliveryRepository;
import fr.mockgopay.repo.PaymentRepository;
import fr.mockgopay.repo.RefundRepository;
import fr.mockgopay.service.BaseUrlResolver;
import fr.mockgopay.service.PaymentService;
import fr.mockgopay.service.SettingsService;
import fr.mockgopay.service.ShopService;

@Controller
public class DashboardController {

    private final PaymentRepository payments;
    private final NotificationDeliveryRepository deliveries;
    private final RefundRepository refunds;
    private final PaymentService service;
    private final SettingsService settings;
    private final TokenService tokens;
    private final BaseUrlResolver baseUrl;
    private final ShopService shops;

    public DashboardController(PaymentRepository payments, NotificationDeliveryRepository deliveries, RefundRepository refunds,
            PaymentService service, SettingsService settings, TokenService tokens, BaseUrlResolver baseUrl, ShopService shops) {
        this.payments = payments;
        this.deliveries = deliveries;
        this.refunds = refunds;
        this.service = service;
        this.settings = settings;
        this.tokens = tokens;
        this.baseUrl = baseUrl;
        this.shops = shops;
    }

    @GetMapping("/")
    public String dashboard(Model model) {
        Map<PaymentState, Long> byState = new EnumMap<>(PaymentState.class);
        for (PaymentState s : PaymentState.values()) {
            byState.put(s, payments.countByState(s));
        }
        model.addAttribute("byState", byState);
        model.addAttribute("paidCount", byState.get(PaymentState.PAID));
        model.addAttribute("total", payments.count());
        model.addAttribute("duplicateOrders", payments.findDuplicatedOrderNumbers().size());
        model.addAttribute("duplicateRefunds", refunds.countByPossibleDuplicateTrue());
        model.addAttribute("delivered", deliveries.countByStatus(DeliveryStatus.DELIVERED));
        model.addAttribute("retrying", deliveries.countByStatus(DeliveryStatus.RETRYING) + deliveries.countByStatus(DeliveryStatus.PENDING));
        model.addAttribute("abandoned", deliveries.countByStatus(DeliveryStatus.ABANDONED));
        model.addAttribute("skipped", deliveries.countByStatus(DeliveryStatus.SKIPPED));
        model.addAttribute("recentPayments", payments.search(null, null, null, PageRequest.of(0, 8)));
        model.addAttribute("recentDeliveries", deliveries.search(null, null, PageRequest.of(0, 8)));
        model.addAttribute("settings", settings.get());
        model.addAttribute("activeTokens", tokens.activeTokens());
        model.addAttribute("baseUrl", baseUrl.baseUrl());
        model.addAttribute("shops", shops.list());
        model.addAttribute("scenarios", Scenario.values());
        model.addAttribute("notificationModes", NotificationMode.values());
        model.addAttribute("defaultOrderNumber", "CMD-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
        return "dashboard";
    }

    /** Création d'un paiement de démonstration depuis l'interface. */
    @PostMapping("/admin/quick-payment")
    public String quickPayment(@RequestParam String amount, @RequestParam String currency, @RequestParam String orderNumber,
            @RequestParam(required = false) String description, @RequestParam Scenario scenario,
            @RequestParam NotificationMode notificationMode, @RequestParam(required = false) String notificationUrl,
            @RequestParam(required = false) String returnUrl, @RequestParam(required = false) Long goid,
            @RequestParam(defaultValue = "false") boolean preauthorization,
            @RequestParam(defaultValue = "false") boolean recurrence, @RequestParam(defaultValue = "false") boolean openGateway,
            RedirectAttributes ra) {
        long cents;
        try {
            cents = new BigDecimal(amount.replace(',', '.').trim()).movePointRight(2).longValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            ra.addFlashAttribute("flashError", "Montant invalide : " + amount);
            return "redirect:/";
        }
        String base = baseUrl.baseUrl();
        List<AdditionalParam> params = new ArrayList<>();
        params.add(new AdditionalParam("mock_scenario", scenario.name()));
        params.add(new AdditionalParam("mock_notification", notificationMode.name()));
        if (goid == null) {
            List<Shop> all = shops.list();
            if (all.isEmpty()) {
                ra.addFlashAttribute("flashError", "Aucune boutique : créez-en une dans la page Boutiques.");
                return "redirect:/admin/shops";
            }
            goid = all.get(0).getGoid();
        }
        CreatePaymentRequest req = new CreatePaymentRequest(
                new Payer(List.of("PAYMENT_CARD", "BANK_ACCOUNT", "GPAY", "APPLE_PAY"), "PAYMENT_CARD", null, null,
                        new Contact("Marianne", "Dupont", "marianne.dupont@example.org", "+33100000000", "Paris",
                                "1 rue de la Paix", "75001", "FRA"), null, null),
                new Target("ACCOUNT", goid), cents, currency, orderNumber,
                description == null || description.isBlank() ? "Paiement de démonstration" : description,
                List.of(new Item("ITEM", description == null || description.isBlank() ? "Article de démonstration" : description, cents, 1, "20", null, null)),
                preauthorization,
                recurrence ? new Recurrence("ON_DEMAND", null, LocalDateTime.now().plusYears(2).toLocalDate().toString(), null) : null,
                params,
                new Callback(returnUrl == null || returnUrl.isBlank() ? base + "/mock/return" : returnUrl.trim(),
                        notificationUrl == null || notificationUrl.isBlank() ? null : notificationUrl.trim()),
                "FR");
        try {
            Payment p = service.create(req, AuthContext.INTERNAL, EventSource.ADMIN);
            if (openGateway) {
                return "redirect:/gw/v3/" + p.getGwToken();
            }
            ra.addFlashAttribute("flashSuccess", "Paiement " + p.getId() + " créé.");
            return "redirect:/admin/payments/" + p.getId();
        } catch (GopayApiException e) {
            ra.addFlashAttribute("flashError", e.getMessage());
            return "redirect:/";
        }
    }

    /** Page de retour « boutique » de démonstration (return_url par défaut des paiements créés depuis l'interface). */
    @GetMapping("/mock/return")
    public String demoReturn(@RequestParam(required = false) Long id, Model model) {
        model.addAttribute("paymentId", id);
        model.addAttribute("payment", id == null ? null : payments.findById(id).orElse(null));
        return "return";
    }
}
