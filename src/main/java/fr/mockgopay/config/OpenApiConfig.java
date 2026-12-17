package fr.mockgopay.config;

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
    public OpenAPI mockGopayOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Mock GoPay")
                        .version("1.0")
                        .description("""
                                Simulateur local de l'API REST GoPay v3, destiné à être appelé par une application Spring Boot
                                hébergée sur la même machine (ou le même réseau privé).

                                **Deux familles d'endpoints :**
                                1. `/api/**` : **compatibles GoPay**. Pointez l'URL de base de votre client GoPay sur
                                   `http://localhost:8089/api` au lieu de `https://gw.sandbox.gopay.com/api`.
                                2. `/mock/**` : **pilotage du mock** (forcer un état, renvoyer/dupliquer une notification,
                                   injecter des pannes, tout effacer...) pour vos tests automatisés. Sans authentification.

                                **Parcours type :** `POST /api/oauth2/token` → `POST /api/payments/payment` → redirection du payeur
                                vers `gw_url` → le payeur paie → le mock appelle **`GET {notification_url}?id={id}`** et redirige
                                le navigateur vers **`{return_url}?id={id}`** → votre application appelle `GET /api/payments/payment/{id}`.

                                Identifiants par défaut : client `1234567890`, secret `mock-secret`, GoID `8123456789`.

                                Documentation complète (scénarios, codes d'erreur, doublons et pièges) : [/docs](/docs).
                                """))
                .externalDocs(new ExternalDocumentation().description("Documentation du mock").url("/docs"))
                .components(new Components()
                        .addSecuritySchemes("basicAuth", new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("basic")
                                .description("client_id / client_secret (uniquement pour /api/oauth2/token)"))
                        .addSecuritySchemes("bearerAuth", new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer")
                                .description("access_token obtenu via /api/oauth2/token")));
    }

    @Bean
    public GroupedOpenApi allApis() {
        return GroupedOpenApi.builder().group("1-tout").displayName("Tout").pathsToMatch("/api/**", "/mock/**").build();
    }

    @Bean
    public GroupedOpenApi gopayApi() {
        return GroupedOpenApi.builder().group("2-gopay").displayName("API compatible GoPay").pathsToMatch("/api/**").build();
    }

    @Bean
    public GroupedOpenApi pilotageApi() {
        return GroupedOpenApi.builder().group("3-pilotage").displayName("API de pilotage du mock").pathsToMatch("/mock/**").build();
    }
}
