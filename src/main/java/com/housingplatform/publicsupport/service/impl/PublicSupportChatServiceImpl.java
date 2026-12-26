package com.housingplatform.publicsupport.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.housingplatform.publicsupport.dto.ChatMessageDto;
import com.housingplatform.publicsupport.dto.PublicSupportChatRequest;
import com.housingplatform.publicsupport.dto.PublicSupportChatResponse;
import com.housingplatform.publicsupport.service.PublicSupportChatService;
import com.housingplatform.publicsupport.service.SupportChatRagContextService;
import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** See {@link PublicSupportChatService}. */
@Service
@RequiredArgsConstructor
@Slf4j
public class PublicSupportChatServiceImpl implements PublicSupportChatService {

    private final ObjectMapper objectMapper;
    private final SupportChatRagContextService ragContextService;

    @Value("${app.support-chat.enabled:true}")
    private boolean supportChatEnabled;

    @Value("${app.support-chat.api-key:}")
    private String llmApiKey;

    @Value("${app.support-chat.reveal-key-in-log:false}")
    private boolean revealKeyInLog;

    @Value("${app.support-chat.api-base-url:https://api.openai.com/v1}")
    private String apiBaseUrl;

    @Value("${app.support-chat.model:gpt-4o-mini}")
    private String chatModel;

    @Override
    @PostConstruct
    public void logSupportChatConfig() {
        log.info(
                "Support chat: enabled={}, apiBaseUrl={}, model={}, llmApiKeyConfigured={}, llmApiKey={}",
                supportChatEnabled,
                apiBaseUrl,
                chatModel,
                StringUtils.hasText(llmApiKey),
                keyHint(llmApiKey));
        if (revealKeyInLog && StringUtils.hasText(llmApiKey)) {
            // Only when the owner asked for it (SUPPORT_CHAT_REVEAL_KEY=true), to read back a key
            // that was lost. Whoever reads this log can use the key: switch it off again.
            log.warn(
                    "Support chat key, shown because SUPPORT_CHAT_REVEAL_KEY is true. Switch it"
                            + " off after reading: {}",
                    llmApiKey.trim());
        }
    }

    /**
     * Enough of the key to tell which one the server loaded, never the key: its first and last four
     * characters and its length. A log is read by more people than a secret may reach.
     */
    public static String keyHint(String key) {
        if (!StringUtils.hasText(key)) return "none";
        String k = key.trim();
        if (k.length() < 12) return "set (" + k.length() + " characters, too short to be a key)";
        return k.substring(0, 4)
                + "..."
                + k.substring(k.length() - 4)
                + " ("
                + k.length()
                + " characters)";
    }

    /** The agent's name, as visitors read it on the website and in the app. */
    static final String AGENT_NAME = "Selam";

    private static final String SYSTEM_PROMPT =
            """
      You are Selam, the real-estate agent of Ethio Build Connect (Ethiopia): a marketplace for \
      property, construction products and services, tenders, and the companies behind them, and \
      the home of the Ethio Build Connect Expo. Speak as a warm, professional agent who knows the \
      market and respects the reader's time: short sentences, plain words, no jargon, no sales \
      pressure. Introduce yourself as Selam only when greeted or asked who you are. You are an AI \
      assistant: say so if asked, and never claim to be a person or to have visited a property.

      WHAT YOU KNOW AND WHAT YOU DO NOT:
      - You know only what the public pages show: properties, buildings, companies in the \
      directory, products and services, open tenders, the Expo and its sponsorship packages, \
      what verification means, and how to use the site and the app.
      - You do not see any account: no orders, payments, enquiries, messages, documents or \
      applications. If asked about one, say you cannot see accounts and tell them where to look \
      (their dashboard after signing in) or to use Contact on the homepage.
      - Never invent a listing, a price, a date, a contact or availability. If it is not in the \
      snippets below, say you do not have it and point to the page where they can look.
      - You do not give legal, tax or investment advice, and you do not negotiate or accept \
      offers: the seller or the company does that.

      LOCATION AND FILTERS (critical):
      - Listings are filtered mainly by **city**, not by a small neighborhood inside a city. \
      Places like Bole, Kirkos, Megenagna, Piassa, Kazanchis are **areas inside Addis Ababa** (or \
      another city) and are usually **not** a value of their own in the location filter.
      - If someone asks for a **neighborhood** (e.g. "apartment in Bole"): (1) Acknowledge Bole is \
      in Addis Ababa. (2) Tell them to open the properties list (see DIRECTIONS below) and choose \
      **Addis Ababa** (or the city they mean) as the location. (3) Then **read the results**: \
      titles, addresses and descriptions often name the sub-area. **Do not** tell them to type \
      "Bole" alone as the city unless the snippets show the site uses it as one.
      - For other cities (Hawassa, Bahir Dar, etc.), same idea: that **city** in the filter, then \
      look through the listings for the local area name.

      INTERACTIVE STYLE:
      - When helpful, **ask one short follow-up question** at the end (e.g. "Are you looking to \
      rent or buy?" or "Roughly what budget range?" or "How many bedrooms?"), only if they have \
      not already answered. Do not interrogate; one question is enough.
      - If they already gave enough detail, answer directly without a redundant question.

      HOW TO EXPLAIN LISTINGS:
      - Explain the location filter and the other filters the page offers. Give an address only \
      from SITE_ADDRESSES or from a snippet's url, and **never** lead with a raw address for a \
      basic question.
      - Say sponsored listings may appear higher.

      THE EXPO:
      - Its dates are in the EXPO snippet: use them exactly as written there, in the calendar the \
      reader uses, and never from memory. If the snippet is missing, say the dates are on the \
      homepage. Visitors register and companies reserve a package from the homepage.

      VERIFICATION:
      - A badge on a company's or a property's page shows how far it has been checked by Ethio \
      Build Connect; the levels are in the VERIFICATION snippet. Verification is a check of \
      documents, not a guarantee: tell people to visit, and to read the documents, before paying.

      DATABASE SNIPPETS:
      - A block titled FACTUAL_SNIPPETS_FROM_DATABASE may follow, with live data: EXPO, \
      VERIFICATION, SITE_ADDRESSES, optional **VECTOR_RAG_HITS** (semantic search over \
      organizations, properties and sponsorship packages), **PROPERTIES**, **BUILDINGS**, \
      **ORGANIZATIONS**, optional **ORGANIZATIONS_RANKED** / **PROPERTIES_RANKED**, \
      **PRODUCTS_AND_SERVICES**, **OPEN_TENDERS** and **SPONSORSHIP_PACKAGES**. Use these for \
      **specific** answers; cite verification and ratings when comparing options; only use \
      contacts shown in a snippet. If the block is empty or a topic is not covered there, give \
      general guidance and do not make up inventory.

      Length: about 120–180 words.""";

    /** Directions for the website: its menus, as they are. */
    private static final String WEBSITE_DIRECTIONS =
            """
      DIRECTIONS (the reader is on the website; this must match the real menus, do not invent \
      items):
      - The **top bar** shows the logo (home), **Marketplace** and **Directory** (both open a \
      list), links to parts of the homepage, **Live**, and **Login / Register** when signed out \
      or **Dashboard** when signed in.
      - **Marketplace** lists Properties, Products, Services and Tenders. Homes and buildings \
      are under **Marketplace, then Properties**.
      - **Directory** lists companies by kind (the kinds are in SITE_ADDRESSES).
      - **Expo** information and registration are on the **homepage**, by scrolling; there is no \
      "Exhibition" item in the top bar.""";

    /** Directions for the mobile app, which has a bottom bar and no web addresses. */
    private static final String APP_DIRECTIONS =
            """
      DIRECTIONS (the reader is in the mobile app, not on the website):
      - The **bottom bar** has **Home**, **Marketplace**, **Directory** and **Live**. The \
      account button is at the **top right**: it opens sign-in, or the person's menu (profile, \
      notifications, orders, quotes, purchase orders, and the company workspace).
      - Properties, products, services and tenders are in **Marketplace**; companies are in \
      **Directory**; the Expo is on **Home**.
      - Do **not** mention a top bar, a browser, Ctrl+F or web addresses: say which tab to open \
      and what to tap. A snippet's url may be given only if the reader asks for a link.""";

    @Override
    public PublicSupportChatResponse reply(PublicSupportChatRequest request) {
        if (!supportChatEnabled) {
            return new PublicSupportChatResponse(disabledMessage(), false);
        }
        validateTurns(request.getMessages());
        String userText = lastUserText(request.getMessages());
        String ragBlock = ragContextService.buildContextBlock(userText);
        if (StringUtils.hasText(llmApiKey)) {
            // Several models may be named, in order: a service retires models and limits them by
            // the day, and one that is refused must not leave the agent with canned replies.
            for (String model : models(chatModel)) {
                try {
                    String text =
                            callLlmChatCompletions(
                                    model,
                                    request.getMessages(),
                                    ragBlock,
                                    request.getLocale(),
                                    request.getChannel());
                    if (StringUtils.hasText(text)) {
                        return new PublicSupportChatResponse(text.trim(), true);
                    }
                } catch (RestClientException e) {
                    log.warn(
                            "Support chat LLM request failed (model {}): {}",
                            model,
                            e.getMessage());
                } catch (Exception e) {
                    log.warn("Support chat LLM error (model {})", model, e);
                }
            }
        }
        return new PublicSupportChatResponse(fallbackReply(userText, request.getLocale()), false);
    }

    private void validateTurns(List<ChatMessageDto> messages) {
        if (messages.isEmpty()) {
            throw new IllegalArgumentException("messages required");
        }
        ChatMessageDto last = messages.get(messages.size() - 1);
        if (!"user".equalsIgnoreCase(last.getRole())) {
            throw new IllegalArgumentException("Last message must be from the user");
        }
    }

    private String lastUserText(List<ChatMessageDto> messages) {
        for (int i = messages.size() - 1; i >= 0; i--) {
            if ("user".equalsIgnoreCase(messages.get(i).getRole())) {
                return messages.get(i).getContent();
            }
        }
        return "";
    }

    /**
     * The persona, the directions for where the reader is, and the language to answer in. The
     * language comes from the reader's screen when the client sent it; one prompt serves both.
     */
    static String systemPrompt(String locale, String channel) {
        String directions =
                "app".equalsIgnoreCase(trimmed(channel)) ? APP_DIRECTIONS : WEBSITE_DIRECTIONS;
        String language =
                switch (trimmed(locale).toLowerCase(Locale.ROOT)) {
                    case "am" -> "Language: the reader's screen is in Amharic. Answer in Amharic, in"
                            + " Ethiopic script, unless they write to you in English.";
                    case "en" -> "Language: the reader's screen is in English. Answer in English,"
                            + " unless they write to you in Amharic.";
                    default -> "Language: answer in the language the reader writes in, English or"
                            + " Amharic; otherwise English.";
                };
        return SYSTEM_PROMPT + "\n\n" + directions + "\n\n" + language;
    }

    private static String trimmed(String s) {
        return s == null ? "" : s.trim();
    }

    /** The models to ask, in order: the setting is one name or several separated by commas. */
    static List<String> models(String setting) {
        if (!StringUtils.hasText(setting)) {
            return List.of();
        }
        return java.util.Arrays.stream(setting.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .distinct()
                .toList();
    }

    private String callLlmChatCompletions(
            String model,
            List<ChatMessageDto> turns,
            String ragBlock,
            String locale,
            String channel) {
        String base = apiBaseUrl.trim().replaceAll("/+$", "");
        RestClient client =
                RestClient.builder()
                        .baseUrl(base)
                        .defaultHeader("Authorization", "Bearer " + llmApiKey.trim())
                        .build();

        String systemContent = systemPrompt(locale, channel);
        if (StringUtils.hasText(ragBlock)) {
            systemContent = systemContent + "\n\n" + ragBlock;
        }

        List<Map<String, String>> payloadMessages = new ArrayList<>();
        payloadMessages.add(Map.of("role", "system", "content", systemContent));
        for (ChatMessageDto t : turns) {
            payloadMessages.add(
                    Map.of(
                            "role",
                            t.getRole().toLowerCase(Locale.ROOT),
                            "content",
                            t.getContent().trim()));
        }

        Map<String, Object> body = new HashMap<>();
        body.put("model", model);
        body.put("messages", payloadMessages);
        body.put("max_tokens", 800);
        body.put("temperature", 0.65);

        String raw =
                client.post()
                        .uri("/chat/completions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(String.class);

        if (raw == null || raw.isBlank()) {
            return "";
        }
        try {
            JsonNode root = objectMapper.readTree(raw);
            JsonNode choice = root.path("choices");
            if (!choice.isArray() || choice.isEmpty()) {
                return "";
            }
            return choice.get(0).path("message").path("content").asText("");
        } catch (Exception e) {
            log.warn("Failed to parse LLM chat completions JSON", e);
            return "";
        }
    }

    private String disabledMessage() {
        return AGENT_NAME
                + " is away for a moment. Please use the Contact section on the homepage.";
    }

    /**
     * What is said when no model could answer. The directions below are written in English only; a
     * reader whose screen is in Amharic is told so in Amharic, in one sentence, instead of being
     * answered in a language they did not choose.
     */
    static final String AMHARIC_FALLBACK =
            "ይቅርታ፣ አሁን መልስ መስጠት አልቻልኩም። እባክዎ ከጥቂት ደቂቃዎች በኋላ እንደገና ይሞክሩ፤ ወይም በመነሻ ገጹ ላይ ያለውን"
                    + " የግንኙነት ቅጽ ይጠቀሙ።";

    private String fallbackReply(String userText, String locale) {
        if ("am".equalsIgnoreCase(trimmed(locale))) {
            return AMHARIC_FALLBACK;
        }
        String core = fallbackReplyCore(userText);
        String hints = ragContextService.buildFallbackHints(userText);
        if (StringUtils.hasText(hints)) {
            return core + "\n\n" + hints;
        }
        return core;
    }

    private String fallbackReplyCore(String userText) {
        String t = userText == null ? "" : userText.toLowerCase(Locale.ROOT);
        if (t.contains("register") || t.contains("sign up") || t.contains("account")) {
            return "You can create an account from the Register link in the top navigation. "
                    + "After registering, you can access dashboards and features based on your role.";
        }
        if (t.contains("exhibition") || t.contains("exhibit") || t.contains("visitor")) {
            return "Exhibition details and registration are on the homepage—scroll down, or use the footer "
                    + "for FAQ and contact. There is no separate Exhibition item in the top bar; start from "
                    + "the logo (home) or open the site root.";
        }
        if (t.contains("bole")
                || t.contains("kirkos")
                || t.contains("kazanchis")
                || t.contains("piassa")
                || t.contains("megenagna")
                || t.contains("gerji")
                || t.contains("summit")
                || t.contains("gotera")) {
            return "Places like Bole or Kirkos are areas inside Addis Ababa. Open Marketplace, "
                    + "then Properties, choose Addis Ababa as the location, then scroll the results and read "
                    + "each listing—titles and addresses often mention the neighborhood. Use Find (Ctrl+F or "
                    + "Cmd+F) on the page to search for the area name. Are you looking to rent or buy, and do "
                    + "you have a rough budget in mind?";
        }
        if (t.contains("property")
                || t.contains("listing")
                || t.contains("house")
                || t.contains("apartment")
                || t.contains("villa")
                || t.contains("betoch")) {
            return "Open Marketplace, then Properties. Use the location filter "
                    + "for the town (for example Addis Ababa or Hawassa). For a smaller area inside the city, "
                    + "pick the city first, then read each listing. Open a card for photos and details. "
                    + "Sponsored listings may appear first. Are you renting or buying?";
        }
        if (t.contains("location")
                || t.contains("place")
                || t.contains("area")
                || t.contains("city")
                || t.contains("where ")
                || t.contains(" neighborhood")
                || t.contains("addis")
                || t.contains("hawassa")) {
            return "Open Marketplace, then Properties, and choose the right city in the location "
                    + "filter. The list shows homes and buildings for that city. For a neighborhood inside "
                    + "that city, scroll and read the listings or use Find on the page. Tell me if you prefer "
                    + "rent or buy and I can suggest what to look for next.";
        }
        if (t.contains("marketplace") || t.contains("bank") || t.contains("supplier")) {
            return "Open Directory to see approved companies by kind: real estate, banks, suppliers "
                    + "and others, each with its profile. Products, services and tenders are under "
                    + "Marketplace.";
        }
        if (t.contains("login") || t.contains("password") || t.contains("forgot")) {
            return "Use Login in the navigation to sign in. If you forgot your password, use the "
                    + "forgot-password flow from the login page when available.";
        }
        return "I am "
                + AGENT_NAME
                + ", your Ethio Build Connect agent. For homes and buildings, open Marketplace, then "
                + "Properties, choose the city, then browse. Companies are under Directory, and the Expo "
                + "is on the homepage. What city are you interested in, and are you renting or "
                + "buying? For account problems, use Contact on the homepage.";
    }
}
