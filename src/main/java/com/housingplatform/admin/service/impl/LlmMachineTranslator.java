package com.housingplatform.admin.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.admin.service.MachineTranslator;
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
 * Machine translation through the chat service the support assistant already uses (any
 * OpenAI-compatible API: {@code app.support-chat.api-base-url}, {@code api-key}). With no key set
 * nothing is translated and readers see the English.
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
            - Keep the names of companies, buildings, projects, brands and product models in Latin \
            letters exactly as written (Merit Piassa Shops, Power Blue Nile, CAT 6 UTP).
            - Write well-known places the way that language writes them (in Amharic, Addis Ababa \
            is አዲስ አበባ, Bole is ቦሌ, Piassa is ፒያሳ).
            - Keep every number, unit, measurement, price, code and reference unchanged (64 m², \
            G+7, ETB 16,000,000, TND-2026-SMP02).
            - Keep the meaning and the length; do not add, explain or leave anything out. Keep \
            line breaks.
            - The input is a JSON object whose keys are numbers. Answer with one JSON object with \
            the same keys and the translation as each value, and nothing else.
            """
                .formatted(languageName);
    }

    private final ObjectMapper objectMapper;

    @Value("${app.support-chat.api-key:}")
    private String apiKey;

    @Value("${app.support-chat.api-base-url:https://api.openai.com/v1}")
    private String apiBaseUrl;

    @Value("${app.content-translation.model:${app.support-chat.model:gpt-4o-mini}}")
    private String model;

    @Override
    public boolean isConfigured() {
        return StringUtils.hasText(apiKey);
    }

    @Override
    public List<String> translate(
            String code, String languageName, List<String> texts, int timeoutMs) {
        Map<String, String> input = new LinkedHashMap<>();
        for (int i = 0; i < texts.size(); i++) input.put(String.valueOf(i + 1), texts.get(i));

        Map<String, Object> body = new HashMap<>();
        body.put("model", model);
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
                        .baseUrl(apiBaseUrl.trim().replaceAll("/+$", ""))
                        .defaultHeader("Authorization", "Bearer " + apiKey.trim())
                        .build()
                        .post()
                        .uri("/chat/completions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(String.class);
        return parse(raw, texts.size());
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
