package fr.mockworldline.api;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import fr.mockworldline.api.dto.WorldlineModels.SendTestRequest;
import fr.mockworldline.api.dto.WorldlineModels.ValidateCredentialsRequest;
import fr.mockworldline.api.dto.WorldlineModels.ValidateCredentialsResponse;
import fr.mockworldline.domain.ApiOperation;
import fr.mockworldline.service.FaultService;
import fr.mockworldline.service.MerchantService;
import fr.mockworldline.service.WebhookService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping(path = "/v2/{merchantId}/webhooks", produces = "application/json")
@Tag(name = "3. Worldline : webhooks")
@SecurityRequirement(name = "gcs")
public class WebhooksApiController {

    private final WebhookService webhooks;
    private final MerchantService merchants;
    private final FaultService faults;

    public WebhooksApiController(WebhookService webhooks, MerchantService merchants, FaultService faults) {
        this.webhooks = webhooks;
        this.merchants = merchants;
        this.faults = faults;
    }

    @PostMapping(path = "/sendtest", consumes = "application/json")
    @Operation(summary = "SendTestWebhook : envoie un évènement payment.test signé vers l'URL donnée")
    public ResponseEntity<Void> sendTest(@PathVariable String merchantId, @RequestBody SendTestRequest body) {
        if (body == null || body.url() == null || body.url().isBlank()) {
            throw Errors.missing("url");
        }
        return faults.execute(ApiOperation.WEBHOOKS, () -> {
            webhooks.sendTest(merchantId, body.url().trim());
            return ResponseEntity.noContent().build();
        });
    }

    @PostMapping(path = "/validateCredentials", consumes = "application/json")
    @Operation(summary = "ValidateWebhookCredentials : vérifie une clé webhook et son secret (Valid / Invalid)")
    public ResponseEntity<ValidateCredentialsResponse> validate(@PathVariable String merchantId,
            @RequestBody ValidateCredentialsRequest body) {
        return faults.execute(ApiOperation.WEBHOOKS, () -> ResponseEntity.ok(new ValidateCredentialsResponse(
                body != null && merchants.webhookCredentialsValid(body.key(), body.secret()) ? "Valid" : "Invalid")));
    }
}
