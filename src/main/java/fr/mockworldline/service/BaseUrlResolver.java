package fr.mockworldline.service;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import fr.mockworldline.config.MockProperties;

/** URL publique du mock (pour gw_url) : configurée, sinon déduite de la requête en cours. */
@Component
public class BaseUrlResolver {

    private final MockProperties properties;

    public BaseUrlResolver(MockProperties properties) {
        this.properties = properties;
    }

    public String baseUrl() {
        String configured = properties.getPublicBaseUrl();
        if (configured != null && !configured.isBlank()) {
            return configured.endsWith("/") ? configured.substring(0, configured.length() - 1) : configured;
        }
        return ServletUriComponentsBuilder.fromCurrentContextPath().build().toUriString();
    }
}
