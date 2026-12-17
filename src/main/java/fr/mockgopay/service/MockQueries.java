package fr.mockgopay.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import fr.mockgopay.api.GopayApiException;
import fr.mockgopay.domain.EventSource;
import fr.mockgopay.domain.Payment;
import fr.mockgopay.mockapi.MockApiModels.DeliveryView;
import fr.mockgopay.mockapi.MockApiModels.EventView;
import fr.mockgopay.mockapi.MockApiModels.PayerActionRequest;
import fr.mockgopay.mockapi.MockApiModels.PaymentDetail;
import fr.mockgopay.mockapi.MockApiModels.RefundView;
import fr.mockgopay.repo.NotificationDeliveryRepository;
import fr.mockgopay.repo.PaymentEventRepository;
import fr.mockgopay.repo.PaymentRepository;
import fr.mockgopay.repo.RefundRepository;

/** Lectures agrégées et actions transactionnelles utilisées par l'interface et l'API de pilotage. */
@Service
@Transactional
public class MockQueries {

    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final NotificationDeliveryRepository deliveries;
    private final PaymentEventRepository events;
    private final PaymentService service;
    private final PaymentMapper mapper;

    public MockQueries(PaymentRepository payments, RefundRepository refunds, NotificationDeliveryRepository deliveries,
            PaymentEventRepository events, PaymentService service, PaymentMapper mapper) {
        this.payments = payments;
        this.refunds = refunds;
        this.deliveries = deliveries;
        this.events = events;
        this.service = service;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public PaymentDetail detail(long id, String baseUrl) {
        Payment p = payments.findById(id).orElseThrow(() -> GopayApiException.notFound(id));
        List<Long> same = payments.findByOrderNumberOrderByCreatedAtAsc(p.getOrderNumber()).stream()
                .map(Payment::getId).filter(x -> x != id).toList();
        List<Long> children = payments.findByParentIdOrderByCreatedAtAsc(id).stream().map(Payment::getId).toList();
        return new PaymentDetail(mapper.toResponse(p, baseUrl), p.getScenario(), p.getNotificationMode(), p.getRefundedAmount(),
                p.getScheduledAction(), p.getScheduledAt(), p.getExpiresAt(), same, children,
                refunds.findByPaymentIdOrderByCreatedAtAsc(id).stream().map(RefundView::of).toList(),
                deliveries.findByPaymentIdOrderByCreatedAtAscIdAsc(id).stream().map(DeliveryView::of).toList(),
                events.findByPaymentIdOrderByAtAscIdAsc(id).stream().map(EventView::of).toList());
    }

    /** Exécute une action de la passerelle dans une transaction (entité gérée, verrou optimiste). */
    public <T> T onToken(String token, java.util.function.Function<Payment, T> action) {
        Payment p = payments.findByGwToken(token).orElseThrow(() -> new IllegalArgumentException("Paiement introuvable"));
        return action.apply(p);
    }

    /** Action du payeur sans passer par le navigateur. false si le paiement n'est plus en attente. */
    public boolean payerAction(long id, PayerActionRequest a) {
        Payment p = payments.findById(id).orElseThrow(() -> GopayApiException.notFound(id));
        EventSource s = EventSource.PILOTAGE;
        return switch (a.action()) {
            case PAY -> service.payerPays(p, a.paymentInstrument(), null, null, s);
            case DECLINE -> service.payerDeclined(p, a.paymentInstrument(), a.subState(), s);
            case BANK_TRANSFER_PENDING -> service.payerBankTransferPending(p, null, s);
            case CANCEL -> service.payerCancels(p, s);
            case TIMEOUT -> service.expire(p, s, "Expiration simulée");
        };
    }
}
