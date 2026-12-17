package fr.mockgopay.web;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import fr.mockgopay.api.GopayApiException;
import fr.mockgopay.auth.AuthContext;
import fr.mockgopay.domain.EventSource;
import fr.mockgopay.domain.Payment;
import fr.mockgopay.domain.PaymentState;
import fr.mockgopay.domain.Refund;
import fr.mockgopay.domain.SubStates;
import fr.mockgopay.mockapi.MockApiModels.PayerAction;
import fr.mockgopay.mockapi.MockApiModels.PayerActionRequest;
import fr.mockgopay.repo.NotificationDeliveryRepository;
import fr.mockgopay.repo.PaymentEventRepository;
import fr.mockgopay.repo.PaymentRepository;
import fr.mockgopay.service.BaseUrlResolver;
import fr.mockgopay.service.Instruments;
import fr.mockgopay.service.MockQueries;
import fr.mockgopay.service.NotificationService;
import fr.mockgopay.service.PaymentMapper;
import fr.mockgopay.service.PaymentService;
import fr.mockgopay.service.ShopService;

@Controller
@RequestMapping("/admin/payments")
public class AdminPaymentController {

    private final PaymentRepository payments;
    private final PaymentEventRepository events;
    private final NotificationDeliveryRepository deliveries;
    private final PaymentService service;
    private final NotificationService notifications;
    private final MockQueries queries;
    private final PaymentMapper mapper;
    private final BaseUrlResolver baseUrl;
    private final ShopService shops;

    public AdminPaymentController(PaymentRepository payments, PaymentEventRepository events, NotificationDeliveryRepository deliveries,
            PaymentService service, NotificationService notifications, MockQueries queries, PaymentMapper mapper, BaseUrlResolver baseUrl,
            ShopService shops) {
        this.shops = shops;
        this.payments = payments;
        this.events = events;
        this.deliveries = deliveries;
        this.service = service;
        this.notifications = notifications;
        this.queries = queries;
        this.mapper = mapper;
        this.baseUrl = baseUrl;
    }

    @GetMapping
    public String list(@RequestParam(required = false) PaymentState state, @RequestParam(required = false) String q,
            @RequestParam(required = false) Long goid, @RequestParam(defaultValue = "false") boolean duplicates, Model model) {
        List<String> dupOrders = payments.findDuplicatedOrderNumbers();
        Set<String> dupSet = new HashSet<>(dupOrders);
        List<Payment> list = payments.search(state, goid, q == null || q.isBlank() ? null : q.trim(), PageRequest.of(0, 300));
        if (duplicates) {
            list = list.stream().filter(p -> dupSet.contains(p.getOrderNumber())).toList();
        }
        model.addAttribute("payments", list);
        model.addAttribute("duplicateOrders", dupSet);
        model.addAttribute("states", PaymentState.values());
        model.addAttribute("state", state);
        model.addAttribute("q", q);
        model.addAttribute("duplicates", duplicates);
        model.addAttribute("goid", goid);
        model.addAttribute("shops", shops.list());
        return "admin/payments";
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable long id, Model model, RedirectAttributes ra) {
        Payment p = payments.findById(id).orElse(null);
        if (p == null) {
            ra.addFlashAttribute("flashError", "Paiement " + id + " introuvable");
            return "redirect:/admin/payments";
        }
        List<Refund> refunds = service.refundsOf(id);
        String base = baseUrl.baseUrl();
        model.addAttribute("p", p);
        model.addAttribute("gwUrl", base + "/gw/v3/" + p.getGwToken());
        model.addAttribute("items", mapper.items(p));
        model.addAttribute("events", events.findByPaymentIdOrderByAtAscIdAsc(id));
        model.addAttribute("deliveries", deliveries.findByPaymentIdOrderByCreatedAtAscIdAsc(id));
        model.addAttribute("refunds", refunds);
        java.time.Instant soon = java.time.Instant.now().plusSeconds(15);
        model.addAttribute("autoRefresh", p.getScheduledAction() != null
                || refunds.stream().anyMatch(r -> r.getResult() == fr.mockgopay.domain.RefundResult.ACCEPTED)
                || deliveries.findByPaymentIdOrderByCreatedAtAscIdAsc(id).stream().anyMatch(d ->
                        d.getStatus() == fr.mockgopay.domain.DeliveryStatus.PENDING
                        || d.getStatus() == fr.mockgopay.domain.DeliveryStatus.IN_PROGRESS
                        || (d.getStatus() == fr.mockgopay.domain.DeliveryStatus.RETRYING && d.getNextAttemptAt() != null
                            && d.getNextAttemptAt().isBefore(soon))));
        model.addAttribute("sameOrder", payments.findByOrderNumberOrderByCreatedAtAsc(p.getOrderNumber()).stream()
                .filter(x -> !x.getId().equals(p.getId())).toList());
        model.addAttribute("children", payments.findByParentIdOrderByCreatedAtAsc(id));
        model.addAttribute("json", mapper.toPrettyJson(mapper.toResponse(p, base)));
        model.addAttribute("notificationTarget", notifications.targetUrl(p));
        model.addAttribute("forceStates", List.of(PaymentState.CREATED, PaymentState.PAYMENT_METHOD_CHOSEN, PaymentState.PAID,
                PaymentState.AUTHORIZED, PaymentState.CANCELED, PaymentState.TIMEOUTED));
        model.addAttribute("subStates", SubStates.ALL);
        model.addAttribute("declines", SubStates.DECLINES);
        model.addAttribute("instruments", Instruments.ALL);
        return "admin/payment";
    }

    @PostMapping("/{id}/payer-action")
    public String payerAction(@PathVariable long id, @RequestParam PayerAction action,
            @RequestParam(required = false) String subState, RedirectAttributes ra) {
        return run(id, ra, () -> {
            boolean ok = queries.payerAction(id, new PayerActionRequest(action, null, subState));
            return ok ? "Action « " + action + " » effectuée." : "!Le paiement n'est plus en attente : action ignorée.";
        });
    }

    @PostMapping("/{id}/force")
    public String force(@PathVariable long id, @RequestParam PaymentState state, @RequestParam(required = false) String subState,
            @RequestParam(defaultValue = "false") boolean notify, RedirectAttributes ra) {
        return run(id, ra, () -> {
            service.forceState(id, state, subState, null, notify, EventSource.ADMIN);
            return "État forcé à " + state + (notify ? " (notification programmée)." : " (sans notification).");
        });
    }

    @PostMapping("/{id}/refund")
    public String refund(@PathVariable long id, @RequestParam String amount, RedirectAttributes ra) {
        return run(id, ra, () -> {
            long cents = new BigDecimal(amount.replace(',', '.').trim()).movePointRight(2).longValueExact();
            Refund r = service.refund(id, cents, AuthContext.INTERNAL, EventSource.ADMIN);
            return "Remboursement " + r.getId() + " : " + r.getResult() + (r.isPossibleDuplicate() ? " — DOUBLON PROBABLE signalé" : "");
        });
    }

    @PostMapping("/{id}/capture")
    public String capture(@PathVariable long id, @RequestParam(required = false) String amount, RedirectAttributes ra) {
        return run(id, ra, () -> {
            Long cents = amount == null || amount.isBlank() ? null
                    : new BigDecimal(amount.replace(',', '.').trim()).movePointRight(2).longValueExact();
            service.capture(id, new fr.mockgopay.api.dto.GopayModels.CaptureRequest(cents, null), AuthContext.INTERNAL, EventSource.ADMIN);
            return "Préautorisation capturée.";
        });
    }

    @PostMapping("/{id}/void-authorization")
    public String voidAuthorization(@PathVariable long id, RedirectAttributes ra) {
        return run(id, ra, () -> {
            service.voidAuthorization(id, AuthContext.INTERNAL, EventSource.ADMIN);
            return "Préautorisation annulée.";
        });
    }

    @PostMapping("/{id}/recurrence")
    public String recurrence(@PathVariable long id, @RequestParam String amount, RedirectAttributes ra) {
        return run(id, ra, () -> {
            long cents = new BigDecimal(amount.replace(',', '.').trim()).movePointRight(2).longValueExact();
            Payment parent = service.get(id, AuthContext.INTERNAL);
            Payment child = service.createRecurrence(id, new fr.mockgopay.api.dto.GopayModels.CreateRecurrenceRequest(cents, null,
                    parent.getOrderNumber() + "-R" + (payments.findByParentIdOrderByCreatedAtAsc(id).size() + 1), "Échéance", null, null),
                    AuthContext.INTERNAL, EventSource.ADMIN);
            return "Paiement récurrent " + child.getId() + " créé.";
        });
    }

    @PostMapping("/{id}/void-recurrence")
    public String voidRecurrence(@PathVariable long id, RedirectAttributes ra) {
        return run(id, ra, () -> {
            service.voidRecurrence(id, AuthContext.INTERNAL, EventSource.ADMIN);
            return "Récurrence arrêtée.";
        });
    }

    @PostMapping("/{id}/notify")
    public String notify(@PathVariable long id, @RequestParam(defaultValue = "1") int count,
            @RequestParam(defaultValue = "0") long delaySeconds, RedirectAttributes ra) {
        return run(id, ra, () -> {
            notifications.resend(service.get(id, AuthContext.INTERNAL), count, delaySeconds * 1000, EventSource.ADMIN);
            return count + " notification(s) programmée(s).";
        });
    }

    private String run(long id, RedirectAttributes ra, java.util.function.Supplier<String> action) {
        try {
            String msg = action.get();
            if (msg.startsWith("!")) {
                ra.addFlashAttribute("flashWarning", msg.substring(1));
            } else {
                ra.addFlashAttribute("flashSuccess", msg);
            }
        } catch (GopayApiException e) {
            ra.addFlashAttribute("flashError", e.getItems().stream()
                    .map(i -> "Erreur " + i.code().getCode() + " (" + i.code().name() + ") : " + i.description())
                    .reduce((a, b) -> a + " ; " + b).orElse(e.getMessage()));
        } catch (ArithmeticException | NumberFormatException e) {
            ra.addFlashAttribute("flashError", "Montant invalide");
        } catch (org.springframework.orm.ObjectOptimisticLockingFailureException e) {
            ra.addFlashAttribute("flashError", "Le paiement a été modifié en parallèle (scénario automatique ?) : réessayez.");
        }
        return "redirect:/admin/payments/" + id;
    }
}
