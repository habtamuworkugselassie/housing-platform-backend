package com.housingplatform.translation.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.translation.service.ContentTranslationService;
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
 *   <li>never the admin portal, and never without the header, so a form that edits a record gets
 *       the English it stores;
 *   <li>on any failure the response goes out as it was.
 * </ul>
 */
@ControllerAdvice
@RequiredArgsConstructor
@Slf4j
public class ContentLocalizationAdvice implements ResponseBodyAdvice<Object> {

    private final ContentTranslationService translations;
    private final ObjectMapper objectMapper;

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
        if (path == null || path.contains("/admin/") || path.contains("/translations")) return body;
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
