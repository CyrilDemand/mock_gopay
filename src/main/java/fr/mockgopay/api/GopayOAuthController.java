package fr.mockgopay.api;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import fr.mockgopay.api.dto.GopayModels.GopayErrorResponse;
import fr.mockgopay.api.dto.GopayModels.TokenResponse;
import fr.mockgopay.auth.TokenService;
import fr.mockgopay.domain.ApiOperation;
import fr.mockgopay.service.FaultService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/oauth2")
@Tag(name = "1. Authentification OAuth2", description = "Obtention du jeton d'accès (identique à GoPay)")
public class GopayOAuthController {

    private final TokenService tokens;
    private final FaultService faults;

    public GopayOAuthController(TokenService tokens, FaultService faults) {
        this.tokens = tokens;
        this.faults = faults;
    }

    @PostMapping(path = "/token", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @SecurityRequirement(name = "basicAuth")
    @Operation(summary = "Obtenir un jeton d'accès",
            description = """
                    Authentification `Authorization: Basic base64(client_id:client_secret)`, corps
                    `application/x-www-form-urlencoded` : `grant_type=client_credentials&scope=payment-all`.

                    * `payment-create` : création de paiement uniquement ;
                    * `payment-all` : toutes les opérations (état, remboursement, capture...).

                    Le jeton est valable 30 minutes (`expires_in`). Les jetons sont gardés en mémoire :
                    **un redémarrage du mock les invalide**, votre client doit savoir en redemander un sur une 403.

                    Identifiants par défaut : `1234567890` / `mock-secret` (GoID `8123456789`).""")
    @ApiResponse(responseCode = "200", description = "Jeton émis")
    @ApiResponse(responseCode = "403", description = "Identifiants incorrects (202) ou grant_type non supporté (201)",
            content = @Content(schema = @Schema(implementation = GopayErrorResponse.class), examples = @ExampleObject(value = """
                    {"date_issued":"2026-12-17T10:15:30.000+0100","errors":[{"scope":"G","error_code":202,"error_name":"WRONG_CREDENTIALS","message":"Identifiants incorrects","description":"ClientID ou ClientSecret incorrect"}]}""")))
    @ApiResponse(responseCode = "409", description = "scope manquant ou invalide (110/111)",
            content = @Content(schema = @Schema(implementation = GopayErrorResponse.class)))
    public TokenResponse token(
            @Parameter(hidden = true) @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @Parameter(example = "client_credentials") @RequestParam(name = "grant_type", required = false) String grantType,
            @Parameter(example = "payment-all") @RequestParam(name = "scope", required = false) String scope) {
        return faults.execute(ApiOperation.TOKEN, () -> {
            TokenService.IssuedToken t = tokens.issue(authorization, grantType, scope);
            return new TokenResponse("bearer", t.token(), tokens.ttlSeconds());
        });
    }
}
