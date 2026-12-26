package com.housingplatform.admin.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.admin.service.MachineTranslator;
import com.housingplatform.publicsupport.service.impl.PublicSupportChatServiceImpl;
import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

/**
 * Machine translation through any OpenAI-compatible API: the support chat's service ({@code
 * app.support-chat.*}) unless translation is given its own address and key ({@code
 * app.content-translation.api-base-url}, {@code api-key}). With no key nothing is translated and
 * readers see the English.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class LlmMachineTranslator implements MachineTranslator {

    static String systemPrompt(String languageName) {
        return """
            You translate text from an Ethiopian real-estate and construction marketplace from \
            English into natural, formal %s, written in the script that language is normally \
            written in, for buyers reading listings.

            Rules:
            - Write the names of companies, banks, buildings, projects and brands in that \
            language's own letters, the way they sound or the way the name is already known there \
            (in Amharic, Merit Properties PLC is ሜሪት ፕሮፐርቲስ ኃ.የተ.የግ.ማ, Commercial Bank of \
            Ethiopia is የኢትዮጵያ ንግድ ባንክ, Green Village Commercial Center is ግሪን ቪሌጅ የንግድ ማዕከል). \
            Never leave such a name in Latin letters.
            - Keep product model codes and technical marks in Latin letters (CAT 6 UTP, G+7).
            - Write well-known places the way that language writes them (in Amharic, Addis Ababa \
            is አዲስ አበባ, Bole is ቦሌ, Piassa is ፒያሳ).
            - Keep every number, unit, measurement, price, code and reference unchanged (64 m², \
            G+7, ETB 16,000,000, TND-2026-SMP02).
            - Keep the meaning and the length; do not add, explain or leave anything out. Keep \
            line breaks.
            - Some text is a template with placeholders: {{buyerName}}, {{#section}} ... \
            {{/section}}, ${amount}, {1}, %%s. Copy every placeholder exactly, character for \
            character, and never translate, rename or remove one. Translate only the words \
            around them, and place each placeholder where the sentence needs it.
            - Never translate or rewrite an email address, a web link or a phone number: copy it \
            exactly (contact@meritproperties.et, https://example.et, +251911975548).
            - Keep Markdown marks (#, **, -, |) as they are.
            - The input is a JSON object whose keys are numbers. Answer with one JSON object with \
            the same keys and the translation as each value, and nothing else.
            """
                .formatted(languageName);
    }

    private final ObjectMapper objectMapper;

    /** The support chat's service: used for translation too unless it is given its own. */
    @Value("${app.support-chat.api-key:}")
    private String chatApiKey;

    @Value("${app.support-chat.api-base-url:https://api.openai.com/v1}")
    private String chatApiBaseUrl;

    /** A service of its own for translation, when the chat's is not the best at the language. */
    @Value("${app.content-translation.api-key:}")
    private String ownApiKey;

    @Value("${app.content-translation.api-base-url:}")
    private String ownApiBaseUrl;

    /** The model named for translation, if any; otherwise the service's own default below. */
    @Value("${app.content-translation.model:}")
    private String model;

    /** The model used on translation's own service when none is named. */
    @Value("${app.content-translation.default-model:gemini-flash-lite-latest}")
    private String ownDefaultModel;

    @Value("${app.support-chat.model:gpt-4o-mini}")
    private String chatModel;

    /** A model the service refused (used up for the day, overloaded, gone) and until when. */
    private final Map<String, Long> resting = new java.util.concurrent.ConcurrentHashMap<>();

    private volatile org.springframework.web.client.RestClientResponseException lastRefusal;

    private static final java.util.regex.Pattern RETRY_SECONDS =
            java.util.regex.Pattern.compile("\"retryDelay\"\\s*:\\s*\"(\\d+)(?:\\.\\d+)?s\"");

    /**
     * The models to use, in order. Several may be named, separated by commas: when one is used up
     * for the day or overloaded, the next is asked, so translation does not stop on one model's
     * limit. A model belongs to a service: those named for translation win; otherwise translation's
     * own service gets its defaults, and the chat's service gets the chat's model.
     */
    List<String> models() {
        String named =
                StringUtils.hasText(model) ? model : ownService() ? ownDefaultModel : chatModel;
        List<String> out = new ArrayList<>();
        for (String m : named.split(",")) if (StringUtils.hasText(m)) out.add(m.trim());
        return out;
    }

    private String model() {
        return String.join(", ", models());
    }

    /**
     * Translation's own service is used when it has a key of its own (its address has a default,
     * Google's Gemini). Without that key it uses the chat's service: a key is never sent to a
     * service it does not belong to.
     */
    private boolean ownService() {
        return StringUtils.hasText(ownApiKey) && StringUtils.hasText(ownApiBaseUrl);
    }

    private String apiKey() {
        return (ownService() ? ownApiKey : chatApiKey).trim();
    }

    private String apiBaseUrl() {
        return (ownService() ? ownApiBaseUrl : chatApiBaseUrl).trim().replaceAll("/+$", "");
    }

    @PostConstruct
    void logConfig() {
        log.info(
                "Content translation: service={}, apiBaseUrl={}, model={}, apiKey={}",
                ownService() ? "its own" : "the support chat's",
                isConfigured() ? apiBaseUrl() : "none",
                model(),
                PublicSupportChatServiceImpl.keyHint(isConfigured() ? apiKey() : null));
    }

    @Override
    public boolean isConfigured() {
        return StringUtils.hasText(ownService() ? ownApiKey : chatApiKey);
    }

    @Override
    public List<String> translate(
            String code, String languageName, List<String> texts, int timeoutMs) {
        Map<String, String> input = new LinkedHashMap<>();
        for (int i = 0; i < texts.size(); i++) input.put(String.valueOf(i + 1), texts.get(i));

        // The models that are not resting, in order; when all rest, the one free soonest is
        // asked anyway, so a limit that was lifted early is noticed.
        long now = System.currentTimeMillis();
        resting.values().removeIf(until -> until <= now);
        List<String> ready = models().stream().filter(m -> !resting.containsKey(m)).toList();
        // Every model rests: the service is not asked again until one is due. The refusal is
        // passed on, so the texts keep waiting and nothing is counted against them.
        if (ready.isEmpty() && lastRefusal != null) throw lastRefusal;
        org.springframework.web.client.RestClientResponseException refused = null;
        for (String name : ready) {
            try {
                return parse(ask(name, languageName, input, timeoutMs), texts.size());
            } catch (org.springframework.web.client.RestClientResponseException e) {
                int status = e.getStatusCode().value();
                if (status != 429 && status != 404 && status < 500) throw e;
                // This model cannot answer now: it rests, and the next one is asked.
                long rest = restMs(status, e.getResponseBodyAsString());
                resting.put(name, System.currentTimeMillis() + rest);
                log.warn(
                        "Translation model {} rests for {} s: {} {}",
                        name,
                        rest / 1000,
                        status,
                        brief(e.getResponseBodyAsString()));
                refused = e;
                lastRefusal = e;
            }
        }
        if (refused != null) throw refused;
        throw new IllegalStateException("No translation model is set.");
    }

    /** How long a refused model is left alone: what the service says, or a sensible guess. */
    static long restMs(int status, String body) {
        if (body != null) {
            java.util.regex.Matcher m = RETRY_SECONDS.matcher(body);
            if (m.find()) return Math.min(Long.parseLong(m.group(1)), 86400L) * 1000L;
        }
        if (status == 404) return 6 * 3600 * 1000L; // the model is gone or misnamed
        if (status == 429) return 5 * 60 * 1000L;
        return 60 * 1000L; // overloaded
    }

    private static String brief(String body) {
        String b = body == null ? "" : body.replaceAll("\\s+", " ").trim();
        return b.length() > 240 ? b.substring(0, 240) + "..." : b;
    }

    private String ask(
            String modelName, String languageName, Map<String, String> input, int timeoutMs) {
        Map<String, Object> body = new HashMap<>();
        body.put("model", modelName);
        body.put(
                "messages",
                List.of(
                        Map.of("role", "system", "content", systemPrompt(languageName)),
                        Map.of("role", "user", "content", write(input))));
        body.put("response_format", Map.of("type", "json_object"));
        body.put("temperature", 0.2);

        SimpleClientHttpRequestFactory http = new SimpleClientHttpRequestFactory();
        http.setConnectTimeout(Math.min(timeoutMs, 5000));
        http.setReadTimeout(timeoutMs);
        String raw =
                RestClient.builder()
                        .requestFactory(http)
                        .baseUrl(apiBaseUrl())
                        .defaultHeader("Authorization", "Bearer " + apiKey())
                        .build()
                        .post()
                        .uri("/chat/completions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(String.class);
        return raw;
    }

    /** The translations in order; null where the answer has no usable value for a text. */
    List<String> parse(String raw, int count) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < count; i++) out.add(null);
        if (raw == null || raw.isBlank()) return out;
        try {
            String content =
                    objectMapper
                            .readTree(raw)
                            .path("choices")
                            .path(0)
                            .path("message")
                            .path("content")
                            .asText("");
            int from = content.indexOf('{');
            int to = content.lastIndexOf('}');
            if (from < 0 || to <= from) return out;
            JsonNode answer = objectMapper.readTree(content.substring(from, to + 1));
            for (int i = 0; i < count; i++) {
                JsonNode value = answer.get(String.valueOf(i + 1));
                if (value != null && value.isTextual() && !value.asText().isBlank())
                    out.set(i, value.asText());
            }
        } catch (Exception e) {
            log.warn("Could not read the machine translation answer: {}", e.getMessage());
        }
        return out;
    }

    private String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
