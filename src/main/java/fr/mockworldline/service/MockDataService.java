package fr.mockworldline.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import fr.mockworldline.repo.OperationRepository;
import fr.mockworldline.repo.PaymentEventRepository;
import fr.mockworldline.repo.PaymentRepository;
import fr.mockworldline.repo.WebhookDeliveryRepository;

/** Effacement des données et remise à zéro complète du mock. */
@Service
public class MockDataService {

    private final PaymentRepository payments;
    private final OperationRepository operations;
    private final WebhookDeliveryRepository webhooks;
    private final PaymentEventRepository events;
    private final MerchantService merchants;
    private final SettingsService settings;
    private final FaultService faults;
    private final EchoStore echo;
    private final IdempotenceService idempotence;
    private final ApiCallJournal journal;

    public MockDataService(PaymentRepository payments, OperationRepository operations, WebhookDeliveryRepository webhooks,
            PaymentEventRepository events, MerchantService merchants, SettingsService settings, FaultService faults, EchoStore echo,
            IdempotenceService idempotence, ApiCallJournal journal) {
        this.payments = payments;
        this.operations = operations;
        this.webhooks = webhooks;
        this.events = events;
        this.merchants = merchants;
        this.settings = settings;
        this.faults = faults;
        this.echo = echo;
        this.idempotence = idempotence;
        this.journal = journal;
    }

    /** Efface paiements, opérations, webhooks et historique (les identifiants ne sont pas réutilisés). */
    @Transactional
    public void clearData() {
        webhooks.deleteAllInBatch();
        events.deleteAllInBatch();
        operations.deleteAllInBatch();
        payments.deleteAllInBatch();
        idempotence.clear();
        journal.clear();
        echo.clear();
    }

    /** Tout remettre comme au démarrage : données effacées, réglages, pannes, marchands et groupes de la configuration. */
    @Transactional
    public void resetAll() {
        clearData();
        settings.reset();
        faults.reset();
        merchants.resetToConfiguration();
    }
}
