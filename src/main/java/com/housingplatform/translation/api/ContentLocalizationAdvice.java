package com.housingplatform.translation.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.translation.service.ContentTranslationService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.json.AbstractJackson2HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/**
 * Gives a reader the typed content of a response in their language. A public page or the app sends
 * {@code X-Content-Language: am} with what it reads; titles, descriptions and addresses are then
 * replaced by their Amharic where it is known. Nothing else is touched:
 *
 * <ul>
 *   <li>only reads (GET), so what is saved is always what the person typed;
 *   <li>only what the public pages read, never the admin portal or an account's own data, and never
 *       without the header, so a form that edits a record gets the English it stores;
 *   <li>on any failure the response goes out as it was.
 * </ul>
 */
@ControllerAdvice
@RequiredArgsConstructor
@Slf4j
public class ContentLocalizationAdvice implements ResponseBodyAdvice<Object> {

    private final ContentTranslationService translations;
    private final ObjectMapper objectMapper;

    /**
     * What the public pages read: properties, buildings, the marketplace, companies, sponsors. An
     * account's own data (its profile, its orders, its documents) is never localized: a page may
     * keep it and put it into a form later, and a form must hold what is stored.
     */
    private static final List<String> PUBLIC_CONTENT =
            List.of(
                    "/api/v1/properties",
                    "/api/v1/buildings",
                    "/api/v1/market",
                    "/api/v1/organizations",
                    "/api/v1/sponsorships",
                    "/api/v1/exhibition/live",
                    "/api/v1/real-estate-agents",
                    "/api/v1/suppliers",
                    "/api/v1/credit-products",
                    "/api/v1/banks",
                    "/api/v1/favorites");

    private static final List<String> NEVER =
            List.of("/admin", "/users", "/documents", "/my", "/mine", "/me", "/orders", "/bids");

    static boolean localizable(String path) {
        if (path == null) return false;
        if (PUBLIC_CONTENT.stream().noneMatch(p -> path.equals(p) || path.startsWith(p + "/")))
            return false;
        for (String part : path.split("/")) {
            if (NEVER.stream()
                    .anyMatch(
                            n ->
                                    n.substring(1).equals(part)
                                            || part.startsWith(n.substring(1) + "-"))) return false;
        }
        return true;
    }

    @Override
    public boolean supports(
            MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        return AbstractJackson2HttpMessageConverter.class.isAssignableFrom(converterType);
    }

    @Override
    public Object beforeBodyWrite(
            Object body,
            MethodParameter returnType,
            MediaType selectedContentType,
            Class<? extends HttpMessageConverter<?>> selectedConverterType,
            ServerHttpRequest request,
            ServerHttpResponse response) {
        if (body == null || request.getMethod() != HttpMethod.GET) return body;
        String locale = request.getHeaders().getFirst(ContentTranslationService.HEADER);
        if (locale == null || !translations.supports(locale)) return body;
        String path = request.getURI().getPath();
        if (!localizable(path)) return body;
        try {
            JsonNode tree = objectMapper.valueToTree(body);
            translations.localize(tree, locale.trim());
            response.getHeaders().add("Vary", ContentTranslationService.HEADER);
            return tree;
        } catch (RuntimeException e) {
            log.warn("Could not localize {}: {}", path, e.getMessage());
            return body;
        }
    }
}
