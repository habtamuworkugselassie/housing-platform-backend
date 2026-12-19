package com.housingplatform.admin.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.admin.service.ContentTranslationService;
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
 * Gives a reader the typed content of a response in their language, and prepares the translation of
 * what was just saved.
 *
 * <p>A public page or the app sends {@code X-Content-Language: am} with what it reads; typed text
 * is then replaced by its translation where one is known. When a record is created or edited, its
 * text is queued for translation so it is ready before a reader opens it. Nothing else is touched:
 *
 * <ul>
 *   <li>only a read is localized, so what is saved is always what the person typed;
 *   <li>never the admin portal or an account's own data, and never without the header, so a form
 *       that edits a record gets the English it stores;
 *   <li>what people write to each other (enquiries, messages, orders, bids, documents) is never
 *       translated: it is private and is not sent to a translation service;
 *   <li>on any failure the response goes out as it was.
 * </ul>
 */
@ControllerAdvice
@RequiredArgsConstructor
@Slf4j
public class ContentLocalizationAdvice implements ResponseBodyAdvice<Object> {

    private final ContentTranslationService translations;
    private final ObjectMapper objectMapper;

    /** Parts of an address that mean an account's own or private data, or the portals. */
    private static final List<String> PRIVATE =
            List.of(
                    "admin",
                    "auth",
                    "users",
                    "documents",
                    "my",
                    "mine",
                    "me",
                    "orders",
                    "bids",
                    "quotes",
                    "enquiries",
                    "notifications",
                    "payments",
                    "payouts",
                    "translations",
                    "uploads",
                    "reports",
                    "visitors",
                    "ledger",
                    "agreements",
                    "deposit",
                    "balance",
                    "seller",
                    "developer",
                    "favorites",
                    "public");

    private static final List<String> PRIVATE_PREFIXES =
            List.of(
                    "my-",
                    "purchase-",
                    "loan-",
                    "property-conversations",
                    "material-",
                    "bills-of-",
                    "construction-",
                    "sponsorship-reservations",
                    "video-feedback",
                    "interest");

    /** Where records the public reads are written: a save here is translated at once. */
    private static final List<String> AUTHORED =
            List.of(
                    "/api/v1/properties",
                    "/api/v1/buildings",
                    "/api/v1/market",
                    "/api/v1/seller",
                    "/api/v1/developer/tenders",
                    "/api/v1/organizations",
                    "/api/v1/sponsorships",
                    "/api/v1/real-estate-agents",
                    "/api/v1/suppliers",
                    "/api/v1/credit-products",
                    "/api/v1/banks",
                    "/api/v1/admin/market");

    private static final List<String> NEVER_SENT =
            List.of(
                    "users",
                    "documents",
                    "orders",
                    "bids",
                    "quotes",
                    "enquiries",
                    "payments",
                    "agreements",
                    "deposit",
                    "balance");

    /** A read whose typed text may be shown in the reader's language. */
    static boolean localizable(String path) {
        if (path == null || !path.startsWith("/api/v1/")) return false;
        for (String part : path.substring("/api/v1/".length()).split("/")) {
            if (PRIVATE.contains(part)) return false;
            if (PRIVATE_PREFIXES.stream().anyMatch(part::startsWith)) return false;
        }
        return true;
    }

    /** A save of a record the public reads: its text is translated straight away. */
    static boolean authored(String path) {
        if (path == null) return false;
        if (AUTHORED.stream().noneMatch(p -> path.equals(p) || path.startsWith(p + "/")))
            return false;
        for (String part : path.split("/")) if (NEVER_SENT.contains(part)) return false;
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
        if (body == null) return body;
        String path = request.getURI().getPath();
        HttpMethod method = request.getMethod();
        try {
            if (method == HttpMethod.GET) {
                String locale = request.getHeaders().getFirst(ContentTranslationService.HEADER);
                if (locale == null || !translations.supports(locale) || !localizable(path))
                    return body;
                JsonNode tree = objectMapper.valueToTree(body);
                translations.localize(tree, locale.trim());
                response.getHeaders().add("Vary", ContentTranslationService.HEADER);
                return tree;
            }
            if ((method == HttpMethod.POST
                            || method == HttpMethod.PUT
                            || method == HttpMethod.PATCH)
                    && authored(path)) {
                translations.queueSaved(objectMapper.valueToTree(body));
            }
        } catch (RuntimeException e) {
            log.warn("Could not prepare the translation of {}: {}", path, e.getMessage());
        }
        return body;
    }
}
