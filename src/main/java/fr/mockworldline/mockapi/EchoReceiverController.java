package fr.mockworldline.mockapi;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import fr.mockworldline.api.GcsSignature;
import fr.mockworldline.domain.ReceivedWebhook;
import fr.mockworldline.service.EchoStore;
import fr.mockworldline.service.MerchantService;
import fr.mockworldline.service.SettingsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Récepteur de webhooks intégré : à utiliser comme URL de webhook pour tester le mock sans application marchande.
 * Vérifie la signature comme le ferait le WebhooksHelper du SDK. Code de réponse et latence réglables.
 */
@RestController
@Tag(name = "6. Pilotage : webhooks")
public class EchoReceiverController {

    private final EchoStore store;
    private final SettingsService settings;
    private final MerchantService merchants;
    private final ObjectMapper json;

    public EchoReceiverController(EchoStore store, SettingsService settings, MerchantService merchants, ObjectMapper json) {
        this.store = store;
        this.settings = settings;
        this.merchants = merchants;
        this.json = json;
    }

    @PostMapping("/mock/echo/webhook")
    @Operation(summary = "Récepteur de webhooks de test",
            description = "Utilisez `http://localhost:8089/mock/echo/webhook` comme URL de webhook. Répond avec le code configuré (echoResponseStatus).")
    public ResponseEntity<String> receive(@RequestBody(required = false) byte[] body,
            @RequestHeader(name = "X-GCS-Signature", required = false) String signature,
            @RequestHeader(name = "X-GCS-KeyId", required = false) String keyId,
            @RequestHeader(name = "retry-count", required = false) String retryCount) throws InterruptedException {
        long delay = settings.get().getEchoResponseDelayMs();
        if (delay > 0) {
            Thread.sleep(delay);
        }
        byte[] raw = body == null ? new byte[0] : body;
        String problem = null;
        String secret = merchants.webhookSecret(keyId).orElse(null);
        if (signature == null || keyId == null) {
            problem = "En-têtes X-GCS-Signature / X-GCS-KeyId absents";
        } else if (secret == null) {
            problem = "Clé webhook inconnue : " + keyId;
        } else if (!GcsSignature.same(GcsSignature.hmacBase64(secret, raw), signature)) {
            problem = "Signature invalide";
        }
        String text = new String(raw, StandardCharsets.UTF_8);
        String eventId = null;
        String type = null;
        String merchantId = null;
        String paymentId = null;
        try {
            JsonNode n = json.readTree(text);
            eventId = n.path("id").asString(null);
            type = n.path("type").asString(null);
            merchantId = n.path("merchantId").asString(null);
            paymentId = n.path("payment").path("id").asString(n.path("refund").path("id").asString(null));
        } catch (RuntimeException e) {
            problem = problem == null ? "Corps JSON illisible" : problem;
        }
        int status = settings.get().getEchoResponseStatus();
        store.add(new ReceivedWebhook(Instant.now(), eventId, type, merchantId, paymentId, keyId, problem == null, problem,
                retryCount, status, text));
        return ResponseEntity.status(status).body(status < 300 ? "OK" : "Erreur simulée par le récepteur de test");
    }
}
