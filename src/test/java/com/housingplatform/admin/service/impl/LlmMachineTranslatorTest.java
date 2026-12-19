package com.housingplatform.admin.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Translation uses the support chat's service unless it is given its own address and key. Two local
 * servers stand in for the two services; nothing leaves the machine.
 */
class LlmMachineTranslatorTest {

    private HttpServer chat;
    private HttpServer own;
    private final AtomicReference<String> chatAuth = new AtomicReference<>();
    private final AtomicReference<String> ownAuth = new AtomicReference<>();
    private final AtomicReference<String> ownBody = new AtomicReference<>();
    private final AtomicReference<String> chatBody = new AtomicReference<>();

    private static final String ANSWER =
            "{\"choices\":[{\"message\":{\"content\":\"{\\\"1\\\":\\\"ሁለት ሊፍቶች\\\"}\"}}]}";

    private HttpServer server(AtomicReference<String> auth, AtomicReference<String> body)
            throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext(
                "/v1/chat/completions",
                exchange -> {
                    auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
                    if (body != null)
                        body.set(
                                new String(
                                        exchange.getRequestBody().readAllBytes(),
                                        StandardCharsets.UTF_8));
                    byte[] out = ANSWER.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, out.length);
                    exchange.getResponseBody().write(out);
                    exchange.close();
                });
        s.start();
        return s;
    }

    private static String url(HttpServer s) {
        return "http://127.0.0.1:" + s.getAddress().getPort() + "/v1/";
    }

    @BeforeEach
    void start() throws Exception {
        chat = server(chatAuth, chatBody);
        own = server(ownAuth, ownBody);
    }

    @AfterEach
    void stop() {
        chat.stop(0);
        own.stop(0);
    }

    private LlmMachineTranslator translator(String ownUrl, String ownKey) {
        LlmMachineTranslator t = new LlmMachineTranslator(new ObjectMapper());
        ReflectionTestUtils.setField(t, "chatApiKey", "chat-key");
        ReflectionTestUtils.setField(t, "chatApiBaseUrl", url(chat));
        ReflectionTestUtils.setField(t, "ownApiKey", ownKey);
        ReflectionTestUtils.setField(t, "ownApiBaseUrl", ownUrl);
        ReflectionTestUtils.setField(t, "model", "");
        ReflectionTestUtils.setField(t, "ownDefaultModel", "own-model");
        ReflectionTestUtils.setField(t, "chatModel", "chat-model");
        return t;
    }

    @Test
    void withNothingOfItsOwnTranslationUsesTheSupportChatsService() {
        LlmMachineTranslator t = translator("", "");

        assertThat(t.isConfigured()).isTrue();
        assertThat(t.translate("am", "Amharic", List.of("Two lifts"), 5000))
                .containsExactly("ሁለት ሊፍቶች");
        assertThat(chatAuth.get()).isEqualTo("Bearer chat-key");
        assertThat(chatBody.get()).contains("\"model\":\"chat-model\"");
        assertThat(ownAuth.get()).isNull();
    }

    @Test
    void aModelNamedForTranslationIsUsedOnWhicheverServiceItHas() {
        LlmMachineTranslator onChat = translator("", "");
        ReflectionTestUtils.setField(onChat, "model", "named-model");
        onChat.translate("am", "Amharic", List.of("Two lifts"), 5000);
        assertThat(chatBody.get()).contains("\"model\":\"named-model\"");

        LlmMachineTranslator onOwn = translator(url(own), "own-key");
        ReflectionTestUtils.setField(onOwn, "model", "named-model");
        onOwn.translate("am", "Amharic", List.of("Two lifts"), 5000);
        assertThat(ownBody.get()).contains("\"model\":\"named-model\"");
    }

    @Test
    void withItsOwnAddressAndKeyItUsesThoseAndTheChatIsLeftAlone() {
        LlmMachineTranslator t = translator(url(own), "own-key");

        assertThat(t.translate("am", "Amharic", List.of("Two lifts"), 5000))
                .containsExactly("ሁለት ሊፍቶች");
        assertThat(ownAuth.get()).isEqualTo("Bearer own-key");
        // Each service gets a model it knows: its own default, not the chat's.
        assertThat(ownBody.get()).contains("\"model\":\"own-model\"").contains("Two lifts");
        assertThat(chatAuth.get()).isNull();
    }

    @Test
    void anAddressWithoutAKeyOrAKeyWithoutAnAddressFallsBackToTheChat() {
        // A key must never be sent to a service it does not belong to.
        translator(url(own), "").translate("am", "Amharic", List.of("Two lifts"), 5000);
        assertThat(chatAuth.get()).isEqualTo("Bearer chat-key");
        assertThat(ownAuth.get()).isNull();

        chatAuth.set(null);
        translator("", "own-key").translate("am", "Amharic", List.of("Two lifts"), 5000);
        assertThat(chatAuth.get()).isEqualTo("Bearer chat-key");
        assertThat(ownAuth.get()).isNull();
    }

    @Test
    void itsOwnServiceIsEnoughEvenWhenTheChatHasNoKey() {
        LlmMachineTranslator t = translator(url(own), "own-key");
        ReflectionTestUtils.setField(t, "chatApiKey", "");

        assertThat(t.isConfigured()).isTrue();
    }
}
