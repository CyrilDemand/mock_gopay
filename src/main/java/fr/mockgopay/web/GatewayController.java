package fr.mockgopay.web;

import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriComponentsBuilder;

import fr.mockgopay.domain.EventSource;
import fr.mockgopay.domain.Payment;
import fr.mockgopay.domain.SubStates;
import fr.mockgopay.service.Instruments;
import fr.mockgopay.service.MockQueries;
import fr.mockgopay.service.PaymentMapper;
import fr.mockgopay.service.PaymentService;
import fr.mockgopay.service.PaymentService.CardData;

/** Passerelle de paiement simulée : la page vers laquelle gw_url redirige le payeur. */
@Controller
@RequestMapping("/gw/v3/{token}")
public class GatewayController {

    private static final EventSource SRC = EventSource.GATEWAY;

    private final PaymentService service;
    private final MockQueries queries;
    private final PaymentMapper mapper;

    public GatewayController(PaymentService service, MockQueries queries, PaymentMapper mapper) {
        this.service = service;
        this.queries = queries;
        this.mapper = mapper;
    }

    @GetMapping
    public String page(@PathVariable String token, Model model) {
        Payment p = load(token);
        List<String> allowed = new ArrayList<>();
        if (p.getAllowedInstruments() != null && !p.getAllowedInstruments().isBlank()) {
            allowed.addAll(List.of(p.getAllowedInstruments().split(",")));
        } else {
            allowed.addAll(List.of("PAYMENT_CARD", "BANK_ACCOUNT"));
        }
        String selected = p.getPaymentInstrument() != null && allowed.contains(p.getPaymentInstrument()) ? p.getPaymentInstrument()
                : p.getDefaultInstrument() != null && allowed.contains(p.getDefaultInstrument()) ? p.getDefaultInstrument() : allowed.getFirst();
        model.addAttribute("p", p);
        model.addAttribute("token", token);
        model.addAttribute("allowed", allowed);
        model.addAttribute("selected", selected);
        model.addAttribute("instruments", Instruments.ALL);
        model.addAttribute("declines", SubStates.DECLINES);
        model.addAttribute("items", mapper.items(p));
        model.addAttribute("declined", p.getSubState() != null && SubStates.DECLINES.containsKey(p.getSubState()));
        return "gateway/pay";
    }

    @PostMapping("/pay")
    public String pay(@PathVariable String token, @RequestParam(required = false) String instrument,
            @RequestParam(required = false) String cardNumber, @RequestParam(required = false) String cardExpiration,
            @RequestParam(required = false) String cvv, @RequestParam(required = false) String swift,
            @RequestParam(defaultValue = "true") boolean redirect, RedirectAttributes ra) {
        return act(token, redirect, ra, p -> service.payerPays(p, instrument, new CardData(cardNumber, cardExpiration, cvv), swift, SRC));
    }

    @PostMapping("/decline")
    public String decline(@PathVariable String token, @RequestParam(required = false) String instrument,
            @RequestParam(required = false) String subState, RedirectAttributes ra) {
        try {
            boolean ok = queries.onToken(token, p -> service.payerDeclined(p, instrument, subState, SRC));
            if (ok) {
                ra.addFlashAttribute("flashError", "Paiement refusé par la banque : " + SubStates.label(subState)
                        + ". Le payeur peut réessayer avec un autre moyen de paiement.");
            }
        } catch (ObjectOptimisticLockingFailureException e) {
            ra.addFlashAttribute("flashError", "Le paiement a été modifié entre-temps.");
        }
        return "redirect:/gw/v3/" + token;
    }

    @PostMapping("/bank-pending")
    public String bankPending(@PathVariable String token, @RequestParam(required = false) String swift,
            @RequestParam(defaultValue = "true") boolean redirect, RedirectAttributes ra) {
        return act(token, redirect, ra, p -> service.payerBankTransferPending(p, swift, SRC));
    }

    @PostMapping("/cancel")
    public String cancel(@PathVariable String token, @RequestParam(defaultValue = "true") boolean redirect, RedirectAttributes ra) {
        return act(token, redirect, ra, p -> service.payerCancels(p, SRC));
    }

    @PostMapping("/timeout")
    public String timeout(@PathVariable String token, @RequestParam(defaultValue = "true") boolean redirect, RedirectAttributes ra) {
        return act(token, redirect, ra, p -> service.expire(p, SRC, "Le payeur a laissé expirer la page de paiement"));
    }

    /** Retour vers la boutique, comme GoPay : return_url?id={id}. */
    @GetMapping("/return")
    public String backToShop(@PathVariable String token) {
        Payment p = load(token);
        if (p.getReturnUrl() == null) {
            return "redirect:/gw/v3/" + token;
        }
        return "redirect:" + UriComponentsBuilder.fromUriString(p.getReturnUrl()).queryParam("id", p.getId()).build().toUriString();
    }

    @GetMapping("/closed")
    public String closed(@PathVariable String token, Model model) {
        model.addAttribute("p", load(token));
        model.addAttribute("token", token);
        return "gateway/closed";
    }

    private String act(String token, boolean redirect, RedirectAttributes ra, java.util.function.Function<Payment, Boolean> action) {
        boolean ok;
        try {
            ok = queries.onToken(token, action);
        } catch (ObjectOptimisticLockingFailureException e) {
            ok = false;
        }
        if (!ok) {
            ra.addFlashAttribute("flashWarning", "Ce paiement a déjà été traité : aucune nouvelle opération n'a été effectuée "
                    + "(double clic, second onglet ou retour arrière du navigateur).");
            return "redirect:/gw/v3/" + token;
        }
        return redirect ? "redirect:/gw/v3/" + token + "/return" : "redirect:/gw/v3/" + token + "/closed";
    }

    private Payment load(String token) {
        return service.findByToken(token)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Paiement introuvable"));
    }
}
