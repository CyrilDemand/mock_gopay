package fr.mockworldline.web;

import java.time.Instant;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import fr.mockworldline.domain.EventSource;
import fr.mockworldline.domain.HostedCheckoutStatus;
import fr.mockworldline.domain.Payment;
import fr.mockworldline.service.MerchantService;
import fr.mockworldline.service.PaymentService;
import fr.mockworldline.service.PaymentService.CustomerAction;
import fr.mockworldline.service.PaymentService.CustomerResult;
import fr.mockworldline.service.TestCards;

/** Page de paiement hébergée (l'équivalent de la page Worldline vers laquelle redirectUrl envoie le client). */
@Controller
public class CheckoutPageController {

    private final PaymentService payments;
    private final MerchantService merchants;

    public CheckoutPageController(PaymentService payments, MerchantService merchants) {
        this.payments = payments;
        this.merchants = merchants;
    }

    private Payment load(String id) {
        return payments.byHostedCheckoutId(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Session de paiement inconnue : " + id));
    }

    private static boolean open(Payment p) {
        return p.getCheckoutStatus() == HostedCheckoutStatus.IN_PROGRESS
                && (p.getExpiresAt() == null || p.getExpiresAt().isAfter(Instant.now()));
    }

    @GetMapping("/hostedcheckout/{id}")
    public String page(@PathVariable String id, Model model) {
        Payment p = load(id);
        if (p.getCheckoutStatus() == HostedCheckoutStatus.IN_PROGRESS && !open(p)) {
            payments.expire(p.getId());
            p = load(id);
        }
        model.addAttribute("p", p);
        model.addAttribute("merchantName", merchants.merchant(p.getMerchantId()).map(m -> m.getName()).orElse(p.getMerchantId()));
        model.addAttribute("cards", TestCards.CARDS);
        model.addAttribute("returnUrl", PaymentService.returnUrl(p));
        return open(p) ? "checkout/pay" : "checkout/done";
    }

    @PostMapping("/hostedcheckout/{id}/pay")
    public String pay(@PathVariable String id, @RequestParam(required = false) String cardNumber,
            @RequestParam(required = false) String expiry, @RequestParam(required = false) String holder,
            @RequestParam(defaultValue = "true") boolean redirect) {
        return act(id, CustomerAction.PAY, cardNumber, expiry, holder, redirect);
    }

    @PostMapping("/hostedcheckout/{id}/decline")
    public String decline(@PathVariable String id, @RequestParam(required = false) String cardNumber,
            @RequestParam(defaultValue = "true") boolean redirect) {
        return act(id, CustomerAction.DECLINE, cardNumber, null, null, redirect);
    }

    @PostMapping("/hostedcheckout/{id}/cancel")
    public String cancel(@PathVariable String id, @RequestParam(defaultValue = "true") boolean redirect) {
        return act(id, CustomerAction.CANCEL, null, null, null, redirect);
    }

    @PostMapping("/hostedcheckout/{id}/expire")
    public String expire(@PathVariable String id) {
        return act(id, CustomerAction.EXPIRE, null, null, null, false);
    }

    private String act(String id, CustomerAction action, String card, String expiry, String holder, boolean redirect) {
        Payment p = load(id);
        if (!open(p)) {
            return "redirect:/hostedcheckout/" + id;
        }
        CustomerResult r = payments.customerAction(id, action, card, expiry, holder, EventSource.CHECKOUT);
        if (redirect && r.redirectUrl() != null && action != CustomerAction.EXPIRE) {
            return "redirect:" + r.redirectUrl();
        }
        return "redirect:/hostedcheckout/" + id + "/result" + (redirect ? "" : "?closed=true");
    }

    @GetMapping("/hostedcheckout/{id}/result")
    public String result(@PathVariable String id, @RequestParam(defaultValue = "false") boolean closed, Model model) {
        Payment p = load(id);
        model.addAttribute("p", p);
        model.addAttribute("closed", closed);
        model.addAttribute("merchantName", merchants.merchant(p.getMerchantId()).map(m -> m.getName()).orElse(p.getMerchantId()));
        model.addAttribute("returnUrl", PaymentService.returnUrl(p));
        return "checkout/done";
    }

    /** Page « boutique » de démonstration, utilisée comme returnUrl par les paiements créés depuis l'interface. */
    @GetMapping("/mock/return")
    public String demoReturn(@RequestParam(required = false) String hostedCheckoutId, @RequestParam(name = "RETURNMAC", required = false) String mac,
            Model model) {
        Optional<Payment> p = hostedCheckoutId == null ? Optional.empty() : payments.byHostedCheckoutId(hostedCheckoutId);
        model.addAttribute("hostedCheckoutId", hostedCheckoutId);
        model.addAttribute("mac", mac);
        model.addAttribute("p", p.orElse(null));
        model.addAttribute("macOk", p.map(x -> x.getReturnMac().equals(mac)).orElse(false));
        return "return";
    }
}
