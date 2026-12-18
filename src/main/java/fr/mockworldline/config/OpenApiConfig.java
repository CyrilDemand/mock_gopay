package fr.mockworldline.config;

import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.ExternalDocumentation;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI mockWorldlineOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Mock Worldline Direct")
                        .version("2.0")
                        .description("""
                                Simulateur local de l'API **Worldline Direct v2** (ex-Ingenico Direct), destiné à une application
                                Spring Boot hébergée sur la même machine ou le même réseau privé, qui ne peut pas recevoir les webhooks
                                de Worldline.

                                **Deux familles d'endpoints :**
                                1. `/v2/{merchantId}/**` : **compatibles Worldline Direct**. Avec le SDK Java officiel, remplacez
                                   l'endpoint `https://payment.preprod.direct.worldline-solutions.com` par `http://localhost:8089`.
                                   `{merchantId}` est votre **PSPID** (ex. `BoutiqueLocal1`).
                                2. `/mock/**` : **pilotage du mock** (simuler le client, forcer les webhooks, injecter des pannes,
                                   gérer marchands et groupes, tout remettre à zéro...). Sans authentification.

                                **Parcours type :** `POST /v2/{PSPID}/hostedcheckouts` → redirection du client vers `redirectUrl` →
                                le client paie sur la page du mock → le mock envoie les **webhooks signés** (POST JSON, `X-GCS-Signature`)
                                et renvoie le navigateur vers `returnUrl?RETURNMAC=...&hostedCheckoutId=...` →
                                votre application appelle `GET /v2/{PSPID}/hostedcheckouts/{id}` ou `GET /v2/{PSPID}/payments/{id}/details`.

                                Authentification : mode **permissif** par défaut (toute clé acceptée). Clés par défaut :
                                API `MOCK-API-KEY` / `mock-api-secret`, webhooks `MOCK-WEBHOOK-KEY` / `mock-webhook-secret`.
                                Swagger ne sait pas calculer la signature v1HMAC : en mode strict, utilisez le SDK.

                                Documentation complète (scénarios, erreurs, doublons et pièges) : [/docs](/docs).
                                """))
                .externalDocs(new ExternalDocumentation().description("Documentation du mock").url("/docs"))
                .components(new Components()
                        .addSecuritySchemes("gcs", new SecurityScheme().type(SecurityScheme.Type.APIKEY).in(SecurityScheme.In.HEADER)
                                .name("Authorization")
                                .description("GCS v1HMAC:<apiKeyId>:<signature> (calculé par le SDK ; ignoré en mode permissif)")));
    }

    @Bean
    public GroupedOpenApi allApis() {
        return GroupedOpenApi.builder().group("1-tout").displayName("Tout").pathsToMatch("/v2/**", "/mock/**").build();
    }

    @Bean
    public GroupedOpenApi worldlineApi() {
        return GroupedOpenApi.builder().group("2-worldline").displayName("API compatible Worldline Direct").pathsToMatch("/v2/**").build();
    }

    @Bean
    public GroupedOpenApi pilotageApi() {
        return GroupedOpenApi.builder().group("3-pilotage").displayName("API de pilotage du mock").pathsToMatch("/mock/**").build();
    }
}
