package fr.mockgopay.mockapi;

import java.time.Instant;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import fr.mockgopay.domain.ReceivedNotification;
import fr.mockgopay.service.EchoStore;
import fr.mockgopay.service.SettingsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Récepteur de notifications intégré : à utiliser comme notification_url pour tester le mock sans application marchande.
 * Son code de réponse et sa latence sont réglables (paramètres) pour observer la politique de rejeu.
 */
@RestController
@Tag(name = "4. Pilotage : notifications")
public class EchoReceiverController {

    private final EchoStore store;
    private final SettingsService settings;

    public EchoReceiverController(EchoStore store, SettingsService settings) {
        this.store = store;
        this.settings = settings;
    }

    @RequestMapping(path = "/mock/echo/notify", method = {RequestMethod.GET, RequestMethod.POST})
    @Operation(summary = "Récepteur de notifications de test",
            description = "Utilisez `http://localhost:8089/mock/echo/notify` comme notification_url. Répond avec le code configuré (echo_response_status).")
    public ResponseEntity<String> receive(@RequestParam(required = false) String id,
            @RequestParam(name = "parent_id", required = false) String parentId, HttpServletRequest request) throws InterruptedException {
        long delay = settings.get().getEchoResponseDelayMs();
        if (delay > 0) {
            Thread.sleep(delay);
        }
        int status = settings.get().getEchoResponseStatus();
        store.add(new ReceivedNotification(Instant.now(), id, parentId, request.getQueryString(), status));
        return ResponseEntity.status(status).body(status < 300 ? "OK" : "Erreur simulée par le récepteur de test");
    }
}
